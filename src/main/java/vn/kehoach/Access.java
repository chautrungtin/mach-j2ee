package vn.kehoach;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.context.annotation.*;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.filter.OncePerRequestFilter;

@Configuration
class Access {
    @Bean BCryptPasswordEncoder encoder() { return new BCryptPasswordEncoder(12); }

    @Bean SecurityFilterChain security(HttpSecurity http,AccountDirectory accounts,AuthLimits limits, Environment env) throws Exception {
        boolean showcase = env.matchesProfiles("showcase");
        var guard=new OncePerRequestFilter() {
            @Override
            protected void doFilterInternal(HttpServletRequest req,HttpServletResponse res,FilterChain chain)
                    throws ServletException,IOException {
                if (showcase && !"GET".equals(req.getMethod()) && !"HEAD".equals(req.getMethod())
                        && !("POST".equals(req.getMethod()) && Set.of("/login","/logout")
                            .contains(req.getRequestURI().substring(req.getContextPath().length())))) {
                    res.setStatus(403);
                    return;
                }
                var auth=SecurityContextHolder.getContext().getAuthentication();
                if (auth!=null && auth.getPrincipal() instanceof AccountPrincipal p && !accounts.active(p)) {
                    SecurityContextHolder.clearContext();
                    if (req.getSession(false)!=null) req.getSession(false).invalidate();
                    if ("GET".equals(req.getMethod()) && (req.getContextPath()+"/").equals(req.getRequestURI())) {
                        chain.doFilter(req,res);
                        return;
                    }
                    res.setStatus(401);
                    return;
                }
                if ("POST".equals(req.getMethod()) && "/login".equals(req.getServletPath().isEmpty()
                        ? req.getRequestURI().substring(req.getContextPath().length()) : req.getServletPath())) {
                    String name=Objects.toString(req.getParameter("username"),"").trim();
                    String password=Objects.toString(req.getParameter("password"),"");
                    if (!limits.login(req.getRemoteAddr(),name.matches(AccountDirectory.USERNAME)?name:"?")) {
                        res.setHeader("Retry-After","600");
                        res.setStatus(429);
                        return;
                    }
                    if (!name.matches(AccountDirectory.USERNAME) || password.getBytes(StandardCharsets.UTF_8).length>72) {
                        res.setStatus(401);
                        return;
                    }
                }
                chain.doFilter(req,res);
            }
        };
        return http.addFilterBefore(guard,UsernamePasswordAuthenticationFilter.class)
            .authorizeHttpRequests(auth -> auth
            .requestMatchers("/", "/index.html","/*.js","/*.css","/*.svg","/api/session","/error").permitAll()
            .requestMatchers(HttpMethod.GET, "/api/data","/api/tasks-page","/api/workload","/api/plans/*","/api/pm","/api/report/*","/api/charter/*")
                .hasAnyRole("ADMIN","MEMBER","VIEWER")
            .requestMatchers(HttpMethod.POST, "/api/pm").hasAnyRole("ADMIN","MEMBER")
            .requestMatchers(HttpMethod.PUT, "/api/password").hasAnyRole("ADMIN","MEMBER","VIEWER")
            .requestMatchers(HttpMethod.PUT, "/api/tasks/*").hasAnyRole("ADMIN","MEMBER")
            .requestMatchers("/api/**").hasRole("ADMIN").anyRequest().denyAll())
            .headers(h -> h.contentSecurityPolicy(c -> c.policyDirectives(
                "default-src 'self'; style-src 'self' 'unsafe-inline'; object-src 'none'; frame-ancestors 'none'; base-uri 'none'; form-action 'self'")))
            .exceptionHandling(e -> e.authenticationEntryPoint((r,s,x) -> s.setStatus(401)))
            .formLogin(f -> f.loginProcessingUrl("/login")
                .successHandler((r,s,a) -> {
                    limits.succeeded(r.getRemoteAddr(),a.getName());
                    s.setStatus(204);
                }).failureHandler((r,s,x) -> s.setStatus(401)).permitAll())
            .logout(l -> l.logoutSuccessHandler((r,s,a) -> s.setStatus(204)))
            .build();
    }
}

@RestController
class SessionController {
    private final Environment env;
    private final AccessScope scope;
    SessionController(Environment env,AccessScope scope) { this.env=env; this.scope=scope; }

    @GetMapping("/api/session")
    Map<String,Object> session(Authentication user, CsrfToken token) {
        Map<String,Object> result=new HashMap<>(Map.of("csrf",token.getToken(),"demo",env.matchesProfiles("demo"),
            "user",user == null ? "" : user.getName(),
            "role",user == null ? "" : user.getAuthorities().iterator().next().getAuthority().substring(5)));
        if (env.matchesProfiles("showcase")) result.put("showcase",true);
        result.put("personId",user==null ? null : scope.personId());
        return result;
    }
}
