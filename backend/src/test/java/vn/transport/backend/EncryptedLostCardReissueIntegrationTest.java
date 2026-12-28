package vn.transport.backend;

import java.nio.file.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.context.*;
import org.springframework.transaction.annotation.Transactional;
import vn.transport.backend.security.storage.DatabaseKeyRing;

@SpringBootTest(properties={"app.top-up.key-file=target/encrypted-test-authority.key"})
@AutoConfigureMockMvc @ActiveProfiles("encrypted") @Transactional
class EncryptedLostCardReissueIntegrationTest extends LostCardReissueContract {
 private static final Path KEY=Path.of("target/encrypted-integration.keys").toAbsolutePath();
 @DynamicPropertySource static void keys(DynamicPropertyRegistry registry)throws Exception{if(!Files.exists(KEY))DatabaseKeyRing.createNew(KEY);registry.add("app.storage.key-file",()->KEY.toString());}
}
