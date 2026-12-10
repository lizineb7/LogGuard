package com.loguard.ingestion;

import com.loguard.common.LogEvent;    // Student B
import com.loguard.common.LogParser;   // Student B
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.json.Json;
import jakarta.json.JsonArray;
import jakarta.json.JsonException;
import jakarta.json.JsonObject;
import jakarta.json.JsonReader;
import jakarta.json.JsonStructure;
import jakarta.json.JsonValue;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * POST /ingestion/logs : the HTTP input (used by api-service, and by Student B to inject test events).
 *
 * Body: one object or an array of objects
 *   { "ts": "...", "service": "api-service", "level": "INFO", "message": "ts=... service=... event=..." }
 * "service" and "level" are required, otherwise 400 and nothing is accepted.
 * Answers 202 Accepted at once: the work after the queue is not waited for.
 *
 * The "message" carries the same key=value text as a syslog line (section 6.3), so the same parser
 * handles both protocols. If the message lacks ts/service/level, the JSON fields fill the gap.
 */
@Path("/logs")
@ApplicationScoped
public class LogResource {

    private static final LogParser PARSER = new LogParser();   // no state: one instance is thread-safe

    @Inject
    LogProducer producer;

    @Inject
    IngestionStats stats;

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public Response receive(String body) {
        JsonStructure json;
        try (JsonReader reader = Json.createReader(new StringReader(body == null ? "" : body))) {
            json = reader.read();
        } catch (JsonException | IllegalStateException e) {
            return badRequest("body is not valid JSON");
        }

        List<JsonObject> items = new ArrayList<>();
        if (json instanceof JsonObject object) {
            items.add(object);
        } else if (json instanceof JsonArray array) {
            for (JsonValue value : array) {
                if (!(value instanceof JsonObject object)) {
                    return badRequest("every array element must be an object");
                }
                items.add(object);
            }
        }
        for (JsonObject item : items) {
            if (item.getString("service", null) == null || item.getString("level", null) == null) {
                return badRequest("'service' and 'level' are required");
            }
        }

        for (JsonObject item : items) {
            stats.http();
            toEvent(item).ifPresentOrElse(event -> {
                        stats.parsed();
                        producer.send(event);
                    }, stats::rejected);
        }
        return Response.accepted(Json.createObjectBuilder().add("accepted", items.size()).build().toString())
                .build();
    }

    /**
     * Parses the message as it is (so "raw" keeps what the service sent). If that fails because
     * ts/service/level are missing from the message, parses it again with the JSON fields in front:
     * the parser keeps the last value of a key, so values in the message still win.
     */
    static Optional<LogEvent> toEvent(JsonObject item) {
        String message = item.getString("message", "");
        Optional<LogEvent> event = PARSER.parse(message);
        if (event.isPresent()) {
            return event;
        }
        StringBuilder line = new StringBuilder();
        String ts = item.getString("ts", null);
        if (ts != null) {
            line.append("ts=").append(ts).append(' ');
        }
        line.append("service=").append(item.getString("service"))
            .append(" level=").append(item.getString("level"))
            .append(' ').append(message);
        return PARSER.parse(line.toString());
    }

    private static Response badRequest(String message) {
        String body = Json.createObjectBuilder()
                .add("error", "bad_request")
                .add("message", message)
                .build().toString();
        return Response.status(Response.Status.BAD_REQUEST).entity(body).build();
    }
}
