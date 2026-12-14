package com.loguard.processing.api;

import com.loguard.processing.block.BlockListPusher;
import com.loguard.processing.block.BlockedIpService;
import com.loguard.processing.block.BlockedIpService.BlockedIpView;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.json.JsonObject;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import java.util.List;

/**
 * The IP block list (ANALYST and ADMIN, checked by BlockedIpService).
 *   GET    /api/blocked-ips
 *   POST   /api/blocked-ips        {"ip": "192.0.2.10", "reason"?: "...", "alertId"?: 17}   -> 201
 *   DELETE /api/blocked-ips/{ip}                                                            -> 200
 *
 * The change is saved first (the EJB call commits), then the list is sent to auth-service. The answer says
 * whether auth-service already applies it ("enforced"); if not, the timer of BlockListPusher retries.
 */
@Path("/blocked-ips")
@RequestScoped
@Produces(MediaType.APPLICATION_JSON)
public class BlockedIpResource {

    /** POST answer: the new entry and whether auth-service applies it now. */
    public record BlockResult(BlockedIpView entry, boolean enforced, String message) {
    }

    /** DELETE answer. */
    public record UnblockResult(String ip, boolean enforced, String message) {
    }

    @Inject
    BlockedIpService blockedIps;

    @Inject
    BlockListPusher pusher;

    @GET
    public List<BlockedIpView> list() {
        return blockedIps.list();
    }

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    public Response block(JsonObject body, @Context HttpServletRequest request) {
        ApiInput.requireBody(body);
        Integer alertId = ApiInput.optInt(body, "alertId");
        BlockedIpView entry = blockedIps.block(
                ApiInput.optString(body, "ip"),
                ApiInput.optString(body, "reason"),
                alertId == null ? null : alertId.longValue(),
                caller(request));
        BlockListPusher.Push push = pusher.push();
        return Response.status(Response.Status.CREATED)
                .entity(new BlockResult(entry, push.enforced(), push.message()))
                .build();
    }

    @DELETE
    @Path("/{ip}")
    public UnblockResult unblock(@PathParam("ip") String ip, @Context HttpServletRequest request) {
        String removed = blockedIps.unblock(ip, caller(request));
        BlockListPusher.Push push = pusher.push();
        String message = push.enforced() ? removed + " can reach the services again." : push.message();
        return new UnblockResult(removed, push.enforced(), message);
    }

    private static String caller(HttpServletRequest request) {
        return request.getUserPrincipal().getName();
    }
}
