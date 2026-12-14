package com.loguard.common;

import jakarta.enterprise.context.ApplicationScoped;

import java.util.Collection;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicReference;

/**
 * The IP addresses a simulated service refuses (403). The LogGuard platform owns the list (an analyst blocks an
 * IP from an alert) and sends the whole list to PUT /sim/blocklist (BlockListServlet) after every change and
 * every 20 s, so a restarted service gets it back quickly. In memory only.
 *
 * Read on every request, replaced rarely: an immutable set behind an AtomicReference needs no lock.
 */
@ApplicationScoped
public class BlockList {

    private final AtomicReference<Set<String>> ips = new AtomicReference<>(Set.of());

    /** True if the client IP (as ClientIp found it) is blocked. */
    public boolean contains(String ip) {
        Set<String> current = ips.get();
        if (current.isEmpty() || ip == null) {
            return false;
        }
        String canonical = IpAddresses.normalize(ip);
        return canonical != null && current.contains(canonical);
    }

    /**
     * Replaces the whole list. Every entry must be an IP literal.
     *
     * @return true if the list changed
     * @throws IllegalArgumentException naming the first entry that is not an IP address (the list is unchanged)
     */
    public boolean replace(Collection<String> newIps) {
        Set<String> next = new TreeSet<>();
        for (String ip : newIps) {
            String canonical = IpAddresses.normalize(ip);
            if (canonical == null) {
                throw new IllegalArgumentException("Not an IP address: '" + ip + "'");
            }
            next.add(canonical);
        }
        return !ips.getAndSet(Set.copyOf(next)).equals(next);
    }

    /** The current list, sorted. */
    public Set<String> snapshot() {
        return new TreeSet<>(ips.get());
    }
}
