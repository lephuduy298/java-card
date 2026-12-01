package vn.transport.desktop.persistence;
import java.nio.file.*;
import java.sql.*;
import java.util.UUID;

/** Only IDs/digest/stage are stored. Never a PIN, password, profile or APDU payload. */
public final class IssuanceJournal implements AutoCloseable {
    private final Connection db;
    public record Pending(UUID requestId,String digest,String state,String server,String actor) { }
    public IssuanceJournal(Path file) throws Exception {
        Files.createDirectories(file.toAbsolutePath().getParent());
        db=DriverManager.getConnection("jdbc:sqlite:"+file.toAbsolutePath());
        try(Statement s=db.createStatement()) {
            s.execute("PRAGMA busy_timeout=5000"); s.execute("PRAGMA synchronous=FULL");
            s.execute("CREATE TABLE IF NOT EXISTS issuance_journal(slot INTEGER PRIMARY KEY CHECK(slot=1),request_id TEXT NOT NULL,digest TEXT NOT NULL,state TEXT NOT NULL,server TEXT NOT NULL,actor TEXT NOT NULL)");
        }
    }
    public Pending pending() throws SQLException {
        try(var s=db.createStatement();var r=s.executeQuery("SELECT * FROM issuance_journal WHERE slot=1")) {
            return r.next()?new Pending(UUID.fromString(r.getString("request_id")),r.getString("digest"),r.getString("state"),r.getString("server"),r.getString("actor")):null;
        }
    }
    public Pending start(String digest,String server,String actor) throws SQLException {
        return start(UUID.randomUUID(),digest,server,actor);
    }
    public Pending start(UUID id,String digest,String server,String actor) throws SQLException {
        Pending p=new Pending(id,digest,"PREPARING",server,actor);
        try(var s=db.prepareStatement("INSERT INTO issuance_journal VALUES(1,?,?,?,?,?)")) {
            s.setString(1,p.requestId().toString()); s.setString(2,digest); s.setString(3,p.state()); s.setString(4,server); s.setString(5,actor); s.executeUpdate();
        } return p;
    }
    public void state(UUID request,String state) throws SQLException {
        String allowed=state.equals("RESERVED")?"state IN ('PREPARING','RESERVED')":state.equals("WRITE_STARTED")?"state='RESERVED'":"0=1";
        try(var s=db.prepareStatement("UPDATE issuance_journal SET state=? WHERE slot=1 AND request_id=? AND "+allowed)) {
            s.setString(1,state);s.setString(2,request.toString());
            if(s.executeUpdate()!=1) throw new SQLException("Journal changed or write already started; reconcile instead of reinitializing");
        }
    }
    public void complete(UUID request) throws SQLException { try(var s=db.prepareStatement("DELETE FROM issuance_journal WHERE slot=1 AND request_id=?")) { s.setString(1,request.toString());s.executeUpdate(); } }
    public void cancelPreparing(UUID request) throws SQLException {
        try(var s=db.prepareStatement("DELETE FROM issuance_journal WHERE slot=1 AND request_id=? AND state='PREPARING'")) {s.setString(1,request.toString());s.executeUpdate();}
    }
    @Override public void close() throws SQLException { db.close(); }
}
