package vn.kehoach;

import java.util.*;
import org.springframework.context.annotation.*;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

@Configuration
class Access {
    @Bean BCryptPasswordEncoder encoder() { return new BCryptPasswordEncoder(12); }

    @Bean @Profile("demo & !prod")
    UserDetailsService demoUsers(BCryptPasswordEncoder encoder) {
        var users = new InMemoryUserDetailsManager();
        for (String role : List.of("admin","member","viewer"))
            users.createUser(User.withUsername(role).password(encoder.encode("DuAn@2026")).roles(role.toUpperCase(Locale.ROOT)).build());
        return users;
    }

    @Bean @Profile("prod & !demo")
    UserDetailsService accounts(Environment env) {
        var users = new InMemoryUserDetailsManager();
        for (String role : List.of("ADMIN","MEMBER","VIEWER")) {
            String hash = env.getRequiredProperty("KH_" + role + "_HASH");
            if (!hash.matches("\\$2[aby]\\$\\d{2}\\$[./A-Za-z0-9]{53}")) throw new IllegalStateException(role);
            users.createUser(User.withUsername(env.getRequiredProperty("KH_" + role + "_USER"))
                .password(hash).roles(role).build());
        }
        return users;
    }

    @Bean SecurityFilterChain security(HttpSecurity http) throws Exception {
        return http.authorizeHttpRequests(auth -> auth
            .requestMatchers("/", "/index.html","/*.js","/*.css","/*.svg","/api/session","/error").permitAll()
            .requestMatchers(HttpMethod.GET, "/api/data").hasAnyRole("ADMIN","MEMBER","VIEWER")
            .requestMatchers(HttpMethod.PUT, "/api/tasks/*").hasAnyRole("ADMIN","MEMBER")
            .requestMatchers("/api/**").hasRole("ADMIN").anyRequest().denyAll())
            .headers(h -> h.contentSecurityPolicy(c -> c.policyDirectives(
                "default-src 'self'; style-src 'self' 'unsafe-inline'; object-src 'none'; frame-ancestors 'none'; base-uri 'none'; form-action 'self'")))
            .exceptionHandling(e -> e.authenticationEntryPoint((r,s,x) -> s.setStatus(401)))
            .formLogin(f -> f.loginProcessingUrl("/login")
                .successHandler((r,s,a) -> s.setStatus(204)).failureHandler((r,s,x) -> s.setStatus(401)).permitAll())
            .logout(l -> l.logoutSuccessHandler((r,s,a) -> s.setStatus(204)))
            .build();
    }
}

@RestController
class SessionController {
    private final Environment env;
    SessionController(Environment env) { this.env = env; }

    @GetMapping("/api/session")
    Map<String,Object> session(Authentication user, CsrfToken token) {
        return Map.of("csrf",token.getToken(),"demo",env.matchesProfiles("demo"),
            "user",user == null ? "" : user.getName(),
            "role",user == null ? "" : user.getAuthorities().iterator().next().getAuthority().substring(5));
    }
}
