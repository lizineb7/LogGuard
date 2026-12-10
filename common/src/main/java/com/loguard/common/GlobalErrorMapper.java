package com.loguard.common;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.json.Json;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Last safety net of the JAX-RS services: any exception a resource did not handle becomes
 *   - an INTERNAL_ERROR log event (path, ip, reason = exception class), and
 *   - a 500 answer with a JSON body {"error": "...", "message": "..."} instead of an HTML error page.
 *
 * Client errors raised by JAX-RS itself (404 unknown path, 405 wrong method, 415 wrong content type...)
 * keep their own status and are not logged as INTERNAL_ERROR.
 *
 * Register it in each service's Application.getClasses().
 */
@Provider
@ApplicationScoped
public class GlobalErrorMapper implements ExceptionMapper<Throwable> {

    private static final Logger LOG = Logger.getLogger(GlobalErrorMapper.class.getName());

    @Inject
    LogEmitter log;

    @Context
    HttpServletRequest request;

    @Override
    public Response toResponse(Throwable exception) {
        if (exception instanceof WebApplicationException wae && wae.getResponse().getStatus() < 500) {
            return wae.getResponse();
        }

        String path = null;
        String ip = null;
        try {
            path = request.getRequestURI();
            ip = ClientIp.of(request);
        } catch (RuntimeException ignored) {
            // no current request (should not happen inside a JAX-RS call)
        }
        log.error("INTERNAL_ERROR", "path", path, "ip", ip, "reason", exception.getClass().getSimpleName());
        LOG.log(Level.SEVERE, "Unhandled exception on " + path, exception);

        String body = Json.createObjectBuilder()
                .add("error", "internal_error")
                .add("message", "Unexpected server error")
                .build().toString();
        return Response.serverError().type(MediaType.APPLICATION_JSON).entity(body).build();
    }
}
