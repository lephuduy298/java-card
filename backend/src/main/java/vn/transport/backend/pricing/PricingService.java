package vn.transport.backend.pricing;

import java.util.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.transport.backend.issuance.IssuanceFailure;

@Service
public class PricingService {
 public record Policy(int version,List<Integer> passPrices,List<Integer> tripPrices,List<Integer> passDiscounts,List<Integer> tripDiscounts){}
 public record Quote(int version,int basePrice,List<Integer> discounts,int priorityCode,int payable){}
 private final JdbcTemplate db;private final ObjectMapper json;
 public PricingService(JdbcTemplate db,ObjectMapper json){this.db=db;this.json=json;}
 private static IssuanceFailure fail(int status,String message){return new IssuanceFailure(status,"PRICING_REJECTED",message);}
 private static void list(List<Integer> values,int size,int minimum,int maximum){if(values==null||values.size()!=size||values.stream().anyMatch(v->v==null||v<minimum||v>maximum))throw fail(400,"Giá phải là số nguyên từ 1 đến 10.000.000 đồng; mức giảm từ 0 đến 100%.");}
 public static Policy checked(Policy p){
  if(p==null||p.version()<1)throw fail(400,"Phiên bản bảng giá không hợp lệ.");list(p.passPrices(),3,1,10000000);list(p.tripPrices(),2,1,10000000);list(p.passDiscounts(),4,0,100);list(p.tripDiscounts(),4,0,100);
  if(p.passDiscounts().getFirst()!=0||p.tripDiscounts().getFirst()!=0)throw fail(400,"Đối tượng bình thường dùng giá gốc, mức giảm phải là 0%.");
  return new Policy(p.version(),List.copyOf(p.passPrices()),List.copyOf(p.tripPrices()),List.copyOf(p.passDiscounts()),List.copyOf(p.tripDiscounts()));
 }
 public static int payable(int base,int discount){return (int)((base*(100L-discount)+99)/100);}
 public static Quote quote(Policy policy,String kind,int route,int priority){
  var p=checked(policy);boolean pass="RENEW".equals(kind);if((!pass&&!"TRIP".equals(kind))||route<1||route>(pass?3:2)||priority<0||priority>3)throw fail(400,"Loại vé hoặc đối tượng không hợp lệ.");
  var discounts=pass?p.passDiscounts():p.tripDiscounts();int base=(pass?p.passPrices():p.tripPrices()).get(route-1);return new Quote(p.version(),base,discounts,priority,payable(base,discounts.get(priority)));
 }
 private Policy read(boolean lock){Integer version=db.queryForObject("SELECT version FROM pricing_head WHERE id=1"+(lock?" FOR SHARE":""),Integer.class);String raw=db.queryForObject("SELECT policy_json FROM pricing_versions WHERE version=?",String.class,version);try{return checked(json.readValue(raw,Policy.class));}catch(Exception e){throw fail(409,"Không đọc được bảng giá đã lưu.");}}
 public Map<String,Object> catalog(){
  var p=current();var routes=new ArrayList<Object>();var products=new ArrayList<Object>();
  for(int i=1;i<=2;i++)routes.add(Map.of("id",i,"code",i==1?"B01":"M01","name",i==1?"Xe buýt B01":"Tàu điện M01","baseFare",p.tripPrices().get(i-1),
   "stations",List.of(Map.of("id",1,"name","Trạm 1"),Map.of("id",2,"name","Trạm 2"),Map.of("id",3,"name","Trạm 3"))));
  for(int i=1;i<=3;i++)products.add(Map.of("scope",i,"code",List.of("BUS30","MET30","ALL30").get(i-1),"name",List.of("Xe buýt","Tàu điện","Liên tuyến").get(i-1),"days",30,"fee",p.passPrices().get(i-1)));
  return Map.of("version",Integer.toString(p.version()),"pricing",p,"routes",routes,"passProducts",products);
 }
 public Policy current(){return read(false);}
 public Policy locked(){return read(true);}
 @Transactional public Policy update(Policy submitted,String actor){
  var draft=checked(submitted);int version=db.queryForObject("SELECT version FROM pricing_head WHERE id=1 FOR UPDATE",Integer.class);
  if(draft.version()!=version)throw fail(409,"Bảng giá đã được thay đổi. Làm mới và kiểm tra lại trước khi lưu.");
  if(version==Integer.MAX_VALUE)throw fail(409,"Phiên bản bảng giá đã đạt giới hạn.");
  var next=new Policy(version+1,draft.passPrices(),draft.tripPrices(),draft.passDiscounts(),draft.tripDiscounts());String raw;try{raw=json.writeValueAsString(next);}catch(Exception e){throw fail(400,"Bảng giá không hợp lệ.");}
  db.update("INSERT INTO pricing_versions(version,policy_json,created_by) VALUES(?,?,?)",next.version(),raw,actor);db.update("UPDATE pricing_head SET version=? WHERE id=1",next.version());
  db.update("INSERT INTO audit_logs(actor,action,outcome) VALUES(?,'PRICING_UPDATED','SUCCESS')",actor);return next;
 }
}
