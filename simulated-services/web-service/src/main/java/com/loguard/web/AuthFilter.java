package com.loguard.web;

import com.loguard.common.ClientIp;
import com.loguard.common.LogEmitter;
import jakarta.inject.Inject;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import java.io.IOException;

/**
 * Protects /account (guide 8.4): without a logged-in session, logs ACCESS_DENIED and redirects to /login.
 */
@WebFilter("/account")
public class AuthFilter implements Filter {

    @Inject
    LogEmitter log;

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest req = (HttpServletRequest) request;
        HttpSession session = req.getSession(false);
        if (session == null || session.getAttribute(LoginServlet.SESSION_USER) == null) {
            log.warn("ACCESS_DENIED", "path", req.getRequestURI(), "ip", ClientIp.of(req), "reason", "not_logged_in");
            ((HttpServletResponse) response).sendRedirect(req.getContextPath() + "/login");
            return;
        }
        chain.doFilter(request, response);
    }
}
