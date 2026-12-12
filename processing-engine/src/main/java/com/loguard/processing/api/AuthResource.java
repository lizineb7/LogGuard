package com.loguard.processing.api;

import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.json.JsonObject;
import jakarta.security.enterprise.AuthenticationStatus;
import jakarta.security.enterprise.SecurityContext;
import jakarta.security.enterprise.authentication.mechanism.http.AuthenticationParameters;
import jakarta.security.enterprise.credential.UsernamePasswordCredential;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import java.security.Principal;
import java.util.logging.Logger;

/**
 * Login, logout and "who am I" (guide 12.2 / 12.3).
 *   POST /api/auth/login  {"username": "...", "password": "..."}  -> 200 {"username", "role"} or 401  (public)
 *   POST /api/auth/logout                                          -> 204
 *   GET  /api/auth/me                                              -> {"username", "role"}
 *
 * The login hands the credential to Jakarta Security (SecurityContext.authenticate), which runs
 * SessionAuthMechanism and the database identity store. The session cookie (JSESSIONID) keeps the user logged in.
 */
@Path("/auth")
@RequestScoped
public class AuthResource {

    private static final Logger LOG = Logger.getLogger(AuthResource.class.getName());

    /** Who is logged in, as the UI needs it. */
    public record Me(String username, String role) {
    }

    @Inject
    SecurityContext security;

    @POST
    @Path("/login")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public Me login(JsonObject body, @Context HttpServletRequest request, @Context HttpServletResponse response) {
        ApiInput.requireBody(body);
        String username = ApiInput.requiredString(body, "username");
        String password = ApiInput.requiredString(body, "password");

        AuthenticationStatus status = security.authenticate(request, response, AuthenticationParameters.withParams()
                .credential(new UsernamePasswordCredential(username, password))
                .newAuthentication(true));
        if (status != AuthenticationStatus.SUCCESS) {
            LOG.info("Failed UI login for '" + username + "'");
            throw new ApiException(401, "unauthorized", "Wrong username or password, or account disabled");
        }
        LOG.info("UI login: " + username);
        return me(request);
    }

    @POST
    @Path("/logout")
    public Response logout(@Context HttpServletRequest request) throws ServletException {
        request.logout();
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        return Response.noContent().build();
    }

    @GET
    @Path("/me")
    @Produces(MediaType.APPLICATION_JSON)
    public Me currentUser(@Context HttpServletRequest request) {
        return me(request);
    }

    static Me me(HttpServletRequest request) {
        Principal principal = request.getUserPrincipal();
        if (principal == null) {
            throw new ApiException(401, "unauthorized", "Not logged in");
        }
        String role = request.isUserInRole("ADMIN") ? "ADMIN" : request.isUserInRole("ANALYST") ? "ANALYST" : null;
        return new Me(principal.getName(), role);
    }
}
