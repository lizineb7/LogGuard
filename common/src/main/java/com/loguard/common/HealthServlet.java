package com.loguard.common;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;

/**
 * GET /health : answers "OK" as soon as the WAR is deployed. Docker Compose uses it as the health check
 * of each simulated service. RequestLogFilter does not log it (it runs every few seconds).
 *
 * A servlet, not JAX-RS: an exact-match servlet works next to any JAX-RS application or JSP site.
 */
@WebServlet("/health")
public class HealthServlet extends HttpServlet {

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.setContentType("text/plain");
        response.getWriter().write("OK");
    }
}
