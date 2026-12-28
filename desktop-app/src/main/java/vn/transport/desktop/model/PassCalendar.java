package vn.transport.desktop.model;
import java.time.LocalDate;
import java.util.*;

public final class PassCalendar {
 public static final int CAPACITY=8;
 private PassCalendar(){}
 public static List<PassPeriod> checked(List<PassPeriod> passes){
  if(passes==null||passes.size()>CAPACITY)throw new IllegalArgumentException("Lịch vé sai định dạng.");
  for(int i=0;i<passes.size();i++){
   var p=passes.get(i);if(p==null||p.scope()<1||p.scope()>3||p.start()==null||p.end()==null||p.start().getYear()<2000||p.end().getYear()>2099||p.end().isBefore(p.start()))throw new IllegalArgumentException("Thời hạn vé không hợp lệ.");
   for(int j=0;j<i;j++){var q=passes.get(j);if((p.scope()&q.scope())!=0&&!p.end().isBefore(q.start())&&!q.end().isBefore(p.start()))throw new IllegalArgumentException("Vé trùng quyền theo thời gian.");}
  }return List.copyOf(passes);
 }
 public static PassPeriod next(List<PassPeriod> passes,int scope,LocalDate date){
  if(scope<1||scope>3||date==null||date.getYear()<2000||date.getYear()>2099)throw new IllegalArgumentException("Ngày hoặc gói vé không hợp lệ.");
  LocalDate start=date;for(var p:checked(passes))if((p.scope()&scope)!=0&&!p.end().isBefore(start))start=p.end().plusDays(1);
  var end=start.plusDays(29);if(end.getYear()>2099)throw new IllegalArgumentException("Vé vượt giới hạn năm 2099.");return new PassPeriod(scope,start,end);
 }
 public static List<PassPeriod> add(List<PassPeriod> passes,PassPeriod next,LocalDate date){
  var result=new ArrayList<PassPeriod>();boolean merged=false;
  for(var p:passes)if(!p.end().isBefore(date)){
   if(p.scope()==next.scope()&&p.end().plusDays(1).equals(next.start())){result.add(new PassPeriod(p.scope(),p.start(),next.end()));merged=true;}else result.add(p);
  }if(!merged)result.add(next);if(result.size()>CAPACITY)throw new IllegalArgumentException("Lịch vé đã đầy. Chờ kỳ cũ hết hạn để đăng ký thêm.");return checked(result);
 }
 public static PassPeriod at(List<PassPeriod> passes,int scope,LocalDate date,LocalDate start){
  if(start==null||date==null||start.isBefore(date)||start.getYear()<2000||start.getYear()>2099||scope<1||scope>3)throw new IllegalArgumentException("Chọn ngày bắt đầu từ ngày giao dịch trở đi.");
  var end=start.plusDays(29);if(end.getYear()>2099)throw new IllegalArgumentException("Vé vượt giới hạn năm 2099.");
  for(var p:checked(passes))if((p.scope()&scope)!=0&&!p.end().isBefore(start)&&!end.isBefore(p.start()))throw new IllegalArgumentException("Ngày đã chọn trùng quyền với gói vé đã đăng ký.");
  return new PassPeriod(scope,start,end);
 }
 public static String code(int scope){return scope==1?"BUS30":scope==2?"MET30":"ALL30";}
 public static String title(int scope){return scope==1?"Xe buýt":scope==2?"Tàu điện":"Liên tuyến";}
 public static String name(int scope){return code(scope)+" — "+title(scope);}
 public static String status(PassPeriod p,LocalDate day){return day.isBefore(p.start())?"Chờ hiệu lực":day.isAfter(p.end())?"Hết hạn":"Đang hiệu lực";}
}
