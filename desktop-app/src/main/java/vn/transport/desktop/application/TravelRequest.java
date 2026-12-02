package vn.transport.desktop.application;
import java.time.LocalDate;
import java.util.UUID;
public record TravelRequest(UUID id,String cardHandle,int expectedCounter,int balanceBefore,String kind,int route,int station,
 LocalDate date,boolean allowWallet,boolean feeConfirmed) { }
