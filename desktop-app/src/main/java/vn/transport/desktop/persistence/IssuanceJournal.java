package vn.transport.desktop.persistence;
import java.nio.file.*;
import java.sql.*;
import java.util.UUID;

/** IDs/digest/stage and allowlisted money/outbox fields only. Never secrets, profile or raw APDU. */
public final class IssuanceJournal implements AutoCloseable {
    private final Connection db;
    public record Pending(UUID requestId,String digest,String state,String server,String actor) { }
    public record TopUp(UUID id,String cardHandle,int expectedCounter,int balanceBefore,int amount,String receipt) { }
    public record Travel(UUID id,String request,String receipt) { }
    public IssuanceJournal(Path file) throws Exception {
        Files.createDirectories(file.toAbsolutePath().getParent());
        db=DriverManager.getConnection("jdbc:sqlite:"+file.toAbsolutePath());
        try(Statement s=db.createStatement()) {
            s.execute("PRAGMA busy_timeout=5000"); s.execute("PRAGMA synchronous=FULL");
            s.execute("CREATE TABLE IF NOT EXISTS issuance_journal(slot INTEGER PRIMARY KEY CHECK(slot=1),request_id TEXT NOT NULL,digest TEXT NOT NULL,state TEXT NOT NULL,server TEXT NOT NULL,actor TEXT NOT NULL)");
            s.execute("CREATE TABLE IF NOT EXISTS top_up_journal(request_id TEXT PRIMARY KEY,card_handle TEXT NOT NULL,expected_counter INTEGER NOT NULL,balance_before INTEGER NOT NULL,amount INTEGER NOT NULL,receipt TEXT)");
            s.execute("CREATE TABLE IF NOT EXISTS travel_journal(request_id TEXT PRIMARY KEY,request TEXT NOT NULL,receipt TEXT)");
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
    public void complete(UUID request) throws SQLException {
        db.setAutoCommit(false);
        try {
            try(var s=db.prepareStatement("DELETE FROM issuance_journal WHERE slot=1 AND request_id=?")){s.setString(1,request.toString());s.executeUpdate();}
            try(var s=db.prepareStatement("DELETE FROM top_up_journal WHERE request_id=?")){s.setString(1,request.toString());s.executeUpdate();}
            try(var s=db.prepareStatement("DELETE FROM travel_journal WHERE request_id=?")){s.setString(1,request.toString());s.executeUpdate();}
            db.commit();
        }catch(SQLException e){db.rollback();throw e;}finally{db.setAutoCommit(true);}
    }
    public Pending startTopUp(UUID id,String handle,int counter,int balance,int amount,String server,String actor) throws SQLException {
        if(id==null||id.equals(new UUID(0,0))||handle==null||!handle.matches("[a-f0-9]{32}")||counter<0||counter>=32767||balance<0||balance>10_000_000||amount<1||amount>5_000_000)throw new IllegalArgumentException("Yêu cầu nạp tiền không hợp lệ.");
        db.setAutoCommit(false);
        try {
            Pending p=start(id,"TOPUP:"+id,server,actor);
            try(var s=db.prepareStatement("INSERT INTO top_up_journal(request_id,card_handle,expected_counter,balance_before,amount) VALUES(?,?,?,?,?)")) {
                s.setString(1,id.toString());s.setString(2,handle);s.setInt(3,counter);s.setInt(4,balance);s.setInt(5,amount);s.executeUpdate();
            }
            db.commit();return p;
        }catch(SQLException e){db.rollback();throw e;}finally{db.setAutoCommit(true);}
    }
    public TopUp topUp(UUID id) throws SQLException {
        try(var s=db.prepareStatement("SELECT * FROM top_up_journal WHERE request_id=?")) {
            s.setString(1,id.toString());try(var r=s.executeQuery()){return r.next()?new TopUp(id,r.getString("card_handle"),r.getInt("expected_counter"),r.getInt("balance_before"),r.getInt("amount"),r.getString("receipt")):null;}
        }
    }
    public void saveTopUpReceipt(UUID id,String receipt) throws SQLException {
        try(var s=db.prepareStatement("UPDATE top_up_journal SET receipt=? WHERE request_id=? AND (receipt IS NULL OR receipt=?) AND EXISTS(SELECT 1 FROM issuance_journal WHERE slot=1 AND request_id=? AND state='WRITE_STARTED')")) {
            s.setString(1,receipt);s.setString(2,id.toString());s.setString(3,receipt);s.setString(4,id.toString());
            if(s.executeUpdate()!=1)throw new SQLException("Kết quả outbox không khớp journal.");
        }
    }
    public void cancelPreparing(UUID request) throws SQLException {
        db.setAutoCommit(false);
        try {
            try(var s=db.prepareStatement("DELETE FROM top_up_journal WHERE request_id=? AND EXISTS(SELECT 1 FROM issuance_journal WHERE slot=1 AND request_id=? AND state='PREPARING')")){s.setString(1,request.toString());s.setString(2,request.toString());s.executeUpdate();}
            try(var s=db.prepareStatement("DELETE FROM travel_journal WHERE request_id=? AND EXISTS(SELECT 1 FROM issuance_journal WHERE slot=1 AND request_id=? AND state='PREPARING')")){s.setString(1,request.toString());s.setString(2,request.toString());s.executeUpdate();}
            try(var s=db.prepareStatement("DELETE FROM issuance_journal WHERE slot=1 AND request_id=? AND state='PREPARING'")){s.setString(1,request.toString());s.executeUpdate();}
            db.commit();
        }catch(SQLException e){db.rollback();throw e;}finally{db.setAutoCommit(true);}
    }
    public Pending startTravel(UUID id,String request,String server,String actor) throws SQLException {
        if(id==null||id.equals(new UUID(0,0))||request==null||request.isBlank())throw new IllegalArgumentException("Thiếu yêu cầu vé.");
        db.setAutoCommit(false);
        try {
            Pending p=start(id,"TRAVEL:"+id,server,actor);
            try(var s=db.prepareStatement("INSERT INTO travel_journal(request_id,request) VALUES(?,?)")){s.setString(1,id.toString());s.setString(2,request);s.executeUpdate();}
            db.commit();return p;
        }catch(SQLException e){db.rollback();throw e;}finally{db.setAutoCommit(true);}
    }
    public Travel travel(UUID id) throws SQLException {
        try(var s=db.prepareStatement("SELECT request,receipt FROM travel_journal WHERE request_id=?")){s.setString(1,id.toString());try(var r=s.executeQuery()){return r.next()?new Travel(id,r.getString(1),r.getString(2)):null;}}
    }
    public void saveTravelReceipt(UUID id,String receipt) throws SQLException {
        try(var s=db.prepareStatement("UPDATE travel_journal SET receipt=? WHERE request_id=? AND (receipt IS NULL OR receipt=?) AND EXISTS(SELECT 1 FROM issuance_journal WHERE slot=1 AND request_id=? AND state='WRITE_STARTED')")){
            s.setString(1,receipt);s.setString(2,id.toString());s.setString(3,receipt);s.setString(4,id.toString());if(s.executeUpdate()!=1)throw new SQLException("Receipt vé không khớp journal.");
        }
    }
    @Override public void close() throws SQLException { db.close(); }
}
