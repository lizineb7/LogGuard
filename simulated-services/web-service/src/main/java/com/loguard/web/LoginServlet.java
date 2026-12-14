package com.loguard.web;

import com.loguard.common.ClientIp;
import com.loguard.common.LogEmitter;
import jakarta.inject.Inject;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import java.io.IOException;

/**
 * /login of the shop (guide 8.4).
 *   GET  shows the form.
 *   POST checks the user name and password with auth-service (AuthClient, visitor IP forwarded):
 *        200 -> the user is stored in the HTTP session, SESSION_CREATED is logged, redirect to /account
 *        401 -> the form again with "wrong user name or password" (status 401)
 *        5xx or timeout -> "service temporarily unavailable" (status 503)
 * auth-service logs LOGIN_SUCCESS / LOGIN_FAILED itself; this servlet only adds SESSION_CREATED.
 */
@WebServlet("/login")
public class LoginServlet extends HttpServlet {

    static final String SESSION_USER = "user";

    @Inject
    AuthClient auth;

    @Inject
    LogEmitter log;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        showForm(req, resp, null);
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        String user = req.getParameter("user") == null ? "" : req.getParameter("user").trim();
        String password = req.getParameter("password");
        req.setAttribute("user", user);
        if (user.isEmpty() || password == null || password.isEmpty()) {
            resp.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            showForm(req, resp, "Enter your user name and password.");
            return;
        }

        String ip = ClientIp.of(req);
        int status = auth.login(user, password, ip);
        if (status == HttpServletResponse.SC_OK) {
            HttpSession old = req.getSession(false);
            if (old != null) {
                old.invalidate();   // new session at login (protection against session fixation)
            }
            req.getSession(true).setAttribute(SESSION_USER, user);
            log.info("SESSION_CREATED", "user", user, "ip", ip);
            resp.sendRedirect(req.getContextPath() + "/account");
        } else if (status == HttpServletResponse.SC_UNAUTHORIZED) {
            resp.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            showForm(req, resp, "Wrong user name or password.");
        } else if (status == HttpServletResponse.SC_FORBIDDEN) {
            // the security team blocked this visitor's IP (auth-service BlockFilter)
            resp.setStatus(HttpServletResponse.SC_FORBIDDEN);
            showForm(req, resp, "Access from your network has been blocked. Please contact support.");
        } else {
            resp.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            showForm(req, resp, "The login service is temporarily unavailable. Please try again.");
        }
    }

    private static void showForm(HttpServletRequest req, HttpServletResponse resp, String error)
            throws ServletException, IOException {
        req.setAttribute("error", error);
        req.setAttribute("pageTitle", "Log in");
        req.getRequestDispatcher("/WEB-INF/jsp/login.jsp").forward(req, resp);
    }
}
