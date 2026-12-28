package vn.transport.desktop.application;
import java.time.LocalDate;
import java.util.UUID;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
@JsonIgnoreProperties(ignoreUnknown=true)
public record TravelIntent(UUID id,String cardHandle,int expectedCounter,int balanceBefore,String kind,int route,int station,
 LocalDate date,boolean allowWallet,boolean feeConfirmed,int fee,String status,String digest,String createdBy,String terminalId,
 Integer counter,Integer balanceAfter,Integer charge,String result,String reason,Integer passScope,LocalDate passStart,LocalDate passEnd,boolean scheduled,java.util.List<vn.transport.desktop.model.PassPeriod> passes,LocalDate requestedStart,vn.transport.desktop.model.FareQuote pricing) { }
