package vn.transport.backend.issuance;
import java.nio.file.*;
import java.io.*;
import java.util.*;
import java.security.*;
import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.core.annotation.Order;

/** Local development HTTP credential, unrelated to future APDU signing keys. */
@Component @Order(0)
public class TerminalBootstrap implements ApplicationRunner {
    private final JdbcTemplate jdbc;
    private final boolean enabled;
    public TerminalBootstrap(JdbcTemplate jdbc, @Value("${app.terminal.local-bootstrap:true}") boolean enabled) { this.jdbc=jdbc; this.enabled=enabled; }
    public static Path projectRoot() {
        Path p=Path.of("").toAbsolutePath();
        while(p!=null) { if(Files.isDirectory(p.resolve("backend")) && Files.isDirectory(p.resolve("desktop-app"))) return p; p=p.getParent(); }
        throw new IllegalStateException("Project root not found; disable app.terminal.local-bootstrap outside the local checkout");
    }
    public static String hash(String token) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8))); }
        catch(NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
    @Override public void run(ApplicationArguments args) throws IOException {
        if(!enabled) return;
        Path file=projectRoot().resolve(".local/terminal-credentials.properties");
        Properties p=new Properties();
        if(Files.exists(file)) { try(var in=Files.newInputStream(file)) { p.load(in); } }
        else {
            String key=HexFormat.of().formatHex(new SecureRandom().generateSeed(32));
            p.setProperty("terminal.id","LOCAL-COUNTER-01"); p.setProperty("terminal.key",key);
            Files.createDirectories(file.getParent());
            // Persist before inserting. Restart can safely complete a partially finished bootstrap.
            try(var out=Files.newOutputStream(file,StandardOpenOption.CREATE_NEW)) { p.store(out,"Local HTTP credential; never commit or upload this file"); }
        }
        String id=p.getProperty("terminal.id"), key=p.getProperty("terminal.key");
        if(id==null || !id.matches("[A-Z0-9_-]{3,64}") || key==null || !key.matches("[a-f0-9]{64}")) throw new IllegalStateException("Invalid local terminal credential file");
        var existing=jdbc.queryForList("SELECT key_hash FROM terminals WHERE terminal_id=?",String.class,id);
        if(existing.isEmpty()) jdbc.update("INSERT INTO terminals(terminal_id,name,role,key_hash) VALUES(?,?,'QUAY_DICH_VU',?)",id,"Quầy phát hành cục bộ",hash(key));
        else if(!MessageDigest.isEqual(existing.getFirst().getBytes(StandardCharsets.US_ASCII),hash(key).getBytes(StandardCharsets.US_ASCII)))
            throw new IllegalStateException("Local terminal credential does not match registry; restore the original file or provision a new terminal identity");
    }
}
