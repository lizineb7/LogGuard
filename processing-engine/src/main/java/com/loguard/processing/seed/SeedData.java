package com.loguard.processing.seed;

import com.loguard.processing.entity.AppUser;
import com.loguard.processing.entity.Role;
import com.loguard.processing.entity.Rule;
import com.loguard.processing.entity.RuleType;
import com.loguard.processing.entity.Severity;
import jakarta.annotation.PostConstruct;
import jakarta.ejb.Singleton;
import jakarta.ejb.Startup;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import java.util.logging.Logger;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Runs once at startup and creates the default rules and users if they are missing.
 * Safe to run on every start: it never overwrites what already exists.
 */
@Singleton
@Startup
public class SeedData {

    private static final Logger LOG = Logger.getLogger(SeedData.class.getName());

    @PersistenceContext(unitName = "loguardPU")
    private EntityManager em;

    @PostConstruct
    void seed() {
        seedRule(RuleType.BRUTE_FORCE, "Brute force login", 5, 60, 120, Severity.HIGH,
                "5 failed logins from the same IP within 60 seconds");
        seedRule(RuleType.ERROR_BURST, "Error burst", 10, 30, 120, Severity.MEDIUM,
                "10 ERROR events from the same service within 30 seconds");
        seedRule(RuleType.LATENCY_SPIKE, "Latency spike", 1000, 60, 180, Severity.MEDIUM,
                "Average latency of a service above 1000 ms over 60 seconds");
        seedRule(RuleType.SUSPICIOUS_LOGIN, "Suspicious login", 3, 300, 300, Severity.CRITICAL,
                "Successful login right after failures, or from 3 or more IPs within 5 minutes");

        seedUser("admin", envOr("ADMIN_PASSWORD", "admin123"), Role.ADMIN);
        seedUser("analyst", envOr("ANALYST_PASSWORD", "analyst123"), Role.ANALYST);
        LOG.info("SeedData: default rules and users are in place");
    }

    private void seedRule(RuleType type, String name, int threshold, int windowSeconds,
                          int cooldownSeconds, Severity severity, String description) {
        long existing = em.createQuery("select count(r) from Rule r where r.type = :t", Long.class)
                .setParameter("t", type)
                .getSingleResult();
        if (existing > 0) {
            return;
        }
        Rule r = new Rule();
        r.setType(type);
        r.setName(name);
        r.setDescription(description);
        r.setThreshold(threshold);
        r.setWindowSeconds(windowSeconds);
        r.setCooldownSeconds(cooldownSeconds);
        r.setSeverity(severity);
        r.setEnabled(true);
        em.persist(r);
    }

    private void seedUser(String username, String password, Role role) {
        if (em.find(AppUser.class, username) != null) {
            return;
        }
        AppUser u = new AppUser();
        u.setUsername(username);
        u.setPasswordHash(hash(password));
        u.setRole(role);
        u.setEnabled(true);
        em.persist(u);
    }

    private static String envOr(String name, String fallback) {
        String v = System.getenv(name);
        return v == null || v.isBlank() ? fallback : v;
    }

    private static String hash(String password) {
    try {
        byte[] salt = new byte[32];
        new SecureRandom().nextBytes(salt);
        PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, 2048, 256);
        byte[] key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec).getEncoded();
        Base64.Encoder b64 = Base64.getEncoder();
        return "PBKDF2WithHmacSHA256:2048:" + b64.encodeToString(salt) + ":" + b64.encodeToString(key);
    } catch (Exception e) {
        throw new IllegalStateException("Cannot hash password", e);
    }}
}