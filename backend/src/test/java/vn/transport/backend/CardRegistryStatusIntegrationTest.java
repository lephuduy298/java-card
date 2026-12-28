package vn.transport.backend;

import java.time.LocalDate;
import java.util.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import vn.transport.backend.issuance.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;

@SpringBootTest @AutoConfigureMockMvc @ActiveProfiles("test") @Transactional
class CardRegistryStatusIntegrationTest {
    @Autowired JdbcTemplate db;@Autowired IssuanceService issuance;@Autowired MockMvc mvc;@Autowired ObjectMapper json;
    private static final String TERMINAL="REGISTRY-STATUS-TEST",ACTOR="registry_status_admin",QUERY="Registry state";
    @BeforeEach void setup(){
        assertEquals("transport_admin_test",db.queryForObject("SELECT DATABASE()",String.class));
        db.update("INSERT INTO terminals(terminal_id,name,role,key_hash) VALUES(?,'Registry status','QUAY_DICH_VU',?)",TERMINAL,TerminalBootstrap.hash("e".repeat(64)));
    }
    private IssuanceService.Card card(String name,String management,boolean pinLocked){
        var c=issuance.reserve(UUID.randomUUID(),QUERY+" "+name,LocalDate.of(2000,1,1),0,ACTOR,TERMINAL);
        c=issuance.confirm(UUID.fromString(c.id()),new IssuanceService.Confirmation(2,1,c.cardHandle(),c.cardCode(),c.fullName(),c.birthDate(),0),ACTOR,TERMINAL);
        if(!management.equals("ACTIVE"))db.update("INSERT INTO card_management(card_handle,status) VALUES(?,?) ON DUPLICATE KEY UPDATE status=VALUES(status)",c.cardHandle(),management);
        if(pinLocked)db.update("INSERT INTO card_pin_status(card_handle,remaining_attempts,terminal_id,locked) VALUES(?,0,?,TRUE)",c.cardHandle(),TERMINAL);
        return c;
    }
    @Test void registryIncludesActualCardStatusAndPreservesIssuanceStatus()throws Exception{
        var expected=new HashMap<String,String>();
        for(String state:List.of("ACTIVE","LOCKED","LOST","SUSPENDED","RETIRED")){
            var c=card(state,state.equals("LOCKED")?"ACTIVE":state,!state.equals("ACTIVE"));expected.put(c.id(),state);
        }
        issuance.reserve(UUID.randomUUID(),QUERY+" not issued",LocalDate.of(2000,1,1),0,ACTOR,TERMINAL);
        var response=mvc.perform(get("/api/v1/cards").param("q",QUERY).param("status","CONFIRMED").with(user(ACTOR).roles("ADMIN"))).andExpect(status().isOk()).andExpect(jsonPath("total").value(5)).andReturn();
        var items=json.readTree(response.getResponse().getContentAsString()).path("items");assertEquals(5,items.size());
        for(var item:items){assertEquals("CONFIRMED",item.path("status").asText());assertEquals(expected.get(item.path("id").asText()),item.path("managementStatus").asText());}
    }
    @Test void statusFilteringAndTotalsAreAppliedBeforePagination()throws Exception{
        card("active","ACTIVE",false);card("locked first","ACTIVE",true);card("lost","LOST",true);card("locked last","ACTIVE",true);
        Set<String> ids=new HashSet<>();
        for(int page=0;page<2;page++){
            var response=mvc.perform(get("/api/v1/cards").param("q",QUERY).param("status","CONFIRMED").param("managementStatus","LOCKED").param("size","1").param("page",""+page).with(user(ACTOR).roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("total").value(2)).andExpect(jsonPath("items[0].managementStatus").value("LOCKED")).andReturn();
            assertTrue(ids.add(json.readTree(response.getResponse().getContentAsString()).path("items").get(0).path("id").asText()));
        }
        mvc.perform(get("/api/v1/cards").param("q",QUERY).param("status","CONFIRMED").param("managementStatus","LOST").with(user(ACTOR).roles("ADMIN")))
            .andExpect(status().isOk()).andExpect(jsonPath("total").value(1)).andExpect(jsonPath("items[0].managementStatus").value("LOST"));
    }
    @Test void emptyAndInvalidFiltersRemainSafeAndUsersCannotReadTheRegistry()throws Exception{
        mvc.perform(get("/api/v1/cards").param("q","registry-unmatched-"+UUID.randomUUID()).with(user(ACTOR).roles("ADMIN"))).andExpect(status().isOk()).andExpect(jsonPath("items").isEmpty());
        mvc.perform(get("/api/v1/cards").param("managementStatus","BAD").with(user(ACTOR).roles("ADMIN"))).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/cards").param("managementStatus","LOCKED").with(user("passenger").roles("USER"))).andExpect(status().isForbidden());
    }
}
