package com.loguard.processing.index;

import com.loguard.common.Env;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.json.Json;
import jakarta.json.JsonObject;
import jakarta.json.JsonReader;
import jakarta.json.JsonValue;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.logging.Logger;

/**
 * Small Elasticsearch client over its REST API (java.net.http, no extra library).
 * URL from the environment variable ES_URL (default http://elasticsearch:9200).
 *
 *   bulk(ndjson)            index many documents in one request (used by IndexBuffer)
 *   search(pattern, query)  run a _search, returns the raw JSON (used by the log search API, Day 4)
 *   putTemplate()           install the mappings of the logs-* indices (resource es/logs-template.json)
 *   isReachable()           true if Elasticsearch answers (for the system health API)
 */
@ApplicationScoped
public class EsClient {

    private static final Logger LOG = Logger.getLogger(EsClient.class.getName());
    private static final String TEMPLATE_RESOURCE = "/es/logs-template.json";
    static final String TEMPLATE_NAME = "loguard-logs";

    private final String baseUrl = stripTrailingSlash(Env.get("ES_URL", "http://elasticsearch:9200"));
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();

    /**
     * Sends documents in the bulk NDJSON format (one action line + one document line per event).
     *
     * @return how many documents Elasticsearch refused (0 = all indexed)
     * @throws IOException if Elasticsearch cannot be reached or answers an HTTP error (nothing was indexed)
     */
    public int bulk(String ndjson) throws IOException {
        HttpResponse<String> response = send(request("/_bulk")
                .header("Content-Type", "application/x-ndjson")
                .POST(HttpRequest.BodyPublishers.ofString(ndjson)));
        JsonObject result = parse(response.body());
        if (!result.getBoolean("errors", false)) {
            return 0;
        }
        int refused = 0;
        String firstError = null;
        for (JsonValue item : result.getJsonArray("items")) {
            JsonObject action = item.asJsonObject().getJsonObject("index");
            if (action != null && action.containsKey("error")) {
                refused++;
                if (firstError == null) {
                    firstError = action.get("error").toString();
                }
            }
        }
        LOG.warning("Elasticsearch refused " + refused + " document(s), first error: " + firstError);
        return refused;
    }

    /** POST /{indexPattern}/_search with the given query, returns the JSON answer as text. */
    public String search(String indexPattern, String jsonBody) throws IOException {
        return send(request("/" + indexPattern + "/_search")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(jsonBody))).body();
    }

    /**
     * PUT /_index_template/loguard-logs. Returns false if Elasticsearch is not ready yet (the caller retries).
     * Not named "logs": Elasticsearch 8 has a built-in template of that name and puts it back over ours,
     * and then our indices get automatic mappings (text instead of keyword, so exact filters find nothing).
     */
    public boolean putTemplate() {
        String template;
        try (InputStream in = EsClient.class.getResourceAsStream(TEMPLATE_RESOURCE)) {
            if (in == null) {
                LOG.severe("Missing resource " + TEMPLATE_RESOURCE + ": the index template cannot be installed");
                return false;
            }
            template = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOG.severe("Cannot read " + TEMPLATE_RESOURCE + ": " + e);
            return false;
        }
        try {
            send(request("/_index_template/" + TEMPLATE_NAME)
                    .header("Content-Type", "application/json")
                    .PUT(HttpRequest.BodyPublishers.ofString(template)));
            LOG.info("Elasticsearch index template '" + TEMPLATE_NAME + "' installed at " + baseUrl);
            return true;
        } catch (IOException e) {
            LOG.info("Elasticsearch not ready yet (" + e.getMessage() + "), will retry");
            return false;
        }
    }

    public boolean isReachable() {
        try {
            send(request("/").GET());
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    // ---------------------------------------------------------------- helpers

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create(baseUrl + path)).timeout(Duration.ofSeconds(10));
    }

    /** Sends the request; any answer other than 2xx becomes an IOException. */
    private HttpResponse<String> send(HttpRequest.Builder builder) throws IOException {
        HttpResponse<String> response;
        try {
            response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted", e);
        }
        if (response.statusCode() / 100 != 2) {
            String body = response.body();
            throw new IOException("HTTP " + response.statusCode() + " from Elasticsearch: "
                    + (body.length() > 300 ? body.substring(0, 300) + "..." : body));
        }
        return response;
    }

    private static JsonObject parse(String json) throws IOException {
        try (JsonReader reader = Json.createReader(new StringReader(json))) {
            return reader.readObject();
        } catch (RuntimeException e) {
            throw new IOException("Unreadable answer from Elasticsearch", e);
        }
    }

    private static String stripTrailingSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
