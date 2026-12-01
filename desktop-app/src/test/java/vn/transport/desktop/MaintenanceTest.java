package vn.transport.desktop;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import vn.transport.desktop.application.*;
import vn.transport.desktop.persistence.IssuanceJournal;
import static org.junit.jupiter.api.Assertions.*;
class MaintenanceTest {
 @TempDir Path temporary;
 @Test void photoIsBoundedDecodableJpegAndInvalidInputRejected() throws Exception {
  BufferedImage source=new BufferedImage(600,800,BufferedImage.TYPE_INT_RGB);Path input=temporary.resolve("photo.png");ImageIO.write(source,"png",input.toFile());
  byte[] small=PhotoPreparation.prepare(input);assertTrue(small.length<=2048);var decoded=ImageIO.read(new java.io.ByteArrayInputStream(small));assertNotNull(decoded);assertTrue(decoded.getWidth()<=96&&decoded.getHeight()<=96);
  Path invalid=temporary.resolve("invalid.png");Files.writeString(invalid,"not an image");assertThrows(IllegalArgumentException.class,()->PhotoPreparation.prepare(invalid));
 }
 @Test void onlyDefinitelyUnsubmittedJournalCanBeDiscarded() throws Exception {
  try(var j=new IssuanceJournal(temporary.resolve("journal.sqlite"))) {
   UUID id=j.start("MAINT:metadata","http://127.0.0.1:8080","staff").requestId();j.state(id,"RESERVED");j.cancelPreparing(id);assertNotNull(j.pending());
   j.state(id,"WRITE_STARTED");j.cancelPreparing(id);assertNotNull(j.pending());j.complete(id);
   UUID second=j.start("MAINT:metadata","http://127.0.0.1:8080","staff").requestId();j.cancelPreparing(UUID.randomUUID());assertNotNull(j.pending());j.cancelPreparing(second);assertNull(j.pending());
  }
 }
}
