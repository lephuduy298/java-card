package vn.transport.desktop;
import java.nio.file.*;
import java.sql.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import vn.transport.desktop.persistence.IssuanceJournal;
import static org.junit.jupiter.api.Assertions.*;

class RetiredIssuanceJournalTest {
 @TempDir Path dir;
 @Test void prewriteWebIssuanceIsPreservedInArchiveAndReleasesSharedSlot()throws Exception{
  for(String state:List.of("PREPARING","RESERVED")){
   Path file=dir.resolve(state+".sqlite");UUID id=UUID.randomUUID();String digest="ISSUE:WEB:"+UUID.randomUUID();
   try(var journal=new IssuanceJournal(file)){
    journal.start(id,digest,"http://localhost:8080","web-admin","QUAY-OLD");if(state.equals("RESERVED"))journal.state(id,state);
    assertEquals(1,journal.retireUnwrittenWebIssuance());assertNull(journal.pending());assertEquals(0,journal.retireUnwrittenWebIssuance());
    journal.start(UUID.randomUUID(),"MAINT:new-pin-operation","http://localhost:8080","device-new","QUAY-NEW");assertNotNull(journal.pending());
   }
   try(var db=DriverManager.getConnection("jdbc:sqlite:"+file);var s=db.createStatement();var r=s.executeQuery("SELECT * FROM retired_web_issuances")){
    assertTrue(r.next());assertEquals(id.toString(),r.getString("request_id"));assertEquals(digest,r.getString("digest"));assertEquals(state,r.getString("state"));assertEquals("web-admin",r.getString("actor"));assertEquals("QUAY-OLD",r.getString("terminal_id"));assertFalse(r.next());
   }
  }
 }
 @Test void uncertainIssuanceOtherOperationsAndFinancialEvidenceRemainActive()throws Exception{
  for(String digest:List.of("ISSUE:WEB:"+UUID.randomUUID(),"MAINT:PIN","MAINT:WEB:"+UUID.randomUUID(),"TOPUP:"+UUID.randomUUID(),"COUNTER_TOPUP:"+UUID.randomUUID(),"TRAVEL:"+UUID.randomUUID())){
   Path file=dir.resolve(UUID.randomUUID()+".sqlite");UUID id=UUID.randomUUID();
   try(var journal=new IssuanceJournal(file)){
    journal.start(id,digest,"server","actor","QUAY-TEST");journal.state(id,"RESERVED");journal.state(id,"WRITE_STARTED");
    assertEquals(0,journal.retireUnwrittenWebIssuance());assertEquals(id,journal.pending().requestId());assertEquals("WRITE_STARTED",journal.pending().state());
   }
  }
 }
 @Test void preparingMaintenanceAndMoneyIntentsAreNotRetired()throws Exception{
  for(String digest:List.of("MAINT:PIN","TOPUP:pending","COUNTER_TOPUP:pending","TRAVEL:pending")){
   try(var journal=new IssuanceJournal(dir.resolve(UUID.randomUUID()+".sqlite"))){UUID id=UUID.randomUUID();journal.start(id,digest,"server","actor",null);assertEquals(0,journal.retireUnwrittenWebIssuance());assertEquals(id,journal.pending().requestId());}
  }
 }
}
