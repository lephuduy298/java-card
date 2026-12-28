import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.util.*;
import com.fasterxml.jackson.databind.JsonNode;
import vn.transport.backend.wallet.AesCmac;
import vn.transport.desktop.persistence.IssuanceJournal;

/** Actual bridge and applet source; HTTP issuer fixture independently verifies every card proof. */
public final class CounterPassEndToEnd extends CounterAdminEndToEnd {
 final Map<UUID,Map<String,Object>> actions=new HashMap<>(),intents=new HashMap<>();
 final LocalDate today=LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
 @Override Map<String,Object> action(UUID id){return actions.getOrDefault(id,super.action(id));}
 @Override boolean isTravelEndpoint(String path){return path.endsWith("/pricing")||path.contains("/travel-intents")||path.contains("/pass-read-authorizations/");}
 @Override void discardFixture(UUID id){intents.remove(id);}
 byte[] auth(UUID id,int kind,byte[] data,JsonNode request)throws Exception{
  check(!request.has("pin")&&!request.has("newPin"),"No PIN in scoped backend call");byte[] context=HexFormat.of().parseHex(request.path("contextHex").asText());
  byte[] digest=new byte[32];System.arraycopy(AesCmac.compute(key,ByteBuffer.allocate(data.length+8).put(new byte[]{'T','M','A','D',1,(byte)kind}).putShort((short)data.length).put(data).array()),0,digest,0,16);
  byte[] body=ByteBuffer.allocate(106).put(new byte[]{'T','M','A','P',1,(byte)kind}).put(HexFormat.of().parseHex(HANDLE)).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).put(context,2,2).putShort((short)data.length).put(digest).put(context,7,16).put(Arrays.copyOf(sha(TERMINAL.getBytes(StandardCharsets.US_ASCII)),16)).array();authorizations.put(id,body);
  return ByteBuffer.allocate(122).put(body).put(AesCmac.compute(key,body)).array();
 }
 static void date(ByteBuffer b,LocalDate day){b.putShort((short)day.getYear()).put((byte)day.getMonthValue()).put((byte)day.getDayOfMonth());}
 static String date(ByteBuffer b){int y=b.getShort()&65535,m=b.get()&255,d=b.get()&255;return y==0?null:LocalDate.of(y,m,d).toString();}
 @Override Object travelEndpoint(String path,String method,JsonNode body)throws Exception{
  if(path.endsWith("/pricing"))return Map.of("version",1,"passPrices",List.of(200000,300000,450000),"tripPrices",List.of(8000,15000),"passDiscounts",List.of(0,60,40,80),"tripDiscounts",List.of(0,60,40,80));
  UUID id=path.contains("/pass-read-authorizations/")?UUID.fromString(path.substring(path.lastIndexOf('/')+1)):path.endsWith("/counter")?UUID.fromString(body.path("id").asText()):UUID.fromString(path.split("/")[5]);
  if(path.contains("/pass-read-authorizations/"))return Map.of("authorizationHex",HexFormat.of().formatHex(auth(id,5,new byte[0],body)),"commandHex","");
  if(path.endsWith("/counter")){check(body.path("allowWallet").asBoolean()!=body.path("feeConfirmed").asBoolean(),"Explicit wallet or collected cash");var intent=json.convertValue(body,new com.fasterxml.jackson.core.type.TypeReference<HashMap<String,Object>>(){});intent.put("createdBy","staff");intent.put("terminalId",TERMINAL);intent.put("status","PENDING");intent.put("fee",body.path("pricing").path("payable").asInt());return intents.computeIfAbsent(id,k->intent);}
  var intent=intents.get(id);if(intent==null)return null;
  if(path.endsWith("/authorize")){
   var i=json.valueToTree(intent);var price=i.path("pricing");var command=ByteBuffer.allocate(40).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).putShort((short)i.path("expectedCounter").asInt()).put((byte)i.path("route").asInt());date(command,LocalDate.parse(i.path("date").asText()));command.put((byte)(i.path("allowWallet").asBoolean()?1:0));date(command,LocalDate.parse(i.path("requestedStart").asText()));command.putInt(price.path("version").asInt()).putInt(price.path("basePrice").asInt());for(var discount:price.path("discounts"))command.put((byte)discount.asInt());byte[] data=command.array();return Map.of("authorizationHex",HexFormat.of().formatHex(auth(id,6,data,body)),"commandHex",HexFormat.of().formatHex(data));
  }
  if(path.endsWith("/counter-confirm")){
   byte[] proof=HexFormat.of().parseHex(body.path("proofHex").asText()),authorization=authorizations.get(id);int size=proof[0]&255;check(proof.length==size+33,"Proof framing");check(MessageDigest.isEqual(AesCmac.compute(key,authorization),Arrays.copyOfRange(proof,size+1,size+17)),"Exact authorization binding");byte[] message=ByteBuffer.allocate(112+size).put(new byte[]{'T','P','V','R',1}).put(authorization).put((byte)size).put(proof,1,size).array();check(MessageDigest.isEqual(AesCmac.compute(key,message),Arrays.copyOfRange(proof,size+17,proof.length)),"Authenticated debit proof");
   var b=ByteBuffer.wrap(proof,1,size);check(id.equals(new UUID(b.getLong(),b.getLong())),"Same UUID");intent.put("counter",b.getShort()&65535);check((b.get()&255)==3,"Monthly purchase");b.get();b.get();date(b);check((b.get()==1)==Boolean.TRUE.equals(intent.get("allowWallet")),"Exact authorized payment mode on card");intent.put("charge",b.getInt());b.getInt();intent.put("balanceAfter",b.getInt());String result=b.get()==1?"SUCCESS":"REJECTED";int reason=b.get()&255;intent.put("result",result);intent.put("reason",reason==0?"OK":reason==1?"INSUFFICIENT":"SCHEDULE_FULL");intent.put("passScope",b.get()&255);intent.put("passStart",date(b));intent.put("passEnd",date(b));int count=b.get()&255;var periods=new ArrayList<Map<String,Object>>();for(int n=0;n<count;n++)periods.add(Map.of("scope",b.get()&255,"start",date(b),"end",date(b)));intent.put("passes",periods);if(!intent.get("status").equals(result))commits++;intent.put("status",result);return intent;
  }
  return intent;
 }
 JsonNode preview()throws Exception{UUID id=UUID.randomUUID();kinds.put(id,"READ_PASS");var r=send(id,"PREVIEW");check(r.statusCode()==200,r.body());return json.readTree(r.body());}
 UUID purchase(JsonNode preview,int scope){return purchase(preview,scope,false);}
 UUID purchase(JsonNode preview,int scope,boolean cash){UUID id=UUID.randomUUID();kinds.put(id,"PASS");LocalDate start=today;for(var p:preview.path("passes"))if((p.path("scope").asInt()&scope)!=0){LocalDate end=LocalDate.parse(p.path("end").asText());if(!end.isBefore(start))start=end.plusDays(1);}actions.put(id,Map.of("kind","PASS","scope",scope,"start",start.toString(),"feeConfirmed",cash,"expectedFee",preview.path("quotes").get(scope-1).path("payable").asInt()));return id;}
 void fund()throws Exception{card.connect("isolated-source");byte[] c=HexFormat.of().parseHex(card.counterCreditContext().contextHex());var b=ByteBuffer.wrap(c);b.position(2);short counter=b.getShort();int balance=b.getInt();byte[] nonce=new byte[16];b.get(nonce);UUID id=UUID.randomUUID();byte[] auth=ByteBuffer.allocate(80).put(new byte[]{'T','P','U','P',1,1}).put(HexFormat.of().parseHex(HANDLE)).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).putShort(counter).putInt(balance).putInt(1000000).put(nonce).put(new byte[16]).array();card.counterCredit(HexFormat.of().formatHex(ByteBuffer.allocate(96).put(auth).put(AesCmac.compute(key,auth)).array()));card.disconnect();}
 @Override void run()throws Exception{
  start();try{
   fund();var p=preview();check(p.path("balance").asInt()==1000000&&pinVerifications==0,"Read wallet without PIN");UUID failed=purchase(p,1);denyAuthorization=true;var refusal=send(failed,"SUBMIT",p.path("previewId").asText());check(refusal.statusCode()==409&&!intents.containsKey(failed)&&cardWrites==0,"Prewrite failure is discarded with no card mutation");try(var journal=new IssuanceJournal(dir.resolve("journal.sqlite"))){check(journal.pending()==null,"Failed draft does not occupy the shared slot");}denyAuthorization=false;
   p=preview();UUID id=purchase(p,1);check(!id.equals(failed),"New attempt has fresh UUID");var r=send(id,"SUBMIT",p.path("previewId").asText());check(r.statusCode()==200,r.body());check(cardWrites==1&&commits==1&&pinVerifications==0,"One signed debit, no PIN");check(json.readTree(r.body()).path("balanceAfter").asInt()==800000,"Wallet debit");
   p=preview();id=purchase(p,1);check(actions.get(id).get("start").equals(today.plusDays(30).toString()),"Next period automatically follows current pass");loseCardReply=true;r=send(id,"SUBMIT",p.path("previewId").asText());check(r.statusCode()==409,r.body());int writes=cardWrites;r=send(id,"RECOVER");check(r.statusCode()==200,r.body());check(cardWrites==writes&&commits==2,"Lost card reply recovers proof without buying again");
   p=preview();id=purchase(p,1);loseAck=true;r=send(id,"SUBMIT",p.path("previewId").asText());check(r.statusCode()==409,r.body());writes=cardWrites;readers=false;r=send(id,"RECOVER");check(r.statusCode()==200,r.body());check(cardWrites==writes&&commits==3,"Lost ACK recovers from durable outbox without reader");readers=true;
   p=preview();id=purchase(p,3);r=send(id,"SUBMIT",p.path("previewId").asText());check(r.statusCode()==200,r.body());var result=json.readTree(r.body());check(result.path("message").asText().equals("Số dư không đủ")&&result.path("balanceAfter").asInt()==400000,"Insufficient does not debit");writes=cardWrites;
   p=preview();id=purchase(p,3,true);r=send(id,"SUBMIT",p.path("previewId").asText());check(r.statusCode()==200,r.body());check(json.readTree(r.body()).path("balanceAfter").asInt()==400000&&((Number)intents.get(id).get("charge")).intValue()==0,"Collected cash issues pass without wallet debit");
   p=preview();id=purchase(p,3,true);loseAck=true;r=send(id,"SUBMIT",p.path("previewId").asText());check(r.statusCode()==409,r.body());writes=cardWrites;readers=false;r=send(id,"RECOVER");check(r.statusCode()==200,r.body());check(cardWrites==writes&&json.readTree(r.body()).path("balanceAfter").asInt()==400000,"Cash ACK recovery cannot debit or issue twice");readers=true;
   p=preview();id=purchase(p,2,true);cashUnsupported=true;r=send(id,"SUBMIT",p.path("previewId").asText());check(r.statusCode()==409&&!intents.containsKey(id)&&cardWrites==writes,"Wallet-only CAP rejects cash before creating an intent");cashUnsupported=false;
   p=preview();id=purchase(p,2);oldApplet=true;r=send(id,"SUBMIT",p.path("previewId").asText());check(r.statusCode()==409&&!intents.containsKey(id)&&cardWrites==writes,"Old CAP rejected before intent or debit");oldApplet=false;denyGrant=true;r=send(id,"SUBMIT",p.path("previewId").asText());check(r.statusCode()==409&&cardWrites==writes,"Denied grant cannot debit");
   try(var journal=new IssuanceJournal(dir.resolve("journal.sqlite"))){check(journal.pending()==null,"Final journal cleared");}check(pinVerifications==0,"Entire web pass flow sends zero VERIFY_PIN");
   System.out.println("PASS: web pass preview/purchase/automatic renewal on actual applet source, wallet and collected cash, zero PIN commands, signed proof verification, insufficient balance, lost card reply and ACK without replay, old CAP and denied grant fail closed.");
  }finally{bridge.close();server.stop(0);card.disconnect();}
 }
 public static void main(String[] args)throws Exception{new CounterPassEndToEnd().run();}
}
