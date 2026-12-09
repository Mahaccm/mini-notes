package com.ccm.notes.auth;

import java.io.IOException;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.authentication.logout.LogoutSuccessHandler;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

// Security rules:
//  - Everything needs a login except the login page, its assets and the two health probes.
//  - /api/** and /actuator/** answer 401/403 as JSON. Browser page requests are redirected to /login.html.
//  - Sessions live in PostgreSQL (Spring Session JDBC); cookie is HttpOnly, SameSite=Lax, Secure in the cloud.
//  - CSRF protection is ON. The token is in the readable XSRF-TOKEN cookie; the frontend sends it
//    back in the X-XSRF-TOKEN header on every POST/PUT/DELETE (including login and logout).
//  - No CORS configuration: the UI and API share one origin.
@Configuration
class SecurityConfig {

    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder(); // BCrypt by default
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http,
            @Value("${app.cookies.secure:false}") boolean secureCookies) {

        CookieCsrfTokenRepository csrfRepository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        csrfRepository.setCookieCustomizer(c -> c.secure(secureCookies).sameSite("Lax").path("/"));

        http
            .csrf(csrf -> csrf
                .csrfTokenRepository(csrfRepository)
                .csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler()))
            .addFilterAfter(new CsrfCookieFilter(), CsrfFilter.class)
            .cors(AbstractHttpConfigurer::disable)
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/login.html", "/login.js", "/common.js", "/style.css", "/favicon.ico").permitAll()
                .requestMatchers("/api/auth/login").permitAll()
                .requestMatchers("/actuator/health/liveness", "/actuator/health/readiness").permitAll()
                .anyRequest().authenticated())
            .formLogin(form -> form
                .loginProcessingUrl("/api/auth/login")
                .successHandler((req, res, auth) -> json(res, HttpStatus.OK, "ok", "Logged in"))
                .failureHandler((req, res, ex) ->
                    json(res, HttpStatus.UNAUTHORIZED, "Unauthorized", "Incorrect username or password")))
            .logout(logout -> logout
                .logoutUrl("/api/auth/logout")
                .logoutSuccessHandler(logoutSuccess())
                .deleteCookies("SESSION"))
            .exceptionHandling(ex -> ex
                .authenticationEntryPoint(entryPoint())
                .accessDeniedHandler(accessDenied()))
            .headers(Customizer.withDefaults());
        return http.build();
    }

    private LogoutSuccessHandler logoutSuccess() {
        return (req, res, auth) -> json(res, HttpStatus.OK, "ok", "Logged out");
    }

    private AuthenticationEntryPoint entryPoint() {
        return (req, res, ex) -> {
            if (wantsJson(req)) {
                json(res, HttpStatus.UNAUTHORIZED, "Unauthorized", "Please log in");
            } else {
                res.sendRedirect("/login.html");
            }
        };
    }

    private AccessDeniedHandler accessDenied() {
        return (req, res, ex) -> json(res, HttpStatus.FORBIDDEN, "Forbidden",
                "The request was rejected for security reasons (missing or invalid CSRF token). "
                        + "Reload the page and try again.");
    }

    private static boolean wantsJson(HttpServletRequest req) {
        String path = req.getRequestURI();
        return path.startsWith("/api/") || path.equals("/actuator") || path.startsWith("/actuator/");
    }

    // Messages are fixed strings (no user input), so simple escaping-free JSON is safe here.
    private static void json(HttpServletResponse res, HttpStatus status, String error, String message)
            throws IOException {
        res.setStatus(status.value());
        res.setContentType(MediaType.APPLICATION_JSON_VALUE);
        res.setCharacterEncoding("UTF-8");
        res.getWriter().write("{\"status\":" + status.value() + ",\"error\":\"" + error
                + "\",\"message\":\"" + message + "\"}");
    }
}
