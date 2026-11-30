package com.sanket.midas.config;

import com.sanket.midas.service.CustomerCredentials;
import com.sanket.midas.openbanking.ConsentService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;

@Configuration
public class ApiSecurityConfig {

    @Bean
    SecurityFilterChain apiSecurity(
            HttpSecurity http,
            @Value("${midas.security.operator-token}") String token, CustomerCredentials credentials, ConsentService consents) throws Exception {
        if (!token.matches("[A-Za-z0-9._~-]{32,128}") || token.startsWith("mc_") || token.startsWith("ob_")) {
            throw new IllegalStateException(
                    "Set MIDAS_API_TOKEN to a random URL-safe token of 32–128 characters");
        }

        // Only explicit bearer headers authenticate requests; no browser cookies or sessions.
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(errors -> errors.authenticationEntryPoint((request, response, exception) -> {
                    response.setHeader("WWW-Authenticate", "Bearer");
                    response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                }).accessDeniedHandler((request, response, exception) ->
                        response.setStatus(HttpServletResponse.SC_FORBIDDEN)))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/dashboard.html", "/dashboard.css", "/dashboard.js").permitAll()
                        .requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs", "/v3/api-docs/**").permitAll()
                        .requestMatchers("/api/customer/**").hasRole("CUSTOMER")
                        .requestMatchers("/api/open-banking/**").hasRole("THIRD_PARTY")
                        .requestMatchers("/api/**", "/actuator/**").hasRole("OPERATOR")
                        .anyRequest().denyAll())
                .addFilterBefore(new OperatorTokenFilter(token, credentials, consents), AnonymousAuthenticationFilter.class)
                .build();
    }

    private static final class OperatorTokenFilter extends OncePerRequestFilter {
        private final byte[] expected;
        private final CustomerCredentials credentials;
        private final ConsentService consents;

        private OperatorTokenFilter(String token, CustomerCredentials credentials, ConsentService consents) {
            this.consents = consents;
            this.credentials = credentials;
            expected = token.getBytes(StandardCharsets.UTF_8);
        }

        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                        FilterChain chain) throws ServletException, IOException {
            String header = request.getHeader("Authorization");
            if (header != null && header.regionMatches(true, 0, "Bearer ", 0, 7)
                    && MessageDigest.isEqual(expected,
                            header.substring(7).getBytes(StandardCharsets.UTF_8))) {
                SecurityContext context = SecurityContextHolder.createEmptyContext();
                context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                        "operator", null, List.of(new SimpleGrantedAuthority("ROLE_OPERATOR"))));
                SecurityContextHolder.setContext(context);
            } else if (header != null && header.regionMatches(true, 0, "Bearer ", 0, 7)) {
                String bearer = header.substring(7);
                if (bearer.startsWith("ob_")) {
                    consents.authenticate(bearer).ifPresent(id -> {
                        SecurityContext context = SecurityContextHolder.createEmptyContext();
                        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                                id, null, List.of(new SimpleGrantedAuthority("ROLE_THIRD_PARTY"))));
                        SecurityContextHolder.setContext(context);
                    });
                } else credentials.authenticate(bearer).ifPresent(accountId -> {
                    SecurityContext context = SecurityContextHolder.createEmptyContext();
                    context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                            accountId, null, List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER"))));
                    SecurityContextHolder.setContext(context);
                });
            }
            chain.doFilter(request, response);
        }
    }
}
