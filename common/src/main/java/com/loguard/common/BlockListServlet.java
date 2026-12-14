package com.loguard.common;

import jakarta.inject.Inject;
import jakarta.json.Json;
import jakarta.json.JsonArray;
import jakarta.json.JsonArrayBuilder;
import jakarta.json.JsonException;
import jakarta.json.JsonObject;
import jakarta.json.JsonReader;
import jakarta.json.JsonString;
import jakarta.json.JsonValue;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * The block list of a simulated service, managed by the LogGuard platform.
 *
 *   GET /sim/blocklist                          {"ips": ["192.0.2.10", ...]}
 *   PUT /sim/blocklist  {"ips": ["192.0.2.10"]}  replaces the whole list (an empty array clears it)
 *
 * Like /sim/incident, this is a lab control endpoint without authentication: it is meant to be reached only
 * from the Docker network. BLOCKLIST_UPDATED is logged when the list really changes (the platform re-sends the
 * same list every 20 s, which logs nothing).
 */
@WebServlet("/sim/blocklist")
public class BlockListServlet extends HttpServlet {

    @Inject
    BlockList blockList;

    @Inject
    LogEmitter log;

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        writeJson(response, 200, body(blockList.snapshot()));
    }

    @Override
    protected void doPut(HttpServletRequest request, HttpServletResponse response) throws IOException {
        List<String> ips;
        try {
            ips = parse(request.getReader().lines().reduce("", String::concat));
        } catch (IllegalArgumentException e) {
            writeJson(response, 400, error(e.getMessage()));
            return;
        }
        boolean changed;
        try {
            changed = blockList.replace(ips);
        } catch (IllegalArgumentException e) {
            writeJson(response, 400, error(e.getMessage()));
            return;
        }
        Set<String> now = blockList.snapshot();
        if (changed) {
            log.info("BLOCKLIST_UPDATED", "count", now.size(), "ip", ClientIp.of(request));
        }
        writeJson(response, 200, body(now));
    }

    /** {"ips": ["a", "b"]} -> [a, b]. Anything else is an IllegalArgumentException with a readable message. */
    static List<String> parse(String json) {
        JsonObject root;
        try (JsonReader reader = Json.createReader(new java.io.StringReader(json == null ? "" : json))) {
            root = reader.readObject();
        } catch (JsonException | IllegalStateException e) {
            throw new IllegalArgumentException("The body must be {\"ips\": [\"192.0.2.10\", ...]}");
        }
        JsonValue value = root.get("ips");
        if (value == null || value.getValueType() != JsonValue.ValueType.ARRAY) {
            throw new IllegalArgumentException("Field 'ips' must be an array of IP addresses");
        }
        List<String> ips = new ArrayList<>();
        for (JsonValue v : (JsonArray) value) {
            if (v.getValueType() != JsonValue.ValueType.STRING) {
                throw new IllegalArgumentException("Every entry of 'ips' must be a string");
            }
            ips.add(((JsonString) v).getString());
        }
        return ips;
    }

    private static String body(Set<String> ips) {
        JsonArrayBuilder array = Json.createArrayBuilder();
        ips.forEach(array::add);
        return Json.createObjectBuilder().add("ips", array).build().toString();
    }

    private static String error(String message) {
        return Json.createObjectBuilder().add("error", "bad_request").add("message", message).build().toString();
    }

    private static void writeJson(HttpServletResponse response, int status, String json) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(json);
    }
}
