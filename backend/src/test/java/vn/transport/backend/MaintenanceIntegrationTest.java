package vn.transport.backend;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import java.util.*;
import java.time.*;
import vn.transport.backend.issuance.*;
import vn.transport.backend.maintenance.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
@SpringBootTest @AutoConfigureMockMvc @ActiveProfiles("test") @Transactional
class MaintenanceIntegrationTest {
 @Test void directCounterPhotoIsKeptOnWebOnlyAfterConfirmedReadback()throws Exception{
  var image=new java.awt.image.BufferedImage(32,32,java.awt.image.BufferedImage.TYPE_INT_RGB);var out=new java.io.ByteArrayOutputStream();javax.imageio.ImageIO.write(image,"jpg",out);byte[] bytes=out.toByteArray();
  var o=service.prepareTerminalPhoto(new MaintenanceService.PhotoRequest(UUID.randomUUID(),handle,1,Base64.getEncoder().encodeToString(bytes)),actor,terminal,false);
  assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM card_photos WHERE card_handle=?",Integer.class,handle));
  service.confirm(o.id(),new MaintenanceService.Observation(o.id(),handle,"PHOTO",2,bytes.length,null,null,null,o.photoDigest()),actor,terminal);
  assertArrayEquals(bytes,db.queryForObject("SELECT content FROM card_photos WHERE card_handle=?",byte[].class,handle));
 }
 @Test void terminalPhotoRejectsUnboundedDimensionsBeforeDecode()throws Exception{
  var image=new java.awt.image.BufferedImage(97,1,java.awt.image.BufferedImage.TYPE_INT_RGB);var out=new java.io.ByteArrayOutputStream();javax.imageio.ImageIO.write(image,"jpg",out);
  assertThrows(IssuanceFailure.class,()->service.prepareTerminalPhoto(new MaintenanceService.PhotoRequest(UUID.randomUUID(),handle,1,Base64.getEncoder().encodeToString(out.toByteArray())),actor,terminal,false));
 }
 @Autowired JdbcTemplate db;@Autowired IssuanceService issuance;@Autowired MaintenanceService service;@Autowired MockMvc mvc;
 String handle;String terminal="MAINT-TEST";String actor="maint_staff";
 @BeforeEach void setup() {
  assertEquals("transport_admin_test",db.queryForObject("SELECT DATABASE()",String.class));
  db.update("INSERT IGNORE INTO terminals(terminal_id,name,role,key_hash) VALUES(?,'Test','QUAY_DICH_VU',?)",terminal,TerminalBootstrap.hash("d".repeat(64)));
  var c=issuance.reserve(UUID.randomUUID(),"Original",LocalDate.of(2000,1,1),0,actor,terminal);handle=c.cardHandle();
  issuance.confirm(UUID.fromString(c.id()),new IssuanceService.Confirmation(2,1,handle,c.cardCode(),c.fullName(),c.birthDate(),c.priorityCode()),actor,terminal);
 }
 MaintenanceService.Request request(UUID id,int rev,String name) {return new MaintenanceService.Request(id,handle,"PROFILE",rev,name,LocalDate.of(1999,2,3),2,0,null);}
 MaintenanceService.Observation observed(MaintenanceService.Operation o) {return new MaintenanceService.Observation(o.id(),handle,o.kind(),o.expectedRevision()+1,0,o.fullName(),o.birthDate(),o.priorityCode(),null);}
 @Test void versionReadbackAndIssuanceEvidencePreserved() {
  var o=service.reserve(request(UUID.randomUUID(),1,"Changed"),actor,terminal,false,false);
  assertEquals("Original",service.snapshot(handle).fullName());
  assertThrows(IssuanceFailure.class,()->service.confirm(o.id(),new MaintenanceService.Observation(o.id(),handle,"PROFILE",2,0,"Wrong",o.birthDate(),2,null),actor,terminal));
  service.confirm(o.id(),observed(o),actor,terminal);service.confirm(o.id(),observed(o),actor,terminal);
  assertEquals(2,service.snapshot(handle).revision());assertEquals("Changed",service.snapshot(handle).fullName());
  assertEquals("Original",db.queryForObject("SELECT full_name FROM card_issuances WHERE card_handle=?",String.class,handle));
  assertThrows(IssuanceFailure.class,()->service.reserve(request(UUID.randomUUID(),1,"Stale"),actor,terminal,false,false));
 }
 @Test void requestIdempotentConflictAndPendingBlock() {
  UUID id=UUID.randomUUID();var o=service.reserve(request(id,1,"Changed"),actor,terminal,false,false);
  assertEquals(o.id(),service.reserve(request(id,1,"Changed"),actor,terminal,false,false).id());
  assertThrows(IssuanceFailure.class,()->service.reserve(request(id,1,"Other"),actor,terminal,false,false));
  assertThrows(IssuanceFailure.class,()->service.reserve(request(UUID.randomUUID(),1,"Changed"),actor,terminal,false,false));
  assertThrows(IssuanceFailure.class,()->service.owned(id,"other",terminal));
 }
 @Test void browserClaimAndAuditorScope() throws Exception {
  UUID id=UUID.randomUUID();service.reserve(request(id,1,"Web Change"),actor,null,false,true);
  assertThrows(IssuanceFailure.class,()->service.claim(id,"other",terminal,true));
  service.claim(id,actor,terminal,false);assertEquals(terminal,service.owned(id,actor,terminal).terminalId());
  mvc.perform(get("/api/v1/cards/by-handle/"+handle+"/maintenance").with(user("audit").roles("AUDITOR"))).andExpect(status().isOk()).andExpect(jsonPath("masked").value(true)).andExpect(jsonPath("snapshot").doesNotExist());
  mvc.perform(get("/api/v1/cards/by-handle/"+handle+"/maintenance").with(user("other").roles("OPERATOR"))).andExpect(status().isForbidden());
  mvc.perform(post("/api/v1/card-operations").with(user("audit").roles("AUDITOR")).with(csrf()).contentType("application/json").content("{} ")).andExpect(status().isForbidden());
 }
 @Test void secretFieldsAndInvalidImageRejected() throws Exception {
  mvc.perform(post("/api/v1/card-operations").with(user(actor).roles("OPERATOR")).with(csrf()).contentType("application/json").content("{\"pin\":\"123456\"}")).andExpect(status().isBadRequest());
  assertThrows(IssuanceFailure.class,()->service.reserve(new MaintenanceService.Request(UUID.randomUUID(),handle,"PHOTO",1,null,null,null,2049,"a".repeat(64)),actor,terminal,false,false));
  assertThrows(IssuanceFailure.class,()->service.reserve(new MaintenanceService.Request(UUID.randomUUID(),handle,"PIN",1,null,null,null,0,"a".repeat(64)),actor,terminal,false,false));
 }
 @Test void pinConfirmContainsOnlyMetadataAndPhotoDigestMustMatch() {
  var o=service.reserve(new MaintenanceService.Request(UUID.randomUUID(),handle,"PIN",1,null,null,null,0,null),actor,terminal,false,false);
  service.confirm(o.id(),new MaintenanceService.Observation(o.id(),handle,"PIN",2,0,null,null,null,null),actor,terminal);
  var photo=service.reserve(new MaintenanceService.Request(UUID.randomUUID(),handle,"PHOTO",2,null,null,null,100,"a".repeat(64)),actor,terminal,false,false);
  assertThrows(IssuanceFailure.class,()->service.confirm(photo.id(),new MaintenanceService.Observation(photo.id(),handle,"PHOTO",3,100,null,null,null,"b".repeat(64)),actor,terminal));
  service.confirm(photo.id(),new MaintenanceService.Observation(photo.id(),handle,"PHOTO",3,100,null,null,null,"a".repeat(64)),actor,terminal);
  assertEquals(100,service.snapshot(handle).photoLength());
 }
}
