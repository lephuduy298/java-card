package vn.transport.backend.issuance;

import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class TerminalBootstrapTest {
 @TempDir Path root;
 @Test void provisionsIndependentCounterBusAndMetroAndReusesOriginalKeys()throws Exception{
  JdbcTemplate db=mock(JdbcTemplate.class);Map<String,String> hashes=new HashMap<>();Set<String> roles=new HashSet<>();
  when(db.queryForList(anyString(),eq(String.class),anyString())).thenAnswer(call->{String value=hashes.get(call.getArgument(2,String.class));return value==null?List.of():List.of(value);});
  when(db.update(anyString(),any(),any(),any(),any())).thenAnswer(call->{hashes.put(call.getArgument(1,String.class),call.getArgument(4,String.class));roles.add(call.getArgument(3,String.class));return 1;});
  try(var methods=mockStatic(TerminalBootstrap.class,CALLS_REAL_METHODS)){
   methods.when(TerminalBootstrap::projectRoot).thenReturn(root);
   TerminalBootstrap bootstrap=new TerminalBootstrap(db,true);bootstrap.run(null);
   assertEquals(Set.of("QUAY_DICH_VU","TRAM_XE_BUYT","TRAM_TAU_DIEN"),roles);assertEquals(3,hashes.size());
   Map<Path,String> originals=new HashMap<>();
   for(String file:List.of("terminal-credentials.properties","bus-terminal-credentials.properties","metro-terminal-credentials.properties")){
    Path path=root.resolve(".local").resolve(file);Properties p=new Properties();try(var input=Files.newInputStream(path)){p.load(input);}
    assertTrue(p.getProperty("terminal.key").matches("[a-f0-9]{64}"));assertEquals(hashes.get(p.getProperty("terminal.id")),TerminalBootstrap.hash(p.getProperty("terminal.key")));originals.put(path,Files.readString(path));
   }
   bootstrap.run(null);for(var original:originals.entrySet())assertEquals(original.getValue(),Files.readString(original.getKey()));
   verify(db,times(3)).update(anyString(),any(),any(),any(),any());
  }
 }
 @Test void disabledBootstrapDoesNotCreateFilesOrAccessDatabase()throws Exception{
  JdbcTemplate db=mock(JdbcTemplate.class);new TerminalBootstrap(db,false).run(null);verifyNoInteractions(db);assertFalse(Files.exists(root.resolve(".local")));
 }
 @Test void registryMismatchPreservesCredentialAndStopsProvisioning()throws Exception{
  Path directory=Files.createDirectories(root.resolve(".local"));Path file=directory.resolve("terminal-credentials.properties");String content="terminal.id=EXISTING-COUNTER\nterminal.key="+"a".repeat(64);Files.writeString(file,content);
  JdbcTemplate db=mock(JdbcTemplate.class);when(db.queryForList(anyString(),eq(String.class),anyString())).thenReturn(List.of("wrong-registry-hash"));
  try(var methods=mockStatic(TerminalBootstrap.class,CALLS_REAL_METHODS)){
   methods.when(TerminalBootstrap::projectRoot).thenReturn(root);assertThrows(IllegalStateException.class,()->new TerminalBootstrap(db,true).run(null));
   assertEquals(content,Files.readString(file));assertFalse(Files.exists(directory.resolve("bus-terminal-credentials.properties")));verify(db,never()).update(anyString(),any(),any(),any(),any());
  }
 }
}
