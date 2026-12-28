package vn.transport.desktop.model;
import java.time.LocalDate;
public record PassState(int passScope,LocalDate passStart,LocalDate passEnd,java.util.List<PassPeriod> passes) {
 public PassState(int scope,LocalDate start,LocalDate end){this(scope,start,end,null);}
 public static PassState scheduled(java.util.List<PassPeriod> passes){
  var copy=java.util.List.copyOf(passes);var p=copy.isEmpty()?new PassPeriod(0,null,null):copy.getFirst();return new PassState(p.scope(),p.start(),p.end(),copy);
 }
 public java.util.List<PassPeriod> periods(){return passes!=null?passes:passScope==0?java.util.List.of():java.util.List.of(new PassPeriod(passScope,passStart,passEnd));}
}
