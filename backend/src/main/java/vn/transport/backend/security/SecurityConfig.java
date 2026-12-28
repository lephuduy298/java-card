package vn.transport.backend.security;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.*;
import org.springframework.security.authentication.*;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.*;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.*;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import vn.transport.backend.identity.UserStore;
import vn.transport.backend.common.ApiError;
@Configuration
public class SecurityConfig {
    @Bean PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(12); }
    @Bean AuthenticationManager authenticationManager(UserStore users, PasswordEncoder encoder) {
        var provider = new DaoAuthenticationProvider(users); provider.setPasswordEncoder(encoder);
        return new ProviderManager(provider);
    }
    @Bean HttpSessionSecurityContextRepository contextRepository() { return new HttpSessionSecurityContextRepository(); }
    @Bean HttpSessionCsrfTokenRepository csrfRepository() { return new HttpSessionCsrfTokenRepository(); }
    @Bean ChangeSessionIdAuthenticationStrategy sessionStrategy() { return new ChangeSessionIdAuthenticationStrategy(); }
    @Bean SecurityFilterChain filterChain(HttpSecurity http, ObjectMapper mapper, org.springframework.jdbc.core.JdbcTemplate jdbc,
            HttpSessionSecurityContextRepository context, HttpSessionCsrfTokenRepository csrf, vn.transport.backend.bridge.BridgeGrants grants, UserStore users) throws Exception {
        http.securityContext(c -> c.securityContextRepository(context))
            .addFilterAfter(new AccountAccessFilter(jdbc,users,mapper),org.springframework.security.web.context.SecurityContextHolderFilter.class)
            .addFilterBefore(new vn.transport.backend.bridge.BridgeGrantFilter(grants,jdbc,mapper),CsrfFilter.class)
            .addFilterBefore(new vn.transport.backend.issuance.TerminalCredentialFilter(jdbc,mapper),org.springframework.security.web.access.intercept.AuthorizationFilter.class)
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
            .csrf(c -> c.ignoringRequestMatchers(r -> r.getAttribute("bridgeGrant")!=null).csrfTokenRepository(csrf).csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler()))
            .authorizeHttpRequests(a -> a
                .requestMatchers("/api/v1/auth/csrf", "/api/v1/auth/login", "/api/v1/auth/account-code", "/api/v1/health", "/error").permitAll()
                .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
                .requestMatchers("/api/v1/me").hasAnyRole("ADMIN","USER")
                .requestMatchers("/api/v1/customer/**").hasRole("USER")
                .requestMatchers("/api/v1/terminal/**").hasAnyRole("ADMIN","TERMINAL")
                .requestMatchers("/api/v1/**").hasRole("ADMIN")
                .anyRequest().denyAll())
            .exceptionHandling(e -> e
                .authenticationEntryPoint((req,res,ex) -> write(mapper,res,401,"AUTH_REQUIRED","Vui lòng đăng nhập."))
                .accessDeniedHandler((req,res,ex) -> write(mapper,res,403,"ACCESS_DENIED","Bạn không có quyền hoặc phiên bảo vệ yêu cầu đã hết hạn.")))
            .logout(l -> l.logoutUrl("/api/v1/auth/logout").deleteCookies("TRANSPORT_SESSION")
                .logoutSuccessHandler((req,res,auth) -> res.setStatus(204)))
            .requestCache(c -> c.disable())
            .httpBasic(c -> c.disable()).formLogin(c -> c.disable());
        return http.build();
    }
    private static void write(ObjectMapper mapper, HttpServletResponse response, int status, String code, String message) throws java.io.IOException {
        response.setStatus(status); response.setContentType("application/json;charset=UTF-8");
        mapper.writeValue(response.getOutputStream(), new ApiError(code,message));
    }
}
