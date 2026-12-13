package com.loguard.processing.report;

import jakarta.json.Json;
import jakarta.json.JsonObject;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

/** Turns a ReportException into the same JSON error shape as the rest of the API. */
@Provider
public class ReportExceptionMapper implements ExceptionMapper<ReportException> {

    @Override
    public Response toResponse(ReportException e) {
        JsonObject body = Json.createObjectBuilder()
                .add("error", e.getError())
                .add("message", e.getMessage())
                .build();
        return Response.status(e.getStatus())
                .type(MediaType.APPLICATION_JSON)
                .entity(body.toString())
                .build();
    }
}