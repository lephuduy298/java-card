import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.*;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.smartcardio.*;
import com.sun.net.httpserver.HttpServer;
import com.fasterxml.jackson.databind.ObjectMapper;
import javacard.framework.*;
import vn.transport.card.TransportApplet;
import vn.transport.desktop.application.*;
import vn.transport.desktop.card.client.*;
import vn.transport.desktop.card.transport.CardTransport;
import vn.transport.desktop.persistence.IssuanceJournal;

/** Real HTTP/MySQL + real applet SOURCE under behavioral API doubles, not JCIDE proof. */
public class IssuanceEndToEnd {
    static final String TOKEN="c".repeat(64),TERMINAL="E2E-COUNTER-01";
    static void check(boolean condition,String message) { if(!condition) throw new AssertionError(message); }
    static final class SourceCard implements CardTransport {
        final TransportApplet applet; boolean connected,loseInitialize; int initializations,verifications;
        SourceCard() { TransportApplet.install(new byte[0],(short)0,(byte)0);applet=(TransportApplet)Applet.installed; }
        public List<String> readers() { return List.of("source-harness"); }
        public void connect(String name) { connected=true;applet.select(); }
        public void disconnect() { connected=false;applet.deselect(); }
        public ResponseAPDU transmit(CommandAPDU c) throws CardError {
            if(!connected) throw new CardError(CardError.Kind.CONNECTION,"Disconnected");
            if(c.getINS()==0x40) initializations++;
            if(c.getINS()==0x20) verifications++;
            APDU apdu=new APDU(c.getBytes(),2);int sw=0x9000;
            applet.selecting=c.getCLA()==0&&c.getINS()==0xA4;
            try { applet.process(apdu); } catch(ISOException ex) { sw=ex.sw&65535; } finally { applet.selecting=false; }
            if(c.getINS()==0x40&&sw==0x9000&&loseInitialize) { loseInitialize=false;throw new CardError(CardError.Kind.CONNECTION,"Simulated lost APDU response after commit"); }
            byte[] response=Arrays.copyOf(apdu.response,apdu.response.length+2);response[response.length-2]=(byte)(sw>>8);response[response.length-1]=(byte)sw;
            return new ResponseAPDU(response);
        }
    }
    static BackendClient login(String base,Path credential) throws Exception {
        BackendClient backend=new BackendClient(base,credential);backend.login("admin","Test-only-password-2026".toCharArray());return backend;
    }
    static HttpServer lossyProxy(URI target) throws Exception {
        HttpServer server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        AtomicBoolean lose=new AtomicBoolean(true);HttpClient client=HttpClient.newHttpClient();
        server.createContext("/",exchange->{
            try {
                byte[] input=exchange.getRequestBody().readAllBytes();
                HttpRequest.Builder request=HttpRequest.newBuilder(target.resolve(exchange.getRequestURI())).method(exchange.getRequestMethod(),HttpRequest.BodyPublishers.ofByteArray(input));
                for(String header:List.of("Cookie","Content-Type","X-CSRF-TOKEN","X-Terminal-Id","X-Terminal-Key")) {
                    String value=exchange.getRequestHeaders().getFirst(header);if(value!=null) request.header(header,value);
                }
                HttpResponse<byte[]> response=client.send(request.build(),HttpResponse.BodyHandlers.ofByteArray());
                if(exchange.getRequestURI().getPath().endsWith("/confirm")&&response.statusCode()==200&&lose.getAndSet(false)) {
                    byte[] error="{\"message\":\"Simulated lost HTTP acknowledgement after DB commit\"}".getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().set("Content-Type","application/json");exchange.sendResponseHeaders(503,error.length);exchange.getResponseBody().write(error);
                } else {
                    for(String header:List.of("Set-Cookie","Content-Type")) {var values=response.headers().allValues(header);if(!values.isEmpty()) exchange.getResponseHeaders().put(header,values);}
                    exchange.sendResponseHeaders(response.statusCode(),response.body().length);exchange.getResponseBody().write(response.body());
                }
            } catch(Exception ex) {exchange.sendResponseHeaders(502,-1);} finally {exchange.close();}
        });server.start();return server;
    }
    public static void main(String[] args) throws Exception {
        String base=args.length==0?"http://127.0.0.1:8081":args[0];Path output=Path.of("integration-tests/target/issuance-e2e");Files.createDirectories(output);
        try(Connection db=DriverManager.getConnection("jdbc:mysql://127.0.0.1:3307/transport_admin_test?connectionTimeZone=UTC", "transport_app",System.getenv("DB_PASSWORD"))) {
            try(var s=db.createStatement();var r=s.executeQuery("SELECT DATABASE()")){r.next();check(r.getString(1).equals("transport_admin_test"),"Isolated test DB only");}
            String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(TOKEN.getBytes(StandardCharsets.UTF_8)));
            try(var s=db.prepareStatement("INSERT INTO terminals(terminal_id,name,role,key_hash) VALUES(?,'E2E test','QUAY_DICH_VU',?) ON DUPLICATE KEY UPDATE key_hash=VALUES(key_hash),enabled=1")) {s.setString(1,TERMINAL);s.setString(2,hash);s.executeUpdate();}
        }
        Path credential=output.resolve("terminal.properties");Properties props=new Properties();props.setProperty("terminal.id",TERMINAL);props.setProperty("terminal.key",TOKEN);try(var out=Files.newOutputStream(credential)){props.store(out,"Public test-only fixture credential");}
        BackendClient backend=login(base,credential);SourceCard normal=new SourceCard();CardClient client=new CardClient(normal);client.connect("test");
        Issuance first;
        try(var journal=new IssuanceJournal(output.resolve("normal-"+UUID.randomUUID()+".sqlite"))) {
            first=new vn.transport.desktop.application.IssuanceService(client,backend,journal).issue("Nguyễn Kiểm Thử",LocalDate.of(2000,2,29),2,"123456".toCharArray());
            check(first.status().equals("CONFIRMED")&&journal.pending()==null&&normal.initializations==1,"Normal issuance/readback/ACK");
        }
        HttpServer proxy=lossyProxy(URI.create(base));Issuance recoveredHttp;
        try {
            BackendClient throughProxy=login("http://127.0.0.1:"+proxy.getAddress().getPort(),credential);SourceCard physical=new SourceCard();CardClient c=new CardClient(physical);c.connect("test");
            Path file=output.resolve("http-"+UUID.randomUUID()+".sqlite");UUID request;
            try(var journal=new IssuanceJournal(file)) {
                try {new vn.transport.desktop.application.IssuanceService(c,throughProxy,journal).issue("Mất Phản Hồi Web",LocalDate.of(1995,1,1),0,"123456".toCharArray());throw new AssertionError("Expected lost ACK");}
                catch(IllegalStateException expected){check(journal.pending()!=null,"Journal retained");}
                request=journal.pending().requestId();check(throughProxy.lookup(request).status().equals("CONFIRMED"),"DB committed before lost ACK; uncertain does not downgrade");
            }
            try(var reopened=new IssuanceJournal(file)) {
                recoveredHttp=new vn.transport.desktop.application.IssuanceService(c,throughProxy,reopened).recover("123456".toCharArray());
                check(recoveredHttp.status().equals("CONFIRMED")&&reopened.pending()==null&&physical.initializations==1,"Restart journal/retry ACK without reinitializing");
            }
        } finally {proxy.stop(0);}
        SourceCard lostCard=new SourceCard();lostCard.loseInitialize=true;CardClient c=new CardClient(lostCard);c.connect("test");Issuance recoveredCard;
        try(var journal=new IssuanceJournal(output.resolve("card-"+UUID.randomUUID()+".sqlite"))) {
            try {new vn.transport.desktop.application.IssuanceService(c,backend,journal).issue("Mất Phản Hồi Thẻ",LocalDate.of(1988,3,8),0,"123456".toCharArray());throw new AssertionError("Expected card error");}
            catch(CardError expected){check(journal.pending().state().equals("WRITE_STARTED"),"Unknown card result persists");}
            int previous=normal.verifications;
            try {new vn.transport.desktop.application.IssuanceService(client,backend,journal).recover("123456".toCharArray());throw new AssertionError("Wrong physical card must be rejected");}
            catch(IllegalStateException expected){check(normal.verifications==previous,"No PIN sent to wrong card");}
            c.connect("test");recoveredCard=new vn.transport.desktop.application.IssuanceService(c,backend,journal).recover("123456".toCharArray());
            check(recoveredCard.status().equals("CONFIRMED")&&lostCard.initializations==1&&journal.pending()==null,"Recover card after commit without duplicate INITIALIZE");
        }
        new ObjectMapper().writeValue(output.resolve("result.json").toFile(),Map.of("normalId",first.id().toString(),"normalCode",first.cardCode(),"httpRecoveryId",recoveredHttp.id().toString(),"cardRecoveryId",recoveredCard.id().toString(),"status","PASS"));
        System.out.println("PASS: issuance source applet -> CardClient -> HTTP -> MySQL; lost HTTP/APDU acknowledgements, wrong-card guard, durable recovery, no duplicate initialize.");
    }
}
