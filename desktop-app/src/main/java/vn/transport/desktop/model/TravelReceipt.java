package vn.transport.desktop.model;
import java.time.LocalDate;
import java.util.UUID;
public record TravelReceipt(UUID id,int counter,String kind,int route,int station,LocalDate date,boolean allowWallet,
 int charge,int balanceBefore,int balanceAfter,String result,String reason,int passScope,LocalDate passStart,LocalDate passEnd) { }
