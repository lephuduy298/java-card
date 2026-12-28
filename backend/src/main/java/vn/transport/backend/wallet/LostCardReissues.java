package vn.transport.backend.wallet;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.util.*;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.transport.backend.identity.*;
import vn.transport.backend.issuance.*;
import vn.transport.backend.maintenance.MaintenanceService;
import vn.transport.backend.security.storage.StoredFields;
import vn.transport.backend.travel.*;

/** Lost-card replacement: freeze a server snapshot, restore it once to a new chip, then relink. */
@Service
public class LostCardReissues {
    public record Request(UUID id,String reason,boolean ownershipVerified,boolean snapshotConfirmed){}
    public record Result(UUID id,String oldCardHandle,IssuanceService.Card newCard,String status,Long userId,
                         long balance,List<TravelPolicy.Pass> passes,Instant sourceObservedAt,Instant completedAt){}
    public record Command(String authorizationHex,String commandHex){}
    public record Source(int counter,long balance,List<TravelPolicy.Pass> passes,Instant observedAt){}
    private Source source(String handle){
        var wallet=wallets.snapshot(handle);var pass=travel.snapshot(handle);
        if(wallet!=null&&pass!=null)return new Source(wallet.counter(),wallet.balance(),pass.passes(),wallet.observedAt());
        // Every supported financial write reserves a server intent first. No intents means an unused zero wallet.
        long operations=db.queryForObject("SELECT (SELECT COUNT(*) FROM top_up_intents WHERE card_handle=? AND status<>'FAILED')+(SELECT COUNT(*) FROM travel_intents WHERE card_handle=? AND status<>'FAILED')",Long.class,handle,handle);
        if(operations!=0)throw fail("SNAPSHOT_REQUIRED","Thẻ có giao dịch nhưng thiếu dữ liệu số dư/vé đã đồng bộ. Cần đối chiếu trước khi cấp lại.");
        var confirmed=db.queryForObject("SELECT confirmed_at FROM card_issuances WHERE card_handle=?",java.sql.Timestamp.class,handle);
        if(confirmed==null)throw fail("SNAPSHOT_REQUIRED","Chưa có dữ liệu xác nhận để khôi phục.");
        return new Source(0,0,List.of(),confirmed.toInstant());
    }
    @Transactional public Source source(String handle,Authentication auth){admin(auth);lockOld(handle);noPending(handle);var source=source(handle);LocalDate today=LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));return new Source(source.counter(),source.balance(),source.passes().stream().filter(p->!p.end().isBefore(today)).toList(),source.observedAt());}
    private void unchanged(Map<String,Object> row){
        var source=source((String)row.get("old_card_handle"));long frozen=fields.readLong("lost_card_reissues",row.get("id").toString(),"balance",row.get("balance"));
        if(source.counter()!=((Number)row.get("source_counter")).intValue()||source.balance()!=frozen||!source.observedAt().equals(((java.sql.Timestamp)row.get("source_observed_at")).toInstant()))throw fail("SNAPSHOT_CHANGED","Dữ liệu thẻ cũ đã thay đổi. Cần đối chiếu trước khi ghi hoặc hoàn tất cấp lại.");
    }
    private final JdbcTemplate db;private final StoredFields fields;private final IssuanceService issuance;
    private final MaintenanceService maintenance;private final TopUpService wallets;private final TravelService travel;
    private final UserStore users;private final PassengerAccounts accounts;private final CounterTopUpAuthority keys;private final ObjectMapper json;
    public LostCardReissues(JdbcTemplate db,StoredFields fields,IssuanceService issuance,MaintenanceService maintenance,
            TopUpService wallets,TravelService travel,UserStore users,PassengerAccounts accounts,CounterTopUpAuthority keys,ObjectMapper json){
        this.db=db;this.fields=fields;this.issuance=issuance;this.maintenance=maintenance;this.wallets=wallets;this.travel=travel;
        this.users=users;this.accounts=accounts;this.keys=keys;this.json=json;
    }
    private static IssuanceFailure fail(String code,String message){return new IssuanceFailure(409,code,message);}
    private static void admin(Authentication auth){if(auth==null||auth.getAuthorities().stream().noneMatch(a->a.getAuthority().equals("ROLE_ADMIN")))throw new IssuanceFailure(403,"ACCESS_DENIED","Chỉ ADMIN được cấp lại thẻ.");}
    private Map<String,Object> row(UUID id){var rows=db.queryForList("SELECT * FROM lost_card_reissues WHERE id=? FOR UPDATE",id.toString());if(rows.isEmpty())throw new IssuanceFailure(404,"REISSUE_NOT_FOUND","Không tìm thấy yêu cầu cấp lại.");return rows.getFirst();}
    private List<TravelPolicy.Pass> passes(Map<String,Object> row){try{return PassCalendar.checked(json.readValue(fields.readText("lost_card_reissues",row.get("id").toString(),"pass_bookings",row.get("pass_bookings")),new TypeReference<List<TravelPolicy.Pass>>(){}));}catch(Exception e){throw fail("INVALID_SNAPSHOT","Lịch vé đã lưu không hợp lệ.");}}
    private Result result(Map<String,Object> row){
        String id=row.get("id").toString();var card=issuance.detail(UUID.fromString(row.get("new_issuance_id").toString()),row.get("created_by").toString(),true,false);
        return new Result(UUID.fromString(id),(String)row.get("old_card_handle"),card,(String)row.get("status"),row.get("user_id")==null?null:((Number)row.get("user_id")).longValue(),fields.readLong("lost_card_reissues",id,"balance",row.get("balance")),passes(row),((java.sql.Timestamp)row.get("source_observed_at")).toInstant(),row.get("completed_at")==null?null:((java.sql.Timestamp)row.get("completed_at")).toInstant());
    }
    private void lockOld(String handle){
        if(db.queryForList("SELECT card_handle FROM card_issuances WHERE card_handle=? AND status='CONFIRMED' FOR UPDATE",String.class,handle).isEmpty())throw fail("CARD_NOT_CONFIRMED","Thẻ chưa được xác nhận phát hành.");
        db.queryForObject("SELECT revision FROM card_profiles WHERE card_handle=? FOR UPDATE",Integer.class,handle);
        var state=db.queryForList("SELECT status FROM card_management WHERE card_handle=? FOR UPDATE",String.class,handle);
        if(state.isEmpty()||!state.getFirst().equals("LOST"))throw fail("LOST_CARD_REQUIRED","Chỉ cấp lại từ thẻ đã báo mất.");
    }
    private void noPending(String handle){
        for(String table:List.of("card_operations","top_up_intents","travel_intents"))if(!db.queryForList("SELECT id FROM "+table+" WHERE card_handle=? AND status IN ('PENDING','UNKNOWN') FOR UPDATE",String.class,handle).isEmpty())throw fail("CARD_OPERATION_PENDING","Đối chiếu các giao dịch chưa hoàn tất trước khi cấp lại.");
        if(!db.queryForList("SELECT id FROM account_phone_changes WHERE card_handle=? AND status='PENDING' FOR UPDATE",String.class,handle).isEmpty()||!db.queryForList("SELECT id FROM customer_card_requests WHERE card_handle=? AND result IS NULL FOR UPDATE",String.class,handle).isEmpty())throw fail("CARD_OPERATION_PENDING","Thẻ còn yêu cầu chưa hoàn tất. Cần đối chiếu trước.");
    }
    private void sameAccount(Map<String,Object> row){
        Long expected=row.get("user_id")==null?null:((Number)row.get("user_id")).longValue();
        var current=db.queryForList("SELECT user_id FROM user_cards WHERE card_handle=? FOR UPDATE",Long.class,row.get("old_card_handle"));
        if(!Objects.equals(expected,current.isEmpty()?null:current.getFirst()))throw fail("ACCOUNT_LINK_CHANGED","Liên kết tài khoản đã thay đổi. Cần đối chiếu yêu cầu cấp lại.");
        if(expected!=null){var u=users.viewById(expected);if(!u.enabled()||!u.roles().equals(List.of("USER")))throw fail("PASSENGER_REQUIRED","Tài khoản hành khách đang ngừng hoạt động hoặc đã đổi quyền.");}
    }
    @Transactional public Result current(String handle,Authentication auth){admin(auth);var rows=db.queryForList("SELECT * FROM lost_card_reissues WHERE old_card_handle=?",handle);return rows.isEmpty()?null:result(rows.getFirst());}
    @Transactional public Result prepare(String handle,Request request,Authentication auth){
        admin(auth);
        if(request.id()==null||request.id().equals(new UUID(0,0))||request.reason()==null||request.reason().trim().length()<3||request.reason().trim().length()>500||!request.ownershipVerified()||!request.snapshotConfirmed())throw new IssuanceFailure(400,"INVALID_REISSUE","Xác minh chủ thẻ, xác nhận dữ liệu đồng bộ và nhập lý do cấp lại (3–500 ký tự).");
        lockOld(handle);
        var existing=db.queryForList("SELECT * FROM lost_card_reissues WHERE old_card_handle=? OR id=? FOR UPDATE",handle,request.id().toString());
        if(!existing.isEmpty()){
            var row=existing.getFirst();if(!handle.equals(row.get("old_card_handle"))||!request.id().toString().equals(row.get("id"))||!auth.getName().equals(row.get("created_by"))||!request.reason().trim().equals(fields.readText("lost_card_reissues",request.id().toString(),"reason",row.get("reason"))))throw fail("REISSUE_EXISTS","Thẻ đã có yêu cầu cấp lại. Mở lại yêu cầu hiện tại để tiếp tục.");
            return result(row);
        }
        noPending(handle);var profile=maintenance.snapshot(handle);String phone=PhoneNumbers.required(profile.phoneNumber());
        var account=accounts.status(handle);Long userId=account.userId();
        if(userId!=null){db.queryForObject("SELECT id FROM users WHERE id=? FOR UPDATE",Long.class,userId);var u=users.viewById(userId);if(!u.enabled()||!u.roles().equals(List.of("USER"))||!phone.equals(u.phoneNumber()))throw fail("ACCOUNT_PHONE_MISMATCH","Kiểm tra lại tài khoản và SĐT trước khi cấp lại.");}
        else accounts.preflight(phone);
        db.queryForList("SELECT card_handle FROM card_wallets WHERE card_handle=? FOR UPDATE",handle);
        var wallet=source(handle);
        if(wallet.balance()<0||wallet.balance()>10_000_000)throw fail("INVALID_SNAPSHOT","Số dư đã đồng bộ không hợp lệ.");
        LocalDate today=LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));var periods=PassCalendar.checked(wallet.passes()).stream().filter(p->!p.end().isBefore(today)).toList();
        var next=issuance.prepareReplacement(request.id(),profile.fullName(),profile.birthDate(),profile.priorityCode(),auth.getName(),phone);
        String id=request.id().toString(),passJson;try{passJson=json.writeValueAsString(periods);}catch(Exception e){throw new IllegalStateException(e);}
        db.update("INSERT INTO lost_card_reissues(id,old_card_handle,new_issuance_id,user_id,reason,balance,pass_bookings,source_counter,source_observed_at,created_by) VALUES(?,?,?,?,?,?,?,?,?,?)",id,handle,next.id(),userId,fields.write("lost_card_reissues",id,"reason",request.reason().trim()),fields.write("lost_card_reissues",id,"balance",wallet.balance()),fields.write("lost_card_reissues",id,"pass_bookings",passJson),wallet.counter(),java.sql.Timestamp.from(wallet.observedAt()),auth.getName());
        db.update("UPDATE card_issuances SET replacement_id=? WHERE id=?",id,next.id());
        fields.audit(db,auth.getName(),"LOST_CARD_REISSUE_PREPARED","CARD",handle,request.reason().trim());return result(row(request.id()));
    }
    private Map<String,Object> terminal(UUID issuanceId,String actor,String terminal){
        var card=issuance.preview(issuanceId,actor,terminal);if(card.replacementId()==null)throw fail("NOT_REISSUE","Phiếu không thuộc luồng cấp lại.");
        var row=row(UUID.fromString(card.replacementId()));if(!actor.equals(row.get("created_by"))||row.get("terminal_id")!=null&&!terminal.equals(row.get("terminal_id")))throw new IssuanceFailure(403,"REISSUE_SCOPE_DENIED","Yêu cầu thuộc ADMIN hoặc quầy khác.");
        return row;
    }
    public static byte[] data(long balance,List<TravelPolicy.Pass> passes){
        var b=ByteBuffer.allocate(5+passes.size()*9).putInt(Math.toIntExact(balance)).put((byte)passes.size());for(var p:passes){b.put((byte)p.scope());date(b,p.start());date(b,p.end());}return b.array();
    }
    private static void date(ByteBuffer b,LocalDate day){b.putShort((short)day.getYear()).put((byte)day.getMonthValue()).put((byte)day.getDayOfMonth());}
    @Transactional public Result terminalResult(UUID issuanceId,String actor,String terminal){return result(terminal(issuanceId,actor,terminal));}
    @Transactional public Command authorize(UUID issuanceId,String contextHex,String actor,String terminal){
        var row=terminal(issuanceId,actor,terminal);if(!"PENDING".equals(row.get("status")))throw fail("REISSUE_COMPLETED","Yêu cầu cấp lại đã hoàn tất.");
        lockOld((String)row.get("old_card_handle"));noPending((String)row.get("old_card_handle"));sameAccount(row);unchanged(row);
        var next=issuance.preview(issuanceId,actor,terminal);if(!next.status().equals("CONFIRMED"))throw fail("CARD_NOT_CONFIRMED","Cần ghi hồ sơ thẻ mới trước khi khôi phục.");
        if(contextHex==null||!contextHex.matches("[a-fA-F0-9]{46}"))throw fail("INVALID_CONTEXT","Đọc lại đúng thẻ mới để khôi phục.");byte[] context=HexFormat.of().parseHex(contextHex);
        if(context[0]!=1||context[1]!=1||ByteBuffer.wrap(context).getShort(2)!=1||ByteBuffer.wrap(context).getShort(4)!=0||context[6]!=0)throw fail("NEW_CARD_REQUIRED","Chỉ khôi phục lên thẻ mới của yêu cầu, chưa chỉnh sửa và chưa sử dụng.");
        var r=result(row);byte[] data=data(r.balance(),r.passes());byte[] digest=new byte[32];System.arraycopy(keys.maintenanceDataMac(next.cardHandle(),8,data),0,digest,0,16);
        byte[] binding;try{binding=Arrays.copyOf(MessageDigest.getInstance("SHA-256").digest(terminal.getBytes(StandardCharsets.US_ASCII)),16);}catch(Exception e){throw new IllegalStateException(e);}
        byte[] body=ByteBuffer.allocate(106).put(new byte[]{'T','M','A','P',1,8}).put(HexFormat.of().parseHex(next.cardHandle())).putLong(r.id().getMostSignificantBits()).putLong(r.id().getLeastSignificantBits()).putShort((short)1).putShort((short)data.length).put(digest).put(context,7,16).put(binding).array();
        db.update("UPDATE lost_card_reissues SET terminal_id=?,authorization_body=? WHERE id=?",terminal,fields.writeBytes("lost_card_reissues",r.id().toString(),"authorization_body",body),r.id().toString());
        return new Command(HexFormat.of().formatHex(ByteBuffer.allocate(122).put(body).put(keys.maintenanceMac(next.cardHandle(),body)).array()),HexFormat.of().formatHex(data));
    }
    @Transactional public Result confirm(UUID issuanceId,String proofHex,String actor,String terminal){
        var row=terminal(issuanceId,actor,terminal);var r=result(row);String id=r.id().toString();
        if(proofHex==null||!proofHex.matches("[a-fA-F0-9]{254}"))throw fail("INVALID_PROOF","Thiếu biên nhận khôi phục từ thẻ mới.");byte[] proof=HexFormat.of().parseHex(proofHex);
        byte[] expected=fields.readBytes("lost_card_reissues",id,"authorization_body",(byte[])row.get("authorization_body")),message=Arrays.copyOf(proof,111);message[3]='R';
        if(expected==null||!MessageDigest.isEqual(expected,Arrays.copyOf(proof,106))||!MessageDigest.isEqual(keys.maintenanceMac(r.newCard().cardHandle(),message),Arrays.copyOfRange(proof,111,127))||ByteBuffer.wrap(proof).getShort(106)!=2||ByteBuffer.wrap(proof).getShort(108)!=0||proof[110]!=1)throw fail("INVALID_PROOF","Biên nhận không khớp thẻ mới và dữ liệu khôi phục.");
        if(r.status().equals("CONFIRMED"))return r;
        lockOld(r.oldCardHandle());sameAccount(row);noPending(r.oldCardHandle());
        String next=r.newCard().cardHandle();db.queryForObject("SELECT revision FROM card_profiles WHERE card_handle=? FOR UPDATE",Integer.class,next);
        if(!db.queryForList("SELECT user_id FROM user_cards WHERE card_handle=? FOR UPDATE",Long.class,next).isEmpty())throw fail("CARD_ALREADY_LINKED","Thẻ mới đã liên kết tài khoản khác.");
        unchanged(row);
        var first=r.passes().isEmpty()?null:r.passes().getFirst();String passJson;try{passJson=json.writeValueAsString(r.passes());}catch(Exception e){throw new IllegalStateException(e);}
        db.update("INSERT INTO card_wallets(balance,pass_scope,pass_start,pass_end,pass_bookings,card_handle,counter) VALUES(?,?,?,?,?,?,1)",fields.write("card_wallets",next,"balance",r.balance()),fields.write("card_wallets",next,"pass_scope",first==null?0:first.scope()),fields.write("card_wallets",next,"pass_start",first==null?null:first.start()),fields.write("card_wallets",next,"pass_end",first==null?null:first.end()),fields.write("card_wallets",next,"pass_bookings",passJson),next);
        db.update("UPDATE card_profiles SET revision=2,observed_at=CURRENT_TIMESTAMP(6) WHERE card_handle=?",next);
        if(r.userId()!=null){
            if(db.update("UPDATE user_cards SET card_handle=?,linked_by=?,linked_at=CURRENT_TIMESTAMP(6) WHERE user_id=? AND card_handle=?",next,actor,r.userId(),r.oldCardHandle())!=1)throw fail("ACCOUNT_LINK_CHANGED","Liên kết đã thay đổi. Cần đối chiếu.");
            db.update("UPDATE users SET auth_version=auth_version+1 WHERE id=?",r.userId());db.update("UPDATE account_codes SET consumed_at=CURRENT_TIMESTAMP(6) WHERE user_id=? AND consumed_at IS NULL",r.userId());
        }
        db.update("UPDATE account_enrollments SET consumed_at=CURRENT_TIMESTAMP(6) WHERE card_handle IN (?,?) AND consumed_at IS NULL",r.oldCardHandle(),next);
        db.update("UPDATE card_management SET status='ACTIVE',reason=NULL,version=version+1,updated_at=CURRENT_TIMESTAMP(6) WHERE card_handle=?",next);
        db.update("UPDATE lost_card_reissues SET status='CONFIRMED',card_proof=?,completed_at=CURRENT_TIMESTAMP(6) WHERE id=?",fields.writeBytes("lost_card_reissues",id,"card_proof",proof),id);
        fields.audit(db,actor,"LOST_CARD_REISSUED","CARD",r.oldCardHandle(),fields.readText("lost_card_reissues",id,"reason",row.get("reason")));return result(row(r.id()));
    }
}
