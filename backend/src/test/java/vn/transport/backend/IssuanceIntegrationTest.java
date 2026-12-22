package vn.transport.backend;
import com.fasterxml.jackson.databind.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.*;
import org.springframework.http.MediaType;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;

@SpringBootTest @AutoConfigureMockMvc @ActiveProfiles("test") @Transactional
class IssuanceIntegrationTest {
    @Autowired MockMvc mvc; @Autowired JdbcTemplate jdbc; @Autowired ObjectMapper json;
    private static final String TOKEN="a".repeat(64),TERMINAL="TEST-COUNTER-01";
    @BeforeEach void setup() {
        if(!"transport_admin_test".equals(jdbc.queryForObject("SELECT DATABASE()",String.class))) throw new IllegalStateException("Test DB required");
        jdbc.update("INSERT INTO terminals(terminal_id,name,role,key_hash) VALUES(?,'Test','QUAY_DICH_VU',?) ON DUPLICATE KEY UPDATE key_hash=VALUES(key_hash),enabled=1",TERMINAL,vn.transport.backend.issuance.TerminalBootstrap.hash(TOKEN));
    }
    private Map<String,Object> request(UUID id,String name) { return Map.of("clientRequestId",id,"fullName",name,"birthDate","2000-02-29","priorityCode",2); }
    private JsonNode reserve(UUID id,String name) throws Exception {
        return json.readTree(mvc.perform(post("/api/v1/terminal/issuances").with(user("issuer_a").roles("OPERATOR")).with(csrf())
            .header("X-Terminal-Id",TERMINAL).header("X-Terminal-Key",TOKEN).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(request(id,name))))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }
    private Map<String,Object> confirmation(JsonNode c) {
        return Map.of("protocolVersion",2,"profileVersion",1,"cardHandle",c.path("cardHandle").asText(),"cardCode",c.path("cardCode").asText(),"fullName",c.path("fullName").asText(),"birthDate","2000-02-29","priorityCode",2);
    }
    private ResultActions write(String path,Object data) throws Exception {
        return mvc.perform(post(path).with(user("issuer_a").roles("OPERATOR")).with(csrf()).header("X-Terminal-Id",TERMINAL).header("X-Terminal-Key",TOKEN).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(data)));
    }
    @Test void reservationIdempotentButDifferentPayloadAndActorAreRejected() throws Exception {
        UUID id=UUID.randomUUID(); JsonNode first=reserve(id,"Nguyễn Văn An"),again=reserve(id,"Nguyễn Văn An");
        assertEquals(first.path("id"),again.path("id")); assertEquals("ISSUING",first.path("status").asText());
        String code=first.path("cardCode").asText();assertTrue(code.matches("TC[0-9]{10,22}"));assertEquals(code,again.path("cardCode").asText());
        int year=Integer.parseInt(code.substring(2,6));long sequence=Long.parseLong(code.substring(6));
        assertEquals(sequence,jdbc.queryForObject("SELECT last_number FROM card_code_sequences WHERE code_year=?",Long.class,year));
        String next=reserve(UUID.randomUUID(),"Nguyễn Văn Bình").path("cardCode").asText();
        assertEquals(sequence+1,Long.parseLong(next.substring(6)));
        write("/api/v1/terminal/issuances",request(id,"Other")).andExpect(status().isConflict());
        mvc.perform(post("/api/v1/terminal/issuances").with(user("issuer_b").roles("OPERATOR")).with(csrf()).header("X-Terminal-Id",TERMINAL).header("X-Terminal-Key",TOKEN)
            .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(request(id,"Nguyễn Văn An")))).andExpect(status().isForbidden());
    }
    @Test void legacyCardCodesRemainUnchangedWhenRequestIsRetriedOrConfirmed() throws Exception {
        UUID request=UUID.randomUUID();JsonNode card=reserve(request,"Nguyễn Văn An");String original=card.path("cardCode").asText();
        String legacy="TC8DB1843431264681982B";
        jdbc.update("UPDATE card_issuances SET card_code=? WHERE id=?",legacy,card.path("id").asText());
        JsonNode replay=reserve(request,"Nguyễn Văn An");assertEquals(legacy,replay.path("cardCode").asText());
        int year=Integer.parseInt(original.substring(2,6));
        assertEquals(Long.parseLong(original.substring(6)),jdbc.queryForObject("SELECT last_number FROM card_code_sequences WHERE code_year=?",Long.class,year));
        write("/api/v1/terminal/issuances/"+card.path("id").asText()+"/confirm",confirmation(replay))
            .andExpect(status().isOk()).andExpect(jsonPath("cardCode").value(legacy)).andExpect(jsonPath("status").value("CONFIRMED"));
    }
    @Test void browserSessionAloneBadKeyDisabledTerminalAndAuditorCannotIssue() throws Exception {
        String payload=json.writeValueAsString(request(UUID.randomUUID(),"Name"));
        mvc.perform(post("/api/v1/terminal/issuances").with(user("admin").roles("ADMIN")).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(payload)).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/terminal/issuances").with(user("auditor").roles("AUDITOR")).with(csrf()).header("X-Terminal-Id",TERMINAL).header("X-Terminal-Key",TOKEN).contentType(MediaType.APPLICATION_JSON).content(payload)).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/terminal/issuances").with(user("admin").roles("ADMIN")).with(csrf()).header("X-Terminal-Id",TERMINAL).header("X-Terminal-Key","b".repeat(64)).contentType(MediaType.APPLICATION_JSON).content(payload)).andExpect(status().isForbidden());
        jdbc.update("UPDATE terminals SET enabled=0 WHERE terminal_id=?",TERMINAL);
        write("/api/v1/terminal/issuances",request(UUID.randomUUID(),"Name")).andExpect(status().isForbidden());
    }
    @Test void confirmRequiresMatchingReadbackAndDoesNotDuplicateOrDowngrade() throws Exception {
        JsonNode c=reserve(UUID.randomUUID(),"Nguyễn Văn An"); String path="/api/v1/terminal/issuances/"+c.path("id").asText();
        var wrong=new HashMap<>(confirmation(c));wrong.put("cardHandle","0".repeat(32));write(path+"/confirm",wrong).andExpect(status().isConflict());
        write(path+"/uncertain",Map.of()).andExpect(jsonPath("status").value("UNKNOWN"));
        JsonNode ack=json.readTree(write(path+"/confirm",confirmation(c)).andExpect(status().isOk()).andExpect(jsonPath("status").value("CONFIRMED")).andReturn().getResponse().getContentAsString());
        write(path+"/confirm",confirmation(c)).andExpect(status().isOk()).andExpect(jsonPath("confirmedAt").value(ack.path("confirmedAt").asText()));
        write(path+"/uncertain",Map.of()).andExpect(jsonPath("status").value("CONFIRMED"));
        assertEquals("TERMINAL_REPORTED",ack.path("evidenceLevel").asText());
    }
    @Test void listAndDetailRespectStaffScopeAndMaskAuditorPii() throws Exception {
        JsonNode c=reserve(UUID.randomUUID(),"Scope Name");String id=c.path("id").asText();
        mvc.perform(get("/api/v1/cards/"+id).with(user("issuer_b").roles("OPERATOR"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/cards?q="+c.path("cardCode").asText()).with(user("issuer_a").roles("OPERATOR")))
            .andExpect(status().isOk()).andExpect(jsonPath("total").value(1)).andExpect(jsonPath("items[0].fullName").value("Scope Name"));
        mvc.perform(get("/api/v1/cards/"+id).with(user("audit").roles("AUDITOR"))).andExpect(status().isOk()).andExpect(jsonPath("fullName").value("Đã ẩn")).andExpect(jsonPath("birthDate").isEmpty()).andExpect(jsonPath("priorityCode").value(-1));
        mvc.perform(get("/api/v1/cards?size=101").with(user("admin").roles("ADMIN"))).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/cards?status=BAD").with(user("admin").roles("ADMIN"))).andExpect(status().isBadRequest());
    }
    @Test void invalidProfilesNeverReserveAndPinIsNotAcceptedInHttp() throws Exception {
        write("/api/v1/terminal/issuances",request(UUID.randomUUID(),"ế".repeat(41))).andExpect(status().isBadRequest());
        var future=new HashMap<>(request(UUID.randomUUID(),"Name"));future.put("birthDate","2099-01-01");write("/api/v1/terminal/issuances",future).andExpect(status().isBadRequest());
        var secret=new HashMap<>(request(UUID.randomUUID(),"Name"));secret.put("pin","123456");write("/api/v1/terminal/issuances",secret).andExpect(status().isBadRequest());
        var missing=new HashMap<>(request(UUID.randomUUID(),"Name"));missing.remove("priorityCode");write("/api/v1/terminal/issuances",missing).andExpect(status().isBadRequest());
    }
    @Test void terminalLookupRequiresSameTerminalAndActor() throws Exception {
        UUID id=UUID.randomUUID();reserve(id,"Name");
        mvc.perform(get("/api/v1/terminal/issuances/by-client/"+id).with(user("issuer_a").roles("OPERATOR")).header("X-Terminal-Id",TERMINAL).header("X-Terminal-Key",TOKEN)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/terminal/issuances/by-client/"+id).with(user("issuer_b").roles("OPERATOR")).header("X-Terminal-Id",TERMINAL).header("X-Terminal-Key",TOKEN)).andExpect(status().isForbidden());
    }
}
