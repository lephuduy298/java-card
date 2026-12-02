package vn.transport.desktop.model;
import java.util.UUID;
public record TopUpReceipt(UUID id,int counter,int amount,int balanceBefore,int balanceAfter,String result) { }
