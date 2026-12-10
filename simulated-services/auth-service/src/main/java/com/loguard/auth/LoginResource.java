package com.loguard.auth;

import com.loguard.common.ChaosConfig;
import com.loguard.common.ClientIp;
import com.loguard.common.LogEmitter;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.json.Json;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.FormParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

/**
 * POST /api/login (form fields: user, password).
 * 1. chaos delay  2. possible chaos failure (500)  3. credential check (200 or 401).
 * Emits LOGIN_SUCCESS, LOGIN_FAILED (reason unknown_user / bad_password) or INTERNAL_ERROR.
 * The password is never logged.
 */
@Path("/login")
@ApplicationScoped
public class LoginResource {

    @Inject
    LogEmitter log;

    @Inject
    ChaosConfig chaos;

    @Inject
    UserStore users;

    @POST
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    @Produces(MediaType.APPLICATION_JSON)
    public Response login(@FormParam("user") String user,
                          @FormParam("password") String password,
                          @Context HttpServletRequest request) {
        long t0 = System.nanoTime();
        String ip = ClientIp.of(request);

        chaos.applyDelay();
        if (chaos.shouldFail()) {
            log.error("INTERNAL_ERROR", "path", "/api/login", "ip", ip);
            return Response.serverError().entity(status("error")).build();
        }

        long ms = (System.nanoTime() - t0) / 1_000_000;
        if (users.check(user, password)) {
            log.info("LOGIN_SUCCESS", "user", user, "ip", ip, "latencyMs", ms);
            String body = Json.createObjectBuilder()
                    .add("status", "ok")
                    .add("user", user)
                    .add("role", users.role(user))
                    .build().toString();
            return Response.ok(body).build();
        }

        log.warn("LOGIN_FAILED", "user", user, "ip", ip, "latencyMs", ms,
                "reason", users.exists(user) ? "bad_password" : "unknown_user");
        return Response.status(Response.Status.UNAUTHORIZED).entity(status("denied")).build();
    }

    private static String status(String value) {
        return Json.createObjectBuilder().add("status", value).build().toString();
    }
}
