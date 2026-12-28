import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import javax.smartcardio.*;
import com.fasterxml.jackson.databind.*;
import org.springframework.boot.SpringApplication;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import vn.transport.backend.TransportBackendApplication;
import vn.transport.backend.issuance.TerminalBootstrap;
import vn.transport.desktop.application.*;
import vn.transport.desktop.bridge.LocalCardBridge;
import vn.transport.desktop.card.client.*;
import vn.transport.desktop.card.transport.CardTransport;
import vn.transport.desktop.persistence.IssuanceJournal;

/** Real USER HTTP -> encrypted backend/MySQL -> loopback bridge -> real applet SOURCE under API doubles. */
public final class EncryptedCustomerEndToEnd {
    /** Serve the compiled UI only inside this harness; production backend stays API-only. */
    @org.springframework.context.annotation.Configuration
    static class StaticAssets {
        @org.springframework.context.annotation.Bean @org.springframework.core.annotation.Order(-100)
        org.springframework.security.web.SecurityFilterChain staticAssets(org.springframework.security.config.annotation.web.builders.HttpSecurity http)throws Exception{
            return http.securityMatcher("/","/index.html","/*.js","/*.css","/favicon.ico").authorizeHttpRequests(r->r.anyRequest().permitAll()).build();
        }
    }
    static final String BASE="http://127.0.0.1:18194",PASSWORD="Customer-e2e-password-2026",TERMINAL="CRYPTO-E2E-COUNTER",KEY="b".repeat(64);
    static final ObjectMapper JSON=new ObjectMapper().findAndRegisterModules();
    static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    static final class Actor {
        final HttpClient http=HttpClient.newBuilder().cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ORIGINAL_SERVER)).build();String csrf;
        Actor(String name)throws Exception{csrf=get("/api/v1/auth/csrf").path("token").asText();call("POST","/api/v1/auth/login",Map.of("username",name,"password",PASSWORD),200);csrf=get("/api/v1/auth/csrf").path("token").asText();}
        JsonNode get(String path)throws Exception{return call("GET",path,null,200);}
        JsonNode call(String method,String path,Object body,int expected)throws Exception{
            var request=HttpRequest.newBuilder(URI.create(BASE+path)).timeout(Duration.ofSeconds(65)).header("Content-Type","application/json");if(!method.equals("GET"))request.header("X-CSRF-TOKEN",csrf);
            request.method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body)));
            var reply=http.send(request.build(),HttpResponse.BodyHandlers.ofString());check(reply.statusCode()==expected,"Expected "+expected+" at "+path+", got "+reply.statusCode()+" "+reply.body());return reply.body().isEmpty()?JSON.createObjectNode():JSON.readTree(reply.body());
        }
    }
    static final class TrackedCard implements CardTransport {
        final IssuanceEndToEnd.SourceCard source=new IssuanceEndToEnd.SourceCard();boolean readers=true;int lose=-1,financialWrites;
        public List<String> readers(){return readers?source.readers():List.of();}
        public void connect(String reader){source.connect(reader);}public void disconnect(){source.disconnect();}
        public ResponseAPDU transmit(CommandAPDU command)throws CardError{
            var reply=source.transmit(command);if(Set.of(0x81,0x8F,0x7E,0x89,0x8A,0x8C).contains(command.getINS())&&reply.getSW()==0x9000){financialWrites++;if(command.getINS()==lose){lose=-1;throw new CardError(CardError.Kind.CONNECTION,"Isolated lost APDU response after commit");}}return reply;
        }
    }
    static Map<String,Object> purchase(JsonNode shop,int scope){var p=shop.path("products").get(scope-1);return Map.of("id",UUID.randomUUID(),"previewId",shop.path("previewId").asText(),"scope",scope,"start",p.path("start").asText(),"expectedFee",p.path("fee").asLong());}
    static void verifyEncryptedStorage(JdbcTemplate db,String handle){
        Map<String,List<String>> columns=Map.of(
            "card_issuances",List.of("full_name","birth_date","priority_code","card_code_value"),
            "card_profiles",List.of("full_name","birth_date","priority_code"),
            "card_wallets",List.of("balance","pass_scope","pass_start","pass_end","pass_bookings"),
            "top_up_intents",List.of("amount","balance_before","balance_after"),
            "travel_intents",List.of("balance_before","fee","balance_after","charge","pass_bookings"),
            "customer_card_requests",List.of("payload","result"));
        for(var table:columns.entrySet())for(var row:db.queryForList("SELECT * FROM "+table.getKey()+" WHERE card_handle=?",handle))
            for(String column:table.getValue()){Object value=row.get(column);if(value!=null)check(value.toString().startsWith("tdb1:"),table.getKey()+"."+column+" must be encrypted");}
        check(db.queryForObject("SELECT COUNT(*) FROM customer_card_requests WHERE card_handle=?",Integer.class,handle)==5,"Exactly five persisted immutable USER requests");
    }
    static void stationJourney(JdbcTemplate db,Path dir,TrackedCard tracked,CardClient card,String handle,String admin,List<String> terminals)throws Exception{
        var stationApis=new ArrayList<BackendClient>();
        for(String role:List.of("TRAM_XE_BUYT","TRAM_TAU_DIEN")){
            String id="CRYPTO-"+(role.equals("TRAM_XE_BUYT")?"BUS-":"METRO-")+UUID.randomUUID().toString().substring(0,8).toUpperCase(Locale.ROOT);
            db.update("INSERT INTO terminals(terminal_id,name,role,key_hash) VALUES(?,'Encrypted station test',?,?)",id,role,TerminalBootstrap.hash(KEY));terminals.add(id);
            Path credential=dir.resolve(id+".properties");Files.writeString(credential,"terminal.id="+id+"\nterminal.key="+KEY);
            var api=new BackendClient(BASE,credential);api.login(admin,PASSWORD.toCharArray());stationApis.add(api);
        }
        int verifies=tracked.source.verifications;card.connect("source-harness");var day=LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
        try(var journal=new IssuanceJournal(dir.resolve("station.sqlite"))){
            var bus=new TravelService(card,stationApis.get(0),journal);var metro=new TravelService(card,stationApis.get(1),journal);
            var covered=bus.submitTrip(handle,1,1,day,false);check(covered.charge()==0&&covered.balanceAfter()==200000,"BUS pass covers trip without wallet debit");
            var refused=metro.submitTrip(handle,2,1,day,false);check(refused.status().equals("REJECTED")&&refused.balanceAfter()==200000,"Metro refuses wrong-route pass without wallet consent");
            check(metro.submitTrip(handle,2,1,day,true).balanceAfter()==185000,"Explicit metro wallet fare is 15000");
            tracked.lose=0x7E;try{metro.submitTrip(handle,2,1,day,true);throw new AssertionError("Expected lost station APDU");}catch(CardError expected){check(journal.pending()!=null,"Unknown station receipt retained");}
            card.connect("source-harness");int writes=tracked.financialWrites;check(metro.recoverTrip().balanceAfter()==170000&&tracked.financialWrites==writes,"Station recovery reads receipt without another debit");
        }
        var proxy=IssuanceEndToEnd.lossyProxy(URI.create(BASE));
        try{
            String id=terminals.get(1);var api=new BackendClient("http://127.0.0.1:"+proxy.getAddress().getPort(),dir.resolve(id+".properties"));api.login(admin,PASSWORD.toCharArray());
            Path file=dir.resolve("station-http.sqlite");
            try(var journal=new IssuanceJournal(file)){
                try{new TravelService(card,api,journal).submitTrip(handle,2,1,day,true);throw new AssertionError("Expected lost HTTP ACK");}
                catch(BackendClient.Failure expected){check(journal.travel(journal.pending().requestId()).receipt()!=null,"Persist outbox before confirmation");}
            }
            int writes=tracked.financialWrites;card.disconnect();
            try(var journal=new IssuanceJournal(file)){check(new TravelService(card,api,journal).recoverTrip().balanceAfter()==155000&&journal.pending()==null,"Reopened journal recovers committed HTTP result without card");}
            check(tracked.financialWrites==writes,"HTTP recovery never sends another station write");
        }finally{proxy.stop(0);card.disconnect();}
        check(tracked.source.verifications==verifies,"Bus, metro and recovery never ask for PIN");
    }
    static JsonNode bridgeAction(Actor operator,UUID id,String handle,String kind,String mode,String pin,String newPin,int expected)throws Exception{
        var grant=operator.call("POST","/api/v1/bridge/action-grants",Map.of("requestId",id,"terminalId",TERMINAL,"cardHandle",handle,"action",Map.of("kind",kind)),200);
        var body=new HashMap<String,Object>(Map.of("requestId",id,"grant",grant.path("token").asText(),"reader","source-harness","cardHandle",handle,"mode",mode));
        if(pin!=null)body.put("pin",pin);if(newPin!=null)body.put("newPin",newPin);
        var request=HttpRequest.newBuilder(URI.create("http://127.0.0.1:18766/bridge/card-action")).header("Origin","http://127.0.0.1:4200").header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofByteArray(JSON.writeValueAsBytes(body))).build();
        var response=HttpClient.newHttpClient().send(request,HttpResponse.BodyHandlers.ofString());check(response.statusCode()==expected,"Bridge "+kind+" expected "+expected+", got "+response.statusCode()+" "+response.body());return JSON.readTree(response.body());
    }
    static void maintenanceJourney(Actor operator,TrackedCard tracked,CardClient card,String handle,JdbcTemplate db)throws Exception{
        UUID profile=UUID.randomUUID();int verifies=tracked.source.verifications;
        operator.call("POST","/api/v1/card-operations/counter",Map.of("id",profile,"cardHandle",handle,"kind","PROFILE","expectedRevision",1,"fullName","Hồ sơ mã hóa đã sửa","birthDate","2001-02-03","priorityCode",0),200);
        tracked.lose=0x89;bridgeAction(operator,profile,handle,"PROFILE","SUBMIT",null,null,409);int writes=tracked.financialWrites;
        bridgeAction(operator,profile,handle,"PROFILE","RECOVER",null,null,200);check(tracked.financialWrites==writes,"Lost profile reply recovers without second mutation");
        var image=new java.awt.image.BufferedImage(8,8,java.awt.image.BufferedImage.TYPE_INT_RGB);var output=new java.io.ByteArrayOutputStream();javax.imageio.ImageIO.write(image,"jpg",output);
        UUID photo=UUID.randomUUID();operator.call("POST","/api/v1/card-photo-requests/counter",Map.of("id",photo,"cardHandle",handle,"expectedRevision",2,"photoBase64",Base64.getEncoder().encodeToString(output.toByteArray())),200);
        bridgeAction(operator,photo,handle,"PHOTO","SUBMIT",null,null,200);
        UUID reset=UUID.randomUUID();bridgeAction(operator,reset,handle,"RESET_PIN","SUBMIT",null,null,200);
        check(tracked.source.verifications==verifies,"Admin profile/photo/reset use no customer PIN");
        card.connect("source-harness");check(card.maintenanceContext().pinChangeRequired(),"Reset requires changing initial PIN");card.disconnect();
        bridgeAction(operator,UUID.randomUUID(),handle,"PIN","SUBMIT","111111","654321",200);
        card.connect("source-harness");card.verifyPin("654321".toCharArray());check(card.readProfile().name().equals("Hồ sơ mã hóa đã sửa"),"PIN change retains updated profile");check(card.readPhoto().length>0,"PIN change retains photo");check(card.wallet().balance()==155000,"Profile/photo/reset/PIN change retain money");card.disconnect();
        for(var row:db.queryForList("SELECT full_name FROM card_operations WHERE card_handle=? AND kind='PROFILE'",handle))check(row.get("full_name").toString().startsWith("tdb1:"),"Profile operation ciphertext");
        var stored=db.queryForObject("SELECT content FROM card_photos WHERE card_handle=?",byte[].class,handle);check(stored.length>4&&stored[0]=='T'&&stored[1]=='D'&&stored[2]=='B'&&stored[3]=='C',"Photo envelope stored in MySQL");
    }
    public static void main(String[] args)throws Exception{
        String url=System.getenv("CRYPTO_DB_URL");if(url==null||!url.startsWith("jdbc:mysql://127.0.0.1:3311/transport_crypto_test?"))throw new IllegalStateException("Dedicated encrypted test database 3311 only");
        String suffix=UUID.randomUUID().toString().substring(0,8),admin="customer_e2e_admin_"+suffix,user="customer_e2e_user_"+suffix,bob="customer_e2e_bob_"+suffix;
        Path dir=Path.of("integration-tests/target/customer-purchases-"+suffix);Files.createDirectories(dir);
        Path keys=Path.of("backend/target/encrypted-integration.keys").toAbsolutePath();
        if(!Files.exists(keys))vn.transport.backend.security.storage.DatabaseKeyRing.createNew(keys);
        try(var context=new SpringApplication(TransportBackendApplication.class,StaticAssets.class).run("--spring.profiles.active=encrypted","--app.storage.key-file="+keys,"--spring.web.resources.static-locations="+Path.of("admin-web/dist/transport-admin/browser").toAbsolutePath().toUri(),"--spring.datasource.url="+url,"--spring.datasource.username=crypto_app","--spring.datasource.password="+System.getenv("CRYPTO_DB_PASSWORD"),"--app.bootstrap.enabled=false","--app.terminal.local-bootstrap=false","--app.login.max-attempts=100","--server.port=18194","--app.customer-card.backend-url="+BASE,"--app.customer-card.bridge-url=http://127.0.0.1:18766","--app.top-up.key-file=backend/target/test-top-up-authority.key")){
            var users=context.getBean(vn.transport.backend.identity.UserStore.class);var db=context.getBean(JdbcTemplate.class);check("transport_crypto_test".equals(db.queryForObject("SELECT DATABASE()",String.class)),"Test schema only");String handle=null;var stations=new ArrayList<String>();
            try{
                String hash=context.getBean(PasswordEncoder.class).encode(PASSWORD);
                for(String name:List.of(admin,user,bob)){long id=users.create(name,"Encrypted source acceptance",hash,null,false);db.update("INSERT INTO user_roles(user_id,role_name) VALUES(?,?)",id,name.equals(admin)?"ADMIN":"USER");}
                long userId=db.queryForObject("SELECT id FROM users WHERE username=?",Long.class,users.loginToken(user));
                var operator=new Actor(admin);var reportBefore=operator.get("/api/v1/reports/summary");
                db.update("INSERT INTO terminals(terminal_id,name,role,key_hash) VALUES(?,'Isolated USER acceptance','QUAY_DICH_VU',?)",TERMINAL,TerminalBootstrap.hash(KEY));
                Path credential=dir.resolve("terminal.properties");Files.writeString(credential,"terminal.id="+TERMINAL+"\nterminal.key="+KEY);
                var tracked=new TrackedCard();var card=new CardClient(tracked);card.connect("source-harness");var api=new BackendClient(BASE,credential);api.login(admin,PASSWORD.toCharArray());
                Issuance issued;try(var journal=new IssuanceJournal(dir.resolve("issuance.sqlite"))){issued=new IssuanceService(card,api,journal).issue("Customer source acceptance",LocalDate.of(2000,1,1),0,"123456".toCharArray());}
                handle=issued.cardHandle();card.disconnect();
                db.update("INSERT INTO user_cards(user_id,card_handle,linked_by) VALUES(?,?,?)",userId,handle,users.loginToken(admin));
                try(var bridge=new LocalCardBridge(18766,BASE,credential,dir.resolve("customer.sqlite"),card,Set.of("http://127.0.0.1:4200"))){
                    var alice=new Actor(user);var other=new Actor(bob);String root="/api/v1/customer/";
                    var shop=alice.get(root+"shop");check(shop.path("balance").asLong()==0,"Live blank wallet read");int verifies=tracked.source.verifications;
                    var eventBaseline=alice.get(root+"card-events");check(eventBaseline.path("reset").asBoolean()&&eventBaseline.path("items").isEmpty(),"Notification subscription starts without history spam");
                    UUID credit=UUID.randomUUID();var topUp=Map.of("id",credit,"amount",500000);
                    var result=alice.call("POST",root+"top-ups",topUp,200);check(result.path("status").asText().equals("SUCCESS")&&result.path("balanceAfter").asLong()==500000,"Immediate confirmed credit");
                    int writes=tracked.financialWrites;alice.call("POST",root+"top-ups",topUp,200);check(tracked.financialWrites==writes,"Same UUID never credits twice");
                    alice.call("POST",root+"top-ups",Map.of("id",credit,"amount",200000),409);other.call("POST",root+"top-ups",topUp,409);
                    shop=alice.get(root+"shop");var buy=purchase(shop,1);result=alice.call("POST",root+"pass-purchases",buy,200);check(result.path("status").asText().equals("SUCCESS")&&result.path("balanceAfter").asLong()==300000,"Wallet-only pass purchase");
                    var forged=new HashMap<String,Object>(purchase(alice.get(root+"shop"),1));forged.put("feeConfirmed",true);writes=tracked.financialWrites;alice.call("POST",root+"pass-purchases",forged,400);check(tracked.financialWrites==writes,"Cash flag denied before card write");
                    result=alice.call("POST",root+"pass-purchases",purchase(alice.get(root+"shop"),3),200);check(result.path("status").asText().equals("REJECTED")&&result.path("reason").asText().equals("INSUFFICIENT")&&result.path("balanceAfter").asLong()==300000,"Insufficient proof does not debit");
                    var retryCredit=Map.of("id",UUID.randomUUID(),"amount",100000);tracked.lose=0x81;alice.call("POST",root+"top-ups",retryCredit,409);writes=tracked.financialWrites;result=alice.call("POST",root+"top-ups",retryCredit,200);check(result.path("balanceAfter").asLong()==400000&&tracked.financialWrites==writes,"Lost credit APDU recovered from proof without a second write");
                    var retryPass=purchase(alice.get(root+"shop"),1);tracked.lose=0x8F;alice.call("POST",root+"pass-purchases",retryPass,409);writes=tracked.financialWrites;result=alice.call("POST",root+"pass-purchases",retryPass,200);check(result.path("balanceAfter").asLong()==200000&&tracked.financialWrites==writes,"Lost pass APDU recovered without a second debit");
                    var history=alice.get(root+"transactions");check(history.path("total").asInt()==5,"One history row for each immutable request");check(history.path("items").findValuesAsText("paymentMethod").contains("SIMULATED"),"Simulation explicitly labeled in history");
                    var feed=alice.get(root+"card-events?cardId="+issued.id()+"&after="+eventBaseline.path("cursor").asInt());check(feed.path("items").size()==5,"Exactly one notification event per confirmed receipt, including rejected card uses, never per recovery");
                    check(other.get(root+"card-events").path("items").isEmpty(),"Another account cannot read the card event feed");
                    alice.call("POST","/api/v1/bridge/top-up-grants",Map.of(),403);tracked.readers=false;alice.call("GET",root+"shop",null,409);tracked.readers=true;
                    verifyEncryptedStorage(db,handle);
                    check(tracked.source.verifications==verifies,"Customer purchases never receive or send a PIN");
                    card.connect("source-harness");card.verifyPin("123456".toCharArray());check(card.wallet().balance()==200000,"Applet wallet matches confirmed backend balance");card.disconnect();
                    stationJourney(db,dir,tracked,card,handle,admin,stations);verifyEncryptedStorage(db,handle);
                    var report=operator.get("/api/v1/reports/summary");
                    check(report.path("topUpTotal").asLong()-reportBefore.path("topUpTotal").asLong()==600000,"Report top-ups count once");
                    check(report.path("passFeeTotal").asLong()-reportBefore.path("passFeeTotal").asLong()==400000,"Report fees exclude rejected pass");
                    check(report.path("tripFareTotal").asLong()-reportBefore.path("tripFareTotal").asLong()==45000,"Report trips exclude rejected/covered trips and duplicate acknowledgements");
                    maintenanceJourney(operator,tracked,card,handle,db);
                    if(Arrays.asList(args).contains("--web-smoke")){
                        var command=new ProcessBuilder("node","node_modules/@playwright/test/cli.js","test","e2e/encrypted-smoke.spec.ts","--reporter=list").directory(Path.of("admin-web").toFile()).inheritIO();
                        command.environment().putAll(Map.of("E2E_BASE_URL",BASE,"E2E_CRYPTO_ADMIN",admin,"E2E_CRYPTO_USER",user,"E2E_CRYPTO_PASSWORD",PASSWORD,"E2E_CRYPTO_CARD_CODE",issued.cardCode()));
                        var browser=command.start();if(!browser.waitFor(120,java.util.concurrent.TimeUnit.SECONDS)){browser.destroyForcibly();throw new AssertionError("Encrypted web smoke timed out");}check(browser.exitValue()==0,"Encrypted web smoke must pass");
                    }
                    System.out.println("PASS: encrypted MySQL -> USER HTTP/bridge/source applet; credit/pass/repeated UUID/insufficient/ownership; bus/metro without PIN; lost APDU/HTTP ACK and reopened journal without duplicate writes; independent report totals; admin profile/photo/reset and PIN change retain money.");
                }
            }finally{
                if(handle!=null){db.update("DELETE FROM operation_request_photos WHERE operation_id IN (SELECT id FROM card_operations WHERE card_handle=?)",handle);for(String table:List.of("customer_card_requests","card_usage_events","user_cards","card_photos","discarded_card_attempts","top_up_intents","travel_intents","card_operations","card_wallets","card_management","card_profiles"))db.update("DELETE FROM "+table+" WHERE card_handle=?",handle);db.update("DELETE FROM card_issuances WHERE card_handle=? AND created_by=?",handle,users.loginToken(admin));}
                for(String name:List.of(admin,user,bob)){db.update("DELETE FROM audit_logs WHERE actor=?",users.loginToken(name));db.update("DELETE FROM user_roles WHERE user_id IN (SELECT id FROM users WHERE username=?)",users.loginToken(name));db.update("DELETE FROM users WHERE username=?",users.loginToken(name));}
                db.update("DELETE FROM terminals WHERE terminal_id=?",TERMINAL);
                for(String station:stations)db.update("DELETE FROM terminals WHERE terminal_id=?",station);
            }
        }
    }
}
