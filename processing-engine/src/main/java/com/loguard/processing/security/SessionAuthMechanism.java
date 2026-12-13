package com.loguard.processing.security;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.security.enterprise.AuthenticationStatus;
import jakarta.security.enterprise.authentication.mechanism.http.HttpAuthenticationMechanism;
import jakarta.security.enterprise.authentication.mechanism.http.HttpMessageContext;
import jakarta.security.enterprise.credential.Credential;
import jakarta.security.enterprise.identitystore.CredentialValidationResult;
import jakarta.security.enterprise.identitystore.IdentityStoreHandler;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

/**
 * How a user of the LogGuard UI logs in and stays logged in (Jakarta Security HttpAuthenticationMechanism).
 * The container calls validateRequest() for EVERY request of ROOT.war:
 *
 *  1. Login: POST /api/auth/login calls SecurityContext.authenticate(...) with the username and password.
 *     The credential is checked by the identity store (SecurityConfig, PostgreSQL). If valid, the name and
 *     the role are kept in the HTTP session and the container is told who the caller is.
 *  2. Later requests: the session still holds the user, so the caller (with its role) is set again.
 *  3. Not logged in and the URL is protected (web.xml): /api/... and /ws/... get 401 (the React app then shows
 *     its login screen). Any other protected URL gets a redirect to /login.
 *  4. Public URL (the React app itself: index.html, /assets/...): nothing to do. The app is only a shell;
 *     all the data comes from /api, which is protected.
 *
 * Why not @CustomFormAuthenticationMechanismDefinition (guide 12.3): its "login to continue" remembers the
 * blocked request and replays it after login, which for fetch() calls returns a redirect to an API URL. This
 * small mechanism gives the REST API clean 401 answers and does the same job for the pages.
 */
@ApplicationScoped
public class SessionAuthMechanism implements HttpAuthenticationMechanism {

    static final String SESSION_USER = "loguard.user";
    static final String SESSION_GROUPS = "loguard.groups";

    @Inject
    IdentityStoreHandler identityStores;

    @Override
    public AuthenticationStatus validateRequest(HttpServletRequest request, HttpServletResponse response,
                                                HttpMessageContext context) {
        Credential credential = context.getAuthParameters().getCredential();
        if (credential != null) {
            return login(request, context, credential);
        }

        HttpSession session = request.getSession(false);
        if (session != null && session.getAttribute(SESSION_USER) instanceof String user) {
            @SuppressWarnings("unchecked")
            Set<String> groups = (Set<String>) session.getAttribute(SESSION_GROUPS);
            return context.notifyContainerAboutLogin(user, groups != null ? groups : Set.of());
        }

        if (!context.isProtected()) {
            return context.doNothing();
        }
        if (isApi(request)) {
            return context.responseUnauthorized();   // 401, the React app shows its login screen
        }
        String target = request.getRequestURI() + (request.getQueryString() != null ? "?" + request.getQueryString() : "");
        return context.redirect(request.getContextPath() + "/login?next="
                + URLEncoder.encode(target, StandardCharsets.UTF_8));
    }

    private AuthenticationStatus login(HttpServletRequest request, HttpMessageContext context, Credential credential) {
        CredentialValidationResult result = identityStores.validate(credential);
        if (result.getStatus() != CredentialValidationResult.Status.VALID) {
            return AuthenticationStatus.SEND_FAILURE;   // AuthResource answers 401 with a JSON body
        }
        // new session id at login (protection against session fixation)
        HttpSession session = request.getSession(false);
        if (session != null) {
            request.changeSessionId();
        } else {
            session = request.getSession(true);
        }
        session.setAttribute(SESSION_USER, result.getCallerPrincipal().getName());
        session.setAttribute(SESSION_GROUPS, new HashSet<>(result.getCallerGroups()));
        return context.notifyContainerAboutLogin(result);
    }

    /** REST API and WebSocket: answered with a plain 401, never with a redirect. */
    static boolean isApi(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String base = request.getContextPath();
        return uri.startsWith(base + "/api/") || uri.startsWith(base + "/ws/");
    }
}
