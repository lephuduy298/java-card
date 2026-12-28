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

/** Real USER HTTP -> real backend/MySQL -> loopback bridge -> real applet SOURCE under API doubles. */
public final class CustomerPurchasesEndToEnd {
    static final String BASE="http://127.0.0.1:8094",PASSWORD="Customer-e2e-password-2026",TERMINAL="CUSTOMER-E2E-COUNTER",KEY="b".repeat(64);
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
            var reply=source.transmit(command);if(Set.of(0x81,0x8F).contains(command.getINS())&&reply.getSW()==0x9000){financialWrites++;if(command.getINS()==lose){lose=-1;throw new CardError(CardError.Kind.CONNECTION,"Isolated lost APDU response after commit");}}return reply;
        }
    }
    static Map<String,Object> purchase(JsonNode shop,int scope){var p=shop.path("products").get(scope-1);return Map.of("id",UUID.randomUUID(),"previewId",shop.path("previewId").asText(),"scope",scope,"start",p.path("start").asText(),"expectedFee",p.path("fee").asLong());}
    public static void main(String[] args)throws Exception{
        String url=System.getenv("TEST_DB_URL");if(url==null||!url.startsWith("jdbc:mysql://127.0.0.1:3308/transport_admin_test?"))throw new IllegalStateException("Dedicated test database 3308 only");
        String suffix=UUID.randomUUID().toString().substring(0,8),admin="customer_e2e_admin_"+suffix,user="customer_e2e_user_"+suffix,bob="customer_e2e_bob_"+suffix;
        Path dir=Path.of("integration-tests/target/customer-purchases-"+suffix);Files.createDirectories(dir);
        try(var context=SpringApplication.run(TransportBackendApplication.class,"--spring.profiles.active=test","--spring.datasource.url="+url,"--spring.datasource.username=transport_app","--spring.datasource.password="+System.getenv("TEST_DB_PASSWORD"),"--app.bootstrap.enabled=false","--app.terminal.local-bootstrap=false","--app.login.max-attempts=100","--server.port=8094","--app.customer-card.backend-url="+BASE,"--app.customer-card.bridge-url=http://127.0.0.1:18765","--app.top-up.key-file=backend/target/test-top-up-authority.key")){
            var db=context.getBean(JdbcTemplate.class);check("transport_admin_test".equals(db.queryForObject("SELECT DATABASE()",String.class)),"Test schema only");String handle=null;
            try{
                String hash=context.getBean(PasswordEncoder.class).encode(PASSWORD);
                for(String name:List.of(admin,user,bob)){db.update("INSERT INTO users(username,display_name,password_hash) VALUES(?,?,?)",name,"Customer source acceptance",hash);db.update("INSERT INTO user_roles(user_id,role_name) SELECT id,? FROM users WHERE username=?",name.equals(admin)?"ADMIN":"USER",name);}
                long userId=db.queryForObject("SELECT id FROM users WHERE username=?",Long.class,user);
                db.update("INSERT INTO terminals(terminal_id,name,role,key_hash) VALUES(?,'Isolated USER acceptance','QUAY_DICH_VU',?)",TERMINAL,TerminalBootstrap.hash(KEY));
                Path credential=dir.resolve("terminal.properties");Files.writeString(credential,"terminal.id="+TERMINAL+"\nterminal.key="+KEY);
                var tracked=new TrackedCard();var card=new CardClient(tracked);card.connect("source-harness");var api=new BackendClient(BASE,credential);api.login(admin,PASSWORD.toCharArray());
                Issuance issued;try(var journal=new IssuanceJournal(dir.resolve("issuance.sqlite"))){issued=new IssuanceService(card,api,journal).issue("Customer source acceptance",LocalDate.of(2000,1,1),0,"123456".toCharArray());}
                handle=issued.cardHandle();card.disconnect();
                db.update("INSERT INTO user_cards(user_id,card_handle,linked_by) VALUES(?,?,?)",userId,handle,admin);
                try(var bridge=new LocalCardBridge(18765,BASE,credential,dir.resolve("customer.sqlite"),card,Set.of("http://127.0.0.1:4200"))){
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
                    check(tracked.source.verifications==verifies,"Customer purchases never receive or send a PIN");
                    card.connect("source-harness");card.verifyPin("123456".toCharArray());check(card.wallet().balance()==200000,"Applet wallet matches confirmed backend balance");card.disconnect();
                    System.out.println("PASS: USER HTTP -> real backend/MySQL -> bridge -> actual applet source; immediate credit and wallet pass, insufficient funds, cash denied, ownership, repeated UUID, lost credit/pass APDU recovery without replay, history, missing reader; no customer PIN.");
                }
            }finally{
                if(handle!=null){for(String table:List.of("customer_card_requests","user_cards","discarded_card_attempts","top_up_intents","travel_intents","card_operations","card_wallets","card_management","card_profiles"))db.update("DELETE FROM "+table+" WHERE card_handle=?",handle);db.update("DELETE FROM card_issuances WHERE card_handle=? AND created_by=?",handle,admin);}
                for(String name:List.of(admin,user,bob)){db.update("DELETE FROM audit_logs WHERE actor=?",name);db.update("DELETE FROM user_roles WHERE user_id IN (SELECT id FROM users WHERE username=?)",name);db.update("DELETE FROM users WHERE username=?",name);}
                db.update("DELETE FROM terminals WHERE terminal_id=?",TERMINAL);
            }
        }
    }
}
