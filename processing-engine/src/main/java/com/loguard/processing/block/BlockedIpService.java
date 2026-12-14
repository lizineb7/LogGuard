package com.loguard.processing.block;

import com.loguard.common.IpAddresses;
import com.loguard.processing.api.ApiException;
import com.loguard.processing.entity.Alert;
import com.loguard.processing.entity.BlockedIp;
import jakarta.annotation.security.PermitAll;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ejb.Stateless;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import java.time.Instant;
import java.util.List;
import java.util.logging.Logger;

/**
 * The block list (REST API /api/blocked-ips): ANALYST and ADMIN may block and unblock, as the analyst on duty is
 * the one who reacts to an alert. Only the database is changed here; BlockListPusher then sends the list to
 * auth-service, which answers 403 to those IPs.
 */
@Stateless
@RolesAllowed({"ANALYST", "ADMIN"})
public class BlockedIpService {

    private static final Logger LOG = Logger.getLogger(BlockedIpService.class.getName());
    static final int MAX_REASON = 255;

    /** A block list entry as the REST API returns it. */
    public record BlockedIpView(String ip, String reason, Long alertId, String blockedBy, Instant blockedAt) {
        static BlockedIpView of(BlockedIp b) {
            return new BlockedIpView(b.getIp(), b.getReason(), b.getAlertId(), b.getBlockedBy(), b.getBlockedAt());
        }
    }

    @PersistenceContext(unitName = "loguardPU")
    EntityManager em;

    /** Newest first. */
    public List<BlockedIpView> list() {
        return em.createQuery("select b from BlockedIp b order by b.blockedAt desc", BlockedIp.class)
                .getResultList().stream().map(BlockedIpView::of).toList();
    }

    /**
     * Blocks an IP. alertId (optional): the alert it is blocked from; its title becomes the default reason.
     * 400 if it is not an IP address or must never be blocked, 404 for an unknown alert, 409 if already blocked.
     */
    public BlockedIpView block(String ip, String reason, Long alertId, String caller) {
        String canonical = checkIp(ip);
        if (em.find(BlockedIp.class, canonical) != null) {
            throw ApiException.conflict(canonical + " is already blocked");
        }
        String why = blankToNull(reason);
        if (alertId != null) {
            Alert alert = em.find(Alert.class, alertId);
            if (alert == null) {
                throw ApiException.notFound("No alert with id " + alertId);
            }
            if (why == null) {
                why = "Alert #" + alertId + ": " + alert.getTitle();
            }
        }
        BlockedIp b = new BlockedIp();
        b.setIp(canonical);
        b.setReason(why == null ? null : truncate(why, MAX_REASON));
        b.setAlertId(alertId);
        b.setBlockedBy(caller);
        b.setBlockedAt(Instant.now());
        em.persist(b);
        LOG.info(() -> "IP " + canonical + " blocked by " + caller + (alertId != null ? " (alert #" + alertId + ")" : ""));
        return BlockedIpView.of(b);
    }

    /** 404 if the IP is not blocked. Returns the canonical IP that was removed. */
    public String unblock(String ip, String caller) {
        String canonical = IpAddresses.normalize(ip);
        BlockedIp b = canonical == null ? null : em.find(BlockedIp.class, canonical);
        if (b == null) {
            throw ApiException.notFound(ip + " is not blocked");
        }
        em.remove(b);
        LOG.info(() -> "IP " + canonical + " unblocked by " + caller);
        return canonical;
    }

    /** All blocked IPs, for BlockListPusher. @PermitAll: its timer runs without a logged-in user. */
    @PermitAll
    public List<String> ips() {
        return em.createQuery("select b.ip from BlockedIp b order by b.ip", String.class).getResultList();
    }

    /**
     * The canonical form of ip, or 400. Loopback and "any" addresses are refused: the services would refuse
     * their own health checks and local calls, and that is never what an analyst means.
     */
    static String checkIp(String ip) {
        if (ip == null || ip.isBlank()) {
            throw ApiException.badRequest("Field 'ip' is required");
        }
        String canonical = IpAddresses.normalize(ip);
        if (canonical == null) {
            throw ApiException.badRequest("'" + truncate(ip.trim(), 60) + "' is not an IP address");
        }
        if (canonical.startsWith("127.") || canonical.equals("0.0.0.0")
                || canonical.equals("0:0:0:0:0:0:0:1") || canonical.equals("0:0:0:0:0:0:0:0")) {
            throw ApiException.badRequest(canonical + " is a local address and cannot be blocked");
        }
        return canonical;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }
}
