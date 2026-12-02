package vn.transport.desktop.application;
import java.util.UUID;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
@JsonIgnoreProperties(ignoreUnknown=true)
public record TopUpIntent(UUID id,String cardHandle,int expectedCounter,int amount,int balanceBefore,String status,
 String digest,String createdBy,String terminalId,Integer counter,Integer balanceAfter) { }
