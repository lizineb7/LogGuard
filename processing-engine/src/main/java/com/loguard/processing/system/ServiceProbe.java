package com.loguard.processing.system;

import com.loguard.common.Env;
import jakarta.enterprise.context.ApplicationScoped;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Checks the simulated services for GET /api/system/health: GET http://NAME:8080/health on each, in parallel,
 * 2 seconds at most. The answer is the round-trip time in ms, or null if the service did not answer "OK".
 */
@ApplicationScoped
public class ServiceProbe {

    private static final Duration TIMEOUT = Duration.ofSeconds(2);

    private final List<MonitoredServices.Service> services = MonitoredServices.parse(Env.get("MONITORED_SERVICES", null));
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();

    public List<MonitoredServices.Service> services() {
        return services;
    }

    /** service name -> round trip in ms, or null when down. Keeps the configured order. */
    public Map<String, Long> probeAll() {
        Map<String, CompletableFuture<Long>> calls = new LinkedHashMap<>();
        for (MonitoredServices.Service s : services) {
            calls.put(s.name(), probe(s));
        }
        Map<String, Long> out = new LinkedHashMap<>();
        calls.forEach((name, call) -> out.put(name, call.join()));
        return out;
    }

    private CompletableFuture<Long> probe(MonitoredServices.Service s) {
        long start = System.nanoTime();
        HttpRequest request = HttpRequest.newBuilder(URI.create(s.healthUrl())).timeout(TIMEOUT).GET().build();
        return http.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .thenApply(r -> r.statusCode() == 200 && r.body().contains("OK")
                        ? (System.nanoTime() - start) / 1_000_000 : null)
                .exceptionally(e -> null);
    }
}
