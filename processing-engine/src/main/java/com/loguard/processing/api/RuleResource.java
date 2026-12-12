package com.loguard.processing.api;

import com.loguard.processing.entity.Severity;
import com.loguard.processing.rules.RuleService;
import com.loguard.processing.rules.RuleService.RuleUpdate;
import com.loguard.processing.rules.RuleService.RuleView;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.json.JsonObject;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;

import java.util.List;

/**
 * Detection rules (guide 12.2).
 *   GET /api/rules        ANALYST, ADMIN
 *   PUT /api/rules/{id}   ADMIN only (checked by RuleService)
 *       {"threshold": 5, "windowSeconds": 60, "cooldownSeconds": 120, "enabled": true, "severity": "HIGH"}
 *       every field is optional: missing fields keep their value.
 */
@Path("/rules")
@RequestScoped
@Produces(MediaType.APPLICATION_JSON)
public class RuleResource {

    @Inject
    RuleService rules;

    @GET
    public List<RuleView> list() {
        return rules.list();
    }

    @PUT
    @Path("/{id}")
    @Consumes(MediaType.APPLICATION_JSON)
    public RuleView update(@PathParam("id") long id, JsonObject body, @Context HttpServletRequest request) {
        ApiInput.requireBody(body);
        RuleUpdate update = new RuleUpdate(
                ApiInput.optInt(body, "threshold"),
                ApiInput.optInt(body, "windowSeconds"),
                ApiInput.optInt(body, "cooldownSeconds"),
                ApiInput.optBoolean(body, "enabled"),
                ApiInput.enumOrNull(Severity.class, ApiInput.optString(body, "severity"), "severity"));
        return rules.update(id, update, request.getUserPrincipal().getName());
    }
}
