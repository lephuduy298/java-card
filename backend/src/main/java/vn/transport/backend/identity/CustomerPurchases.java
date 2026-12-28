package vn.transport.backend.identity;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.servlet.http.HttpSession;
import java.time.*;
import java.util.*;
import java.util.concurrent.locks.ReentrantLock;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import vn.transport.backend.bridge.BridgeGrants;
import vn.transport.backend.issuance.IssuanceFailure;
import vn.transport.backend.travel.*;

/** Synchronous simulation: release database transactions before calling the reader's HTTP callbacks. */
@Service
public class CustomerPurchases {
    public record TopUp(UUID id,Long amount){}
    public record Purchase(UUID id,UUID previewId,Integer scope,LocalDate start,Long expectedFee){}
    private record Owner(long id,String handle,String code,String actor){}
    private final JdbcTemplate db;
 @org.springframework.beans.factory.annotation.Autowired private vn.transport.backend.security.storage.StoredFields storage=new vn.transport.backend.security.storage.StoredFields();
private final ObjectMapper json;private final BridgeGrants grants;private final CustomerCardRelay relay;private final TransactionTemplate tx;
    private final ReentrantLock reader=new ReentrantLock();
    public CustomerPurchases(JdbcTemplate db,ObjectMapper json,BridgeGrants grants,CustomerCardRelay relay,PlatformTransactionManager manager){this.db=db;this.json=json;this.grants=grants;this.relay=relay;tx=new TransactionTemplate(manager);}
    private IssuanceFailure fail(int status,String message){return new IssuanceFailure(status,"CUSTOMER_PURCHASE_REJECTED",message);}
    private Owner owner(Authentication auth){
        if(auth==null||auth.getAuthorities().size()!=1||auth.getAuthorities().stream().noneMatch(a->a.getAuthority().equals("ROLE_USER")))throw fail(403,"Cần tài khoản hành khách USER.");
        long id=UserStore.accountId(auth,db);
        var rows=db.queryForList("SELECT c.card_handle,c.card_code,u.username FROM users u JOIN user_cards uc ON uc.user_id=u.id JOIN card_issuances c ON c.card_handle=uc.card_handle WHERE u.id=? AND u.enabled=1 AND u.activation_required=0 AND c.status='CONFIRMED'",id);
        if(rows.isEmpty())throw fail(409,"Tài khoản chưa có thẻ được liên kết.");var row=rows.getFirst();String handle=(String)row.get("card_handle");String code=storage.enabled()?db.queryForObject("SELECT card_code_value FROM card_issuances WHERE card_handle=?",(r,n)->storage.readText("card_issuances",handle,"card_code_value",r.getObject(1)),handle):(String)row.get("card_code");return new Owner(id,handle,code,(String)row.get("username"));
    }
    private void lock(){if(!reader.tryLock())throw fail(409,"Đầu đọc đang xử lý giao dịch khác. Vui lòng thử lại.");}
    public Object shop(Authentication auth,HttpSession session){
        var owner=owner(auth);lock();String token=null;
        try{
            var status=relay.status();UUID id=UUID.randomUUID();token=grants.mintCustomer(id,status.path("terminalId").asText(),owner.handle(),null,new BridgeGrants.ActionSpec("READ_PASS",null,null,null,null),owner.actor(),owner.id(),session).token();
            var preview=relay.call("/bridge/card-action",Map.of("requestId",id,"grant",token,"reader",status.path("readers").get(0).asText(),"cardHandle",owner.handle(),"mode","PREVIEW"));
            if(!preview.path("status").asText().equals("PREVIEW"))throw fail(409,preview.path("message").asText("Không đọc được thẻ."));
            var day=LocalDate.parse(preview.path("bookingDate").asText());
            var periods=json.convertValue(preview.path("passes"),new com.fasterxml.jackson.core.type.TypeReference<List<TravelPolicy.Pass>>(){});
            var products=new ArrayList<Object>();for(int scope=1;scope<=3;scope++){
                var quote=preview.path("quotes").get(scope-1);var next=PassCalendar.next(periods,scope,day);
                products.add(Map.of("scope",scope,"name",List.of("Xe buýt","Tàu điện","Liên tuyến").get(scope-1),"fee",quote.path("payable").asLong(),"basePrice",quote.path("basePrice").asLong(),"start",next.start(),"end",next.end()));
            }
            return Map.of("previewId",preview.path("previewId").asText(),"cardCode",owner.code(),"balance",preview.path("balance").asLong(),"products",products,"paymentMethod","WALLET","bookingDate",day,"passes",periods);
        }finally{grants.revoke(token);reader.unlock();}
    }
    public Object topUp(TopUp body,Authentication auth,HttpSession session){
        if(body.id()==null||body.id().equals(new UUID(0,0))||body.amount()==null||body.amount()<1||body.amount()>5_000_000)throw fail(400,"Số tiền nạp cần từ 1 đến 5.000.000đ.");
        return execute(body.id(),"TOP_UP",stored(json.valueToTree(body)),auth,session);
    }
    public Object purchase(Purchase body,Authentication auth,HttpSession session){
        if(body.id()==null||body.id().equals(new UUID(0,0))||body.previewId()==null||body.scope()==null||body.scope()<1||body.scope()>3||body.start()==null||body.start().getYear()<2000||body.start().getYear()>2099||body.expectedFee()==null||body.expectedFee()<0||body.expectedFee()>10_000_000)throw fail(400,"Đọc lại thẻ và chọn gói vé hợp lệ. Vé chỉ thanh toán bằng ví.");
        return execute(body.id(),"PASS",stored(json.valueToTree(body)),auth,session);
    }
    private JsonNode stored(Object value){try{return json.readTree(value.toString());}catch(Exception e){throw new IllegalStateException("Invalid stored customer request",e);}}
    private Object execute(UUID id,String kind,JsonNode payload,Authentication auth,HttpSession session){
        var owner=owner(auth);lock();String token=null;
        try{
            // Cache lookup is available even if the simulator was disconnected after a confirmed write.
            var rows=db.queryForList("SELECT * FROM customer_card_requests WHERE id=?",id.toString());
            if(!rows.isEmpty()){
                var previous=rows.getFirst();check(previous,owner,kind,payload);if(previous.get("result")!=null)return stored(storage.readText("customer_card_requests",id.toString(),"result",previous.get("result")));
                var receipt=confirmed(id,kind,owner,(String)previous.get("terminal_id"));if(receipt!=null)return finish(id,receipt);
            }
            var status=relay.status();String terminal=status.path("terminalId").asText();
            var saved=tx.execute(ignored->{
                db.queryForObject("SELECT id FROM users WHERE id=? FOR UPDATE",Long.class,owner.id());
                var previous=db.queryForList("SELECT * FROM customer_card_requests WHERE id=? FOR UPDATE",id.toString());
                if(!previous.isEmpty()){check(previous.getFirst(),owner,kind,payload);if(!terminal.equals(previous.getFirst().get("terminal_id")))throw fail(409,"Giao dịch thuộc đầu đọc khác.");return previous.getFirst();}
                if(!db.queryForList("SELECT id FROM customer_card_requests WHERE user_id=? AND result IS NULL FOR UPDATE",String.class,owner.id()).isEmpty())throw fail(409,"Hãy thử lại giao dịch trước để xác minh kết quả trước khi tạo giao dịch mới.");
                for(String table:List.of("top_up_intents","travel_intents","card_operations"))if(db.queryForObject("SELECT COUNT(*) FROM "+table+" WHERE id=?",Integer.class,id.toString())!=0)throw fail(409,"Mã giao dịch đã được sử dụng.");
                db.update("INSERT INTO customer_card_requests(id,user_id,card_handle,actor,terminal_id,kind,payload) VALUES(?,?,?,?,?,?,?)",id.toString(),owner.id(),owner.handle(),owner.actor(),terminal,kind,storage.write("customer_card_requests",id.toString(),"payload",payload.toString()));
                return db.queryForMap("SELECT * FROM customer_card_requests WHERE id=?",id.toString());
            });
            if(saved.get("result")!=null)return stored(storage.readText("customer_card_requests",id.toString(),"result",saved.get("result")));
            var completed=confirmed(id,kind,owner,terminal);if(completed!=null)return finish(id,completed);
            BridgeGrants.ActionSpec action=kind.equals("TOP_UP")?null:new BridgeGrants.ActionSpec("PASS",payload.path("scope").asInt(),LocalDate.parse(payload.path("start").asText()),false,payload.path("expectedFee").asLong());
            token=grants.mintCustomer(id,terminal,owner.handle(),kind.equals("TOP_UP")?payload.path("amount").asLong():null,action,owner.actor(),owner.id(),session).token();
            var command=new LinkedHashMap<String,Object>();command.put("requestId",id);command.put("grant",token);command.put("reader",status.path("readers").get(0).asText());command.put("cardHandle",owner.handle());command.put("mode","SUBMIT");
            if(kind.equals("TOP_UP"))command.put("amount",payload.path("amount").asLong());else command.put("previewId",payload.path("previewId").asText());
            var result=relay.call(kind.equals("TOP_UP")?"/bridge/top-up":"/bridge/card-action",command);
            completed=confirmed(id,kind,owner,terminal);if(completed!=null)return finish(id,completed);
            if(result.path("status").asText().equals("FAILED")){
                // A busy/disconnected relay says nothing about an earlier write of this UUID.
                String table=kind.equals("TOP_UP")?"top_up_intents":"travel_intents";
                if(db.queryForObject("SELECT COUNT(*) FROM "+table+" WHERE id=?",Integer.class,id.toString())==0)return finish(id,json.createObjectNode().put("id",id.toString()).put("status","FAILED").put("message",result.path("message").asText()));
            }
            throw fail(409,"Chưa nhận được biên nhận xác thực từ thẻ. Thử lại cùng giao dịch để đối chiếu.");
        }finally{grants.revoke(token);reader.unlock();}
    }
    private void check(Map<String,Object> row,Owner owner,String kind,JsonNode payload){
        if(((Number)row.get("user_id")).longValue()!=owner.id()||!owner.handle().equals(row.get("card_handle"))||!owner.actor().equals(row.get("actor")))throw fail(403,"Giao dịch không thuộc tài khoản hoặc thẻ đang liên kết.");
        if(!kind.equals(row.get("kind"))||!payload.equals(stored(storage.readText("customer_card_requests",row.get("id").toString(),"payload",row.get("payload")))))throw fail(409,"Mã giao dịch đã gắn với nội dung khác.");
    }
    private ObjectNode confirmed(UUID id,String kind,Owner owner,String terminal){
        String table=kind.equals("TOP_UP")?"top_up_intents":"travel_intents";
        var rows=db.queryForList("SELECT * FROM "+table+" WHERE id=? AND card_handle=? AND created_by=? AND terminal_id=? AND status IN ('SUCCESS','REJECTED') AND authorization_mode='COUNTER' AND card_proof IS NOT NULL",id.toString(),owner.handle(),owner.actor(),terminal);
        if(rows.isEmpty())return null;var row=rows.getFirst();String status=(String)row.get("status");
        if(kind.equals("PASS")&&(!Boolean.TRUE.equals(row.get("allow_wallet"))||Boolean.TRUE.equals(row.get("fee_confirmed"))))throw fail(409,"Vé của USER chỉ được thanh toán bằng ví.");
        String reason=kind.equals("TOP_UP")?(status.equals("SUCCESS")?"OK":"WALLET_LIMIT"):Objects.toString(storage.readText(table,id.toString(),"reason",row.get("reason")),"");
        var result=json.createObjectNode().put("id",id.toString()).put("status",status).put("kind",kind).put("balanceAfter",storage.readLong(table,id.toString(),"balance_after",row.get("balance_after"))).put("paymentMethod",kind.equals("TOP_UP")?"SIMULATED":"WALLET").put("reason",reason);
        result.put("message",status.equals("SUCCESS")?(kind.equals("TOP_UP")?"Đã nạp tiền mô phỏng vào thẻ.":"Đã mua vé và trừ tiền trong ví."):reason.equals("INSUFFICIENT")?"Số dư không đủ. Vui lòng nạp thêm tiền.":kind.equals("TOP_UP")?"Vượt trần ví 10.000.000đ; không cộng tiền.":"Không mua được vé: "+reason);
        return result;
    }
    private JsonNode finish(UUID id,JsonNode result){db.update("UPDATE customer_card_requests SET result=?,completed_at=CURRENT_TIMESTAMP(6) WHERE id=? AND result IS NULL",storage.write("customer_card_requests",id.toString(),"result",result.toString()),id.toString());return result;}
}
