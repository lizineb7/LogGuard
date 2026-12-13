package com.loguard.processing.system;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The simulated services shown in "Service health", read from the environment variable MONITORED_SERVICES:
 *   auth-service=udp,web-service=udp,api-service=http     (name = Docker hostname, value = log transport)
 * Each one is checked with GET http://NAME:8080/health (the HealthServlet of the common module).
 */
public final class MonitoredServices {

    static final String DEFAULT = "auth-service=udp,web-service=udp,api-service=http";

    /** One monitored service. transport is only shown in the UI ("UDP", "HTTP"). */
    public record Service(String name, String transport) {
        public String healthUrl() {
            return "http://" + name + ":8080/health";
        }
    }

    private MonitoredServices() {
    }

    /** Parses the variable; blank or broken entries are skipped. */
    public static List<Service> parse(String value) {
        String spec = value == null || value.isBlank() ? DEFAULT : value;
        List<Service> out = new ArrayList<>();
        for (String entry : spec.split(",")) {
            String[] parts = entry.trim().split("=", 2);
            String name = parts[0].trim();
            if (!name.matches("[a-z0-9][a-z0-9.-]{0,62}")) {   // a hostname, nothing else ends up in the URL
                continue;
            }
            String transport = parts.length > 1 && !parts[1].isBlank() ? parts[1].trim().toUpperCase(Locale.ROOT) : "?";
            out.add(new Service(name, transport));
        }
        return out;
    }
}
