package com.loguard.common;

import jakarta.inject.Inject;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.http.HttpFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;

/**
 * Refuses every request from a blocked IP (BlockList) with 403, before the application sees it, and logs
 * REQUEST_BLOCKED (WARN) so the platform sees that the attack goes on but is stopped. A blocked attacker makes
 * no more LOGIN_FAILED, so BRUTE_FORCE stops firing: attack, alert, block, attack stops.
 *
 * Not filtered: /sim/* (the platform must always be able to change the list) and the health check.
 * Lives in the common JAR like RequestLogFilter, so every simulated service has it; only the services the
 * platform sends a list to (auth-service) block anything.
 */
@WebFilter("/*")
public class BlockFilter extends HttpFilter {

    static final String BODY = "{\"error\":\"forbidden\",\"message\":\"Your IP address is blocked\"}";

    @Inject
    BlockList blockList;

    @Inject
    LogEmitter log;

    @Override
    protected void doFilter(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        String ip = ClientIp.of(request);
        if (isExempt(path) || !blockList.contains(ip)) {
            chain.doFilter(request, response);
            return;
        }
        log.warn("REQUEST_BLOCKED", "method", request.getMethod(), "path", path, "ip", ip, "reason", "ip_blocked");
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(BODY);
    }

    static boolean isExempt(String path) {
        return path.startsWith("/sim/") || path.endsWith("/health");
    }
}
