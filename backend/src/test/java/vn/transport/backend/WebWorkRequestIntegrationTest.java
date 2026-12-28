package vn.transport.backend;
import java.util.*;
import java.time.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import vn.transport.backend.issuance.*;
import vn.transport.backend.maintenance.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
@SpringBootTest @AutoConfigureMockMvc @ActiveProfiles("test") @Transactional
class WebWorkRequestIntegrationTest {
 @Autowired JdbcTemplate db;@Autowired IssuanceService issuance;@Autowired MaintenanceService operations;@Autowired RequestPhotoStore photos;@Autowired MockMvc mvc;
 String actor="web_staff",terminal="WEB-TEST-COUNTER";
 @BeforeEach void setup(){assertEquals("transport_admin_test",db.queryForObject("SELECT DATABASE()",String.class));db.update("INSERT IGNORE INTO terminals(terminal_id,name,role,key_hash) VALUES(?,'Test','QUAY_DICH_VU',?)",terminal,TerminalBootstrap.hash("e".repeat(64)));}
 static String image(int color)throws Exception {var b=new BufferedImage(100,120,BufferedImage.TYPE_INT_RGB);var g=b.createGraphics();g.setColor(new java.awt.Color(color));g.fillRect(0,0,100,120);g.dispose();var out=new ByteArrayOutputStream();ImageIO.write(b,"png",out);return Base64.getEncoder().encodeToString(out.toByteArray());}
 IssuanceService.Card draft(UUID id,String photo){return issuance.prepareWeb(id,"Hồ Sơ Web",LocalDate.of(2000,1,1),0,photo,actor);}
 IssuanceService.Card confirm(IssuanceService.Card c){return issuance.confirm(UUID.fromString(c.id()),new IssuanceService.Confirmation(2,1,c.cardHandle(),c.cardCode(),c.fullName(),c.birthDate(),c.priorityCode()),actor,terminal);}
 @Test void webRequestIsImmutableAndIdempotentBeforeAndAfterClaim()throws Exception {
  UUID id=UUID.randomUUID();String pic=image(0x123456);var c=draft(id,pic);assertNull(c.terminalId());assertEquals("WEB",c.requestSource());assertEquals("ISSUING",c.status());
  assertEquals(c.id(),draft(id,pic).id());issuance.claim(UUID.fromString(c.id()),actor,terminal);assertEquals(c.id(),draft(id,pic).id());
  assertThrows(IssuanceFailure.class,()->draft(id,image(0xffffff)));assertThrows(IssuanceFailure.class,()->issuance.claim(UUID.fromString(c.id()),"other",terminal));assertThrows(IssuanceFailure.class,()->issuance.claim(UUID.fromString(c.id()),actor,"OTHER-COUNTER"));
  assertTrue(issuance.queue(actor,terminal).isEmpty());
 }
 @Test void initialPhotoHasSeparateRecoverableReceiptAndPayloadIsPurged()throws Exception {
  var c=draft(UUID.randomUUID(),image(0x123456));issuance.claim(UUID.fromString(c.id()),actor,terminal);var ack=confirm(c);assertNotNull(ack.photoOperationId());assertEquals(ack.photoOperationId(),confirm(ack).photoOperationId());
  var id=UUID.fromString(ack.photoOperationId());var o=operations.owned(id,actor,terminal);assertEquals(1,o.expectedRevision());assertEquals(0,operations.snapshot(c.cardHandle()).photoLength());
  byte[] bytes=operations.requestPhoto(id,actor,terminal);assertTrue(bytes.length<=2048);assertNotNull(ImageIO.read(new java.io.ByteArrayInputStream(bytes)));
  assertPhoto(c,bytes);
  operations.confirm(id,new MaintenanceService.Observation(id,c.cardHandle(),"PHOTO",2,bytes.length,null,null,null,o.photoDigest()),actor,terminal);
  assertPhoto(c,bytes);
  mvc.perform(get("/api/v1/cards/"+c.id()+"/photo").with(user("other").roles("USER"))).andExpect(status().isForbidden());
  mvc.perform(get("/api/v1/cards/"+c.id()+"/photo").with(user("audit").roles("USER"))).andExpect(status().isForbidden());
  assertThrows(IssuanceFailure.class,()->photos.operation(id));assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM issuance_request_photos WHERE issuance_id=?",Integer.class,c.id()));assertEquals(2,operations.snapshot(c.cardHandle()).revision());
  assertTrue(issuance.queue(actor,terminal).stream().noneMatch(x->x.id().equals(c.id())));
  assertEquals("Hồ Sơ Web",db.queryForObject("SELECT full_name FROM card_issuances WHERE id=?",String.class,c.id()));
 }
 void assertPhoto(IssuanceService.Card c,byte[] bytes)throws Exception {
  mvc.perform(get("/api/v1/cards/"+c.id()+"/photo").with(user(actor).roles("ADMIN")))
   .andExpect(status().isOk()).andExpect(content().contentType("image/jpeg")).andExpect(content().bytes(bytes))
   .andExpect(header().string("Cache-Control","no-store"));
 }
 @Test void replacePhotoIsWebPreparedAndConflictsWithPendingProfile()throws Exception {
  var c=draft(UUID.randomUUID(),null);issuance.claim(UUID.fromString(c.id()),actor,terminal);confirm(c);
  // This test exercises an existing card whose initial PIN has already been changed.
  db.update("UPDATE card_issuances SET pin_change_required=FALSE WHERE id=?",c.id());UUID id=UUID.randomUUID();String pic=image(0xabc123);
  var r=new MaintenanceService.PhotoRequest(id,c.cardHandle(),1,pic);var o=operations.preparePhoto(r,actor,false);operations.claim(id,actor,terminal,false);assertEquals(id,operations.preparePhoto(r,actor,false).id());
  assertThrows(IssuanceFailure.class,()->operations.preparePhoto(new MaintenanceService.PhotoRequest(id,c.cardHandle(),1,image(0xff00ff)),actor,false));
  assertThrows(IssuanceFailure.class,()->operations.preparePhoto(new MaintenanceService.PhotoRequest(UUID.randomUUID(),c.cardHandle(),1,pic),actor,false));
  assertThrows(IssuanceFailure.class,()->operations.requestPhoto(id,"other",terminal));assertEquals(o.photoLength(),operations.requestPhoto(id,actor,terminal).length);
  operations.confirm(id,new MaintenanceService.Observation(id,c.cardHandle(),"PHOTO",2,o.photoLength(),null,null,null,o.photoDigest()),actor,terminal);
  byte[] expected=photos.prepare(pic).content();assertPhoto(c,expected);
  var next=operations.preparePhoto(new MaintenanceService.PhotoRequest(UUID.randomUUID(),c.cardHandle(),2,image(0xffffff)),actor,false);
  assertPhoto(c,expected);
  operations.claim(next.id(),actor,terminal,false);byte[] replacement=operations.requestPhoto(next.id(),actor,terminal);
  operations.confirm(next.id(),new MaintenanceService.Observation(next.id(),c.cardHandle(),"PHOTO",3,replacement.length,null,null,null,next.photoDigest()),actor,terminal);
  assertPhoto(c,replacement);
  assertEquals("CONFIRMED",operations.preparePhoto(r,actor,false).status());assertThrows(IssuanceFailure.class,()->photos.operation(id));
 }
 @Test void webCannotReceivePinOrActAsTerminalAndAuditorCannotPrepare()throws Exception {
  mvc.perform(post("/api/v1/issuance-requests").with(user(actor).roles("ADMIN")).with(csrf()).contentType("application/json").content("{\"pin\":\"123456\"}")).andExpect(status().isBadRequest());
  mvc.perform(post("/api/v1/card-photo-requests").with(user("audit").roles("USER")).with(csrf()).contentType("application/json").content("{}")).andExpect(status().isForbidden());
  mvc.perform(get("/api/v1/terminal/issuance-requests").with(user(actor).roles("ADMIN"))).andExpect(status().isForbidden());
  mvc.perform(post("/api/v1/issuance-requests").with(user("audit").roles("USER")).with(csrf()).contentType("application/json").content("{\"clientRequestId\":\""+UUID.randomUUID()+"\",\"fullName\":\"Name\",\"birthDate\":\"2000-01-01\",\"priorityCode\":0}")).andExpect(status().isForbidden());
 }
 @Test void invalidOrOversizedPhotoNeverCreatesRequest() {
  assertThrows(IssuanceFailure.class,()->draft(UUID.randomUUID(),Base64.getEncoder().encodeToString("not image".getBytes())));
  assertThrows(IssuanceFailure.class,()->photos.prepare("a".repeat(2_800_001)));
 }
 @Test void failedBeforeWriteIsClosedWithoutDeletingItsRecordOrPhotoAndCannotBeReused()throws Exception{
  UUID request=UUID.randomUUID();var card=draft(request,image(0x123456));
  assertEquals("FAILED",issuance.discardWeb(request,actor,true).status());assertEquals("FAILED",issuance.discardWeb(request,actor,true).status());
  assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM issuance_request_photos WHERE issuance_id=?",Integer.class,card.id()));
  assertThrows(IssuanceFailure.class,()->draft(request,image(0x123456)));assertThrows(IssuanceFailure.class,()->issuance.claim(UUID.fromString(card.id()),actor,terminal));
  assertTrue(issuance.queue(actor,terminal).isEmpty());
 }
 @Test void unknownWriteEvidenceRemainsConfirmableWithoutAnIssuanceQueue()throws Exception{
  UUID request=UUID.randomUUID();var card=draft(request,null);issuance.claim(UUID.fromString(card.id()),actor,terminal);
  assertEquals("UNKNOWN",issuance.discardWeb(request,actor).status());assertTrue(issuance.queue(actor,terminal).isEmpty());
  var confirmed=confirm(card);assertEquals("CONFIRMED",confirmed.status());assertEquals("CONFIRMED",issuance.discardWeb(request,actor).status());
 }
 @Test void onlyCreatorWithCsrfCanDiscardAndTheEndpointNeverCreatesAnotherRequest()throws Exception{
  UUID request=UUID.randomUUID();draft(request,null);
  mvc.perform(post("/api/v1/issuance-requests/"+request+"/discard").with(user(actor).roles("ADMIN"))).andExpect(status().isForbidden());
  mvc.perform(post("/api/v1/issuance-requests/"+request+"/discard").with(user("other").roles("USER")).with(csrf())).andExpect(status().isForbidden());
  mvc.perform(post("/api/v1/issuance-requests/"+request+"/discard").with(user(actor).roles("ADMIN")).with(csrf())).andExpect(status().isOk()).andExpect(jsonPath("status").value("UNKNOWN"));
  assertNull(issuance.discardWeb(UUID.randomUUID(),actor));
 }
}
