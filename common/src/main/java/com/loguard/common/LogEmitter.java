package com.loguard.common;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.annotation.Resource;
import jakarta.enterprise.concurrent.ManagedExecutorService;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.json.Json;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Creates every log line of a service (shared contract, section 6 of the guide),
 * prints it to the console and ships it to the LogGuard platform.
 *
 * Usage: {@code log.warn("LOGIN_FAILED", "user", user, "ip", ip, "reason", "bad_password");}
 *
 * Rules: it never throws, sending (UDP or HTTP) happens on a background thread so a request is never
 * slowed down by logging, and the timestamp is created here.
 *
 * Configuration (environment variables):
 * SERVICE_NAME (unknown), LOG_TRANSPORT (udp | http), INGESTION_HOST (loguard),
 * INGESTION_UDP_PORT (5514), INGESTION_HTTP_URL (http://loguard:8080/ingestion/logs).
 */
@ApplicationScoped
public class LogEmitter {

    private static final Logger CONSOLE = Logger.getLogger("loguard");  // shows in `docker logs`
    private static final int FACILITY_LOCAL0 = 16;

    private final String service = Env.get("SERVICE_NAME", "unknown");
    private final String transport = Env.get("LOG_TRANSPORT", "udp").toLowerCase(Locale.ROOT);
    private final String udpHost = Env.get("INGESTION_HOST", "loguard");
    private final int udpPort = Env.getInt("INGESTION_UDP_PORT", 5514);

    @Resource
    ManagedExecutorService executor;   // WildFly's default thread pool; sends run there, not on the request thread

    private DatagramSocket socket;   // null if it could not be opened
    private HttpClient http;
    private URI httpUrl;             // null if the URL is invalid

    @PostConstruct
    void init() {
        try {
            socket = new DatagramSocket();   // any free local port: we only send
        } catch (SocketException e) {
            CONSOLE.log(Level.WARNING, "LogEmitter: cannot open a UDP socket, logs go to the console only", e);
        }
        try {
            httpUrl = URI.create(Env.get("INGESTION_HTTP_URL", "http://loguard:8080/ingestion/logs"));
        } catch (IllegalArgumentException e) {
            CONSOLE.log(Level.WARNING, "LogEmitter: invalid INGESTION_HTTP_URL, HTTP transport disabled", e);
        }
        http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
        CONSOLE.info("LogEmitter ready: service=" + service + " transport=" + transport);
    }

    @PreDestroy
    void close() {
        if (socket != null) {
            socket.close();
        }
    }

    public void info(String event, Object... keyValues) {
        emit("INFO", event, keyValues);
    }

    public void warn(String event, Object... keyValues) {
        emit("WARN", event, keyValues);
    }

    public void error(String event, Object... keyValues) {
        emit("ERROR", event, keyValues);
    }

    /** keyValues = key1, value1, key2, value2, ... Null values are left out. */
    public void emit(String level, String event, Object... keyValues) {
        try {
            Instant ts = Instant.now();
            String body = format(ts, service, level, event, keyValues);
            CONSOLE.log(toJul(level), body);
            Runnable send = () -> ship(ts, level, body);
            if (executor != null) {
                executor.execute(send);   // the DNS lookup of INGESTION_HOST can take seconds if it fails
            } else {
                send.run();               // outside a server (no executor injected)
            }
        } catch (Exception ignored) {
            // logging must never break the application
        }
    }

    private void ship(Instant ts, String level, String body) {
        try {
            if ("http".equals(transport)) {
                sendHttp(ts, level, body);
            } else {
                sendUdp(level, body);
            }
        } catch (Exception ignored) {
            // platform down or host unknown: the line is still in the console
        }
    }

    // ---------------------------------------------------------------- formatting

    /** Builds "ts=... service=... level=... event=... key=value ..." (section 6.1). */
    static String format(Instant ts, String service, String level, String event, Object... keyValues) {
        StringBuilder sb = new StringBuilder(160)
                .append("ts=").append(ts)
                .append(" service=").append(service)
                .append(" level=").append(level)
                .append(" event=").append(event);
        if (keyValues != null) {
            for (int i = 0; i + 1 < keyValues.length; i += 2) {
                Object value = keyValues[i + 1];
                if (value != null) {
                    sb.append(' ').append(keyValues[i]).append('=').append(quote(String.valueOf(value)));
                }
            }
        }
        return sb.toString();
    }

    /** Wraps a value in double quotes when it contains whitespace (or is empty). */
    static String quote(String value) {
        String clean = value.replace('"', '\'').replace('\r', ' ').replace('\n', ' ');
        boolean needsQuotes = clean.isEmpty() || clean.chars().anyMatch(Character::isWhitespace);
        return needsQuotes ? "\"" + clean + "\"" : clean;
    }

    /** Syslog PRI = facility * 8 + severity. local0: INFO=134, WARN=132, ERROR=131. */
    static int priority(String level) {
        int severity = switch (level) {
            case "ERROR" -> 3;
            case "WARN" -> 4;
            case "DEBUG" -> 7;
            default -> 6;   // INFO
        };
        return FACILITY_LOCAL0 * 8 + severity;
    }

    private static Level toJul(String level) {
        return switch (level) {
            case "ERROR" -> Level.SEVERE;
            case "WARN" -> Level.WARNING;
            case "DEBUG" -> Level.FINE;
            default -> Level.INFO;
        };
    }

    // ---------------------------------------------------------------- transports

    private void sendUdp(String level, String body) throws IOException {
        if (socket == null) {
            return;
        }
        byte[] data = ("<" + priority(level) + ">" + body).getBytes(StandardCharsets.UTF_8);
        socket.send(new DatagramPacket(data, data.length, InetAddress.getByName(udpHost), udpPort));
    }

    private void sendHttp(Instant ts, String level, String body) {
        if (httpUrl == null) {
            return;
        }
        String json = Json.createObjectBuilder()   // JSON-P: no manual escaping
                .add("ts", ts.toString())
                .add("service", service)
                .add("level", level)
                .add("message", body)
                .build()
                .toString();
        HttpRequest request = HttpRequest.newBuilder(httpUrl)
                .timeout(Duration.ofSeconds(5))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json))
                .build();
        http.sendAsync(request, HttpResponse.BodyHandlers.discarding());   // async: never blocks a request
    }
}
