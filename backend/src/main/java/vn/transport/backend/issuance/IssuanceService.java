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
    @org.springframework.beans.factory.annotation.Autowired
    private vn.transport.backend.security.storage.StoredFields storage=new vn.transport.backend.security.storage.StoredFields();

    private final SecureRandom random=new SecureRandom();
    private final vn.transport.backend.maintenance.RequestPhotoStore photos;
    private final CardCodeGenerator cardCodes;
    @org.springframework.beans.factory.annotation.Autowired private vn.transport.backend.identity.PassengerAccounts accounts;
    public IssuanceService(JdbcTemplate jdbc,vn.transport.backend.maintenance.RequestPhotoStore photos,CardCodeGenerator cardCodes) { this.jdbc=jdbc;this.photos=photos;this.cardCodes=cardCodes; }
    public record Card(String id,String clientRequestId,String terminalId,String createdBy,String cardHandle,String cardCode,
        String fullName,LocalDate birthDate,int priorityCode,String requestDigest,String status,String evidenceLevel,Instant createdAt,Instant confirmedAt,String requestSource,String photoDigest,String photoOperationId,boolean pinChangeRequired,String phoneNumber,boolean accountRequested,String replacementId) { }
    private Card map(ResultSet r,int n) throws java.sql.SQLException {
        String handle=r.getString("card_handle");
        var confirmed=r.getTimestamp("confirmed_at");
        return new Card(r.getString("id"),r.getString("client_request_id"),r.getString("terminal_id"),r.getString("created_by"),handle,storage.enabled()?storage.text(r,"card_issuances",handle,"card_code_value"):r.getString("card_code"),
            storage.text(r,"card_issuances",handle,"full_name"),storage.date(r,"card_issuances",handle,"birth_date"),storage.integer(r,"card_issuances",handle,"priority_code"),r.getString("request_digest"),r.getString("status"),r.getString("evidence_level"),r.getTimestamp("created_at").toInstant(),confirmed==null?null:confirmed.toInstant(),r.getString("request_source"),r.getString("photo_digest"),r.getString("photo_operation_id"),r.getBoolean("pin_change_required"),storage.text(r,"card_issuances",handle,"phone_number"),r.getBoolean("account_requested"),r.getString("replacement_id"));
    }
    public static String name(String text) {
        if(text==null) throw invalid("Họ tên không hợp lệ hoặc quá dài.");
        String n=Normalizer.normalize(text.trim(),Normalizer.Form.NFC);
        if(n.isBlank() || n.getBytes(StandardCharsets.UTF_8).length>120 || n.codePoints().anyMatch(c->Character.isISOControl(c))) throw invalid("Họ tên không hợp lệ hoặc quá dài.");
        return n;
    }
    public static String digest(String name,LocalDate birth,int priority) { return TerminalBootstrap.hash(name+"\n"+birth+"\n"+priority); }
    private static String profileDigest(String name,LocalDate birth,int priority,String phone,boolean createAccount){String original=digest(name,birth,priority);return phone==null&&!createAccount?original:TerminalBootstrap.hash(original+"\n"+phone+"\n"+createAccount);}
    private static IssuanceFailure invalid(String message) { return new IssuanceFailure(400,"INVALID_PROFILE",message); }
    public static void validate(LocalDate birth,int priority) {
        if(birth==null || birth.isBefore(LocalDate.of(1900,1,1)) || birth.isAfter(LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")))) throw invalid("Ngày sinh từ 1900 đến hôm nay.");
        if(priority<0 || priority>3) throw invalid("Vui lòng chọn đối tượng hợp lệ.");
    }
    /** Legacy in-process import compatibility. HTTP issuance always uses the required-phone overload. */
    @Deprecated
    @Transactional(isolation=Isolation.READ_COMMITTED) public Card reserve(UUID requestId,String fullName,LocalDate birth,int priority,String actor,String terminal) {
        return reserveInternal(requestId,fullName,birth,priority,actor,terminal,null,false,false);
    }
    @Transactional(isolation=Isolation.READ_COMMITTED) public Card reserve(UUID requestId,String fullName,LocalDate birth,int priority,String actor,String terminal,String phoneNumber,boolean createAccount) {
        return reserveInternal(requestId,fullName,birth,priority,actor,terminal,vn.transport.backend.identity.PhoneNumbers.required(phoneNumber),createAccount,false);
    }
    private Card reserveInternal(UUID requestId,String fullName,LocalDate birth,int priority,String actor,String terminal,String phoneNumber,boolean createAccount,boolean replacement) {
        String phone=vn.transport.backend.identity.PhoneNumbers.optional(phoneNumber);
        String name=name(fullName); validate(birth,priority);
        String digest=profileDigest(name,birth,priority,phone,createAccount), client=requestId.toString();
        requireClientScope(client,actor,terminal,true);
        var old=jdbc.query("SELECT * FROM card_issuances WHERE client_request_id=?",this::map,client);
        if(!old.isEmpty()) return replay(old.getFirst(),digest,actor,terminal);
        if(phone!=null&&!replacement)accounts.preflight(phone);
        String id=UUID.randomUUID().toString(),handle=HexFormat.of().formatHex(random.generateSeed(16));
        String code=cardCodes.nextCode();
        try {
            jdbc.update("INSERT INTO card_issuances(id,client_request_id,terminal_id,created_by,card_handle,card_code,full_name,birth_date,priority_code,request_digest,phone_number,account_requested) VALUES(?,?,?,?,?,?,?,?,?,?,?,?)",
                id,client,terminal,actor,handle,storage.lookup("card_code",code),storage.write("card_issuances",handle,"full_name",name),storage.write("card_issuances",handle,"birth_date",birth),storage.write("card_issuances",handle,"priority_code",priority),digest,storage.write("card_issuances",handle,"phone_number",phone),createAccount);
            if(storage.enabled())jdbc.update("UPDATE card_issuances SET card_code_value=?,phone_lookup=? WHERE id=?",storage.write("card_issuances",handle,"card_code_value",code),storage.lookup("phone",phone),id);
        } catch(DuplicateKeyException ex) {
            var concurrent=jdbc.query("SELECT * FROM card_issuances WHERE client_request_id=? FOR UPDATE",this::map,client);
            if(concurrent.isEmpty()) throw new IssuanceFailure(409,"ID_CONFLICT","Định danh xung đột; giữ phiếu để đối chiếu.");
            return replay(concurrent.getFirst(),digest,actor,terminal);
        }
        jdbc.update("INSERT INTO audit_logs(actor,action,outcome) VALUES(?,'ISSUANCE_RESERVED','SUCCESS')",actor);
        return terminalById(id,actor,terminal,false);
    }
    // Avoid locking absent request-index gaps while waiting for the shared yearly counter.
    /** Legacy in-process import compatibility; never called by the web creation endpoint. */
    @Deprecated
    @Transactional(isolation=Isolation.READ_COMMITTED) public Card prepareWeb(UUID request,String fullName,LocalDate birth,int priority,String image,String actor) {
        return prepareWebInternal(request,fullName,birth,priority,image,actor,null,false,false);
    }
    @Transactional(isolation=Isolation.READ_COMMITTED) public Card prepareWeb(UUID request,String fullName,LocalDate birth,int priority,String image,String actor,String phoneNumber,boolean createAccount) {
        return prepareWebInternal(request,fullName,birth,priority,image,actor,vn.transport.backend.identity.PhoneNumbers.required(phoneNumber),createAccount,false);
    }
    @Transactional(isolation=Isolation.READ_COMMITTED) public Card prepareReplacement(UUID request,String fullName,LocalDate birth,int priority,String actor,String phoneNumber) {
        return prepareWebInternal(request,fullName,birth,priority,null,actor,vn.transport.backend.identity.PhoneNumbers.required(phoneNumber),false,true);
    }
    private Card prepareWebInternal(UUID request,String fullName,LocalDate birth,int priority,String image,String actor,String phoneNumber,boolean createAccount,boolean replacement) {
        String phone=vn.transport.backend.identity.PhoneNumbers.optional(phoneNumber);
        String n=name(fullName);validate(birth,priority);
        var picture=image==null?null:photos.prepare(image);String photoDigest=picture==null?null:picture.digest();
        requireClientScope(request.toString(),actor,null,false);
        var old=jdbc.query("SELECT * FROM card_issuances WHERE client_request_id=? FOR UPDATE",this::map,request.toString());
        if(!old.isEmpty()) {
            Card c=old.getFirst();if(!c.createdBy().equals(actor))throw new IssuanceFailure(403,"ISSUANCE_SCOPE_DENIED","Phiếu thuộc nhân viên khác.");
            requireOpen(c);
            if(!c.requestSource().equals("WEB")||!c.requestDigest().equals(profileDigest(n,birth,priority,phone,createAccount))||!Objects.equals(c.photoDigest(),photoDigest))throw new IssuanceFailure(409,"REQUEST_CONFLICT","Mã yêu cầu đã gắn với nội dung khác.");return c;
        }
        Card c=reserveInternal(request,n,birth,priority,actor,null,phone,createAccount,replacement);
        // Another request may have committed while this transaction waited for its number.
        if(c.requestSource().equals("WEB")) {
            if(!Objects.equals(c.photoDigest(),photoDigest))throw new IssuanceFailure(409,"REQUEST_CONFLICT","Mã yêu cầu đã gắn với nội dung khác.");
            return c;
        }
        jdbc.update("UPDATE card_issuances SET request_source='WEB',photo_digest=?,pin_change_required=TRUE WHERE id=?",photoDigest,c.id());
        if(picture!=null)photos.saveIssuance(c.id(),picture.content());
        return preview(UUID.fromString(c.id()),actor,null);
    }
    public Card preview(UUID id,String actor,String terminal) {
        var access=jdbc.queryForList("SELECT created_by,terminal_id FROM card_issuances WHERE id=?",id.toString());
        if(!access.isEmpty()&&(!actor.equals(access.getFirst().get("created_by"))||access.getFirst().get("terminal_id")!=null&&!Objects.equals(terminal,access.getFirst().get("terminal_id"))))throw new IssuanceFailure(403,"ISSUANCE_SCOPE_DENIED","Phiếu thuộc nhân viên/thiết bị khác.");
        var rows=jdbc.query("SELECT * FROM card_issuances WHERE id=?",this::map,id.toString());
        if(rows.isEmpty())throw new IssuanceFailure(404,"ISSUANCE_NOT_FOUND","Không tìm thấy phiếu phát hành.");Card c=rows.getFirst();
        if(!c.createdBy().equals(actor)||c.terminalId()!=null&&!Objects.equals(c.terminalId(),terminal))throw new IssuanceFailure(403,"ISSUANCE_SCOPE_DENIED","Phiếu thuộc nhân viên/thiết bị khác.");return c;
    }
    @Transactional public Card claim(UUID id,String actor,String terminal) {
        if(storage.enabled()){
            var access=jdbc.queryForList("SELECT created_by,terminal_id FROM card_issuances WHERE id=? FOR UPDATE",id.toString());
            if(!access.isEmpty()&&(!actor.equals(access.getFirst().get("created_by"))||access.getFirst().get("terminal_id")!=null&&!terminal.equals(access.getFirst().get("terminal_id"))))throw new IssuanceFailure(403,"ISSUANCE_SCOPE_DENIED","Phiếu thuộc nhân viên/thiết bị khác.");
        }
        var rows=jdbc.query("SELECT * FROM card_issuances WHERE id=? FOR UPDATE",this::map,id.toString());
        if(rows.isEmpty())throw new IssuanceFailure(404,"ISSUANCE_NOT_FOUND","Không tìm thấy phiếu phát hành.");Card c=rows.getFirst();
        if(!c.createdBy().equals(actor)||c.terminalId()!=null&&!c.terminalId().equals(terminal))throw new IssuanceFailure(403,"ISSUANCE_SCOPE_DENIED","Phiếu thuộc nhân viên/thiết bị khác.");
        requireOpen(c);
        if(c.terminalId()==null)jdbc.update("UPDATE card_issuances SET terminal_id=? WHERE id=?",terminal,c.id());return terminalById(c.id(),actor,terminal,false);
    }
    public List<Card> queue(String actor,String terminal) {
        return List.of();
    }
    private static void requireOpen(Card c){if(c.status().equals("FAILED"))throw new IssuanceFailure(409,"ISSUANCE_CLOSED","Lần phát hành này đã kết thúc. Dùng yêu cầu mới với thẻ trống.");}
    @Transactional public Card discardWeb(UUID clientRequest,String actor){return discardWeb(clientRequest,actor,false);}
    @Transactional public Card discardWeb(UUID clientRequest,String actor,boolean beforeWrite){
        requireClientScope(clientRequest.toString(),actor,null,false);
        var rows=jdbc.query("SELECT * FROM card_issuances WHERE client_request_id=? FOR UPDATE",this::map,clientRequest.toString());
        if(rows.isEmpty())return null;Card c=rows.getFirst();
        if(c.replacementId()!=null)throw new IssuanceFailure(409,"REISSUE_PENDING","Tiếp tục hoặc đối chiếu tại thẻ báo mất; không hủy phiếu cấp lại bằng luồng phát hành thường.");
        if(!c.requestSource().equals("WEB")||!c.createdBy().equals(actor))throw new IssuanceFailure(403,"ISSUANCE_SCOPE_DENIED","Không có quyền đóng lần phát hành này.");
        if(!c.status().equals("CONFIRMED")&&!c.status().equals("FAILED")){
            jdbc.update("UPDATE card_issuances SET status=? WHERE id=?",beforeWrite?"FAILED":"UNKNOWN",c.id());
            jdbc.update("INSERT INTO audit_logs(actor,action,outcome) VALUES(?,'ISSUANCE_CLOSED','FAILED')",actor);
        }
        if(beforeWrite&&c.photoOperationId()!=null)jdbc.update("UPDATE card_operations SET status='FAILED' WHERE id=? AND card_handle=? AND kind='PHOTO' AND status<>'CONFIRMED'",c.photoOperationId(),c.cardHandle());
        return jdbc.queryForObject("SELECT * FROM card_issuances WHERE id=?",this::map,c.id());
    }
    private void prepareInitialPhoto(Card c) {
        if(c.photoDigest()==null||c.photoOperationId()!=null)return;
        var image=jdbc.query("SELECT content FROM issuance_request_photos WHERE issuance_id=?",(r,n)->photos.issuance(c.id()),c.id());
        if(image.isEmpty())throw new IssuanceFailure(409,"PHOTO_NOT_AVAILABLE","Thiếu ảnh của phiếu; cần đối chiếu.");
        UUID operation=UUID.nameUUIDFromBytes(("issuance-photo:"+c.id()).getBytes(StandardCharsets.UTF_8));
        jdbc.update("INSERT INTO card_operations(id,card_handle,kind,expected_revision,photo_length,photo_digest,created_by,terminal_id) VALUES(?,?,'PHOTO',1,?,?,?,?)",operation.toString(),c.cardHandle(),image.getFirst().length,c.photoDigest(),c.createdBy(),c.terminalId());
        photos.saveOperation(operation,image.getFirst());jdbc.update("UPDATE card_issuances SET photo_operation_id=? WHERE id=?",operation.toString(),c.id());
        jdbc.update("DELETE FROM issuance_request_photos WHERE issuance_id=?",c.id());
    }
    private Card replay(Card card,String digest,String actor,String terminal) {
        checkOwner(card,actor,terminal);
        requireOpen(card);
        if(!card.requestDigest().equals(digest)) throw new IssuanceFailure(409,"REQUEST_CONFLICT","Mã yêu cầu đã gắn với hồ sơ khác.");
        return card;
    }
    private void checkOwner(Card card,String actor,String terminal) {
        if(!card.createdBy().equals(actor) || !Objects.equals(card.terminalId(),terminal)) throw new IssuanceFailure(403,"ISSUANCE_SCOPE_DENIED","Phiếu không thuộc nhân viên và thiết bị này.");
    }
    public Card byClient(UUID request,String actor,String terminal) {
        requireClientScope(request.toString(),actor,terminal,true);
        var list=jdbc.query("SELECT * FROM card_issuances WHERE client_request_id=?",this::map,request.toString());
        if(list.isEmpty()) throw new IssuanceFailure(404,"ISSUANCE_NOT_FOUND","Chưa có phiếu tương ứng trên máy chủ.");
        Card c=list.getFirst(); checkOwner(c,actor,terminal); return c;
    }
    private void requireClientScope(String client,String actor,String terminal,boolean device){
        if(!storage.enabled())return;
        var rows=jdbc.queryForList("SELECT created_by,terminal_id FROM card_issuances WHERE client_request_id=?",client);
        if(!rows.isEmpty()&&(!actor.equals(rows.getFirst().get("created_by"))||device&&!Objects.equals(terminal,rows.getFirst().get("terminal_id"))))throw new IssuanceFailure(403,"ISSUANCE_SCOPE_DENIED","Phiếu thuộc nhân viên/thiết bị khác.");
    }
    private Card terminalById(String id,String actor,String terminal,boolean lock) {
        requireScope(id,actor,false,terminal,true);
        var list=jdbc.query("SELECT * FROM card_issuances WHERE id=?"+(lock?" FOR UPDATE":""),this::map,id);
        if(list.isEmpty()) throw new IssuanceFailure(404,"ISSUANCE_NOT_FOUND","Không tìm thấy phiếu.");
        Card c=list.getFirst(); checkOwner(c,actor,terminal); return c;
    }
    @Transactional public Card confirm(UUID id,Confirmation observed,String actor,String terminal) {
        Card c=terminalById(id.toString(),actor,terminal,true);
        requireOpen(c);
        if(observed.protocolVersion()!=2 || observed.profileVersion()!=1 || !c.cardHandle().equals(observed.cardHandle()) || !c.cardCode().equals(observed.cardCode())
                || !c.fullName().equals(observed.fullName()) || !c.birthDate().equals(observed.birthDate()) || c.priorityCode()!=observed.priorityCode() || !Objects.equals(c.phoneNumber(),observed.phoneNumber()))
            throw new IssuanceFailure(409,"CARD_MISMATCH","Thẻ hoặc hồ sơ đọc lại không khớp phiếu phát hành.");
        if(!c.status().equals("CONFIRMED")) {
            jdbc.update("UPDATE card_issuances SET status='CONFIRMED',confirmed_at=CURRENT_TIMESTAMP(6) WHERE id=?",c.id());
            jdbc.update("INSERT INTO audit_logs(actor,action,outcome) VALUES(?,'ISSUANCE_CONFIRMED','SUCCESS')",actor);
        }
        jdbc.update("INSERT IGNORE INTO card_profiles(card_handle,full_name,birth_date,priority_code,phone_number) VALUES(?,?,?,?,?)",c.cardHandle(),storage.write("card_profiles",c.cardHandle(),"full_name",c.fullName()),storage.write("card_profiles",c.cardHandle(),"birth_date",c.birthDate()),storage.write("card_profiles",c.cardHandle(),"priority_code",c.priorityCode()),storage.write("card_profiles",c.cardHandle(),"phone_number",c.phoneNumber()));
        if(storage.enabled())jdbc.update("UPDATE card_profiles SET phone_lookup=? WHERE card_handle=?",storage.lookup("phone",c.phoneNumber()),c.cardHandle());
        if(c.replacementId()!=null)jdbc.update("INSERT IGNORE INTO card_management(card_handle,status,reason) VALUES(?,'SUSPENDED',?)",c.cardHandle(),storage.write("card_management",c.cardHandle(),"reason","Đang cấp lại từ thẻ báo mất"));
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
        @com.fasterxml.jackson.annotation.JsonProperty(required=true) int priorityCode,String phoneNumber) {
        public Confirmation(int protocolVersion,int profileVersion,String cardHandle,String cardCode,String fullName,LocalDate birthDate,int priorityCode){this(protocolVersion,profileVersion,cardHandle,cardCode,fullName,birthDate,priorityCode,null);}
    }
    public Map<String,Object> list(int page,int size,String q,String status,String actor,boolean all,boolean masked) {
        return list(page,size,q,status,actor,all,masked,"");
    }
    public Map<String,Object> list(int page,int size,String q,String status,String actor,boolean all,boolean masked,String managementStatus) {
        if(page<0||page>100000||size<1||size>100||q.length()>120||(!status.isEmpty()&&!Set.of("ISSUING","UNKNOWN","CONFIRMED","FAILED").contains(status))) throw new IssuanceFailure(400,"INVALID_FILTER","Bộ lọc không hợp lệ.");
        if(!managementStatus.isEmpty()&&!Set.of("ACTIVE","LOCKED","LOST","SUSPENDED","RETIRED").contains(managementStatus))throw new IssuanceFailure(400,"INVALID_FILTER","Trạng thái thẻ không hợp lệ.");
        String where=" WHERE 1=1"; List<Object> args=new ArrayList<>();
        if(!all) { where+=" AND created_by=?"; args.add(actor); }
        if(!status.isEmpty()) { where+=" AND status=?"; args.add(status); }
        if(!managementStatus.isEmpty()){where+=" AND status='CONFIRMED' AND ("+CardPinStatusService.STATUS_FILTER_SQL+")=?";args.add(managementStatus);}
        String phoneQuery=q.trim().replace(" ","").replace("-","").replace(".","");
        if(phoneQuery.startsWith("+84"))phoneQuery="0"+phoneQuery.substring(3);
        if(all&&!masked&&phoneQuery.matches("0[0-9]{9}")){
            String field=storage.enabled()?"phone_lookup":"phone_number";
            where+=" AND COALESCE((SELECT p."+field+" FROM card_profiles p WHERE p.card_handle=card_issuances.card_handle),card_issuances."+field+")=?";
            args.add(storage.lookup("phone",phoneQuery));q="";
        }
        if(storage.enabled())return encryptedList(page,size,q,status,actor,all,masked,where,args);
        if(!q.isBlank()) { where+=" AND (LOCATE(CONVERT(? USING utf8mb4),CONVERT(card_code USING utf8mb4) COLLATE utf8mb4_0900_ai_ci)>0"+(masked?"":" OR LOCATE(CONVERT(? USING utf8mb4),CONVERT(full_name USING utf8mb4) COLLATE utf8mb4_0900_ai_ci)>0")+")"; args.add(q); if(!masked) args.add(q); }
        long total=jdbc.queryForObject("SELECT COUNT(*) FROM card_issuances"+where,Long.class,args.toArray());
        args.add(size); args.add(page*size);
        var items=jdbc.query("SELECT * FROM card_issuances"+where+" ORDER BY created_at DESC,id LIMIT ? OFFSET ?",this::map,args.toArray()).stream().map(c->masked?mask(c):c).toList();
        return Map.of("items",items,"total",total,"page",page,"size",size);
    }
    private Map<String,Object> encryptedList(int page,int size,String q,String status,String actor,boolean all,boolean masked,String where,List<Object> args){
        // Filter before pagination: no LIMIT before matching encrypted names/codes.
        String needle=search(q);
        var matches=jdbc.query("SELECT * FROM card_issuances"+where+" ORDER BY created_at DESC,id",this::map,args.toArray()).stream()
            .filter(c->needle.isBlank()||search(c.cardCode()).contains(needle)||!masked&&search(c.fullName()).contains(needle)).toList();
        var items=matches.stream().skip((long)page*size).limit(size).map(c->masked?mask(c):c).toList();
        return Map.of("items",items,"total",matches.size(),"page",page,"size",size);
    }
    private String search(String text){return java.text.Normalizer.normalize(text,java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").replace('đ','d').replace('Đ','D').toLowerCase(java.util.Locale.ROOT);}
    private void requireScope(String id,String actor,boolean all,String terminal,boolean device){
        var rows=jdbc.queryForList("SELECT created_by,terminal_id FROM card_issuances WHERE id=?",id);
        if(rows.isEmpty())throw new IssuanceFailure(404,"CARD_NOT_FOUND","Không tìm thấy thẻ.");
        if(!all&&!actor.equals(rows.getFirst().get("created_by"))||device&&!Objects.equals(terminal,rows.getFirst().get("terminal_id")))throw new IssuanceFailure(403,"CARD_SCOPE_DENIED","Không thuộc phạm vi được xem.");
    }
    public Card detail(UUID id,String actor,boolean all,boolean masked) {
        requireScope(id.toString(),actor,all,null,false);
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
    private Card mask(Card c) { return new Card(c.id(),c.clientRequestId(),c.terminalId(),c.createdBy(),c.cardHandle(),c.cardCode(),"Đã ẩn",null,-1,null,c.status(),c.evidenceLevel(),c.createdAt(),c.confirmedAt(),c.requestSource(),null,c.photoOperationId(),c.pinChangeRequired(),null,c.accountRequested(),c.replacementId()); }
}
