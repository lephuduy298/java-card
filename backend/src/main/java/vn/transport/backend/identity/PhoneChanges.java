package vn.transport.backend.identity;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.transport.backend.maintenance.MaintenanceService;
import static vn.transport.backend.identity.PassengerAccounts.fail;

/** A phone changes identity only after the matching card write is confirmed. */
@Service
public class PhoneChanges {
    private final JdbcTemplate db;
    @org.springframework.beans.factory.annotation.Autowired private vn.transport.backend.security.storage.StoredFields storage=new vn.transport.backend.security.storage.StoredFields();
    @org.springframework.beans.factory.annotation.Autowired private UserStore users;
private final PassengerAccounts accounts;private final MaintenanceService operations;
    public PhoneChanges(JdbcTemplate db,PassengerAccounts accounts,MaintenanceService operations){this.db=db;this.accounts=accounts;this.operations=operations;}
    public record Request(UUID id,String phoneNumber,String reason,boolean changeLogin){}
    @Transactional public MaintenanceService.Operation prepare(String handle,Request request,String actor){
        accounts.lockCard(handle);
        String reason=request.reason()==null||request.reason().isBlank()?"Cập nhật số điện thoại trên web":request.reason().trim();
        if(request.id()==null||request.id().equals(new UUID(0,0))||reason.length()<3||reason.length()>240)throw fail(400,"INVALID_PHONE_CHANGE","Yêu cầu đổi số điện thoại không hợp lệ.");
        String phone=PhoneNumbers.required(request.phoneNumber());
        var previous=db.queryForList("SELECT * FROM account_phone_changes WHERE id=? FOR UPDATE",request.id().toString());
        if(!previous.isEmpty()){
            var old=previous.getFirst();
            if(!handle.equals(old.get("card_handle"))||!actor.equals(old.get("created_by")))throw fail(409,"REQUEST_CONFLICT","UUID đã thuộc thay đổi khác.");
            old.put("new_phone",storage.readText("account_phone_changes",request.id().toString(),"new_phone",old.get("new_phone")));old.put("reason",storage.readText("account_phone_changes",request.id().toString(),"reason",old.get("reason")));if(!phone.equals(old.get("new_phone"))||!reason.equals(old.get("reason"))||request.changeLogin()&&!Boolean.TRUE.equals(old.get("change_login")))throw fail(409,"REQUEST_CONFLICT","UUID đã thuộc thay đổi khác.");
            return operations.list(handle).stream().filter(o->o.id().equals(request.id())).findFirst().orElseThrow();
        }
        accounts.noChange(handle);var snapshot=operations.snapshot(handle);
        var account=accounts.status(handle);Long userId=account.userId();
        boolean accountUpdate=userId!=null&&(!Objects.equals(phone,users.phone(userId))||request.changeLogin()&&!phone.equals(account.username()));
        if(phone.equals(snapshot.phoneNumber())&&!accountUpdate)throw fail(409,"PHONE_UNCHANGED","Số điện thoại không thay đổi.");
        boolean changeLogin=userId!=null&&(Objects.equals(account.username(),snapshot.phoneNumber())||request.changeLogin());
        if(userId!=null&&db.queryForObject("SELECT COUNT(*) FROM user_roles WHERE user_id=? AND role_name='USER'",Integer.class,userId)!=1)throw fail(409,"PASSENGER_REQUIRED","Chỉ đổi số cho tài khoản hành khách.");
        accounts.claim(phone,userId,request.id());
        db.update("UPDATE account_phone_claims SET request_id=? WHERE phone_number=?",request.id().toString(),storage.lookup("phone",phone));
        db.update("INSERT INTO account_phone_changes(id,card_handle,user_id,old_phone,new_phone,change_login,reason,created_by) VALUES(?,?,?,?,?,?,?,?)",request.id().toString(),handle,userId,storage.write("account_phone_changes",request.id().toString(),"old_phone",snapshot.phoneNumber()),storage.write("account_phone_changes",request.id().toString(),"new_phone",phone),changeLogin,storage.write("account_phone_changes",request.id().toString(),"reason",reason),actor);
        if(storage.enabled())db.update("UPDATE account_phone_changes SET new_phone_lookup=? WHERE id=?",storage.lookup("phone",phone),request.id().toString());
        return operations.reserveCounter(new MaintenanceService.Request(request.id(),handle,"PROFILE",snapshot.revision(),snapshot.fullName(),snapshot.birthDate(),snapshot.priorityCode(),null,null,phone),actor,null,true);
    }
    /** Called in the very same transaction as the confirmed profile snapshot. */
    public void confirmed(MaintenanceService.Operation operation){
        var rows=db.queryForList("SELECT * FROM account_phone_changes WHERE id=? FOR UPDATE",operation.id().toString());if(rows.isEmpty())return;
        var change=rows.getFirst();if("CONFIRMED".equals(change.get("status")))return;
        String phone=storage.readText("account_phone_changes",operation.id().toString(),"new_phone",change.get("new_phone"));if(!phone.equals(operation.phoneNumber()))throw fail(409,"PHONE_MISMATCH","Số điện thoại không khớp yêu cầu.");
        Long id=change.get("user_id")==null?null:((Number)change.get("user_id")).longValue();
        if(!Objects.equals(accounts.status(operation.cardHandle()).userId(),id))throw fail(409,"ACCOUNT_LINK_CHANGED","Liên kết tài khoản đã thay đổi; cần đối chiếu.");
        if(id!=null){
            accounts.claim(phone,id,operation.id());
            db.queryForObject("SELECT id FROM users WHERE id=? FOR UPDATE",Long.class,id);
            try{
                users.changePhone(id,phone,Boolean.TRUE.equals(change.get("change_login")));
            }catch(org.springframework.dao.DuplicateKeyException conflict){throw fail(409,"PHONE_IN_USE","Số mới bị tài khoản khác sử dụng. Giữ yêu cầu và bằng chứng thẻ để quản trị viên đối chiếu.");}
            db.update("UPDATE account_codes SET consumed_at=CURRENT_TIMESTAMP(6) WHERE user_id=? AND consumed_at IS NULL",id);
        }
        db.update("UPDATE account_enrollments SET consumed_at=CURRENT_TIMESTAMP(6) WHERE card_handle=? AND consumed_at IS NULL",operation.cardHandle());
        db.update("UPDATE account_phone_claims SET user_id=?,request_id=NULL WHERE phone_number=? AND request_id=?",id,storage.lookup("phone",phone),operation.id().toString());
        // Old claims remain reserved to their former user until an administrator resolves reuse.
        db.update("UPDATE account_phone_changes SET status='CONFIRMED',confirmed_at=CURRENT_TIMESTAMP(6) WHERE id=?",operation.id().toString());
        db.update("UPDATE card_issuances SET account_error=NULL WHERE card_handle=?",operation.cardHandle());
        storage.audit(db,operation.createdBy(),"PHONE_CHANGED","CARD",operation.cardHandle(),storage.readText("account_phone_changes",operation.id().toString(),"reason",change.get("reason")));
    }
}
