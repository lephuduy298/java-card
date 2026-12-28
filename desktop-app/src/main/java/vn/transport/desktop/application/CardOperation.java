package vn.transport.desktop.application;
import java.util.UUID;
import java.time.LocalDate;
@com.fasterxml.jackson.annotation.JsonIgnoreProperties(ignoreUnknown=true)
public record CardOperation(UUID id,String cardHandle,String kind,int expectedRevision,String fullName,LocalDate birthDate,Integer priorityCode,int photoLength,String photoDigest,String status,String terminalId,String authorizationMode,String phoneNumber) {
 public CardOperation(UUID id,String cardHandle,String kind,int expectedRevision,String fullName,LocalDate birthDate,Integer priorityCode,int photoLength,String photoDigest,String status,String terminalId,String authorizationMode){this(id,cardHandle,kind,expectedRevision,fullName,birthDate,priorityCode,photoLength,photoDigest,status,terminalId,authorizationMode,null);}
}
