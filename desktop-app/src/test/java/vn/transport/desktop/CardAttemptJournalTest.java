package vn.transport.desktop;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import vn.transport.desktop.persistence.IssuanceJournal;
import static org.junit.jupiter.api.Assertions.*;
class CardAttemptJournalTest {
 @TempDir Path dir;
 @Test void failedPrewriteDoesNotKeepSharedSlotOrItsDraft()throws Exception{
  try(var j=new IssuanceJournal(dir.resolve("journal.sqlite"))){UUID old=UUID.randomUUID(),next=UUID.randomUUID();j.startTopUp(old,"a".repeat(32),0,0,100000,"server","staff","QUAY",true);j.state(old,"RESERVED");j.prepareFor(next,"server","staff","QUAY");assertNull(j.pending());assertNull(j.topUp(old));j.startTopUp(next,"b".repeat(32),0,0,200000,"server","staff","QUAY",true);assertEquals(next,j.pending().requestId());}
 }
 @Test void ambiguousWriteCanBeSuspendedAcrossRestartWithoutLosingItsProof()throws Exception{
  UUID old=UUID.randomUUID(),next=UUID.randomUUID();Path path=dir.resolve("journal.sqlite");
  try(var j=new IssuanceJournal(path)){j.startTopUp(old,"a".repeat(32),0,0,100000,"server","staff","QUAY",true);j.state(old,"RESERVED");j.state(old,"WRITE_STARTED");j.saveTopUpReceipt(old,"signed-proof");j.prepareFor(next,"server","staff","QUAY");assertNull(j.pending());assertEquals("signed-proof",j.topUp(old).receipt());j.startTopUp(next,"b".repeat(32),0,0,200000,"server","staff","QUAY",true);j.complete(next);}
  try(var j=new IssuanceJournal(path)){j.prepareFor(old,"server","staff","QUAY");assertEquals(old,j.pending().requestId());assertEquals("WRITE_STARTED",j.pending().state());assertEquals("signed-proof",j.topUp(old).receipt());j.complete(old);j.prepareFor(old,"server","staff","QUAY");assertNull(j.pending());}
 }
 @Test void anotherAccountOrDeviceCannotReplaceTheActiveWrite()throws Exception{
  try(var j=new IssuanceJournal(dir.resolve("journal.sqlite"))){UUID old=UUID.randomUUID();j.startTopUp(old,"a".repeat(32),0,0,100000,"server","staff","QUAY",true);j.state(old,"RESERVED");j.state(old,"WRITE_STARTED");assertThrows(IllegalStateException.class,()->j.prepareFor(UUID.randomUUID(),"server","other","QUAY"));assertThrows(IllegalStateException.class,()->j.prepareFor(UUID.randomUUID(),"server","staff","OTHER"));assertEquals(old,j.pending().requestId());}
 }
 @Test void lostWriteBoundaryAcknowledgementKeepsTheOriginalRequestAcrossAnotherOperation()throws Exception{
  UUID original=UUID.randomUUID(),other=UUID.randomUUID();Path path=dir.resolve("journal.sqlite");try(var j=new IssuanceJournal(path)){j.startTopUp(original,"a".repeat(32),0,0,100000,"server","staff","QUAY",true);j.state(original,"RESERVED");j.state(original,"WRITE_REQUESTED");j.prepareFor(other,"server","staff","QUAY");assertNull(j.pending());assertNotNull(j.topUp(original));}
  try(var j=new IssuanceJournal(path)){j.prepareFor(original,"server","staff","QUAY");assertEquals("WRITE_REQUESTED",j.pending().state());j.state(original,"WRITE_REQUESTED");j.state(original,"WRITE_STARTED");assertEquals("WRITE_STARTED",j.pending().state());}
 }
}
