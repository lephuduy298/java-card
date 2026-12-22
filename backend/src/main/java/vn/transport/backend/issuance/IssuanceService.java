package vn.transport.backend.issuance;
import java.time.*;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.text.Normalizer;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.dao.DuplicateKeyException;
import java.sql.ResultSet;

@Service
public class IssuanceService {
    private final JdbcTemplate jdbc;
    private final SecureRandom random=new SecureRandom();
    private final vn.transport.backend.maintenance.RequestPhotoStore photos;
    private final CardCodeGenerator cardCodes;
    public IssuanceService(JdbcTemplate jdbc,vn.transport.backend.maintenance.RequestPhotoStore photos,CardCodeGenerator cardCodes) { this.jdbc=jdbc;this.photos=photos;this.cardCodes=cardCodes; }
    public record Card(String id,String clientRequestId,String terminalId,String createdBy,String cardHandle,String cardCode,
        String fullName,LocalDate birthDate,int priorityCode,String requestDigest,String status,String evidenceLevel,Instant createdAt,Instant confirmedAt,String requestSource,String photoDigest,String photoOperationId) { }
    private Card map(ResultSet r,int n) throws java.sql.SQLException {
        var confirmed=r.getTimestamp("confirmed_at");
        return new Card(r.getString("id"),r.getString("client_request_id"),r.getString("terminal_id"),r.getString("created_by"),r.getString("card_handle"),r.getString("card_code"),
            r.getString("full_name"),r.getDate("birth_date").toLocalDate(),r.getInt("priority_code"),r.getString("request_digest"),r.getString("status"),r.getString("evidence_level"),r.getTimestamp("created_at").toInstant(),confirmed==null?null:confirmed.toInstant(),r.getString("request_source"),r.getString("photo_digest"),r.getString("photo_operation_id"));
    }
    public static String name(String text) {
        if(text==null) throw invalid();
        String n=Normalizer.normalize(text.trim(),Normalizer.Form.NFC);
        if(n.isBlank() || n.getBytes(StandardCharsets.UTF_8).length>120 || n.codePoints().anyMatch(c->Character.isISOControl(c))) throw invalid();
        return n;
    }
    public static String digest(String name,LocalDate birth,int priority) { return TerminalBootstrap.hash(name+"\n"+birth+"\n"+priority); }
    private static IssuanceFailure invalid() { return new IssuanceFailure(400,"INVALID_PROFILE","Tên tối đa 120 byte UTF-8, ngày sinh từ 1900 đến hôm nay và mã ưu tiên 0..3."); }
    public static void validate(LocalDate birth,int priority) {
        if(birth==null || birth.isBefore(LocalDate.of(1900,1,1)) || birth.isAfter(LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"))) || priority<0 || priority>3) throw invalid();
    }
    @Transactional(isolation=Isolation.READ_COMMITTED) public Card reserve(UUID requestId,String fullName,LocalDate birth,int priority,String actor,String terminal) {
        String name=name(fullName); validate(birth,priority);
        String digest=digest(name,birth,priority), client=requestId.toString();
        var old=jdbc.query("SELECT * FROM card_issuances WHERE client_request_id=?",this::map,client);
        if(!old.isEmpty()) return replay(old.getFirst(),digest,actor,terminal);
        String id=UUID.randomUUID().toString(),handle=HexFormat.of().formatHex(random.generateSeed(16));
        String code=cardCodes.nextCode();
        try {
            jdbc.update("INSERT INTO card_issuances(id,client_request_id,terminal_id,created_by,card_handle,card_code,full_name,birth_date,priority_code,request_digest) VALUES(?,?,?,?,?,?,?,?,?,?)",
                id,client,terminal,actor,handle,code,name,birth,priority,digest);
        } catch(DuplicateKeyException ex) {
            var concurrent=jdbc.query("SELECT * FROM card_issuances WHERE client_request_id=? FOR UPDATE",this::map,client);
            if(concurrent.isEmpty()) throw new IssuanceFailure(409,"ID_CONFLICT","Định danh xung đột; giữ phiếu để đối chiếu.");
            return replay(concurrent.getFirst(),digest,actor,terminal);
        }
        jdbc.update("INSERT INTO audit_logs(actor,action,outcome) VALUES(?,'ISSUANCE_RESERVED','SUCCESS')",actor);
        return terminalById(id,actor,terminal,false);
    }
    // Avoid locking absent request-index gaps while waiting for the shared yearly counter.
    @Transactional(isolation=Isolation.READ_COMMITTED) public Card prepareWeb(UUID request,String fullName,LocalDate birth,int priority,String image,String actor) {
        String n=name(fullName);validate(birth,priority);
        var picture=image==null?null:photos.prepare(image);String photoDigest=picture==null?null:picture.digest();
        var old=jdbc.query("SELECT * FROM card_issuances WHERE client_request_id=? FOR UPDATE",this::map,request.toString());
        if(!old.isEmpty()) {
            Card c=old.getFirst();if(!c.createdBy().equals(actor))throw new IssuanceFailure(403,"ISSUANCE_SCOPE_DENIED","Phiếu thuộc nhân viên khác.");
            if(!c.requestSource().equals("WEB")||!c.requestDigest().equals(digest(n,birth,priority))||!Objects.equals(c.photoDigest(),photoDigest))throw new IssuanceFailure(409,"REQUEST_CONFLICT","Mã yêu cầu đã gắn với nội dung khác.");return c;
        }
        Card c=reserve(request,n,birth,priority,actor,null);
        // Another request may have committed while this transaction waited for its number.
        if(c.requestSource().equals("WEB")) {
            if(!Objects.equals(c.photoDigest(),photoDigest))throw new IssuanceFailure(409,"REQUEST_CONFLICT","Mã yêu cầu đã gắn với nội dung khác.");
            return c;
        }
        jdbc.update("UPDATE card_issuances SET request_source='WEB',photo_digest=? WHERE id=?",photoDigest,c.id());
        if(picture!=null)photos.saveIssuance(c.id(),picture.content());
        return preview(UUID.fromString(c.id()),actor,null);
    }
    public Card preview(UUID id,String actor,String terminal) {
        var rows=jdbc.query("SELECT * FROM card_issuances WHERE id=?",this::map,id.toString());
        if(rows.isEmpty())throw new IssuanceFailure(404,"ISSUANCE_NOT_FOUND","Không tìm thấy phiếu phát hành.");Card c=rows.getFirst();
        if(!c.createdBy().equals(actor)||c.terminalId()!=null&&!Objects.equals(c.terminalId(),terminal))throw new IssuanceFailure(403,"ISSUANCE_SCOPE_DENIED","Phiếu thuộc nhân viên/thiết bị khác.");return c;
    }
    @Transactional public Card claim(UUID id,String actor,String terminal) {
        var rows=jdbc.query("SELECT * FROM card_issuances WHERE id=? FOR UPDATE",this::map,id.toString());
        if(rows.isEmpty())throw new IssuanceFailure(404,"ISSUANCE_NOT_FOUND","Không tìm thấy phiếu phát hành.");Card c=rows.getFirst();
        if(!c.createdBy().equals(actor)||c.terminalId()!=null&&!c.terminalId().equals(terminal))throw new IssuanceFailure(403,"ISSUANCE_SCOPE_DENIED","Phiếu thuộc nhân viên/thiết bị khác.");
        if(c.terminalId()==null)jdbc.update("UPDATE card_issuances SET terminal_id=? WHERE id=?",terminal,c.id());return terminalById(c.id(),actor,terminal,false);
    }
    public List<Card> queue(String actor,String terminal) {
        return jdbc.query("SELECT i.* FROM card_issuances i LEFT JOIN card_operations o ON i.photo_operation_id=o.id WHERE i.request_source='WEB' AND i.created_by=? AND (i.terminal_id IS NULL OR i.terminal_id=?) AND (i.status<>'CONFIRMED' OR o.status<>'CONFIRMED') ORDER BY i.created_at LIMIT 100",this::map,actor,terminal);
    }
    private void prepareInitialPhoto(Card c) {
        if(c.photoDigest()==null||c.photoOperationId()!=null)return;
        var image=jdbc.query("SELECT content FROM issuance_request_photos WHERE issuance_id=?",(r,n)->r.getBytes(1),c.id());
        if(image.isEmpty())throw new IssuanceFailure(409,"PHOTO_NOT_AVAILABLE","Thiếu ảnh của phiếu; cần đối chiếu.");
        UUID operation=UUID.nameUUIDFromBytes(("issuance-photo:"+c.id()).getBytes(StandardCharsets.UTF_8));
        jdbc.update("INSERT INTO card_operations(id,card_handle,kind,expected_revision,photo_length,photo_digest,created_by,terminal_id) VALUES(?,?,'PHOTO',1,?,?,?,?)",operation.toString(),c.cardHandle(),image.getFirst().length,c.photoDigest(),c.createdBy(),c.terminalId());
        photos.saveOperation(operation,image.getFirst());jdbc.update("UPDATE card_issuances SET photo_operation_id=? WHERE id=?",operation.toString(),c.id());
        jdbc.update("DELETE FROM issuance_request_photos WHERE issuance_id=?",c.id());
    }
    private Card replay(Card card,String digest,String actor,String terminal) {
        checkOwner(card,actor,terminal);
        if(!card.requestDigest().equals(digest)) throw new IssuanceFailure(409,"REQUEST_CONFLICT","Mã yêu cầu đã gắn với hồ sơ khác.");
        return card;
    }
    private void checkOwner(Card card,String actor,String terminal) {
        if(!card.createdBy().equals(actor) || !Objects.equals(card.terminalId(),terminal)) throw new IssuanceFailure(403,"ISSUANCE_SCOPE_DENIED","Phiếu không thuộc nhân viên và thiết bị này.");
    }
    public Card byClient(UUID request,String actor,String terminal) {
        var list=jdbc.query("SELECT * FROM card_issuances WHERE client_request_id=?",this::map,request.toString());
        if(list.isEmpty()) throw new IssuanceFailure(404,"ISSUANCE_NOT_FOUND","Chưa có phiếu tương ứng trên máy chủ.");
        Card c=list.getFirst(); checkOwner(c,actor,terminal); return c;
    }
    private Card terminalById(String id,String actor,String terminal,boolean lock) {
        var list=jdbc.query("SELECT * FROM card_issuances WHERE id=?"+(lock?" FOR UPDATE":""),this::map,id);
        if(list.isEmpty()) throw new IssuanceFailure(404,"ISSUANCE_NOT_FOUND","Không tìm thấy phiếu.");
        Card c=list.getFirst(); checkOwner(c,actor,terminal); return c;
    }
    @Transactional public Card confirm(UUID id,Confirmation observed,String actor,String terminal) {
        Card c=terminalById(id.toString(),actor,terminal,true);
        if(observed.protocolVersion()!=2 || observed.profileVersion()!=1 || !c.cardHandle().equals(observed.cardHandle()) || !c.cardCode().equals(observed.cardCode())
                || !c.fullName().equals(observed.fullName()) || !c.birthDate().equals(observed.birthDate()) || c.priorityCode()!=observed.priorityCode())
            throw new IssuanceFailure(409,"CARD_MISMATCH","Thẻ hoặc hồ sơ đọc lại không khớp phiếu phát hành.");
        if(!c.status().equals("CONFIRMED")) {
            jdbc.update("UPDATE card_issuances SET status='CONFIRMED',confirmed_at=CURRENT_TIMESTAMP(6) WHERE id=?",c.id());
            jdbc.update("INSERT INTO audit_logs(actor,action,outcome) VALUES(?,'ISSUANCE_CONFIRMED','SUCCESS')",actor);
        }
        jdbc.update("INSERT IGNORE INTO card_profiles(card_handle,full_name,birth_date,priority_code) VALUES(?,?,?,?)",c.cardHandle(),c.fullName(),c.birthDate(),c.priorityCode());
        prepareInitialPhoto(c);
        return terminalById(c.id(),actor,terminal,false);
    }
    @Transactional public Card uncertain(UUID id,String actor,String terminal) {
        Card c=terminalById(id.toString(),actor,terminal,true);
        if(c.status().equals("ISSUING")) jdbc.update("UPDATE card_issuances SET status='UNKNOWN' WHERE id=?",c.id());
        return terminalById(c.id(),actor,terminal,false);
    }
    public record Confirmation(
        @com.fasterxml.jackson.annotation.JsonProperty(required=true) int protocolVersion,
        @com.fasterxml.jackson.annotation.JsonProperty(required=true) int profileVersion,
        @com.fasterxml.jackson.annotation.JsonProperty(required=true) String cardHandle,
        @com.fasterxml.jackson.annotation.JsonProperty(required=true) String cardCode,
        @com.fasterxml.jackson.annotation.JsonProperty(required=true) String fullName,
        @com.fasterxml.jackson.annotation.JsonProperty(required=true) LocalDate birthDate,
        @com.fasterxml.jackson.annotation.JsonProperty(required=true) int priorityCode) { }
    public Map<String,Object> list(int page,int size,String q,String status,String actor,boolean all,boolean masked) {
        if(page<0||page>100000||size<1||size>100||q.length()>120||(!status.isEmpty()&&!Set.of("ISSUING","UNKNOWN","CONFIRMED").contains(status))) throw new IssuanceFailure(400,"INVALID_FILTER","Bộ lọc không hợp lệ.");
        String where=" WHERE 1=1"; List<Object> args=new ArrayList<>();
        if(!all) { where+=" AND created_by=?"; args.add(actor); }
        if(!status.isEmpty()) { where+=" AND status=?"; args.add(status); }
        if(!q.isBlank()) { where+=" AND (LOCATE(CONVERT(? USING utf8mb4),CONVERT(card_code USING utf8mb4) COLLATE utf8mb4_0900_ai_ci)>0"+(masked?"":" OR LOCATE(CONVERT(? USING utf8mb4),CONVERT(full_name USING utf8mb4) COLLATE utf8mb4_0900_ai_ci)>0")+")"; args.add(q); if(!masked) args.add(q); }
        long total=jdbc.queryForObject("SELECT COUNT(*) FROM card_issuances"+where,Long.class,args.toArray());
        args.add(size); args.add(page*size);
        var items=jdbc.query("SELECT * FROM card_issuances"+where+" ORDER BY created_at DESC,id LIMIT ? OFFSET ?",this::map,args.toArray()).stream().map(c->masked?mask(c):c).toList();
        return Map.of("items",items,"total",total,"page",page,"size",size);
    }
    public Card detail(UUID id,String actor,boolean all,boolean masked) {
        var rows=jdbc.query("SELECT * FROM card_issuances WHERE id=?",this::map,id.toString());
        if(rows.isEmpty()) throw new IssuanceFailure(404,"CARD_NOT_FOUND","Không tìm thấy thẻ.");
        Card c=rows.getFirst(); if(!all&&!actor.equals(c.createdBy())) throw new IssuanceFailure(403,"CARD_SCOPE_DENIED","Không thuộc phạm vi được xem.");
        return masked?mask(c):c;
    }
    public byte[] photo(UUID id,String actor,boolean admin,boolean masked) {
        Card c=detail(id,actor,admin,masked);
        if(masked)throw new IssuanceFailure(403,"ACCESS_DENIED","Ảnh chủ thẻ đã ẩn theo quyền.");
        return photos.card(c.cardHandle(),c.id(),c.photoOperationId());
    }
    private Card mask(Card c) { return new Card(c.id(),c.clientRequestId(),c.terminalId(),c.createdBy(),c.cardHandle(),c.cardCode(),"Đã ẩn",null,-1,null,c.status(),c.evidenceLevel(),c.createdAt(),c.confirmedAt(),c.requestSource(),null,c.photoOperationId()); }
}
