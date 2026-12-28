package vn.transport.backend;

import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import vn.transport.backend.issuance.IssuanceController;
import vn.transport.backend.issuance.IssuanceService;
import java.util.List;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class CardPhotoControllerTest {
 @Test void photoResponseContainsImageAndDisablesCaching() throws Exception {
  var service=mock(IssuanceService.class);byte[] bytes={1,2,3};
  when(service.photo(any(),eq("staff"),eq(false),eq(false))).thenReturn(bytes);
  var mvc=MockMvcBuilders.standaloneSetup(new IssuanceController(service,mock(org.springframework.jdbc.core.JdbcTemplate.class),new com.fasterxml.jackson.databind.ObjectMapper())).build();
  var auth=new UsernamePasswordAuthenticationToken("staff","",List.of());
  mvc.perform(get("/api/v1/cards/00000000-0000-0000-0000-000000000001/photo").principal(auth))
   .andExpect(status().isOk()).andExpect(content().contentType("image/jpeg"))
   .andExpect(content().bytes(bytes)).andExpect(header().string("Cache-Control","no-store"));
 }
 @Test void cardWithoutPhotoReturnsNoContent() throws Exception {
  var service=mock(IssuanceService.class);
  var mvc=MockMvcBuilders.standaloneSetup(new IssuanceController(service,mock(org.springframework.jdbc.core.JdbcTemplate.class),new com.fasterxml.jackson.databind.ObjectMapper())).build();
  var auth=new UsernamePasswordAuthenticationToken("staff","",List.of());
  mvc.perform(get("/api/v1/cards/00000000-0000-0000-0000-000000000001/photo").principal(auth))
   .andExpect(status().isNoContent());
 }
}
