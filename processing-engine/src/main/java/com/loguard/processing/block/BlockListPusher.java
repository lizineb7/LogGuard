package com.loguard.processing.block;

import com.loguard.common.Env;
import jakarta.ejb.EJB;
import jakarta.ejb.Lock;
import jakarta.ejb.LockType;
import jakarta.ejb.Schedule;
import jakarta.ejb.Singleton;
import jakarta.ejb.TransactionAttribute;
import jakarta.ejb.TransactionAttributeType;
import jakarta.json.Json;
import jakarta.json.JsonArrayBuilder;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Sends the whole block list to the services that enforce it: PUT {url}/sim/blocklist {"ips": [...]}.
 *
 * Called right after a block or an unblock (so the next request of the attacker already gets 403), and every
 * 20 s by a timer: a restarted auth-service has an empty list in memory and gets it back within 20 s. Sending
 * the whole list (not "add X") makes every send correct on its own, whatever was missed before.
 *
 * Targets: BLOCKLIST_TARGETS (comma-separated base URLs), default AUTH_SERVICE_URL (http://auth-service:8080).
 * WRITE lock (the default): two sends never overlap, so an older list cannot arrive after a newer one.
 */
@Singleton
@TransactionAttribute(TransactionAttributeType.NOT_SUPPORTED)
public class BlockListPusher {

    private static final Logger LOG = Logger.getLogger(BlockListPusher.class.getName());

    /** The outcome shown to the analyst: was the list accepted by every target? */
    public record Push(boolean enforced, String message) {
    }

    @EJB
    BlockedIpService blockedIps;

    private final List<String> targets = parseTargets(
            Env.get("BLOCKLIST_TARGETS", Env.get("AUTH_SERVICE_URL", "http://auth-service:8080")));
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private boolean lastOk = true;   // to log a failure once, not every 20 s

    @Lock(LockType.WRITE)
    public Push push() {
        String body = body(blockedIps.ips());
        int ok = 0;
        StringBuilder failed = new StringBuilder();
        for (String target : targets) {
            if (send(target, body)) {
                ok++;
            } else {
                failed.append(failed.isEmpty() ? "" : ", ").append(host(target));
            }
        }
        boolean allOk = ok == targets.size();
        if (allOk != lastOk) {
            LOG.log(allOk ? Level.INFO : Level.WARNING, allOk ? "Block list delivered again to every service"
                    : "Block list not delivered to " + failed + ": retried every 20 s");
            lastOk = allOk;
        }
        return allOk
                ? new Push(true, "Applied now: " + String.join(", ", targets.stream().map(BlockListPusher::host).toList())
                + " refuses blocked IPs with HTTP 403.")
                : new Push(false, "Saved, but " + failed + " did not answer. It is applied as soon as it is back "
                + "(the list is sent again every 20 s).");
    }

    @Schedule(second = "*/20", minute = "*", hour = "*", persistent = false)
    @Lock(LockType.WRITE)
    void resync() {
        try {
            push();
        } catch (RuntimeException e) {
            LOG.log(Level.FINE, "Block list resync failed", e);   // e.g. database restarting: next try in 20 s
        }
    }

    private boolean send(String target, String body) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(target + "/sim/blocklist"))
                    .timeout(Duration.ofSeconds(3))
                    .header("Content-Type", "application/json")
                    .PUT(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            return http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode() == 200;
        } catch (java.io.IOException | IllegalArgumentException e) {
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    static String body(List<String> ips) {
        JsonArrayBuilder array = Json.createArrayBuilder();
        ips.forEach(array::add);
        return Json.createObjectBuilder().add("ips", array).build().toString();
    }

    static List<String> parseTargets(String value) {
        return Arrays.stream(value.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(s -> s.endsWith("/") ? s.substring(0, s.length() - 1) : s)
                .toList();
    }

    /** "http://auth-service:8080" -> "auth-service" (for the messages). */
    static String host(String url) {
        try {
            String h = URI.create(url).getHost();
            return h != null ? h : url;
        } catch (IllegalArgumentException e) {
            return url;
        }
    }
}
