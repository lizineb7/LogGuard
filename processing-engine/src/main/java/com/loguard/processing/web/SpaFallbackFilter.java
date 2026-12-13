package com.loguard.processing.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.http.HttpFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;

/**
 * The React UI is a single-page application: index.html plus its JavaScript, which shows the right screen for
 * the URL (React Router). Its URLs are "clean": /alerts, /alerts/12, /logs, /rules, /users, /login.
 * No such file exists in the WAR, so without this filter a reload or a link from an email would give a 404.
 *
 * For a browser page request (GET, asks for HTML) to a path that is not the API, the WebSocket or a file
 * (no dot in the last segment), the filter serves index.html instead; the browser keeps the URL and React
 * shows the matching screen. Everything else passes through unchanged.
 */
@WebFilter(urlPatterns = "/*")
public class SpaFallbackFilter extends HttpFilter {

    @Override
    protected void doFilter(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if (isAppRoute(request.getMethod(), path, request.getHeader("Accept"))) {
            request.getRequestDispatcher("/index.html").forward(request, response);
            return;
        }
        chain.doFilter(request, response);
    }

    /** Pure decision, unit tested. path starts with "/". */
    static boolean isAppRoute(String method, String path, String accept) {
        if (!"GET".equals(method) || path.isEmpty() || "/".equals(path)) {
            return false;   // "/" is served by the welcome file index.html already
        }
        if (path.startsWith("/api/") || path.equals("/api") || path.startsWith("/ws/") || path.startsWith("/assets/")) {
            return false;
        }
        String last = path.substring(path.lastIndexOf('/') + 1);
        if (last.contains(".")) {
            return false;   // a real file: favicon.svg, index.html, ...
        }
        return accept == null || accept.contains("text/html") || accept.contains("*/*");
    }
}
