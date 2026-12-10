package com.loguard.auth;

import com.loguard.common.ClientIp;
import com.loguard.common.LogEmitter;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.FormParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

/** POST /api/logout (form field: user). Emits LOGOUT. */
@Path("/logout")
@ApplicationScoped
public class LogoutResource {

    @Inject
    LogEmitter log;

    @POST
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    @Produces(MediaType.APPLICATION_JSON)
    public Response logout(@FormParam("user") String user, @Context HttpServletRequest request) {
        log.info("LOGOUT", "user", user, "ip", ClientIp.of(request));
        return Response.ok("{\"status\":\"ok\"}").build();
    }
}
