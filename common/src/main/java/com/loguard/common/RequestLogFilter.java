package com.loguard.common;

import jakarta.inject.Inject;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;

/**
 * Logs every HTTP request of a service as one HTTP_REQUEST event
 * (method, path, status, ip, latencyMs). INFO for 2xx/3xx, WARN for 4xx, ERROR for 5xx.
 * Health checks are not logged.
 *
 * Because this class lives in the common JAR, WildFly finds the @WebFilter annotation
 * in WEB-INF/lib and applies it to every WAR that includes common.
 */
@WebFilter("/*")
public class RequestLogFilter implements Filter {

    @Inject
    LogEmitter log;

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest req = (HttpServletRequest) request;
        HttpServletResponse res = (HttpServletResponse) response;
        long t0 = System.nanoTime();
        int status = -1;
        try {
            chain.doFilter(request, response);
        } catch (IOException | ServletException | RuntimeException e) {
            status = 500;   // the container will answer 500, even if the response still says 200
            throw e;
        } finally {
            String path = req.getRequestURI();
            if (!path.endsWith("/health")) {
                if (status < 0) {
                    status = res.getStatus();
                }
                String level = status >= 500 ? "ERROR" : status >= 400 ? "WARN" : "INFO";
                log.emit(level, "HTTP_REQUEST",
                        "method", req.getMethod(),
                        "path", path,
                        "status", status,
                        "ip", ClientIp.of(req),
                        "latencyMs", (System.nanoTime() - t0) / 1_000_000);
            }
        }
    }
}
