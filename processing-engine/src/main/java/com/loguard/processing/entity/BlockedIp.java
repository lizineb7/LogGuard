package com.loguard.processing.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * An IP address the simulated services must refuse (403). Table blocked_ip, created by hbm2ddl "update".
 * The IP is stored in its canonical form (IpAddresses.normalize), so it is also the primary key.
 */
@Entity
@Table(name = "blocked_ip")
public class BlockedIp {

    @Id
    @Column(length = 45)            // the longest IPv6 text form
    private String ip;

    @Column(length = 255)
    private String reason;

    /** The alert the IP was blocked from, if any (no foreign key: deleting alerts must not be blocked by it). */
    @Column(name = "alert_id")
    private Long alertId;

    @Column(name = "blocked_by", nullable = false, length = 64)
    private String blockedBy;

    @Column(name = "blocked_at", nullable = false)
    private Instant blockedAt;

    public String getIp() { return ip; }
    public void setIp(String ip) { this.ip = ip; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public Long getAlertId() { return alertId; }
    public void setAlertId(Long alertId) { this.alertId = alertId; }
    public String getBlockedBy() { return blockedBy; }
    public void setBlockedBy(String blockedBy) { this.blockedBy = blockedBy; }
    public Instant getBlockedAt() { return blockedAt; }
    public void setBlockedAt(Instant blockedAt) { this.blockedAt = blockedAt; }
}
