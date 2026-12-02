package vn.transport.desktop;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
import vn.transport.desktop.persistence.IssuanceJournal;

class TravelJournalTest {
 @TempDir Path temporary;
 @Test void travelRequestAndOutboxPersistAndBlockMixedWrites() throws Exception {
  Path file=temporary.resolve("journal.sqlite");UUID id=UUID.randomUUID();
  try(var j=new IssuanceJournal(file)){j.startTravel(id,"request-json","server","staff");assertThrows(java.sql.SQLException.class,()->j.startTopUp(UUID.randomUUID(),"a".repeat(32),0,0,100,"server","staff"));j.state(id,"RESERVED");j.state(id,"WRITE_STARTED");j.saveTravelReceipt(id,"receipt-json");}
  try(var j=new IssuanceJournal(file)){assertEquals("request-json",j.travel(id).request());assertEquals("receipt-json",j.travel(id).receipt());assertThrows(java.sql.SQLException.class,()->j.saveTravelReceipt(id,"changed"));j.cancelPreparing(id);assertNotNull(j.pending());j.complete(id);assertNull(j.travel(id));assertNull(j.pending());}
 }
}
