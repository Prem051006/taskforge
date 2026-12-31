package com.prem.taskforge;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.context.annotation.Bean;
import org.springframework.core.annotation.Order;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.filter.OncePerRequestFilter;

@RestController
class ApiKeys {
    private final Accounts accounts;
    private final SecureRandom random = new SecureRandom();

    ApiKeys(Accounts accounts) { this.accounts = accounts; }

    private static String digest(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @PostMapping("/account/key")
    @Transactional
    public Map<String,String> issue(Principal user) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String key = "tf_" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        accounts.findByUsername(user.getName()).orElseThrow().changeKey(digest(key));
        return Map.of("key", key);
    }

    @DeleteMapping("/account/key")
    @Transactional
    public void revoke(Principal user) {
        accounts.findByUsername(user.getName()).orElseThrow().changeKey(null);
    }

    @Bean
    @Order(1)
    SecurityFilterChain api(HttpSecurity http) throws Exception {
        // Only this stateless route accepts bearer credentials. Cookies never authenticate it.
        return http.securityMatcher("/api/**")
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(c -> c.disable())
                .addFilterBefore(new OncePerRequestFilter() {
                    @Override
                    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res,
                            FilterChain chain) throws ServletException, IOException {
                        String header = req.getHeader("Authorization");
                        if (header == null || !header.matches("Bearer tf_[A-Za-z0-9_-]{43}")) {
                            res.setStatus(401);
                            return;
                        }
                        var account = accounts.findByApiDigest(digest(header.substring(7)));
                        if (account.isEmpty()) {
                            res.setStatus(401);
                            return;
                        }
                        var context = SecurityContextHolder.createEmptyContext();
                        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                                account.get().name(), null, List.of()));
                        SecurityContextHolder.setContext(context);
                        chain.doFilter(req, res);
                    }
                }, AuthorizationFilter.class)
                .authorizeHttpRequests(a -> a.anyRequest().authenticated()).build();
    }
}
