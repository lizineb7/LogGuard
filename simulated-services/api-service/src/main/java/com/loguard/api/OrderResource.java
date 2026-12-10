package com.loguard.api;

import com.loguard.common.ChaosConfig;
import com.loguard.common.ClientIp;
import com.loguard.common.LogEmitter;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.json.Json;
import jakarta.json.JsonException;
import jakarta.json.JsonObject;
import jakarta.json.JsonReader;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import java.io.StringReader;
import java.net.URI;

/**
 * The order API, source of the error-rate dashboard.
 *
 * POST /api/orders  {"user":"admin","productId":3,"quantity":1}
 *   1. validate: invalid JSON, missing user, unknown product or quantity <= 0  -> ORDER_REJECTED, 400
 *   2. chaos delay, then possible chaos failure                                  -> INTERNAL_ERROR, 500
 *   3. store in memory                                                           -> ORDER_CREATED, 201
 * GET /api/orders/{id}  -> 200 with the order, or 404
 */
@Path("/orders")
@ApplicationScoped
public class OrderResource {

    @Inject
    LogEmitter log;

    @Inject
    ChaosConfig chaos;

    @Inject
    OrderStore orders;

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public Response create(String body, @Context HttpServletRequest request) {
        long t0 = System.nanoTime();
        String ip = ClientIp.of(request);

        JsonObject json = parseObject(body);
        if (json == null) {
            return reject(null, "invalid_json", ip);
        }
        String user = json.getString("user", null);
        int productId = json.getInt("productId", -1);   // -1 / 0 when missing or not a number
        int quantity = json.getInt("quantity", 0);
        if (user == null || user.isBlank()) {
            return reject(null, "missing_user", ip);
        }
        if (OrderStore.price(productId) == null) {
            return reject(user, "unknown_product", ip);
        }
        if (quantity <= 0) {
            return reject(user, "invalid_quantity", ip);
        }

        chaos.applyDelay();
        if (chaos.shouldFail()) {
            log.error("INTERNAL_ERROR", "path", "/api/orders", "ip", ip);
            return error(Response.Status.INTERNAL_SERVER_ERROR, "internal_error", "Order could not be created");
        }

        Order order = orders.create(user, productId, quantity);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        log.info("ORDER_CREATED", "orderId", order.id(), "user", user, "amount", order.amount().toPlainString(),
                "ip", ip, "latencyMs", ms);
        return Response.created(URI.create("orders/" + order.id())).entity(order.toJson()).build();
    }

    @GET
    @Path("/{id}")
    @Produces(MediaType.APPLICATION_JSON)
    public Response get(@PathParam("id") long id) {
        return orders.find(id)
                .map(order -> Response.ok(order.toJson()).build())
                .orElseGet(() -> error(Response.Status.NOT_FOUND, "not_found", "No order " + id));
    }

    private Response reject(String user, String reason, String ip) {
        log.warn("ORDER_REJECTED", "user", user, "reason", reason, "ip", ip);
        return error(Response.Status.BAD_REQUEST, "bad_request", reason);
    }

    /** The JSON object of the body, or null if the body is not a JSON object. */
    private static JsonObject parseObject(String body) {
        if (body == null || body.isBlank()) {
            return null;
        }
        try (JsonReader reader = Json.createReader(new StringReader(body))) {
            return reader.readObject();
        } catch (JsonException | IllegalStateException e) {
            return null;
        }
    }

    private static Response error(Response.Status status, String error, String message) {
        String body = Json.createObjectBuilder().add("error", error).add("message", message).build().toString();
        return Response.status(status).entity(body).build();
    }
}
