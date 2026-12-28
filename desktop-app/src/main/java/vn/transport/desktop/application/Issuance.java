package vn.transport.desktop.application;
import java.time.LocalDate;
import java.util.UUID;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
@JsonIgnoreProperties(ignoreUnknown=true)
public record Issuance(UUID id,UUID clientRequestId,String terminalId,String createdBy,String cardHandle,String cardCode,
    String fullName,LocalDate birthDate,int priorityCode,String requestDigest,String status,String requestSource,String photoDigest,UUID photoOperationId,boolean pinChangeRequired,String phoneNumber,UUID replacementId) {
 public Issuance(UUID id,UUID clientRequestId,String terminalId,String createdBy,String cardHandle,String cardCode,String fullName,LocalDate birthDate,int priorityCode,String requestDigest,String status,String requestSource,String photoDigest,UUID photoOperationId,boolean pinChangeRequired,String phoneNumber){this(id,clientRequestId,terminalId,createdBy,cardHandle,cardCode,fullName,birthDate,priorityCode,requestDigest,status,requestSource,photoDigest,photoOperationId,pinChangeRequired,phoneNumber,null);}
 public Issuance(UUID id,UUID clientRequestId,String terminalId,String createdBy,String cardHandle,String cardCode,
    String fullName,LocalDate birthDate,int priorityCode,String requestDigest,String status,String requestSource,String photoDigest,UUID photoOperationId,boolean pinChangeRequired){this(id,clientRequestId,terminalId,createdBy,cardHandle,cardCode,fullName,birthDate,priorityCode,requestDigest,status,requestSource,photoDigest,photoOperationId,pinChangeRequired,null);}
}
