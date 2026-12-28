package vn.transport.backend.wallet;

import java.nio.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import javax.crypto.Cipher;
import java.security.spec.*;
import java.security.interfaces.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.transport.backend.issuance.IssuanceFailure;

/** Issuer authority. Browser grants never carry card keys or the issuer root. */
@Service
public class CounterTopUpAuthority {
 private final JdbcTemplate db;
 @org.springframework.beans.factory.annotation.Autowired private vn.transport.backend.security.storage.StoredFields storage=new vn.transport.backend.security.storage.StoredFields();
private final TopUpService topUps;private final Path keyFile;
 private PrivateKey issuerKey;
 public CounterTopUpAuthority(JdbcTemplate db,TopUpService topUps,@Value("${app.top-up.key-file:../.local/top-up-authority.key}") String path){this.db=db;this.topUps=topUps;keyFile=vn.transport.backend.common.ProjectFiles.resolve(path);}
 public record Provision(int version,String modulusHex){ }
 public record Authorization(String payloadHex){ }
 // Purpose-restricted internal primitive; no HTTP endpoint exposes a MAC oracle.
 byte[] maintenanceMac(String handle,byte[] message){
  if(!((message.length==106&&message[3]=='P')||(message.length==111&&message[3]=='R'))||message[0]!='T'||message[1]!='M'||message[2]!='A'||message[4]!=1)throw new IllegalArgumentException("Invalid maintenance domain");
  byte[] cardKey=key(handle);try{return AesCmac.compute(cardKey,message);}finally{Arrays.fill(cardKey,(byte)0);}
 }
 byte[] maintenanceDataMac(String handle,int kind,byte[] data){
  if(!Set.of(1,2,4,5,6,7,8).contains(kind)||data.length>2048)throw new IllegalArgumentException("Invalid admin content");
  byte[] message=ByteBuffer.allocate(8+data.length).put(new byte[]{'T','M','A','D',1,(byte)kind}).putShort((short)data.length).put(data).array();
  byte[] cardKey=key(handle);try{return AesCmac.compute(cardKey,message);}finally{Arrays.fill(cardKey,(byte)0);}
 }
 byte[] counterTravelProofMac(String handle,byte[] message){
  if(message.length<112||message.length>251||message[0]!='T'||message[1]!='P'||message[2]!='V'||message[3]!='R'||message[4]!=1)throw new IllegalArgumentException("Invalid travel proof domain");
  byte[] cardKey=key(handle);try{return AesCmac.compute(cardKey,message);}finally{Arrays.fill(cardKey,(byte)0);}
 }
 public byte[] accountProofMac(String handle,byte[] message){
  if(message.length!=80||message[0]!='T'||message[1]!='A'||message[2]!='C'||message[3]!='R'||message[4]!=1||message[5]<1||message[5]>3)throw new IllegalArgumentException("Invalid account proof domain");
  byte[] cardKey=key(handle);try{return AesCmac.compute(cardKey,message);}finally{Arrays.fill(cardKey,(byte)0);}
 }
 private static IssuanceFailure fail(String message){return new IssuanceFailure(409,"COUNTER_TOP_UP_REJECTED",message);}
 private synchronized PrivateKey issuerKey(){
  if(issuerKey!=null)return issuerKey;
  try{
   if(!Files.exists(keyFile)){
    if(db.queryForObject("SELECT COUNT(*) FROM card_issuances WHERE credit_key_version<>0",Integer.class)>0)throw new IllegalStateException("Restore the original top-up authority key file; enrolled cards already exist.");
    Files.createDirectories(keyFile.getParent());KeyPairGenerator generator=KeyPairGenerator.getInstance("RSA");generator.initialize(2048);byte[] generated=generator.generateKeyPair().getPrivate().getEncoded();
    try{Files.write(keyFile,generated,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE);}catch(FileAlreadyExistsException ignored){}finally{Arrays.fill(generated,(byte)0);}
   }
   byte[] loaded=Files.readAllBytes(keyFile);try{PrivateKey candidate=KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(loaded));if(!(candidate instanceof RSAPrivateCrtKey rsa)||rsa.getModulus().bitLength()!=2048||!rsa.getPublicExponent().equals(java.math.BigInteger.valueOf(65537)))throw new IllegalStateException("Authority key must be RSA-2048 with exponent 65537");issuerKey=candidate;return issuerKey;}finally{Arrays.fill(loaded,(byte)0);}
  }catch(java.io.IOException|GeneralSecurityException e){throw new IllegalStateException("Cannot load top-up authority key file",e);}
 }
 // Card generates its AES key. Only an RSA-OAEP envelope crosses the counter.
 private byte[] key(String handle){
  var rows=db.queryForList("SELECT id,credit_key_envelope FROM card_issuances WHERE card_handle=?",handle);if(rows.isEmpty()||rows.getFirst().get("credit_key_envelope")==null)throw fail("Thẻ chưa được cấp quyền nạp tại quầy.");
  return unwrap(storage.readBytes("card_issuances",handle,"credit_key_envelope",(byte[])rows.getFirst().get("credit_key_envelope")),handle,UUID.fromString((String)rows.getFirst().get("id")));
 }
 private byte[] unwrap(byte[] envelope,String handle,UUID issuance){
  byte[] plain=null;
  try{Cipher rsa=Cipher.getInstance("RSA/ECB/OAEPWithSHA-1AndMGF1Padding");rsa.init(Cipher.DECRYPT_MODE,issuerKey());plain=rsa.doFinal(envelope);
   if(plain.length!=53)throw fail("Không xác nhận được quyền nạp của thẻ.");var b=ByteBuffer.wrap(plain);if(b.getInt()!=0x544b4559||b.get()!=1)throw fail("Không xác nhận được quyền nạp của thẻ.");byte[] card=new byte[16];b.get(card);if(!handle.equals(HexFormat.of().formatHex(card))||!issuance.equals(new UUID(b.getLong(),b.getLong())))throw fail("Quyền nạp không khớp thẻ phát hành.");byte[] result=new byte[16];b.get(result);return result;
  }catch(GeneralSecurityException e){throw fail("Không xác nhận được quyền nạp của thẻ.");}finally{if(plain!=null)Arrays.fill(plain,(byte)0);}
 }
 private void counter(String terminal){if(db.queryForObject("SELECT COUNT(*) FROM terminals WHERE terminal_id=? AND enabled=1 AND role='QUAY_DICH_VU'",Integer.class,terminal)!=1)throw new IssuanceFailure(403,"COUNTER_REQUIRED","Quầy chưa được cấp quyền nạp tiền.");}
 public Provision publicKey(String terminal){counter(terminal);var key=(RSAPrivateCrtKey)issuerKey();byte[] modulus=key.getModulus().toByteArray();return new Provision(1,HexFormat.of().formatHex(Arrays.copyOfRange(modulus,modulus.length-256,modulus.length)));}
 @Transactional public void enroll(UUID id,String envelopeHex,String actor,String terminal){
  counter(terminal);
  var rows=db.queryForList("SELECT card_handle,credit_key_envelope,status FROM card_issuances WHERE id=? AND created_by=? AND terminal_id=? AND status IN ('ISSUING','UNKNOWN','CONFIRMED') FOR UPDATE",id.toString(),actor,terminal);
  if(rows.isEmpty())throw fail("Chỉ cấp quyền nạp khi phát hành đúng thẻ trống tại quầy đã nhận.");
  byte[] envelope=hex(envelopeHex,256);byte[] old=storage.readBytes("card_issuances",(String)rows.getFirst().get("card_handle"),"credit_key_envelope",(byte[])rows.getFirst().get("credit_key_envelope"));if((old==null&&"CONFIRMED".equals(rows.getFirst().get("status")))||old!=null&&!MessageDigest.isEqual(old,envelope))throw fail("Thẻ đã được gắn với quyền nạp khác.");
  byte[] cardKey=unwrap(envelope,(String)rows.getFirst().get("card_handle"),id);
  try{db.update("UPDATE card_issuances SET credit_key_version=1,credit_key_envelope=? WHERE id=?",storage.writeBytes("card_issuances",(String)rows.getFirst().get("card_handle"),"credit_key_envelope",envelope),id.toString());}finally{Arrays.fill(cardKey,(byte)0);}
 }
 private void enrolled(String handle){if(db.queryForObject("SELECT credit_key_version FROM card_issuances WHERE card_handle=?",Integer.class,handle)!=1)throw fail("Thẻ chưa được cấp quyền nạp tại quầy. Cần applet và thẻ được phát hành theo phiên bản mới.");}
 @Transactional public TopUpService.Intent reserve(TopUpService.Request request,String actor,String terminal,boolean admin,boolean allCards){
  TopUpService.validate(request);counter(terminal);topUps.scope(request.cardHandle(),actor,allCards);enrolled(request.cardHandle());
  var existing=db.queryForList("SELECT authorization_mode FROM top_up_intents WHERE id=? FOR UPDATE",String.class,request.id().toString());
  if(!existing.isEmpty()&&!"COUNTER".equals(existing.getFirst()))throw fail("Giao dịch cũ cần đối chiếu bằng luồng đã tạo; không đổi phương thức xác thực.");
  var intent=topUps.reserve(request,actor,terminal,admin,allCards,true);
  db.update("UPDATE top_up_intents SET authorization_mode='COUNTER' WHERE id=?",intent.id().toString());return intent;
 }
 private static byte[] hex(String value,int bytes){if(value==null||!value.matches("[a-fA-F0-9]{"+(bytes*2)+"}"))throw fail("Dữ liệu xác thực thẻ không hợp lệ.");return HexFormat.of().parseHex(value);}
 private static byte[] terminalBinding(String terminal){try{return Arrays.copyOf(MessageDigest.getInstance("SHA-256").digest(terminal.getBytes(StandardCharsets.US_ASCII)),16);}catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
 private void mode(UUID id){if(!"COUNTER".equals(db.queryForObject("SELECT authorization_mode FROM top_up_intents WHERE id=?",String.class,id.toString())))throw fail("Giao dịch không dùng quyền nạp của quầy.");}
 @Transactional public Authorization authorize(UUID id,String contextHex,String actor,String terminal,boolean admin){
  counter(terminal);var intent=topUps.owned(id,actor,terminal,false);mode(id);enrolled(intent.cardHandle());
  vn.transport.backend.travel.TravelService.activeAndNoTravel(db,intent.cardHandle());
  if(!Set.of("PENDING","UNKNOWN").contains(intent.status()))throw fail("Giao dịch đã kết thúc.");
  byte[] context=hex(contextHex,24);var c=ByteBuffer.wrap(context);
  if(c.get()!=1||c.get()!=1||(c.getShort()&65535)!=intent.expectedCounter()||(c.getInt()&0xffffffffL)!=intent.balanceBefore())throw fail("Ví trên thẻ đã thay đổi. Không cấp lệnh nạp lại.");
  byte[] nonce=new byte[16];c.get(nonce);
  byte[] body=ByteBuffer.allocate(80).put(new byte[]{'T','P','U','P',1,1}).put(HexFormat.of().parseHex(intent.cardHandle())).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).putShort((short)intent.expectedCounter()).putInt((int)intent.balanceBefore()).putInt((int)intent.amount()).put(nonce).put(terminalBinding(terminal)).array();
  byte[] cardKey=key(intent.cardHandle());
  try{byte[] payload=ByteBuffer.allocate(96).put(body).put(AesCmac.compute(cardKey,body)).array();db.update("UPDATE top_up_intents SET authorization_body=? WHERE id=?",storage.writeBytes("top_up_intents",id.toString(),"authorization_body",body),id.toString());return new Authorization(HexFormat.of().formatHex(payload));}finally{Arrays.fill(cardKey,(byte)0);}
 }
 @Transactional public TopUpService.Intent confirm(UUID id,String proofHex,String actor,String terminal,boolean admin){
  counter(terminal);var intent=topUps.owned(id,actor,terminal,false);mode(id);enrolled(intent.cardHandle());byte[] proof=hex(proofHex,127);
  byte[] body=Arrays.copyOfRange(proof,31,111),message=new byte[112];System.arraycopy(body,0,message,0,80);message[3]='R';System.arraycopy(proof,0,message,80,31);
  byte[] cardKey=key(intent.cardHandle());
  try{if(!MessageDigest.isEqual(AesCmac.compute(cardKey,message),Arrays.copyOfRange(proof,111,127)))throw fail("Biên nhận không có xác thực hợp lệ từ thẻ.");}finally{Arrays.fill(cardKey,(byte)0);}
  var b=ByteBuffer.wrap(body);
  if(b.getInt()!=0x54505550||b.get()!=1||b.get()!=1)throw fail("Sai phiên bản biên nhận.");
  byte[] handle=new byte[16];b.get(handle);UUID operation=new UUID(b.getLong(),b.getLong());int expected=b.getShort()&65535;long before=b.getInt()&0xffffffffL,amount=b.getInt()&0xffffffffL;
  if(!HexFormat.of().formatHex(handle).equals(intent.cardHandle())||!operation.equals(id)||expected!=intent.expectedCounter()||before!=intent.balanceBefore()||amount!=intent.amount()||!MessageDigest.isEqual(Arrays.copyOfRange(body,64,80),terminalBinding(terminal)))throw fail("Biên nhận không khớp quyền nạp của quầy.");
  var r=ByteBuffer.wrap(proof);UUID receiptId=new UUID(r.getLong(),r.getLong());int count=r.getShort()&65535;long credited=r.getInt()&0xffffffffL,old=r.getInt()&0xffffffffL,after=r.getInt()&0xffffffffL;int result=r.get()&255;
  if(result!=1&&result!=2)throw fail("Kết quả thẻ không hợp lệ.");
  var receipt=new TopUpService.Receipt(receiptId,intent.cardHandle(),count,credited,old,after,result==1?"SUCCESS":"REJECTED");
  TopUpService.validateReceipt(intent,receipt);var confirmed=topUps.confirmVerified(id,receipt,actor,terminal,admin);
  db.update("UPDATE top_up_intents SET card_proof=? WHERE id=?",storage.writeBytes("top_up_intents",id.toString(),"card_proof",proof),id.toString());return confirmed;
 }
}
