package vn.transport.backend.security.storage;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.boot.*;
import org.springframework.context.annotation.Configuration;
import vn.transport.backend.common.ProjectFiles;
import static org.junit.jupiter.api.Assertions.*;

class LocalRunConfigurationTest {
    @Configuration(proxyBeanMethods=false) static class Probe { }
    private SpringApplication probe(){var app=new SpringApplication(Probe.class);app.setWebApplicationType(WebApplicationType.NONE);app.setRegisterShutdownHook(false);return app;}
    @Test void ordinaryRunUsesOriginalDbAndBootstrapWithEncryption(){
        try(var context=probe().run("--spring.main.banner-mode=off")){
            var env=context.getEnvironment();
            assertEquals("local-encrypted",env.getDefaultProfiles()[0]);
            assertEquals(true,env.getProperty("app.storage.encrypted",Boolean.class));
            assertTrue(env.getProperty("spring.datasource.url").startsWith("jdbc:mysql://127.0.0.1:3306/transport_admin?"));
            assertEquals("root",env.getProperty("spring.datasource.username"));
            assertEquals("admin",env.getProperty("app.bootstrap.username"));
            assertEquals(true,env.getProperty("app.bootstrap.enabled",Boolean.class));
            assertTrue(env.getProperty("spring.flyway.locations").contains("db/encrypted"));
            assertTrue(ProjectFiles.resolve(env.getProperty("app.storage.key-file")).endsWith(Path.of(".local/admin-encrypted-demo/database.keys")));
        }
    }
    @Test void explicitTestProfileDoesNotInheritLocalEncryption(){
        try(var context=probe().run("--spring.profiles.active=test","--spring.main.banner-mode=off")){
            assertFalse(context.getEnvironment().getProperty("app.storage.encrypted",Boolean.class,false));
        }
    }
}
