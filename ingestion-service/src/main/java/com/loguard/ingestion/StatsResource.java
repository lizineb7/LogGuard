package com.loguard.ingestion;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.json.Json;
import jakarta.json.JsonObjectBuilder;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

/** GET /ingestion/stats : the ingestion counters, for debugging and the demo. */
@Path("/stats")
@ApplicationScoped
public class StatsResource {

    @Inject
    IngestionStats stats;

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    public String stats() {
        JsonObjectBuilder json = Json.createObjectBuilder();
        stats.snapshot().forEach(json::add);
        return json.build().toString();
    }
}
