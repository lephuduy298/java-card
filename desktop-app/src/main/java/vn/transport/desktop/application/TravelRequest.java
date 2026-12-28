package vn.transport.desktop.application;
import java.time.LocalDate;
import java.util.UUID;
public record TravelRequest(UUID id,String cardHandle,int expectedCounter,int balanceBefore,String kind,int route,int station,
 LocalDate date,boolean allowWallet,boolean feeConfirmed,boolean scheduled,LocalDate requestedStart,vn.transport.desktop.model.FareQuote pricing) {
 public TravelRequest(UUID id,String h,int c,int b,String k,int r,int s,LocalDate d,boolean w,boolean f,boolean scheduled,LocalDate start){this(id,h,c,b,k,r,s,d,w,f,scheduled,start,null);}
 public TravelRequest(UUID id,String h,int c,int b,String k,int r,int s,LocalDate d,boolean w,boolean f,boolean scheduled){this(id,h,c,b,k,r,s,d,w,f,scheduled,null);}
 public TravelRequest(UUID id,String h,int c,int b,String k,int r,int s,LocalDate d,boolean w,boolean f){this(id,h,c,b,k,r,s,d,w,f,false);}
}
