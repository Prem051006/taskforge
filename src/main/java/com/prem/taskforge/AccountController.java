package com.prem.taskforge;

import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
class AccountController {
    private final Accounts accounts;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(12);

    AccountController(Accounts accounts) { this.accounts = accounts; }

    @Bean
    BCryptPasswordEncoder passwordEncoder() { return encoder; }

    @Bean
    UserDetailsService users() {
        return name -> accounts.findByUsername(name)
                .map(account -> User.withUsername(name).password(account.hash()).roles("USER").build())
                .orElseThrow(() -> new UsernameNotFoundException("Unknown account"));
    }

    @Bean
    SecurityFilterChain security(HttpSecurity http) throws Exception {
        return http.authorizeHttpRequests(auth -> auth
                .requestMatchers("/", "/index.html", "/dashboard.js", "/dashboard.css", "/assistant.js",
                        "/session", "/register", "/login", "/error", "/actuator/health").permitAll()
                .anyRequest().authenticated())
            .addFilterBefore(new org.springframework.web.filter.OncePerRequestFilter() {
                private final RequestLimits.Window attempts = new RequestLimits.Window(10);
                @Override
                protected void doFilterInternal(jakarta.servlet.http.HttpServletRequest req,
                        jakarta.servlet.http.HttpServletResponse res, jakarta.servlet.FilterChain chain)
                        throws java.io.IOException, jakarta.servlet.ServletException {
                    if ("POST".equals(req.getMethod()) && ("/login".equals(req.getServletPath())
                            || "/register".equals(req.getServletPath()))
                            && !attempts.allow(req.getRemoteAddr(), java.time.Instant.now().getEpochSecond(), res)) return;
                    chain.doFilter(req, res);
                }
            }, org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter.class)
            .exceptionHandling(e -> e.authenticationEntryPoint((req,res,ex) -> res.setStatus(401)))
            .formLogin(login -> login.loginPage("/").loginProcessingUrl("/login")
                    .successHandler((req,res,user) -> res.setStatus(204))
                    .failureHandler((req,res,ex) -> res.setStatus(401)))
            .logout(logout -> logout.logoutSuccessHandler((req,res,user) -> res.setStatus(204)))
            .build();
    }

    @GetMapping("/session")
    Map<String,String> session(CsrfToken token, Principal user) {
        return Map.of("csrf", token.getToken(), "username", user == null ? "" : user.getName());
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    void register(@RequestParam String username, @RequestParam String password) {
        if (!username.matches("[a-z0-9_]{3,32}") || password.length() < 12
                || password.isBlank() || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        try {
            accounts.saveAndFlush(new Account(username, encoder.encode(password)));
        } catch (DataIntegrityViolationException duplicate) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
    }
}
