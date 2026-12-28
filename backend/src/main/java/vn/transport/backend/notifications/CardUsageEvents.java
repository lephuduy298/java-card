package vn.transport.backend.notifications;

import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.transport.backend.identity.UserStore;
import vn.transport.backend.issuance.IssuanceFailure;

@Service
public class CardUsageEvents {
    private final JdbcTemplate db;
 @org.springframework.beans.factory.annotation.Autowired private vn.transport.backend.security.storage.StoredFields storage=new vn.transport.backend.security.storage.StoredFields();

    public CardUsageEvents(JdbcTemplate db){this.db=db;}
    public record Item(long id,UUID requestId,int counter,String kind,String status,long amount,long balanceAfter,Integer route,Integer station,String paymentMethod,String reason,Instant createdAt){}
    public record Feed(long accountId,String cardId,String cardCode,int cursor,int latestCounter,boolean reset,boolean hasMore,List<Item> items){}

    /** The caller holds the card lock until commit, so card_counter also gives commit order. */
    public static void record(JdbcTemplate db,String handle,int counter,String kind,UUID request,String status,long amount,long balance,Integer route,Integer station,String payment,String reason){
        record(db,new vn.transport.backend.security.storage.StoredFields(),handle,counter,kind,request,status,amount,balance,route,station,payment,reason);
    }
    public static void record(JdbcTemplate db,vn.transport.backend.security.storage.StoredFields storage,String handle,int counter,String kind,UUID request,String status,long amount,long balance,Integer route,Integer station,String payment,String reason){
        // A pass refusal asks for wallet consent; it is not a failed payment notification.
        // The confirmed receipt and card counter remain in the travel history.
        if("TRIP".equals(kind)&&"REJECTED".equals(status)&&Set.of("NO_PASS","EXPIRED","WRONG_ROUTE","NOT_YET_VALID").contains(reason))return;
        db.update("INSERT INTO card_usage_events(user_id,card_handle,card_counter,kind,request_id,status,amount,balance_after,route,station,payment_method,reason) SELECT user_id,?,?,?,?,?,?,?,?,?,?,? FROM user_cards WHERE card_handle=?",handle,counter,kind,request.toString(),status,storage.write("card_usage_events",request.toString(),"amount",amount),storage.write("card_usage_events",request.toString(),"balance_after",balance),route,station,payment,storage.write("card_usage_events",request.toString(),"reason",reason),handle);
    }
    @Transactional(readOnly=true)
    public Feed after(Authentication auth,UUID expectedCard,Integer after,int limit){
        if(auth==null||auth.getAuthorities().stream().noneMatch(a->a.getAuthority().equals("ROLE_USER")))throw new IssuanceFailure(403,"USER_REQUIRED","Cần tài khoản hành khách.");
        if(after!=null&&(after<0||after>32767)||limit<1||limit>100)throw new IssuanceFailure(400,"INVALID_EVENT_CURSOR","Mốc thông báo không hợp lệ.");
        long account=UserStore.accountId(auth,db);
        var cards=db.queryForList("SELECT c.id,c.card_code,c.card_handle FROM user_cards uc JOIN card_issuances c ON c.card_handle=uc.card_handle JOIN users u ON u.id=uc.user_id WHERE uc.user_id=? AND u.enabled=1 AND u.activation_required=0 AND c.status='CONFIRMED'",account);
        if(cards.isEmpty())return new Feed(account,null,null,0,0,true,false,List.of());
        var card=cards.getFirst();String id=(String)card.get("id"),handle=(String)card.get("card_handle");
        if(storage.enabled())card.put("card_code",db.queryForObject("SELECT card_code_value FROM card_issuances WHERE card_handle=?",(r,n)->storage.readText("card_issuances",handle,"card_code_value",r.getObject(1)),handle));
        int latest=db.queryForObject("SELECT COALESCE(MAX(card_counter),0) FROM card_usage_events WHERE user_id=? AND card_handle=?",Integer.class,account,handle);
        boolean reset=after==null||expectedCard==null||!id.equals(expectedCard.toString())||after>latest;
        if(reset)return new Feed(account,id,(String)card.get("card_code"),latest,latest,true,false,List.of());
        var items=db.query("SELECT * FROM card_usage_events WHERE user_id=? AND card_handle=? AND card_counter>? ORDER BY card_counter LIMIT ?",(r,n)->new Item(r.getLong("id"),UUID.fromString(r.getString("request_id")),r.getInt("card_counter"),r.getString("kind"),r.getString("status"),storage.number(r,"card_usage_events",r.getString("request_id"),"amount"),storage.number(r,"card_usage_events",r.getString("request_id"),"balance_after"),(Integer)r.getObject("route"),(Integer)r.getObject("station"),r.getString("payment_method"),storage.text(r,"card_usage_events",r.getString("request_id"),"reason"),r.getTimestamp("created_at").toInstant()),account,handle,after,limit);
        int cursor=items.isEmpty()?after:items.getLast().counter();return new Feed(account,id,(String)card.get("card_code"),cursor,latest,false,cursor<latest,items);
    }
}
