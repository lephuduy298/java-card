package vn.transport.desktop.model;
import java.time.LocalDate;
import java.util.UUID;
public record TravelReceipt(UUID id,int counter,String kind,int route,int station,LocalDate date,boolean allowWallet,
 int charge,int balanceBefore,int balanceAfter,String result,String reason,int passScope,LocalDate passStart,LocalDate passEnd,java.util.List<PassPeriod> passes,LocalDate requestedStart,FareQuote pricing) {
 public TravelReceipt(UUID id,int c,String k,int r,int s,LocalDate d,boolean w,int charge,int before,int after,String result,String reason,int scope,LocalDate start,LocalDate end,java.util.List<PassPeriod> passes,LocalDate requested){this(id,c,k,r,s,d,w,charge,before,after,result,reason,scope,start,end,passes,requested,null);}
 public TravelReceipt(UUID id,int c,String k,int r,int s,LocalDate d,boolean w,int charge,int before,int after,String result,String reason,int scope,LocalDate start,LocalDate end,java.util.List<PassPeriod> passes){this(id,c,k,r,s,d,w,charge,before,after,result,reason,scope,start,end,passes,null);}
 public TravelReceipt(UUID id,int c,String k,int r,int s,LocalDate d,boolean w,int charge,int before,int after,String result,String reason,int scope,LocalDate start,LocalDate end){this(id,c,k,r,s,d,w,charge,before,after,result,reason,scope,start,end,null);}
}
