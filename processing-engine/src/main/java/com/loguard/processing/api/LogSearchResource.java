package com.loguard.processing.api;

import com.loguard.processing.index.EsClient;
import com.loguard.processing.index.LogQueries;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.json.JsonObject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;

import java.io.IOException;
import java.util.logging.Logger;

/**
 * Log search through Elasticsearch (guide 12.2, Student A), for ANALYST and ADMIN (web.xml).
 *
 *   GET /api/logs/search?q=&text=&service=&level=&event=&ip=&from=&to=&size=
 *     q        Lucene syntax, e.g.  admin   or   event:LOGIN_FAILED AND user:admin
 *     text     plain words (the UI search box), e.g.  203.0.113.66  or  /api/orders ; never a syntax error
 *     from/to  ISO time (2026-12-11T10:00:00Z) or date math (now-15m)
 *     size     1..500, default 50
 *   -> {"total": 1234, "hits": [ {"ts": ..., "service": ..., "event": ..., ...}, ... ]}   newest first
 */
@Path("/logs")
@RequestScoped
public class LogSearchResource {

    private static final Logger LOG = Logger.getLogger(LogSearchResource.class.getName());

    @Inject
    EsClient es;

    @GET
    @Path("/search")
    @Produces(MediaType.APPLICATION_JSON)
    public JsonObject search(@QueryParam("q") String q,
                             @QueryParam("text") String text,
                             @QueryParam("service") String service,
                             @QueryParam("level") String level,
                             @QueryParam("event") String event,
                             @QueryParam("ip") String ip,
                             @QueryParam("from") String from,
                             @QueryParam("to") String to,
                             @QueryParam("size") Integer size) {
        JsonObject query = LogQueries.search(new LogQueries.Search(q, service, level, event, ip, from, to, size, text));
        try {
            return LogQueries.searchResult(es.search(LogQueries.INDEX, query.toString()));
        } catch (IOException e) {
            if (e.getMessage() != null && e.getMessage().startsWith("HTTP 400")) {
                throw ApiException.badRequest("Elasticsearch refused the search (check the query syntax and dates)");
            }
            LOG.warning("Log search failed: " + e.getMessage());
            throw new ApiException(503, "search_unavailable", "Elasticsearch is not reachable");
        }
    }
}
