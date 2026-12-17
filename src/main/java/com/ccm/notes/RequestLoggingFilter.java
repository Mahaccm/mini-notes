package com.ccm.notes;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

// One log line per request: request id, method, route pattern, status, duration, note id.
// It never logs bodies, query strings, headers, cookies, titles or descriptions.
// Runs before Spring Security so 401/403 responses are logged too.
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestLoggingFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(RequestLoggingFilter.class);
    private static final Pattern SAFE_ID = Pattern.compile("[A-Za-z0-9-]{8,64}");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws ServletException, IOException {
        String requestId = request.getHeader("X-Request-Id");
        if (requestId == null || !SAFE_ID.matcher(requestId).matches()) {
            requestId = UUID.randomUUID().toString();
        }
        MDC.put("requestId", requestId);
        response.setHeader("X-Request-Id", requestId);

        long start = System.nanoTime();
        try {
            chain.doFilter(request, response);
        } finally {
            long ms = (System.nanoTime() - start) / 1_000_000;
            Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
            String route = pattern != null ? pattern.toString() : "(unmatched)";
            String noteId = MDC.get("noteId");
            String reportId = MDC.get("reportId");
            boolean probe = request.getRequestURI().startsWith("/actuator/health");
            String line = "request method={} route={} status={} durationMs={}"
                    + (noteId != null ? " noteId={}" : "") + (reportId != null ? " reportId={}" : "")
                    + " requestId={}";
            java.util.List<Object> list = new java.util.ArrayList<>(java.util.List.of(
                    request.getMethod(), route, response.getStatus(), ms));
            if (noteId != null) list.add(noteId);
            if (reportId != null) list.add(reportId);
            list.add(requestId);
            Object[] args = list.toArray();
            if (probe) {
                log.debug(line, args);
            } else {
                log.info(line, args);
            }
            MDC.clear();
        }
    }
}
