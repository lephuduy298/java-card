package vn.transport.desktop.persistence;
import java.nio.file.*;
import java.sql.*;
import java.util.UUID;

/** IDs/digest/stage and allowlisted money/outbox fields only. Never secrets, profile or raw APDU. */
public final class IssuanceJournal implements AutoCloseable {
    private final Connection db;
    public record Pending(UUID requestId,String digest,String state,String server,String actor,String terminalId) { }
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
            s.execute("CREATE TABLE IF NOT EXISTS counter_maintenance_journal(request_id TEXT PRIMARY KEY,proof TEXT NOT NULL)");
            s.execute("CREATE TABLE IF NOT EXISTS counter_pass_proofs(request_id TEXT PRIMARY KEY,proof TEXT NOT NULL)");
            s.execute("CREATE TABLE IF NOT EXISTS suspended_card_writes(request_id TEXT PRIMARY KEY,digest TEXT NOT NULL,state TEXT NOT NULL,server TEXT NOT NULL,actor TEXT NOT NULL,terminal_id TEXT)");
            s.execute("CREATE TABLE IF NOT EXISTS retired_web_issuances(request_id TEXT PRIMARY KEY,digest TEXT NOT NULL,state TEXT NOT NULL,server TEXT NOT NULL,actor TEXT NOT NULL,terminal_id TEXT,retired_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP)");
            boolean terminalColumn=false;try(var r=s.executeQuery("PRAGMA table_info(issuance_journal)")){while(r.next())if(r.getString("name").equals("terminal_id"))terminalColumn=true;}
            if(!terminalColumn)s.execute("ALTER TABLE issuance_journal ADD COLUMN terminal_id TEXT");
        }
    }
    public Pending pending() throws SQLException {
        try(var s=db.createStatement();var r=s.executeQuery("SELECT * FROM issuance_journal WHERE slot=1")) {
            return r.next()?new Pending(UUID.fromString(r.getString("request_id")),r.getString("digest"),r.getString("state"),r.getString("server"),r.getString("actor"),r.getString("terminal_id")):null;
        }
    }
    /** Frees the shared slot. Ambiguous writes keep their complete keyed outbox for automatic reconciliation. */
    public void prepareFor(UUID id,String server,String actor,String terminal)throws SQLException{
        var p=pending();if(p!=null&&!p.requestId().equals(id)){
            if(!p.server().equals(server)||!p.actor().equals(actor)||!java.util.Objects.equals(p.terminalId(),terminal))throw new IllegalStateException("Đầu đọc đang có thao tác thuộc phiên khác.");
            if(p.state().equals("PREPARING")||p.state().equals("RESERVED")){complete(p.requestId());}
            else{db.setAutoCommit(false);try(var s=db.createStatement()){s.executeUpdate("INSERT OR IGNORE INTO suspended_card_writes SELECT request_id,digest,state,server,actor,terminal_id FROM issuance_journal WHERE slot=1");s.executeUpdate("DELETE FROM issuance_journal WHERE slot=1 AND EXISTS(SELECT 1 FROM suspended_card_writes a WHERE a.request_id=issuance_journal.request_id AND a.digest=issuance_journal.digest AND a.server=issuance_journal.server AND a.actor=issuance_journal.actor AND a.terminal_id IS issuance_journal.terminal_id)");db.commit();}catch(SQLException e){db.rollback();throw e;}finally{db.setAutoCommit(true);}}
        }
        if(pending()==null){db.setAutoCommit(false);try(var s=db.prepareStatement("INSERT INTO issuance_journal SELECT 1,request_id,digest,state,server,actor,terminal_id FROM suspended_card_writes WHERE request_id=? AND server=? AND actor=? AND terminal_id=?")){s.setString(1,id.toString());s.setString(2,server);s.setString(3,actor);s.setString(4,terminal);s.executeUpdate();try(var d=db.prepareStatement("DELETE FROM suspended_card_writes WHERE request_id=? AND EXISTS(SELECT 1 FROM issuance_journal WHERE request_id=?)")){d.setString(1,id.toString());d.setString(2,id.toString());d.executeUpdate();}db.commit();}catch(SQLException e){db.rollback();throw e;}finally{db.setAutoCommit(true);}}
    }
    /** Retired web issuance flow: archive exact prewrite rows atomically. Never retire WRITE_STARTED or financial work. */
    public int retireUnwrittenWebIssuance()throws SQLException{
        if(!db.getAutoCommit())throw new SQLException("Cannot retire an issuance inside another journal transaction");
        db.setAutoCommit(false);
        try(var s=db.createStatement()){
            s.executeUpdate("INSERT OR IGNORE INTO retired_web_issuances(request_id,digest,state,server,actor,terminal_id) SELECT request_id,digest,state,server,actor,terminal_id FROM issuance_journal WHERE slot=1 AND digest LIKE 'ISSUE:WEB:%' AND state IN ('PREPARING','RESERVED')");
            int retired=s.executeUpdate("DELETE FROM issuance_journal WHERE slot=1 AND digest LIKE 'ISSUE:WEB:%' AND state IN ('PREPARING','RESERVED') AND EXISTS(SELECT 1 FROM retired_web_issuances a WHERE a.request_id=issuance_journal.request_id AND a.digest=issuance_journal.digest AND a.state=issuance_journal.state AND a.server=issuance_journal.server AND a.actor=issuance_journal.actor AND a.terminal_id IS issuance_journal.terminal_id)");
            db.commit();return retired;
        }catch(SQLException e){db.rollback();throw e;}finally{db.setAutoCommit(true);}
    }
    public Pending start(String digest,String server,String actor) throws SQLException {
        return start(UUID.randomUUID(),digest,server,actor);
    }
    public Pending start(String digest,String server,String actor,String terminal)throws SQLException{return start(UUID.randomUUID(),digest,server,actor,terminal);}
    public Pending start(UUID id,String digest,String server,String actor) throws SQLException {
        return start(id,digest,server,actor,null);
    }
    public Pending start(UUID id,String digest,String server,String actor,String terminal) throws SQLException {
        Pending p=new Pending(id,digest,"PREPARING",server,actor,terminal);
        try(var s=db.prepareStatement("INSERT INTO issuance_journal(slot,request_id,digest,state,server,actor,terminal_id) VALUES(1,?,?,?,?,?,?)")) {
            s.setString(1,p.requestId().toString()); s.setString(2,digest); s.setString(3,p.state()); s.setString(4,server); s.setString(5,actor);s.setString(6,terminal); s.executeUpdate();
        } return p;
    }
    public void requireTerminal(String terminal)throws SQLException{var p=pending();if(p!=null&&(p.terminalId()==null||!p.terminalId().equals(terminal)))throw new IllegalStateException("Journal thuộc thiết bị khác hoặc chưa xác định thiết bị gốc. Cần đối chiếu đúng thiết bị.");}
    public void bindLegacyTerminal(UUID id,String terminal)throws SQLException{if(terminal==null||terminal.isBlank())throw new IllegalStateException("Chưa xác định thiết bị gốc của journal cũ.");try(var s=db.prepareStatement("UPDATE issuance_journal SET terminal_id=? WHERE request_id=? AND terminal_id IS NULL")){s.setString(1,terminal);s.setString(2,id.toString());s.executeUpdate();}requireTerminal(terminal);}
    public void state(UUID request,String state) throws SQLException {
        String allowed=state.equals("RESERVED")?"state IN ('PREPARING','RESERVED')":state.equals("WRITE_REQUESTED")?"state IN ('RESERVED','WRITE_REQUESTED')":state.equals("WRITE_STARTED")?"state IN ('RESERVED','WRITE_REQUESTED')":"0=1";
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
            try(var s=db.prepareStatement("DELETE FROM counter_maintenance_journal WHERE request_id=?")){s.setString(1,request.toString());s.executeUpdate();}
            try(var s=db.prepareStatement("DELETE FROM counter_pass_proofs WHERE request_id=?")){s.setString(1,request.toString());s.executeUpdate();}
            try(var s=db.prepareStatement("DELETE FROM suspended_card_writes WHERE request_id=?")){s.setString(1,request.toString());s.executeUpdate();}
            db.commit();
        }catch(SQLException e){db.rollback();throw e;}finally{db.setAutoCommit(true);}
    }
    public Pending startTopUp(UUID id,String handle,int counter,int balance,int amount,String server,String actor) throws SQLException {
        return startTopUp(id,handle,counter,balance,amount,server,actor,null);
    }
    public Pending startTopUp(UUID id,String handle,int counter,int balance,int amount,String server,String actor,String terminal) throws SQLException {
        return startTopUp(id,handle,counter,balance,amount,server,actor,terminal,false);
    }
    public Pending startTopUp(UUID id,String handle,int counter,int balance,int amount,String server,String actor,String terminal,boolean counterAuthorized) throws SQLException {
        if(id==null||id.equals(new UUID(0,0))||handle==null||!handle.matches("[a-f0-9]{32}")||counter<0||counter>=32767||balance<0||balance>10_000_000||amount<1||amount>5_000_000)throw new IllegalArgumentException("Yêu cầu nạp tiền không hợp lệ.");
        db.setAutoCommit(false);
        try {
            Pending p=start(id,(counterAuthorized?"COUNTER_TOPUP:":"TOPUP:")+id,server,actor,terminal);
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
    public String maintenanceProof(UUID id)throws SQLException{
        try(var s=db.prepareStatement("SELECT proof FROM counter_maintenance_journal WHERE request_id=?")){s.setString(1,id.toString());try(var r=s.executeQuery()){return r.next()?r.getString(1):null;}}
    }
    public void saveMaintenanceProof(UUID id,String proof)throws SQLException{
        var p=pending();if(p==null||!p.requestId().equals(id)||!p.digest().startsWith("COUNTER_MAINT:")||!p.state().equals("WRITE_STARTED"))throw new SQLException("Missing counter maintenance write journal");
        try(var s=db.prepareStatement("INSERT INTO counter_maintenance_journal(request_id,proof) VALUES(?,?) ON CONFLICT(request_id) DO UPDATE SET proof=excluded.proof WHERE proof=excluded.proof")){s.setString(1,id.toString());s.setString(2,proof);if(s.executeUpdate()!=1)throw new SQLException("Conflicting counter maintenance proof");}
    }
    public Pending startTravel(UUID id,String request,String server,String actor) throws SQLException {
        return startTravel(id,request,server,actor,null);
    }
    public Pending startTravel(UUID id,String request,String server,String actor,String terminal) throws SQLException {
        return startTravel(id,request,server,actor,terminal,false);
    }
    public Pending startTravel(UUID id,String request,String server,String actor,String terminal,boolean counterAuthorized) throws SQLException {
        if(id==null||id.equals(new UUID(0,0))||request==null||request.isBlank())throw new IllegalArgumentException("Thiếu yêu cầu vé.");
        db.setAutoCommit(false);
        try {
            Pending p=start(id,(counterAuthorized?"COUNTER_PASS:":"TRAVEL:")+id,server,actor,terminal);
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
    public String counterPassProof(UUID id)throws SQLException{
        try(var s=db.prepareStatement("SELECT proof FROM counter_pass_proofs WHERE request_id=?")){s.setString(1,id.toString());try(var r=s.executeQuery()){return r.next()?r.getString(1):null;}}
    }
    public void saveCounterPassProof(UUID id,String proof)throws SQLException{
        var p=pending();if(p==null||!p.requestId().equals(id)||!p.digest().equals("COUNTER_PASS:"+id)||!p.state().equals("WRITE_STARTED"))throw new SQLException("Missing signed pass write journal");
        try(var s=db.prepareStatement("INSERT INTO counter_pass_proofs(request_id,proof) VALUES(?,?) ON CONFLICT(request_id) DO UPDATE SET proof=excluded.proof WHERE proof=excluded.proof")){s.setString(1,id.toString());s.setString(2,proof);if(s.executeUpdate()!=1)throw new SQLException("Conflicting signed pass proof");}
    }
    @Override public void close() throws SQLException { db.close(); }
}
