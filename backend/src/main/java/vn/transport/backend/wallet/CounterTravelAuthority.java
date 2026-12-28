package vn.transport.backend.wallet;

import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.LocalDate;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.transport.backend.issuance.*;
import vn.transport.backend.pricing.PricingService;
import vn.transport.backend.travel.TravelService;
import vn.transport.backend.travel.TravelPolicy;

/** Purpose-bound issuer authorization for reading travel state and purchasing monthly passes. */
@Service
public class CounterTravelAuthority {
 private final JdbcTemplate db;
 @org.springframework.beans.factory.annotation.Autowired private vn.transport.backend.security.storage.StoredFields storage=new vn.transport.backend.security.storage.StoredFields();
private final TopUpService wallets;private final TravelService travel;private final CounterTopUpAuthority keys;
 public CounterTravelAuthority(JdbcTemplate db,TopUpService wallets,TravelService travel,CounterTopUpAuthority keys){this.db=db;this.wallets=wallets;this.travel=travel;this.keys=keys;}
 public record Command(String authorizationHex,String commandHex){}
 private static IssuanceFailure fail(){return new IssuanceFailure(409,"COUNTER_PASS_REJECTED","Quyền mua vé hoặc biên nhận không khớp thẻ và giao dịch.");}
 private static byte[] hex(String text,int length){if(text==null||!text.matches("[a-fA-F0-9]{"+(length*2)+"}"))throw fail();return HexFormat.of().parseHex(text);}
 private void counter(String terminal){if(db.queryForObject("SELECT COUNT(*) FROM terminals WHERE terminal_id=? AND enabled=1 AND role='QUAY_DICH_VU'",Integer.class,terminal)!=1)throw new IssuanceFailure(403,"COUNTER_REQUIRED","Quầy chưa được cấp quyền mua vé.");}
 private void active(String handle){var rows=db.queryForList("SELECT status FROM card_management WHERE card_handle=?",String.class,handle);if(!rows.isEmpty()&&!rows.getFirst().equals("ACTIVE"))throw fail();CardPinPolicy.requireChanged(db,handle);}
 private byte[] authorization(UUID id,String handle,int kind,byte[] data,String context,String terminal){
  byte[] c=hex(context,23);int revision=db.queryForObject("SELECT revision FROM card_profiles WHERE card_handle=?",Integer.class,handle);
  if(c[0]!=1||c[1]!=1||(ByteBuffer.wrap(c).getShort(2)&65535)!=revision)throw fail();
  byte[] digest=new byte[32];System.arraycopy(keys.maintenanceDataMac(handle,kind,data),0,digest,0,16);byte[] binding;
  try{binding=Arrays.copyOf(MessageDigest.getInstance("SHA-256").digest(terminal.getBytes(StandardCharsets.US_ASCII)),16);}catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}
  byte[] body=ByteBuffer.allocate(106).put(new byte[]{'T','M','A','P',1,(byte)kind}).put(hex(handle,16)).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).putShort((short)revision).putShort((short)data.length).put(digest).put(c,7,16).put(binding).array();
  return ByteBuffer.allocate(122).put(body).put(keys.maintenanceMac(handle,body)).array();
 }
 @Transactional public Command readAuthorization(UUID id,String handle,String context,String actor,String terminal,boolean admin){
  counter(terminal);wallets.scope(handle,actor,admin);active(handle);return new Command(HexFormat.of().formatHex(authorization(id,handle,5,new byte[0],context,terminal)),"");
 }
 public static byte[] command(TravelService.Intent o){
  var price=o.pricing();if(!o.kind().equals("RENEW")||o.allowWallet()==o.feeConfirmed()||!o.scheduled()||price==null)throw fail();
  var b=ByteBuffer.allocate(o.requestedStart()==null?36:40).putLong(o.id().getMostSignificantBits()).putLong(o.id().getLeastSignificantBits()).putShort((short)o.expectedCounter()).put((byte)o.route());putDate(b,o.date());b.put((byte)(o.allowWallet()?1:0));if(o.requestedStart()!=null)putDate(b,o.requestedStart());b.putInt(price.version()).putInt(price.basePrice());for(int discount:price.discounts())b.put((byte)discount);return b.array();
 }
 private static void putDate(ByteBuffer b,LocalDate date){b.putShort((short)date.getYear()).put((byte)date.getMonthValue()).put((byte)date.getDayOfMonth());}
 private void mode(UUID id){if(!"COUNTER".equals(db.queryForObject("SELECT authorization_mode FROM travel_intents WHERE id=? FOR UPDATE",String.class,id.toString())))throw fail();}
 @Transactional public Command authorize(UUID id,String context,String actor,String terminal,boolean admin){
  counter(terminal);var o=travel.owned(id,actor,terminal,admin);mode(id);active(o.cardHandle());if(!Set.of("PENDING","UNKNOWN").contains(o.status()))throw fail();
  byte[] data=command(o),payload=authorization(id,o.cardHandle(),6,data,context,terminal);db.update("UPDATE travel_intents SET authorization_body=? WHERE id=?",storage.writeBytes("travel_intents",id.toString(),"authorization_body",Arrays.copyOf(payload,106)),id.toString());return new Command(HexFormat.of().formatHex(payload),HexFormat.of().formatHex(data));
 }
 private static LocalDate date(ByteBuffer b){int y=b.getShort()&65535,m=b.get()&255,d=b.get()&255;return y==0&&m==0&&d==0?null:LocalDate.of(y,m,d);}
 private static TravelService.Receipt receipt(byte[] raw,String handle){
  try{
   var b=ByteBuffer.wrap(raw);UUID id=new UUID(b.getLong(),b.getLong());int counter=b.getShort()&65535,kind=b.get()&255,route=b.get()&255,station=b.get()&255;LocalDate day=date(b);int allow=b.get()&255;long charge=b.getInt()&0xffffffffL,before=b.getInt()&0xffffffffL,after=b.getInt()&0xffffffffL;int result=b.get()&255,reason=b.get()&255,scope=b.get()&255;LocalDate start=date(b),end=date(b);
   if(kind!=3||allow>1||station!=0||result<1||result>2||reason>7)throw fail();int count=b.get()&255;if(count>8)throw fail();var passes=new ArrayList<TravelPolicy.Pass>();for(int i=0;i<count;i++)passes.add(new TravelPolicy.Pass(b.get()&255,date(b),date(b)));
   LocalDate requested=b.remaining()==17?date(b):null;if(b.remaining()!=13)throw fail();int version=b.getInt(),base=b.getInt();var discounts=new ArrayList<Integer>();for(int i=0;i<4;i++)discounts.add(b.get()&255);int priority=b.get()&255;if(priority>3||version<1||base<1||base>10000000||discounts.stream().anyMatch(d->d>100))throw fail();var price=new PricingService.Quote(version,base,List.copyOf(discounts),priority,PricingService.payable(base,discounts.get(priority)));
   String[] reasons={"OK","INSUFFICIENT","NO_PASS","EXPIRED","WRONG_ROUTE","NOT_YET_VALID","SCOPE_CHANGE_ACTIVE","SCHEDULE_FULL"};return new TravelService.Receipt(id,handle,counter,"RENEW",route,station,day,allow==1,charge,before,after,result==1?"SUCCESS":"REJECTED",reasons[reason],scope,start,end,List.copyOf(passes),requested,price);
  }catch(IllegalArgumentException|BufferUnderflowException|java.time.DateTimeException e){throw fail();}
 }
 @Transactional public TravelService.Intent confirm(UUID id,String proofHex,String actor,String terminal,boolean admin){
  counter(terminal);var o=travel.owned(id,actor,terminal,admin);mode(id);if(proofHex==null||proofHex.length()%2!=0||!proofHex.matches("[a-fA-F0-9]{166,346}"))throw fail();byte[] proof=HexFormat.of().parseHex(proofHex);int size=proof[0]&255;if(size<50||size>139||proof.length!=size+33)throw fail();
  byte[] body=db.queryForObject("SELECT authorization_body FROM travel_intents WHERE id=?",(rs,n)->storage.readBytes("travel_intents",id.toString(),"authorization_body",rs.getBytes(1)),id.toString());if(body==null||body.length!=106||body[5]!=6||!MessageDigest.isEqual(keys.maintenanceMac(o.cardHandle(),body),Arrays.copyOfRange(proof,size+1,size+17)))throw fail();
  byte[] message=ByteBuffer.allocate(112+size).put(new byte[]{'T','P','V','R',1}).put(body).put((byte)size).put(proof,1,size).array();if(!MessageDigest.isEqual(keys.counterTravelProofMac(o.cardHandle(),message),Arrays.copyOfRange(proof,size+17,proof.length)))throw fail();
  var confirmed=travel.confirmCounter(id,receipt(Arrays.copyOfRange(proof,1,size+1),o.cardHandle()),actor,terminal,admin);db.update("UPDATE travel_intents SET card_proof=? WHERE id=?",storage.writeBytes("travel_intents",id.toString(),"card_proof",proof),id.toString());return confirmed;
 }
}
