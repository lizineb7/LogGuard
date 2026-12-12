package com.loguard.web;

import com.loguard.common.ClientIp;
import jakarta.inject.Inject;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import java.io.IOException;

/**
 * /logout: ends the session and tells auth-service, which logs the LOGOUT event (with the visitor's IP).
 * Then back to the home page. POST from the menu button; GET also works (simple link).
 */
@WebServlet("/logout")
public class LogoutServlet extends HttpServlet {

    @Inject
    AuthClient auth;

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        HttpSession session = req.getSession(false);
        if (session != null) {
            Object user = session.getAttribute(LoginServlet.SESSION_USER);
            session.invalidate();
            if (user != null) {
                auth.logout(user.toString(), ClientIp.of(req));
            }
        }
        resp.sendRedirect(req.getContextPath() + "/");
    }

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        doPost(req, resp);
    }
}
