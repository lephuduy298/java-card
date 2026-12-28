package vn.transport.backend.wallet;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.transport.backend.issuance.IssuanceFailure;
import vn.transport.backend.maintenance.MaintenanceService;

/** Signs exact admin commands and accepts only authenticated, matching card results. */
@Service
public class CounterMaintenanceAuthority {
 private final JdbcTemplate db;
 @org.springframework.beans.factory.annotation.Autowired private vn.transport.backend.security.storage.StoredFields storage=new vn.transport.backend.security.storage.StoredFields();
private final MaintenanceService operations;private final CounterTopUpAuthority keys;
 public CounterMaintenanceAuthority(JdbcTemplate db,MaintenanceService operations,CounterTopUpAuthority keys){this.db=db;this.operations=operations;this.keys=keys;}
 public record Authorization(String payloadHex){}
 private static IssuanceFailure fail(){return new IssuanceFailure(409,"CARD_ADMIN_REJECTED","Quyền quản trị hoặc biên nhận không khớp thẻ, nội dung cập nhật và phiên bản.");}
 private static byte[] hex(String text,int length){if(text==null||!text.matches("[a-fA-F0-9]{"+(length*2)+"}"))throw fail();return HexFormat.of().parseHex(text);}
 private void counter(String terminal){if(db.queryForObject("SELECT COUNT(*) FROM terminals WHERE terminal_id=? AND enabled=1 AND role='QUAY_DICH_VU'",Integer.class,terminal)!=1)throw new IssuanceFailure(403,"COUNTER_REQUIRED","Quầy chưa được cấp quyền quản trị thẻ.");}
 private void mode(UUID id){if(!"COUNTER".equals(db.queryForObject("SELECT authorization_mode FROM card_operations WHERE id=? FOR UPDATE",String.class,id.toString())))throw fail();}
 public static byte[] profileData(MaintenanceService.Operation o){byte[] name=o.fullName().getBytes(StandardCharsets.UTF_8);byte[] phone=o.phoneNumber()==null?new byte[0]:o.phoneNumber().getBytes(StandardCharsets.US_ASCII);var b=ByteBuffer.allocate(name.length+6+(phone.length==0?0:11)).put((byte)name.length).put(name).putShort((short)o.birthDate().getYear()).put((byte)o.birthDate().getMonthValue()).put((byte)o.birthDate().getDayOfMonth()).put((byte)o.priorityCode().intValue());if(phone.length>0)b.put((byte)10).put(phone);return b.array();}
 private static int kind(String kind){return switch(kind){case "PROFILE"->1;case "PHOTO"->2;case "RESET_PIN"->4;case "UNLOCK_PIN"->7;default->throw fail();};}
 private static byte[] sha(byte[] input){try{return MessageDigest.getInstance("SHA-256").digest(input);}catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
 @Transactional public Authorization authorize(UUID id,String contextHex,String actor,String terminal,boolean admin){
  counter(terminal);var o=operations.owned(id,actor,terminal);operations.scope(o.cardHandle(),actor,admin);mode(id);
  if(!Set.of("PENDING","UNKNOWN").contains(o.status()))throw fail();
  vn.transport.backend.travel.TravelService.activeAndNoTravel(db,o.cardHandle(),Set.of("RESET_PIN","UNLOCK_PIN").contains(o.kind()));var snapshot=operations.snapshot(o.cardHandle());
  byte[] context=hex(contextHex,23);var c=ByteBuffer.wrap(context);if(c.get()!=1||c.get()!=1||(c.getShort()&65535)!=o.expectedRevision()||(c.getShort()&65535)!=snapshot.photoLength()||(context[6]!=0&&context[6]!=1)||snapshot.revision()!=o.expectedRevision())throw fail();
  int kind=kind(o.kind());byte[] data=kind==1?profileData(o):kind==2?operations.requestPhoto(id,actor,terminal):new byte[0],digest=new byte[32];
  System.arraycopy(keys.maintenanceDataMac(o.cardHandle(),kind,data),0,digest,0,16);
  byte[] body=ByteBuffer.allocate(106).put(new byte[]{'T','M','A','P',1,(byte)kind}).put(hex(o.cardHandle(),16)).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).putShort((short)o.expectedRevision()).putShort((short)(kind==2?o.photoLength():data.length)).put(digest).put(context,7,16).put(Arrays.copyOf(sha(terminal.getBytes(StandardCharsets.US_ASCII)),16)).array();
  byte[] payload=ByteBuffer.allocate(122).put(body).put(keys.maintenanceMac(o.cardHandle(),body)).array();
  db.update("UPDATE card_operations SET authorization_body=? WHERE id=?",storage.writeBytes("card_operations",id.toString(),"authorization_body",body),id.toString());return new Authorization(HexFormat.of().formatHex(payload));
 }
 @Transactional public MaintenanceService.Operation confirm(UUID id,String proofHex,String actor,String terminal){
  counter(terminal);var o=operations.owned(id,actor,terminal);mode(id);byte[] proof=hex(proofHex,127),body=Arrays.copyOf(proof,106),message=Arrays.copyOf(proof,111);message[3]='R';
  byte[] expected=db.queryForObject("SELECT authorization_body FROM card_operations WHERE id=?",(rs,n)->storage.readBytes("card_operations",id.toString(),"authorization_body",rs.getBytes(1)),id.toString());
  if(expected==null||!MessageDigest.isEqual(expected,body)||!MessageDigest.isEqual(keys.maintenanceMac(o.cardHandle(),message),Arrays.copyOfRange(proof,111,127)))throw fail();
  var result=ByteBuffer.wrap(proof,106,5);int revision=result.getShort()&65535,length=result.getShort()&65535,required=result.get()&255;
  if(revision!=o.expectedRevision()+1||required>1||o.kind().equals("RESET_PIN")&&required!=1)throw fail();
  if(o.kind().equals("UNLOCK_PIN")&&required!=(Boolean.TRUE.equals(db.queryForObject("SELECT pin_change_required FROM card_issuances WHERE card_handle=?",Boolean.class,o.cardHandle()))?1:0))throw fail();
  var observed=new MaintenanceService.Observation(id,o.cardHandle(),o.kind(),revision,length,o.fullName(),o.birthDate(),o.priorityCode(),o.photoDigest(),o.phoneNumber());
  var confirmed=operations.confirmCounter(id,observed,actor,terminal);db.update("UPDATE card_operations SET card_proof=? WHERE id=?",storage.writeBytes("card_operations",id.toString(),"card_proof",proof),id.toString());return confirmed;
 }
}
