import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import javax.smartcardio.CommandAPDU;
import javax.smartcardio.ResponseAPDU;
import com.fasterxml.jackson.databind.*;
import org.springframework.boot.SpringApplication;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import vn.transport.backend.TransportBackendApplication;
import vn.transport.backend.identity.UserStore;
import vn.transport.backend.issuance.TerminalBootstrap;
import vn.transport.desktop.application.*;
import vn.transport.desktop.bridge.LocalCardBridge;
import vn.transport.desktop.card.client.*;
import vn.transport.desktop.card.transport.*;
import vn.transport.desktop.persistence.IssuanceJournal;
import apdu4j.core.*;
import pro.javacard.capfile.*;
import pro.javacard.gp.*;
import pro.javacard.gp.keys.PlaintextKeys;

/** Isolated runnable demo: real native JCIDE CAP, encrypted new DB, real HTTP/UI. */
public final class EncryptedDemoRuntime {
 static String BASE="http://127.0.0.1:18195",BRIDGE="http://127.0.0.1:18767",READER="JCIDE encrypted demo (isolated TCP)";
 static final String TERMINAL="CRYPTO-DEMO-COUNTER";
 static boolean adminDeployment;static int backendPort=18195,bridgePort=18767,nativePort=19125,mysqlPort=3312;static String schema="transport_crypto_demo",databaseUser="crypto_demo";
 static final ObjectMapper JSON=new ObjectMapper().findAndRegisterModules();
 static Path dir;static String password;static String terminalKey;static boolean continueUserFlow;
 static void check(boolean value,String message){if(!value)throw new IllegalStateException(message);}
 @org.springframework.context.annotation.Configuration
 static class StaticAssets {
  @org.springframework.context.annotation.Bean @org.springframework.core.annotation.Order(-100)
  org.springframework.security.web.SecurityFilterChain assets(org.springframework.security.config.annotation.web.builders.HttpSecurity http)throws Exception{
   return http.securityMatcher("/","/index.html","/*.js","/*.css","/favicon.ico").authorizeHttpRequests(r->r.anyRequest().permitAll()).build();
  }
 }
 static final class NativeTransport implements CardTransport {
  final NativeJcvmT0 wire;boolean connected;int verifies,writes;
  NativeTransport(NativeJcvmT0 wire){this.wire=wire;}
  public List<String> readers(){return List.of(READER);}
  public void connect(String reader)throws CardError{if(!READER.equals(reader))throw new CardError(CardError.Kind.NO_READER,"Chọn đúng thẻ demo riêng.");connected=true;}
  public void disconnect(){connected=false;}
  public synchronized ResponseAPDU transmit(CommandAPDU command)throws CardError{
   if(!connected)throw new CardError(CardError.Kind.CONNECTION,"Thẻ demo chưa kết nối.");
   try{ResponseAPDU reply=wire.transmit(PcscCommands.adapt(command,"T=0"));if(command.getINS()==0x20)verifies++;if(Set.of(0x40,0x81,0x8F,0x7E,0x89,0x8A,0x8C,0x51).contains(command.getINS())&&reply.getSW()==0x9000)writes++;return reply;}
   catch(Exception error){throw new CardError(CardError.Kind.CONNECTION,"Mất kết nối VM JCIDE demo riêng.");}
  }
 }
 static void load(NativeJcvmT0 wire)throws Exception{
  var cap=CAPFile.fromFile(Path.of("card-applet/bin/vn/transport/card/javacard/card.cap"));var pkg=new AID("F05452414E01");var aid=new AID("F05452414E0101");
  check(cap.getPackageAID().equals(pkg)&&cap.getAppletAIDs().equals(List.of(aid)),"Unexpected production CAP");
  var channel=new APDUBIBO(new BIBO(){public byte[] transceive(byte[] command){try{return wire.transmit(new CommandAPDU(command)).getBytes();}catch(Exception error){throw new BIBOException("Isolated demo TCP",error);}}public void close(){}});
  var gp=GPSession.connect(channel,new AID("A000000003000000"));gp.openSecureChannel(PlaintextKeys.defaultKey(),null,null,EnumSet.of(GPSession.APDUMode.MAC));
  boolean exists=gp.getRegistry().allAIDs().contains(aid);Path digestFile=dir.resolve("cap-sha256.txt");String digest=HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(Path.of("card-applet/bin/vn/transport/card/javacard/card.cap"))));
  if(continueUserFlow){check(exists&&Files.readString(digestFile).trim().equals(digest),"Continue only the same owned demo CAP");}
  else{check(!exists,"Demo VM must be blank; no existing card was overwritten");Files.writeString(digestFile,digest);gp.loadCapFile(cap,null,null);gp.installAndMakeSelectable(pkg,aid,aid,Set.of(),null);}
 }
 static final class Actor {
  final HttpClient http=HttpClient.newBuilder().cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ORIGINAL_SERVER)).build();String csrf;
  Actor(String user)throws Exception{csrf=get("/api/v1/auth/csrf").path("token").asText();call("POST","/api/v1/auth/login",Map.of("username",user,"password",password),200);csrf=get("/api/v1/auth/csrf").path("token").asText();}
  JsonNode get(String path)throws Exception{return call("GET",path,null,200);}
  JsonNode call(String method,String path,Object body,int expected)throws Exception{
   var request=HttpRequest.newBuilder(URI.create(BASE+path)).timeout(Duration.ofSeconds(65)).header("Content-Type","application/json");if(!method.equals("GET"))request.header("X-CSRF-TOKEN",csrf);
   request.method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofByteArray(JSON.writeValueAsBytes(body)));var response=http.send(request.build(),HttpResponse.BodyHandlers.ofString());
   check(response.statusCode()==expected,"HTTP "+path+" expected "+expected+", got "+response.statusCode()+" "+response.body());return response.body().isEmpty()?JSON.createObjectNode():JSON.readTree(response.body());
  }
 }
 static JsonNode action(Actor admin,UUID id,String handle,String kind,String pin,String next)throws Exception{
  var grant=admin.call("POST","/api/v1/bridge/action-grants",Map.of("requestId",id,"terminalId",TERMINAL,"cardHandle",handle,"action",Map.of("kind",kind)),200);
  var body=new HashMap<String,Object>(Map.of("requestId",id,"grant",grant.path("token").asText(),"reader",READER,"cardHandle",handle,"mode","SUBMIT"));if(pin!=null)body.put("pin",pin);if(next!=null)body.put("newPin",next);
  var request=HttpRequest.newBuilder(URI.create(BRIDGE+"/bridge/card-action")).header("Origin",BASE).header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofByteArray(JSON.writeValueAsBytes(body))).build();var response=HttpClient.newHttpClient().send(request,HttpResponse.BodyHandlers.ofString());check(response.statusCode()==200,"Bridge "+kind+": "+response.body());return JSON.readTree(response.body());
 }
 static Map<String,Object> purchase(JsonNode shop,int scope){var product=shop.path("products").get(scope-1);return Map.of("id",UUID.randomUUID(),"previewId",shop.path("previewId").asText(),"scope",scope,"start",product.path("start").asText(),"expectedFee",product.path("fee").asLong());}
 static void encrypted(JdbcTemplate db,String handle){
  Map<String,List<String>> tables=Map.of("card_issuances",List.of("full_name","birth_date","priority_code","card_code_value"),"card_profiles",List.of("full_name","birth_date","priority_code","phone_number"),"card_wallets",List.of("balance","pass_scope","pass_start","pass_end","pass_bookings"),"top_up_intents",List.of("amount","balance_before","balance_after"),"travel_intents",List.of("fee","balance_before","balance_after","charge","pass_bookings"),"customer_card_requests",List.of("payload","result"));
  for(var entry:tables.entrySet())for(var row:db.queryForList("SELECT * FROM "+entry.getKey()+" WHERE card_handle=?",handle))for(String column:entry.getValue())if(row.get(column)!=null)check(row.get(column).toString().startsWith("tdb1:"),"Plaintext at "+entry.getKey()+"."+column);
  byte[] photo=db.queryForObject("SELECT content FROM card_photos WHERE card_handle=?",byte[].class,handle);check(photo!=null&&photo.length>4&&photo[0]=='T'&&photo[1]=='D'&&photo[2]=='B'&&photo[3]=='C',"Photo must be encrypted in DB");
 }
 static void acceptance(org.springframework.context.ConfigurableApplicationContext context,CardClient card,NativeTransport transport)throws Exception{
  var db=context.getBean(JdbcTemplate.class);check(schema.equals(db.queryForObject("SELECT DATABASE()",String.class))&&mysqlPort==db.queryForObject("SELECT @@port",Integer.class),"Explicit deployment database only");check(db.queryForObject("SELECT COUNT(*) FROM card_issuances",Integer.class)==(continueUserFlow?1:0),"Refuse to overwrite unexpected demo card data");
  var users=context.getBean(UserStore.class);String hash=context.getBean(PasswordEncoder.class).encode(password);long userId=0;
  for(String login:List.of("demo_admin","demo_user","demo_other")){long id;if(continueUserFlow)id=db.queryForObject("SELECT id FROM users WHERE username=?",Long.class,users.loginToken(login));else{id=users.create(login,"Encrypted JCIDE demo",hash,null,false);db.update("INSERT INTO user_roles(user_id,role_name) VALUES(?,?)",id,login.equals("demo_admin")?"ADMIN":"USER");}if(login.equals("demo_user"))userId=id;}
  for(var entry:Map.of(TERMINAL,"QUAY_DICH_VU","CRYPTO-DEMO-BUS","TRAM_XE_BUYT","CRYPTO-DEMO-METRO","TRAM_TAU_DIEN").entrySet()){
   if(!continueUserFlow)db.update("INSERT INTO terminals(terminal_id,name,role,key_hash) VALUES(?,?,?,?)",entry.getKey(),"Encrypted JCIDE demo",entry.getValue(),TerminalBootstrap.hash(terminalKey));else check(TerminalBootstrap.hash(terminalKey).equals(db.queryForObject("SELECT key_hash FROM terminals WHERE terminal_id=?",String.class,entry.getKey())),"Existing demo credential mismatch");Files.writeString(dir.resolve(entry.getKey()+".properties"),"terminal.id="+entry.getKey()+"\nterminal.key="+terminalKey+"\n");
  }
  Actor admin=new Actor("demo_admin");CardClient.StorageFeature feature=card.encryptedStorage().orElseThrow();check(feature.ready()==continueUserFlow,"Expected owned native card lifecycle");
  var api=new BackendClient(BASE,dir.resolve(TERMINAL+".properties"));api.login("demo_admin",password.toCharArray());Issuance issuance;
  if(continueUserFlow){String id=db.queryForObject("SELECT id FROM card_issuances",String.class);issuance=api.previewIssuance(UUID.fromString(id));check(card.identity().cardHandle().equals(issuance.cardHandle()),"Owned native card/DB identity must agree");}
  else{var prepared=admin.call("POST","/api/v1/issuance-requests",Map.of("clientRequestId",UUID.randomUUID(),"fullName","Chủ thẻ demo mã hóa","birthDate","2000-01-01","priorityCode",0,"phoneNumber","0912345678","createAccount",false),200);
   try(var journal=new IssuanceJournal(dir.resolve("issuance.sqlite"))){issuance=new IssuanceService(card,api,journal).issueRequest(UUID.fromString(prepared.path("id").asText()),"111111".toCharArray());}action(admin,UUID.randomUUID(),issuance.cardHandle(),"PIN","111111","123456");}
  String handle=issuance.cardHandle();if(!continueUserFlow)db.update("INSERT INTO user_cards(user_id,card_handle,linked_by) VALUES(?,?,?)",userId,handle,users.loginToken("demo_admin"));card.disconnect();
  Actor alice=new Actor("demo_user"),other=new Actor("demo_other");String root="/api/v1/customer/";int verifies=transport.verifies;
  if(!continueUserFlow){check(alice.get(root+"shop").path("balance").asLong()==0,"Issued wallet zero");
  UUID credit=UUID.randomUUID();var request=Map.of("id",credit,"amount",500000);JsonNode result=alice.call("POST",root+"top-ups",request,200);check(result.path("balanceAfter").asLong()==500000,"Native credit500000");int writes=transport.writes;alice.call("POST",root+"top-ups",request,200);check(transport.writes==writes,"Repeated UUID did not write again");alice.call("POST",root+"top-ups",Map.of("id",credit,"amount",200000),409);other.call("POST",root+"top-ups",request,409);
  result=alice.call("POST",root+"pass-purchases",purchase(alice.get(root+"shop"),1),200);check(result.path("balanceAfter").asLong()==300000,"Native wallet pass200000");
  result=alice.call("POST",root+"pass-purchases",purchase(alice.get(root+"shop"),3),200);check(result.path("status").asText().equals("REJECTED")&&result.path("balanceAfter").asLong()==300000,"Insufficient purchase did not debit");
  alice.call("POST",root+"top-ups",Map.of("id",UUID.randomUUID(),"amount",100000),200);result=alice.call("POST",root+"pass-purchases",purchase(alice.get(root+"shop"),1),200);check(result.path("balanceAfter").asLong()==200000,"Second pass and credit totals");check(alice.get(root+"transactions").path("total").asInt()==5,"Five unique USER transactions");check(transport.verifies==verifies,"USER purchase uses scoped grants, no PIN");}
  else{check(alice.get(root+"transactions").path("total").asInt()==5&&alice.get(root+"shop").path("balance").asLong()==200000,"Continue only after exactly five completed USER requests and balance200000");check(db.queryForObject("SELECT COUNT(*) FROM travel_intents WHERE kind='TRIP'",Integer.class)==0,"Do not repeat completed station trips");}
  card.connect(READER);var day=LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
  var busApi=new BackendClient(BASE,dir.resolve("CRYPTO-DEMO-BUS.properties"));busApi.login("demo_admin",password.toCharArray());var metroApi=new BackendClient(BASE,dir.resolve("CRYPTO-DEMO-METRO.properties"));metroApi.login("demo_admin",password.toCharArray());
  try(var journal=new IssuanceJournal(dir.resolve("station.sqlite"))){var bus=new TravelService(card,busApi,journal);var metro=new TravelService(card,metroApi,journal);check(bus.submitTrip(handle,1,1,day,false).charge()==0,"Pass covers bus");check(metro.submitTrip(handle,2,1,day,false).status().equals("REJECTED"),"Wrong-route without wallet rejected");for(int i=0;i<3;i++)check(metro.submitTrip(handle,2,1,day,true).balanceAfter()==185000-i*15000,"Metro fee15000");}card.disconnect();check(transport.verifies==verifies,"Stations use no PIN");
  UUID profile=UUID.randomUUID();admin.call("POST","/api/v1/card-operations/counter",Map.of("id",profile,"cardHandle",handle,"kind","PROFILE","expectedRevision",2,"fullName","Hồ sơ mã hóa đã sửa","birthDate","2001-02-03","priorityCode",0),200);action(admin,profile,handle,"PROFILE",null,null);
  var image=new java.awt.image.BufferedImage(8,8,java.awt.image.BufferedImage.TYPE_INT_RGB);var bytes=new java.io.ByteArrayOutputStream();javax.imageio.ImageIO.write(image,"jpg",bytes);UUID photo=UUID.randomUUID();admin.call("POST","/api/v1/card-photo-requests/counter",Map.of("id",photo,"cardHandle",handle,"expectedRevision",3,"photoBase64",Base64.getEncoder().encodeToString(bytes.toByteArray())),200);action(admin,photo,handle,"PHOTO",null,null);check(transport.verifies==verifies,"Admin profile/photo use no PIN");
  action(admin,UUID.randomUUID(),handle,"PIN","123456","234567");card.connect(READER);try{card.verifyPin("123456".toCharArray());throw new IllegalStateException("Old PIN accepted");}catch(CardError expected){check(expected.kind()==CardError.Kind.WRONG_PIN,"Old PIN rejected");}card.disconnect();
  action(admin,UUID.randomUUID(),handle,"RESET_PIN",null,null);card.connect(READER);check(card.maintenanceContext().pinChangeRequired(),"Reset requires PIN change");card.disconnect();action(admin,UUID.randomUUID(),handle,"PIN","111111","654321");
  byte[] preparedPhoto=context.getBean(vn.transport.backend.security.storage.StoredFields.class).readBytes("card_photos",handle,"content",db.queryForObject("SELECT content FROM card_photos WHERE card_handle=?",byte[].class,handle));
  card.connect(READER);card.verifyPin("654321".toCharArray());check(card.wallet().balance()==155000,"Final native balance155000");check(card.readProfile().name().equals("Hồ sơ mã hóa đã sửa"),"Profile native readback");check("0912345678".equals(card.readProfile().phoneNumber()),"Phone native readback");check(Arrays.equals(card.readPhoto(),preparedPhoto),"Exact prepared native photo readback");Arrays.fill(preparedPhoto,(byte)0);card.disconnect();encrypted(db,handle);
  var report=admin.get("/api/v1/reports/summary");check(report.path("topUpTotal").asLong()==600000&&report.path("passFeeTotal").asLong()==400000&&report.path("tripFareTotal").asLong()==45000,"Independent report totals");alice.call("GET","/api/v1/admin/users",null,403);
  var browser=new ProcessBuilder("node","node_modules/@playwright/test/cli.js","test","e2e/encrypted-smoke.spec.ts","--reporter=list").directory(Path.of("admin-web").toFile()).inheritIO();browser.environment().putAll(Map.of("E2E_BASE_URL",BASE,"E2E_CRYPTO_ADMIN","demo_admin","E2E_CRYPTO_USER","demo_user","E2E_CRYPTO_PASSWORD",password,"E2E_CRYPTO_CARD_CODE",issuance.cardCode()));var process=browser.start();check(process.waitFor(120,java.util.concurrent.TimeUnit.SECONDS)&&process.exitValue()==0,"Browser ADMIN/USER acceptance");
  Map<String,Object> resultInfo=new LinkedHashMap<>();resultInfo.put("status","PASS");resultInfo.put("time",Instant.now().toString());resultInfo.put("backend",BASE);resultInfo.put("bridge",BRIDGE);resultInfo.put("database",schema);resultInfo.put("mysqlPort",mysqlPort);resultInfo.put("nativePort",nativePort);resultInfo.put("cardHandle",handle);resultInfo.put("cardCode",issuance.cardCode());resultInfo.put("balance",155000);resultInfo.put("nativeWrites",transport.writes);resultInfo.put("capSha256",HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(Path.of("card-applet/bin/vn/transport/card/javacard/card.cap")))));JSON.writerWithDefaultPrettyPrinter().writeValue(dir.resolve("acceptance.json").toFile(),resultInfo);
  System.out.println("PASS DEMO ACCEPTANCE: real native JCIDE CAP -> bridge/API -> encrypted "+schema+":"+mysqlPort+" -> browser ADMIN/USER; profile/phone/photo/PIN/reset/credit/pass/stations/reports/ownership/UUID; final balance155000. Services remain running; original JCIDE unchanged.");
 }
 public static void main(String[] args)throws Exception{
  check(args.length==1||(args.length==2&&args[1].equals("--continue-after-user-flow")),"Explicit demo config path required");continueUserFlow=args.length==2;Path config=Path.of(args[0]).toAbsolutePath();dir=config.getParent();Properties p=new Properties();try(var reader=Files.newBufferedReader(config)){p.load(reader);}password=p.getProperty("demo.password");terminalKey=p.getProperty("terminal.key");
  adminDeployment="transport_admin".equals(p.getProperty("deployment"));
  if(adminDeployment){check(!continueUserFlow,"Admin acceptance starts on a fresh owned VM and empty DB");backendPort=8080;bridgePort=18768;nativePort=19225;mysqlPort=3306;schema="transport_admin";databaseUser="crypto_admin_demo";BASE="http://127.0.0.1:8080";BRIDGE="http://127.0.0.1:18768";READER="JCIDE transport_admin (isolated TCP)";}
  check(p.getProperty("db.url").startsWith("jdbc:mysql://127.0.0.1:"+mysqlPort+"/"+schema+"?"),"Explicit local database required");
  try(var wire=new NativeJcvmT0(nativePort)){
   load(wire);var transport=new NativeTransport(wire);var card=new CardClient(transport);card.connect(READER);
   try(var context=new SpringApplication(TransportBackendApplication.class,StaticAssets.class).run("--spring.profiles.active=encrypted","--app.storage.encrypted=true","--app.login.max-attempts=100","--server.address=127.0.0.1","--app.storage.key-file="+dir.resolve("database.keys"),"--spring.web.resources.static-locations="+dir.resolve("web").toUri(),"--spring.datasource.url="+p.getProperty("db.url"),"--spring.datasource.username="+databaseUser,"--spring.datasource.password="+p.getProperty("db.password"),"--app.bootstrap.enabled=false","--app.terminal.local-bootstrap=false","--server.port="+backendPort,"--server.servlet.session.cookie.name="+(adminDeployment?"TRANSPORT_ADMIN_ENCRYPTED":"TRANSPORT_CRYPTO_DEMO"),"--app.customer-card.backend-url="+BASE,"--app.customer-card.bridge-url="+BRIDGE,"--app.customer-card.bridge-origin="+BASE,"--app.top-up.key-file="+dir.resolve("authority.key"))){
    Path credential=dir.resolve(TERMINAL+".properties");if(!Files.exists(credential))Files.writeString(credential,"terminal.id="+TERMINAL+"\nterminal.key="+terminalKey+"\n");
    try(var bridge=new LocalCardBridge(bridgePort,BASE,credential,dir.resolve("bridge.sqlite"),card,Set.of(BASE,"http://localhost:"+backendPort))){
     Runtime.getRuntime().addShutdownHook(new Thread(()->{bridge.close();context.close();},"demo-shutdown"));acceptance(context,card,transport);new java.util.concurrent.CountDownLatch(1).await();
    }
   }
  }catch(Exception failure){Files.writeString(dir.resolve("failure.txt"),failure.getClass().getSimpleName()+": "+Objects.toString(failure.getMessage(),"Demo failed"));throw failure;}
 }
}
