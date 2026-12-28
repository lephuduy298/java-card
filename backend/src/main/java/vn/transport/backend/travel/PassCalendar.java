package vn.transport.backend.travel;

import java.time.LocalDate;
import java.util.*;
import vn.transport.backend.issuance.IssuanceFailure;

/** Ordered card bookings. Dates are inclusive and rights are a B01/M01 bit mask. */
public final class PassCalendar {
 public static final int CAPACITY=8;
 private PassCalendar(){}
 public static List<TravelPolicy.Pass> checked(List<TravelPolicy.Pass> passes){
  if(passes==null||passes.size()>CAPACITY)throw invalid();
  for(int i=0;i<passes.size();i++){
   var p=passes.get(i);if(p==null||p.scope()<1||p.scope()>3||p.start()==null||p.end()==null||p.start().getYear()<2000||p.end().getYear()>2099||p.end().isBefore(p.start()))throw invalid();
   for(int j=0;j<i;j++){var q=passes.get(j);if((p.scope()&q.scope())!=0&&!p.end().isBefore(q.start())&&!q.end().isBefore(p.start()))throw invalid();}
  }
  return List.copyOf(passes);
 }
 private static IssuanceFailure invalid(){return new IssuanceFailure(409,"TRAVEL_REJECTED","Lịch vé không hợp lệ hoặc trùng quyền theo thời gian.");}
 public static TravelPolicy.Pass next(List<TravelPolicy.Pass> passes,int scope,LocalDate date){
  LocalDate start=date;
  for(var p:checked(passes))if((p.scope()&scope)!=0&&!p.end().isBefore(start))start=p.end().plusDays(1);
  LocalDate end=start.plusDays(29);if(end.getYear()>2099)throw new IssuanceFailure(400,"TRAVEL_REJECTED","Vé vượt giới hạn năm 2099.");
  return new TravelPolicy.Pass(scope,start,end);
 }
 public static List<TravelPolicy.Pass> add(List<TravelPolicy.Pass> passes,TravelPolicy.Pass next,LocalDate date){
  var result=new ArrayList<TravelPolicy.Pass>();boolean merged=false;
  for(var p:passes)if(!p.end().isBefore(date)){
   if(p.scope()==next.scope()&&p.end().plusDays(1).equals(next.start())){result.add(new TravelPolicy.Pass(p.scope(),p.start(),next.end()));merged=true;}else result.add(p);
  }
  if(!merged)result.add(next);return result.size()>CAPACITY?null:checked(result);
 }
 public static TravelPolicy.Pass at(List<TravelPolicy.Pass> passes,int scope,LocalDate date,LocalDate start){
  if(start==null||start.isBefore(date)||start.getYear()<2000||start.getYear()>2099||scope<1||scope>3)throw new IssuanceFailure(400,"TRAVEL_REJECTED","Ngày bắt đầu phải từ ngày giao dịch trở đi.");
  var end=start.plusDays(29);if(end.getYear()>2099)throw new IssuanceFailure(400,"TRAVEL_REJECTED","Vé vượt giới hạn năm 2099.");
  var period=new TravelPolicy.Pass(scope,start,end);
  for(var p:checked(passes))if((p.scope()&scope)!=0&&!p.end().isBefore(start)&&!end.isBefore(p.start()))throw new IssuanceFailure(409,"TRAVEL_REJECTED","Ngày đã chọn trùng quyền với gói vé đã đăng ký.");
  return period;
 }
 public static TravelPolicy.Outcome evaluate(String kind,int route,LocalDate date,boolean wallet,int priority,long balance,List<TravelPolicy.Pass> passes){
  return evaluate(kind,route,date,wallet,priority,balance,passes,null);
 }
 public static TravelPolicy.Outcome evaluate(String kind,int route,LocalDate date,boolean wallet,int priority,long balance,List<TravelPolicy.Pass> passes,LocalDate requestedStart){
  return evaluate(kind,route,date,wallet,priority,balance,passes,requestedStart,null);
 }
 public static TravelPolicy.Outcome evaluate(String kind,int route,LocalDate date,boolean wallet,int priority,long balance,List<TravelPolicy.Pass> passes,LocalDate requestedStart,Integer payable){
  if(payable!=null&&(payable<0||payable>10000000))throw invalid();
  checked(passes);if(!Set.of("RENEW","TRIP").contains(kind)||route<1||route>(kind.equals("RENEW")?3:2))throw invalid();TravelPolicy.evaluate("TRIP",Math.min(route,2),date,false,priority,balance,TravelPolicy.Pass.empty());
  if(requestedStart!=null&&!kind.equals("RENEW"))throw invalid();
  if(kind.equals("RENEW")){
   if(route<1||route>3)throw invalid();var next=requestedStart==null?next(passes,route,date):at(passes,route,date,requestedStart);var added=add(passes,next,date);
   if(added==null)return outcome(0,balance,"REJECTED","SCHEDULE_FULL",passes);
   long charge=wallet?(payable==null?TravelPolicy.fee(route):payable):0;
   if(charge>balance)return outcome(charge,balance,"REJECTED","INSUFFICIENT",passes);
   return outcome(charge,balance-charge,"SUCCESS","OK",added);
  }
  String reason=passes.isEmpty()?"NO_PASS":"WRONG_ROUTE";boolean found=false,future=false;
  for(var p:passes)if((p.scope()&route)!=0){found=true;if(!date.isBefore(p.start())&&!date.isAfter(p.end()))return outcome(0,balance,"SUCCESS","OK",passes);if(date.isBefore(p.start()))future=true;}
  if(found)reason=future?"NOT_YET_VALID":"EXPIRED";
  if(!wallet)return outcome(0,balance,"REJECTED",reason,passes);
  long charge=payable!=null?payable:priority==3?0:(route==1?8000:15000)/(priority==0?1:2);
  return outcome(charge,charge>balance?balance:balance-charge,charge>balance?"REJECTED":"SUCCESS",charge>balance?"INSUFFICIENT":"OK",passes);
 }
 private static TravelPolicy.Outcome outcome(long charge,long balance,String result,String reason,List<TravelPolicy.Pass> passes){return new TravelPolicy.Outcome(charge,balance,result,reason,passes.isEmpty()?TravelPolicy.Pass.empty():passes.getFirst(),passes);}
}
