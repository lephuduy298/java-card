package vn.transport.desktop;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.UUID;
import vn.transport.desktop.persistence.IssuanceJournal;
import static org.junit.jupiter.api.Assertions.*;

class TopUpJournalTest {
 @TempDir Path temporary;
 @Test void terminalBindingSurvivesPreparingRestart()throws Exception{
  Path file=temporary.resolve("terminal.sqlite");UUID id=UUID.randomUUID();try(var j=new IssuanceJournal(file)){j.startTopUp(id,"a".repeat(32),0,0,100,"server","staff","QUAY-A");}
  try(var j=new IssuanceJournal(file)){assertEquals("QUAY-A",j.pending().terminalId());assertThrows(IllegalStateException.class,()->j.requireTerminal("QUAY-B"));j.requireTerminal("QUAY-A");}
 }
 @Test void intentAndOutboxSurviveRestartAndBlockOtherWrites() throws Exception {
  var file=temporary.resolve("journal.sqlite");var id=UUID.randomUUID();
  try(var j=new IssuanceJournal(file)) {
   j.startTopUp(id,"a".repeat(32),0,0,50000,"http://127.0.0.1:8080","staff");
   assertThrows(java.sql.SQLException.class,()->j.start("other","server","staff"));
   assertThrows(java.sql.SQLException.class,()->j.saveTopUpReceipt(id,"receipt"));
   j.state(id,"RESERVED");j.state(id,"WRITE_STARTED");j.saveTopUpReceipt(id,"receipt");
  }
  try(var j=new IssuanceJournal(file)) {
   assertEquals("WRITE_STARTED",j.pending().state());assertEquals(50000,j.topUp(id).amount());assertEquals("receipt",j.topUp(id).receipt());
   assertThrows(java.sql.SQLException.class,()->j.saveTopUpReceipt(id,"different"));
   j.complete(UUID.randomUUID());assertNotNull(j.topUp(id));
   j.complete(id);assertNull(j.pending());assertNull(j.topUp(id));
  }
 }
}
