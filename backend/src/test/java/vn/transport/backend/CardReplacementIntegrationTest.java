package vn.transport.backend;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;

@SpringBootTest @AutoConfigureMockMvc @ActiveProfiles("test")
class CardReplacementIntegrationTest {
 @Autowired MockMvc mvc;
 @Test void oldReplacementEndpointsAreRetiredAndStillAdminOnly()throws Exception{
  for(String endpoint:new String[]{"/api/v1/admin/users/1/card-replacements","/api/v1/admin/users/1/card-replacements/00000000-0000-4000-8000-000000000001/recovery-code"}){
   mvc.perform(post(endpoint).with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json").content("{}")).andExpect(status().isGone()).andExpect(jsonPath("code").value("REPLACEMENT_RETIRED"));
   mvc.perform(post(endpoint).with(user("passenger").roles("USER")).with(csrf()).contentType("application/json").content("{}")).andExpect(status().isForbidden());
  }
 }
}
