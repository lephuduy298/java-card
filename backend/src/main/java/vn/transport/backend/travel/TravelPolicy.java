package vn.transport.backend.travel;
import java.time.LocalDate;
import vn.transport.backend.issuance.IssuanceFailure;
public final class TravelPolicy {
 private TravelPolicy() {}
 public record Pass(int scope,LocalDate start,LocalDate end) { public static Pass empty(){return new Pass(0,null,null);} }
 public record Outcome(long charge,long balanceAfter,String result,String reason,Pass pass,java.util.List<Pass> passes) {
  public Outcome(long charge,long balanceAfter,String result,String reason,Pass pass){this(charge,balanceAfter,result,reason,pass,null);}
 }
 public static Outcome evaluate(String kind,int route,LocalDate date,boolean allowWallet,int priority,long balance,Pass pass) {
  if(date==null||date.isBefore(LocalDate.of(2000,1,1))||date.isAfter(LocalDate.of(2099,12,31))||route<1||route>("RENEW".equals(kind)?3:2)||priority<0||priority>3)throw new IssuanceFailure(400,"TRAVEL_REJECTED","Ngày hoặc tuyến không hợp lệ.");
  if("RENEW".equals(kind)) {
   boolean live=pass.scope()!=0&&!date.isAfter(pass.end());
   if(live&&pass.scope()!=route)return new Outcome(0,balance,"REJECTED","SCOPE_CHANGE_ACTIVE",pass);
   LocalDate start=live?pass.start():date,end=live?pass.end().plusDays(30):date.plusDays(29);
   if(end.isAfter(LocalDate.of(2099,12,31)))throw new IssuanceFailure(400,"TRAVEL_REJECTED","Vé vượt giới hạn năm 2099.");
   long charge=allowWallet?fee(route):0;
   if(charge>balance)return new Outcome(charge,balance,"REJECTED","INSUFFICIENT",pass);
   return new Outcome(charge,balance-charge,"SUCCESS","OK",new Pass(route,start,end));
  }
  if(!"TRIP".equals(kind))throw new IssuanceFailure(400,"TRAVEL_REJECTED","Loại giao dịch không hợp lệ.");
  String reason=pass.scope()==0?"NO_PASS":(pass.scope()!=3&&pass.scope()!=route)?"WRONG_ROUTE":date.isBefore(pass.start())?"NOT_YET_VALID":date.isAfter(pass.end())?"EXPIRED":"OK";
  if(reason.equals("OK"))return new Outcome(0,balance,"SUCCESS","OK",pass);
  if(!allowWallet)return new Outcome(0,balance,"REJECTED",reason,pass);
  long fare=priority==3?0:(route==1?8000:15000)/(priority==0?1:2);
  return fare>balance?new Outcome(fare,balance,"REJECTED","INSUFFICIENT",pass):new Outcome(fare,balance-fare,"SUCCESS","OK",pass);
 }
 public static long fee(int scope){return switch(scope){case 1->200000;case 2->300000;case 3->450000;default->0;};}
}
