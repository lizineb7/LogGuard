package com.loguard.processing.system;

import com.loguard.common.Env;
import com.loguard.processing.api.ApiException;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ejb.Stateless;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Logger;

/**
 * The "Simulate attack" button of the UI (demo helper, ADMIN only).
 *
 * It sends 12 wrong passwords to the REAL auth-service, all from one documentation IP (192.0.2.x, X-Forwarded-For).
 * auth-service logs 12 LOGIN_FAILED events, which travel the whole pipeline (UDP, JMS, rule engine), so a real
 * BRUTE_FORCE alert appears, with its email and its live toast. Nothing is faked inside the platform.
 *
 * Switched off unless LOGUARD_DEV_TOOLS=true (docker-compose sets it for the demo); then the button is hidden.
 */
@Stateless
@RolesAllowed("ADMIN")
public class DevTools {

    private static final Logger LOG = Logger.getLogger(DevTools.class.getName());
    static final int ATTEMPTS = 12;

    private final String authUrl = Env.get("AUTH_SERVICE_URL", "http://auth-service:8080");

    public static boolean isEnabled() {
        return Boolean.parseBoolean(Env.get("LOGUARD_DEV_TOOLS", "false"));
    }

    /** Result of the simulation: the attacking IP and how many attempts auth-service refused. */
    public record Simulation(String ip, String user, int attempts, int refused) {
    }

    public Simulation bruteForce(String caller) {
        if (!isEnabled()) {
            throw new ApiException(404, "not_found", "Developer tools are switched off (LOGUARD_DEV_TOOLS)");
        }
        String ip = "192.0.2." + ThreadLocalRandom.current().nextInt(10, 250);   // TEST-NET-1, never a real host
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
        int refused = 0;
        for (int i = 1; i <= ATTEMPTS; i++) {
            String form = "user=root&password=" + URLEncoder.encode("wrong-" + i, StandardCharsets.UTF_8);
            HttpRequest request = HttpRequest.newBuilder(URI.create(authUrl + "/api/login"))
                    .timeout(Duration.ofSeconds(3))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .header("X-Forwarded-For", ip)
                    .POST(HttpRequest.BodyPublishers.ofString(form))
                    .build();
            try {
                if (http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode() == 401) {
                    refused++;
                }
            } catch (IOException e) {
                throw new ApiException(503, "auth_service_unavailable", "auth-service did not answer: " + e.getMessage());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new ApiException(503, "interrupted", "Simulation interrupted");
            }
        }
        LOG.info("Simulated brute force from " + ip + " started by " + caller + " (" + refused + "/" + ATTEMPTS + " refused)");
        return new Simulation(ip, "root", ATTEMPTS, refused);
    }
}
