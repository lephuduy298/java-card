package vn.transport.backend.security.storage;

import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class DatabaseKeyRingTest {
    @TempDir Path directory;
    @Test void explicitProvisionReloadAndNoOverwrite()throws Exception{
        Path file=directory.resolve("keys/database.properties");DatabaseKeyRing.createNew(file);
        byte[] original=Files.readAllBytes(file);var first=DatabaseKeyRing.load(file);
        byte[] encrypted=first.encrypt("card_photos","handle","content",new byte[]{1,2,3});
        assertArrayEquals(new byte[]{1,2,3},DatabaseKeyRing.load(file).decrypt("card_photos","handle","content",encrypted));
        assertThrows(FileAlreadyExistsException.class,()->DatabaseKeyRing.createNew(file));assertArrayEquals(original,Files.readAllBytes(file));
    }
    @Test void missingFileDoesNotRegenerateAKey(){
        Path file=directory.resolve("missing.properties");assertThrows(java.io.IOException.class,()->DatabaseKeyRing.load(file));assertFalse(Files.exists(file));
    }
    @Test void invalidKeyFilesAreRejectedWithoutPrintingSecrets()throws Exception{
        Path file=directory.resolve("bad.properties");
        String secret=Base64.getEncoder().encodeToString(new byte[32]);
        for(String contents:List.of("", "format=2\n", "format=1\nactive=v1\ndata.v1="+secret+"\nlookup="+secret+"\n", "format=1\nactive=v1\ndata.v1=secret-value\nlookup="+secret+"\n")){
            Files.writeString(file,contents);Exception error=assertThrows(java.io.IOException.class,()->DatabaseKeyRing.load(file));
            assertFalse(error.toString().contains(secret));assertFalse(error.toString().contains("secret-value"));
        }
    }
}
