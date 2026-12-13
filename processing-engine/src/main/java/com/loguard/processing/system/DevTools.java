package com.loguard.processing.system;

import com.loguard.common.Env;
import com.loguard.processing.alert.AlertBlock;
import com.loguard.processing.alert.AlertService;
import com.loguard.processing.api.ApiException;
import com.loguard.processing.entity.RuleType;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ejb.Stateless;
import jakarta.inject.Inject;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Logger;
import java.util.stream.Collectors;

/**
 * The "Simulate attack" menu of the UI (demo helper, ADMIN only).
 *
 * Each scenario sends REAL requests to the simulated services (auth-service, api-service). Those services write
 * their usual logs, which travel the whole pipeline (UDP/HTTP, JMS, rule engine), so a real alert appears with its
 * email and its live toast. Nothing is faked inside the platform. Source IPs are documentation addresses
 * (192.0.2.x, 198.51.100.x, 203.0.113.x: never real hosts), sent in X-Forwarded-For.
 *
 * Switched off unless LOGUARD_DEV_TOOLS=true (docker-compose sets it for the demo); then the button is hidden.
 *
 * ERROR_BURST and LATENCY_SPIKE count per service, so their alert key is always "api-service". While an alert for
 * that key is still OPEN, a new attack is added to it (de-duplication: its event count goes up) instead of creating a
 * new alert; after a creation, the rule's cooldown also blocks new ones for a while. The result says so
 * (alertNote, existingAlertId), otherwise the user sees no new alert and does not know why.
 */
@Stateless
@RolesAllowed("ADMIN")
public class DevTools {

    private static final Logger LOG = Logger.getLogger(DevTools.class.getName());

    static final int BRUTE_FORCE_ATTEMPTS = 12;
    static final int COMPROMISE_FAILURES = 4;
    static final int BURST_REQUESTS = 30;
    static final int SLOW_REQUESTS = 20;
    static final String API_SERVICE = "api-service";
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneOffset.UTC);
    static final List<String> STUFFING_USERS =
            List.of("root", "admin", "test", "guest", "oracle", "support", "info", "demo", "operator", "backup", "postgres", "ftp");

    private final String authUrl = Env.get("AUTH_SERVICE_URL", "http://auth-service:8080");
    private final String apiUrl = Env.get("API_SERVICE_URL", "http://api-service:8080");
    /** The real account of auth-service that the "account compromise" scenario breaks into. */
    private final String demoUser = Env.get("SIM_DEMO_USER", "admin");
    private final String demoPassword = Env.get("SIM_DEMO_PASSWORD", "secret");

    /** The attacks offered by the UI, and the rule each one should raise. */
    public enum Scenario {
        BRUTE_FORCE("BRUTE_FORCE"),
        CREDENTIAL_STUFFING("BRUTE_FORCE"),
        ACCOUNT_COMPROMISE("SUSPICIOUS_LOGIN"),
        ERROR_BURST("ERROR_BURST"),
        LATENCY_SPIKE("LATENCY_SPIKE");

        private final String rule;

        Scenario(String rule) {
            this.rule = rule;
        }

        public String rule() {
            return rule;
        }

        /** "error-burst", "ERROR_BURST" -> ERROR_BURST; null/blank -> BRUTE_FORCE (first version of the button). */
        public static Scenario parse(String value) {
            if (value == null || value.isBlank()) {
                return BRUTE_FORCE;
            }
            try {
                return valueOf(value.trim().toUpperCase(Locale.ROOT).replace('-', '_'));
            } catch (IllegalArgumentException e) {
                throw ApiException.badRequest("Unknown scenario '" + value + "'. Use one of: "
                        + Arrays.stream(values()).map(Enum::name).collect(Collectors.joining(", ")));
            }
        }
    }

    @Inject
    AlertService alerts;

    /**
     * What was done: shown next to the button ("summary") and logged.
     * alertNote / existingAlertId: set when no NEW alert will appear because of an existing one (else null).
     */
    public record Simulation(String scenario, String rule, String ip, int requests, String summary,
                             String alertNote, Long existingAlertId) {

        Simulation(String scenario, String rule, String ip, int requests, String summary) {
            this(scenario, rule, ip, requests, summary, null, null);
        }

        Simulation with(AlertBlock block, String ruleLabel, String key) {
            return block == null ? this
                    : new Simulation(scenario, rule, ip, requests, summary, note(block, ruleLabel, key), block.alertId());
        }
    }

    /** The sentence shown under the summary when an existing alert blocks a new one. */
    static String note(AlertBlock block, String ruleLabel, String key) {
        return switch (block.reason()) {
            case OPEN -> "No new alert: " + ruleLabel + " alert #" + block.alertId() + " for " + key
                    + " is still OPEN, so this attack is added to it (its event count goes up)."
                    + " Resolve it to get a new alert next time.";
            case COOLDOWN -> "No new alert: the last " + ruleLabel + " alert for " + key + " (#" + block.alertId()
                    + ") is in its cooldown until " + CLOCK.format(block.cooldownEnd()) + " UTC. Try again after that.";
        };
    }

    public static boolean isEnabled() {
        return Boolean.parseBoolean(Env.get("LOGUARD_DEV_TOOLS", "false"));
    }

    /** scenarioName: a {@link Scenario} name (parsed here, after the ADMIN check of the EJB). */
    public Simulation run(String scenarioName, String caller) {
        if (!isEnabled()) {
            throw new ApiException(404, "not_found", "Developer tools are switched off (LOGUARD_DEV_TOOLS)");
        }
        Scenario scenario = Scenario.parse(scenarioName);
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
        Simulation result = switch (scenario) {
            case BRUTE_FORCE -> bruteForce(http);
            case CREDENTIAL_STUFFING -> credentialStuffing(http);
            case ACCOUNT_COMPROMISE -> accountCompromise(http);
            // checked BEFORE the requests: afterwards the alert this attack creates would look like an old one
            case ERROR_BURST -> {
                AlertBlock block = blockFor(RuleType.ERROR_BURST);
                yield errorBurst(http).with(block, "Error burst", API_SERVICE);
            }
            case LATENCY_SPIKE -> {
                AlertBlock block = blockFor(RuleType.LATENCY_SPIKE);
                yield latencySpike(http).with(block, "Latency spike", API_SERVICE);
            }
        };
        LOG.info("Simulated " + scenario + " started by " + caller + ": " + result.summary()
                + (result.alertNote() != null ? " / " + result.alertNote() : ""));
        return result;
    }

    /** 12 wrong passwords for "root" from one IP -> BRUTE_FORCE (5 failures in 60 s). */
    private Simulation bruteForce(HttpClient http) {
        String ip = "192.0.2." + octet();
        int refused = 0;
        for (int i = 1; i <= BRUTE_FORCE_ATTEMPTS; i++) {
            if (login(http, ip, "root", "wrong-" + i) == 401) {
                refused++;
            }
        }
        return new Simulation(Scenario.BRUTE_FORCE.name(), Scenario.BRUTE_FORCE.rule(), ip, BRUTE_FORCE_ATTEMPTS,
                BRUTE_FORCE_ATTEMPTS + " wrong passwords for root sent from " + ip + " (" + refused + " refused)");
    }

    /** One IP tries 12 different user names from a leaked list -> BRUTE_FORCE (it counts failures per IP). */
    private Simulation credentialStuffing(HttpClient http) {
        String ip = "203.0.113." + octet();
        int refused = 0;
        for (String user : STUFFING_USERS) {
            if (login(http, ip, user, "Winter2026!") == 401) {
                refused++;
            }
        }
        return new Simulation(Scenario.CREDENTIAL_STUFFING.name(), Scenario.CREDENTIAL_STUFFING.rule(), ip,
                STUFFING_USERS.size(), STUFFING_USERS.size() + " different user names tried from " + ip
                        + " (" + refused + " refused)");
    }

    /**
     * 4 wrong passwords, then the right one, from one IP -> SUSPICIOUS_LOGIN (success after >= 3 failures).
     * 4 failures stay under BRUTE_FORCE (5). The success is retried: auth-service fails about 3% of requests.
     */
    private Simulation accountCompromise(HttpClient http) {
        String ip = "198.51.100." + octet();
        String[] guesses = {"123456", "password", "admin2026", "qwerty"};
        for (int i = 0; i < COMPROMISE_FAILURES; i++) {
            login(http, ip, demoUser, guesses[i]);
        }
        int sent = COMPROMISE_FAILURES;
        boolean in = false;
        for (int attempt = 0; attempt < 3 && !in; attempt++) {
            sent++;
            in = login(http, ip, demoUser, demoPassword) == 200;
        }
        String outcome = in ? "then the right password: logged in" : "but the right password was refused (check SIM_DEMO_PASSWORD)";
        return new Simulation(Scenario.ACCOUNT_COMPROMISE.name(), Scenario.ACCOUNT_COMPROMISE.rule(), ip, sent,
                COMPROMISE_FAILURES + " wrong passwords for " + demoUser + " from " + ip + ", " + outcome);
    }

    /** api-service fails 70% of requests for 30 s, and 30 orders are sent at once -> ERROR_BURST (10 errors in 30 s). */
    private Simulation errorBurst(HttpClient http) {
        incident(http, apiUrl, "errorRate=0.7&durationSec=30");
        List<HttpResponse<Void>> answers = orders(http, BURST_REQUESTS);
        long failed = answers.stream().filter(r -> r.statusCode() >= 500).count();
        return new Simulation(Scenario.ERROR_BURST.name(), Scenario.ERROR_BURST.rule(), null, BURST_REQUESTS,
                "Error incident on api-service for 30 s: " + BURST_REQUESTS + " orders sent, " + failed + " failed");
    }

    /**
     * api-service adds 1.5 s to 90% of requests for 90 s, and 20 orders are sent at once
     * -> LATENCY_SPIKE (average >= 1000 ms over 60 s, at least 10 requests).
     */
    private Simulation latencySpike(HttpClient http) {
        incident(http, apiUrl, "slowRate=0.9&durationSec=90");
        long start = System.nanoTime();
        orders(http, SLOW_REQUESTS);
        long seconds = Math.round((System.nanoTime() - start) / 1e9);
        return new Simulation(Scenario.LATENCY_SPIKE.name(), Scenario.LATENCY_SPIKE.rule(), null, SLOW_REQUESTS,
                "Slowness incident on api-service for 90 s: " + SLOW_REQUESTS + " orders sent (answered in about "
                        + seconds + " s)");
    }

    /** The alert that will absorb this attack on api-service, or null if a new alert can be created. */
    private AlertBlock blockFor(RuleType type) {
        return alerts.blockingAlert(type, API_SERVICE, Instant.now()).orElse(null);
    }

    // ---------------------------------------------------------------- HTTP helpers

    /** POST /api/login of auth-service (form), as the visitor ip. Returns the HTTP status. */
    private int login(HttpClient http, String ip, String user, String password) {
        String form = "user=" + URLEncoder.encode(user, StandardCharsets.UTF_8)
                + "&password=" + URLEncoder.encode(password, StandardCharsets.UTF_8);
        HttpRequest request = HttpRequest.newBuilder(URI.create(authUrl + "/api/login"))
                .timeout(Duration.ofSeconds(5))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .header("X-Forwarded-For", ip)
                .POST(HttpRequest.BodyPublishers.ofString(form))
                .build();
        return send(http, request, "auth-service").statusCode();
    }

    /** POST /sim/incident of a simulated service (ChaosServlet): it ends by itself after durationSec. */
    private void incident(HttpClient http, String serviceUrl, String query) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(serviceUrl + "/sim/incident?" + query))
                .timeout(Duration.ofSeconds(5))
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();
        int status = send(http, request, "api-service").statusCode();
        if (status != 200) {
            throw new ApiException(503, "incident_refused", "api-service refused the incident (HTTP " + status + ")");
        }
    }

    /** count orders sent to api-service at the same time, from visitors 10.0.3.x. Waits for every answer. */
    private List<HttpResponse<Void>> orders(HttpClient http, int count) {
        List<CompletableFuture<HttpResponse<Void>>> pending = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            String body = "{\"user\":\"alice\",\"productId\":" + (i % 6 + 1) + ",\"quantity\":1}";
            HttpRequest request = HttpRequest.newBuilder(URI.create(apiUrl + "/api/orders"))
                    .timeout(Duration.ofSeconds(10))
                    .header("Content-Type", "application/json")
                    .header("X-Forwarded-For", "10.0.3." + (i % 20 + 1))
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            pending.add(http.sendAsync(request, HttpResponse.BodyHandlers.discarding()));
        }
        try {
            return pending.stream().map(CompletableFuture::join).toList();
        } catch (CompletionException e) {
            throw unavailable("api-service", e.getCause() != null ? e.getCause() : e);
        }
    }

    private static HttpResponse<Void> send(HttpClient http, HttpRequest request, String service) {
        try {
            return http.send(request, HttpResponse.BodyHandlers.discarding());
        } catch (IOException e) {
            throw unavailable(service, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ApiException(503, "interrupted", "Simulation interrupted");
        }
    }

    private static ApiException unavailable(String service, Throwable cause) {
        return new ApiException(503, "service_unavailable", service + " did not answer: " + cause.getMessage());
    }

    private static int octet() {
        return ThreadLocalRandom.current().nextInt(10, 250);
    }
}
