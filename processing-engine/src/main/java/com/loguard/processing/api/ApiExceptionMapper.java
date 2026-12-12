package com.loguard.processing.api;

import jakarta.ejb.EJBAccessException;
import jakarta.ejb.EJBException;
import jakarta.json.Json;
import jakarta.json.JsonException;
import jakarta.json.bind.JsonbException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

import java.time.format.DateTimeParseException;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Every error of the platform's REST API becomes a JSON answer {"error": "...", "message": "..."} (guide 12.2):
 *   ApiException               its own status (400, 404, 409...)
 *   EJBAccessException         403: @RolesAllowed on an EJB refused the caller's role (e.g. analyst edits a rule)
 *   bad JSON / bad date        400
 *   WebApplicationException    its own status (404 unknown URL, 405, 415...)
 *   anything else              500, logged with its stack trace
 * The 401 for "not logged in" comes earlier, from SessionAuthMechanism.
 */
@Provider
public class ApiExceptionMapper implements ExceptionMapper<Throwable> {

    private static final Logger LOG = Logger.getLogger(ApiExceptionMapper.class.getName());

    @Override
    public Response toResponse(Throwable e) {
        Throwable t = unwrap(e);
        if (t instanceof ApiException api) {
            return json(api.getStatus(), api.getError(), api.getMessage());
        }
        if (t instanceof EJBAccessException) {
            return json(403, "forbidden", "Your role is not allowed to do this");
        }
        if (t instanceof JsonException || t instanceof JsonbException || t instanceof DateTimeParseException) {
            return json(400, "bad_request", "Invalid JSON or value: " + t.getMessage());
        }
        if (t instanceof WebApplicationException wae) {
            Response.StatusType status = wae.getResponse().getStatusInfo();
            return json(status.getStatusCode(), status.getReasonPhrase().toLowerCase().replace(' ', '_'), t.getMessage());
        }
        LOG.log(Level.SEVERE, "Unexpected error in the REST API", t);
        return json(500, "internal_error", "Unexpected error, see the server log");
    }

    /** EJBException (not EJBAccessException) only wraps the real cause. */
    private static Throwable unwrap(Throwable e) {
        Throwable t = e;
        while (t instanceof EJBException ejb && !(t instanceof EJBAccessException)) {
            Throwable cause = ejb.getCausedByException() != null ? ejb.getCausedByException() : ejb.getCause();
            if (cause == null) {
                break;
            }
            t = cause;
        }
        return t;
    }

    private static Response json(int status, String error, String message) {
        String body = Json.createObjectBuilder()
                .add("error", error)
                .add("message", message == null ? "" : message)
                .build().toString();
        return Response.status(status).type(MediaType.APPLICATION_JSON).entity(body).build();
    }
}
