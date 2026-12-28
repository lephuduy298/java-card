package vn.transport.backend.identity;

import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.transport.backend.issuance.IssuanceFailure;
import vn.transport.backend.pricing.PricingService;
import vn.transport.backend.travel.TravelService;

@Service
public class CustomerService {
    private static final ZoneId ZONE=ZoneId.of("Asia/Ho_Chi_Minh");
    private final JdbcTemplate db;
 @org.springframework.beans.factory.annotation.Autowired private vn.transport.backend.security.storage.StoredFields storage=new vn.transport.backend.security.storage.StoredFields();

    private final PricingService pricing;
    private final TravelService travel;
    public CustomerService(JdbcTemplate db,PricingService pricing,TravelService travel) {
        this.db=db;this.pricing=pricing;this.travel=travel;
    }
    private static IssuanceFailure fail(int status,String message) {return new IssuanceFailure(status,"CUSTOMER_REQUEST_REJECTED",message);}
    private Map<String,Object> linked(Authentication auth) {
        if(auth==null||auth.getAuthorities().stream().noneMatch(a->a.getAuthority().equals("ROLE_USER")))throw fail(403,"Cần tài khoản USER.");
        var cards=db.queryForList("SELECT c.card_handle AS cardHandle,c.card_code AS cardCode,p.priority_code AS priorityCode FROM users u JOIN user_cards uc ON uc.user_id=u.id JOIN card_issuances c ON c.card_handle=uc.card_handle LEFT JOIN card_profiles p ON p.card_handle=c.card_handle WHERE u.id=? AND u.enabled=1 AND c.status='CONFIRMED'",UserStore.accountId(auth,db));
        if(cards.isEmpty())return null;var row=cards.getFirst();
        if(storage.enabled()){String handle=(String)row.get("cardHandle");row.put("priorityCode",storage.readInt("card_profiles",handle,"priority_code",row.get("priorityCode")));row.put("cardCode",db.queryForObject("SELECT card_code_value FROM card_issuances WHERE card_handle=?",(r,n)->storage.readText("card_issuances",handle,"card_code_value",r.getObject(1)),handle));}
        return row;
    }
    // Pass checks awaiting wallet consent are not passenger payments. Filter before counting/paging.
    private static final String TX="SELECT id,card_handle,'TOP_UP' AS kind,status,amount,balance_before,balance_after,created_at,confirmed_at,NULL AS route,NULL AS station,CASE WHEN EXISTS(SELECT 1 FROM customer_card_requests cr WHERE cr.id=top_up_intents.id AND cr.kind='TOP_UP') THEN 'SIMULATED' ELSE 'COUNTER' END AS payment_method,'amount' AS amount_field FROM top_up_intents UNION ALL SELECT id,card_handle,kind,status,CASE WHEN kind='RENEW' THEN CASE WHEN fee_confirmed THEN fee ELSE COALESCE(charge,fee) END ELSE charge END AS amount,balance_before,balance_after,created_at,confirmed_at,route,station,CASE WHEN kind='TRIP' THEN 'CARD' WHEN fee_confirmed THEN 'CASH' ELSE 'WALLET' END AS payment_method,CASE WHEN kind='RENEW' AND (fee_confirmed OR charge IS NULL) THEN 'fee' ELSE 'charge' END AS amount_field FROM travel_intents WHERE NOT(kind='TRIP' AND status='REJECTED' AND allow_wallet=FALSE)";
    private static final String COLUMNS="SELECT t.id,t.kind,t.status,t.amount,t.balance_before AS balanceBefore,t.balance_after AS balanceAfter,t.created_at AS createdAt,t.confirmed_at AS confirmedAt,t.route,t.station,t.payment_method AS paymentMethod,t.amount_field AS amountField ";
    private List<Map<String,Object>> rows(String sql,List<Object> args) {
        return db.query(sql,(r,n)->{var row=new LinkedHashMap<String,Object>();var meta=r.getMetaData();for(int i=1;i<=meta.getColumnCount();i++){Object value=r.getObject(i);if(value instanceof Timestamp t)value=t.toInstant();row.put(meta.getColumnLabel(i),value);}Object amountField=row.remove("amountField");if(storage.enabled()&&row.containsKey("balanceAfter")){String id=(String)row.get("id"),kind=(String)row.get("kind");String table=kind.equals("TOP_UP")?"top_up_intents":"travel_intents";String field=Objects.toString(amountField,kind.equals("TOP_UP")?"amount":"charge");row.put("amount",storage.readLong(table,id,field,row.get("amount")));row.put("balanceBefore",storage.readLong(table,id,"balance_before",row.get("balanceBefore")));row.put("balanceAfter",storage.readLong(table,id,"balance_after",row.get("balanceAfter")));}return row;},args.toArray());
    }
    private static LocalDate date(String text) {
        if(text==null||text.isBlank())return null;
        try{return LocalDate.parse(text);}catch(DateTimeException ex){throw fail(400,"Ngày lọc phải có định dạng yyyy-MM-dd.");}
    }
    @Transactional(readOnly=true)
    public Map<String,Object> transactions(Authentication auth,int page,int size,String kind,String status,String from,String to) {
        if(page<0||page>100000||size<1||size>100)throw fail(400,"Phân trang không hợp lệ.");
        kind=kind==null?"":kind;status=status==null?"":status;
        if(!kind.isEmpty()&&!Set.of("TOP_UP","RENEW","TRIP").contains(kind))throw fail(400,"Loại giao dịch không hợp lệ.");
        if(!status.isEmpty()&&!Set.of("PENDING","UNKNOWN","SUCCESS","REJECTED").contains(status))throw fail(400,"Trạng thái giao dịch không hợp lệ.");
        LocalDate start=date(from),end=date(to);
        if(start!=null&&end!=null&&start.isAfter(end))throw fail(400,"Đến ngày phải bằng hoặc sau Từ ngày.");
        if(end!=null&&end.equals(LocalDate.MAX))throw fail(400,"Ngày lọc vượt giới hạn.");
        var card=linked(auth);
        if(card==null)return Map.of("items",List.of(),"total",0,"page",page,"size",size,"cardLinked",false);
        var where=new StringBuilder(" WHERE t.card_handle=?");var args=new ArrayList<Object>();args.add(card.get("cardHandle"));
        if(!kind.isEmpty()){where.append(" AND t.kind=?");args.add(kind);}
        if(!status.isEmpty()){where.append(" AND t.status=?");args.add(status);}
        if(start!=null){where.append(" AND t.created_at>=?");args.add(Timestamp.from(start.atStartOfDay(ZONE).toInstant()));}
        if(end!=null){where.append(" AND t.created_at<?");args.add(Timestamp.from(end.plusDays(1).atStartOfDay(ZONE).toInstant()));}
        String source="FROM ("+TX+") t";
        long total=db.queryForObject("SELECT COUNT(*) "+source+where,Long.class,args.toArray());
        args.add(size);args.add(page*size);
        return Map.of("items",rows(COLUMNS+source+where+" ORDER BY t.created_at DESC,t.kind,t.id LIMIT ? OFFSET ?",args),"total",total,"page",page,"size",size,"cardLinked",true);
    }
    @Transactional(readOnly=true)
    public Map<String,Object> transaction(Authentication auth,String kind,UUID id) {
        if(!Set.of("TOP_UP","RENEW","TRIP").contains(kind))throw fail(400,"Loại giao dịch không hợp lệ.");
        var card=linked(auth);
        var result=card==null?List.<Map<String,Object>>of():rows(COLUMNS+"FROM ("+TX+") t WHERE t.card_handle=? AND t.kind=? AND t.id=?",List.of(card.get("cardHandle"),kind,id.toString()));
        if(result.isEmpty())throw fail(404,"Không tìm thấy giao dịch của tài khoản.");return result.getFirst();
    }
    @Transactional(readOnly=true)
    public Map<String,Object> passes(Authentication auth) {
        var card=linked(auth);LocalDate today=LocalDate.now(ZONE);var result=new LinkedHashMap<String,Object>();
        result.put("today",today);result.put("timeZone",ZONE.getId());result.put("cardLinked",card!=null);result.put("cardCode",card==null?null:card.get("cardCode"));
        if(card==null){result.put("items",List.of());result.put("observedAt",null);return result;}
        var snapshot=travel.snapshot((String)card.get("cardHandle"));var items=new ArrayList<Map<String,Object>>();
        if(snapshot!=null){var periods=snapshot.passes();if(periods==null)periods=snapshot.passScope()==0?List.of():List.of(new vn.transport.backend.travel.TravelPolicy.Pass(snapshot.passScope(),snapshot.passStart(),snapshot.passEnd()));
            periods.stream().sorted(Comparator.comparing(vn.transport.backend.travel.TravelPolicy.Pass::start).thenComparingInt(vn.transport.backend.travel.TravelPolicy.Pass::scope)).forEach(p->items.add(Map.of("scope",p.scope(),"name",p.scope()==1?"Xe buýt":p.scope()==2?"Tàu điện":"Liên tuyến","start",p.start(),"end",p.end(),"status",today.isBefore(p.start())?"UPCOMING":today.isAfter(p.end())?"EXPIRED":"ACTIVE")));
        }
        result.put("items",items);result.put("observedAt",snapshot==null?null:snapshot.observedAt());return result;
    }
    @Transactional(readOnly=true)
    public Map<String,Object> catalog(Authentication auth) {
        var card=linked(auth);Integer priority=card==null||card.get("priorityCode")==null?null:((Number)card.get("priorityCode")).intValue();
        var policy=pricing.current();var result=new LinkedHashMap<String,Object>();
        result.put("version",policy.version());result.put("priorityCode",priority);result.put("category",priority==null?null:List.of("Bình thường","Học sinh","Sinh viên","Người cao tuổi").get(priority));
        var products=new ArrayList<Map<String,Object>>();
        for(int scope=1;scope<=3;scope++){
            var p=new LinkedHashMap<String,Object>();p.put("scope",scope);p.put("code",List.of("BUS30","MET30","ALL30").get(scope-1));p.put("name",List.of("Xe buýt","Tàu điện","Liên tuyến").get(scope-1));p.put("days",30);p.put("basePrice",policy.passPrices().get(scope-1));
            p.put("discountPercent",priority==null?null:policy.passDiscounts().get(priority));p.put("personalFare",priority==null?null:PricingService.quote(policy,"RENEW",scope,priority).payable());products.add(p);
        }
        var routes=new ArrayList<Map<String,Object>>();
        for(int route=1;route<=2;route++){
            var r=new LinkedHashMap<String,Object>();r.put("id",route);r.put("code",route==1?"B01":"M01");r.put("name",route==1?"Xe buýt B01":"Tàu điện M01");r.put("baseFare",policy.tripPrices().get(route-1));r.put("discountPercent",priority==null?null:policy.tripDiscounts().get(priority));r.put("personalFare",priority==null?null:PricingService.quote(policy,"TRIP",route,priority).payable());r.put("stations",List.of(Map.of("id",1,"name","Trạm 1"),Map.of("id",2,"name","Trạm 2"),Map.of("id",3,"name","Trạm 3")));routes.add(r);
        }
        result.put("passProducts",products);result.put("routes",routes);return result;
    }
}
