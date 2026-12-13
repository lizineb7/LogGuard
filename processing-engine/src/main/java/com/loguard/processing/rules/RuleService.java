package com.loguard.processing.rules;

import com.loguard.processing.api.ApiException;
import com.loguard.processing.entity.Rule;
import com.loguard.processing.entity.Severity;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ejb.Stateless;
import jakarta.enterprise.event.Event;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

/**
 * Reading and editing the detection rules (REST API /api/rules).
 * Everyone logged in may read them; only ADMIN may change them: an ANALYST calling update() is refused by the
 * EJB container (EJBAccessException -> 403). After a change, RuleChanged makes the RuleEngine reload them.
 */
@Stateless
@RolesAllowed({"ANALYST", "ADMIN"})
public class RuleService {

    private static final Logger LOG = Logger.getLogger(RuleService.class.getName());

    /** Fields of PUT /api/rules/{id}; null = keep the current value. */
    public record RuleUpdate(Integer threshold, Integer windowSeconds, Integer cooldownSeconds,
                             Boolean enabled, Severity severity) {
    }

    /** A rule as the REST API returns it. alertsToday = alerts this rule created since midnight UTC. */
    public record RuleView(long id, String type, String name, String description, int threshold,
                           int windowSeconds, int cooldownSeconds, Severity severity, boolean enabled,
                           long alertsToday) {
        static RuleView of(Rule r, long alertsToday) {
            return new RuleView(r.getId(), r.getType().name(), r.getName(), r.getDescription(), r.getThreshold(),
                    r.getWindowSeconds(), r.getCooldownSeconds(), r.getSeverity(), r.isEnabled(), alertsToday);
        }
    }

    @PersistenceContext(unitName = "loguardPU")
    EntityManager em;

    @Inject
    Event<RuleChanged> ruleChanged;

    public List<RuleView> list() {
        Map<Long, Long> today = alertsTodayByRule();
        return em.createQuery("select r from Rule r order by r.id", Rule.class)
                .getResultList().stream().map(r -> RuleView.of(r, today.getOrDefault(r.getId(), 0L))).toList();
    }

    /** rule id -> number of alerts created since midnight UTC (the "3 alerts today" of the rules page). */
    private Map<Long, Long> alertsTodayByRule() {
        Instant midnight = LocalDate.now(ZoneOffset.UTC).atStartOfDay(ZoneOffset.UTC).toInstant();
        Map<Long, Long> counts = new HashMap<>();
        em.createQuery("select a.rule.id, count(a) from Alert a where a.createdAt >= :midnight group by a.rule.id",
                        Object[].class)
                .setParameter("midnight", midnight)
                .getResultList()
                .forEach(row -> counts.put((Long) row[0], (Long) row[1]));
        return counts;
    }

    @RolesAllowed("ADMIN")
    public RuleView update(long id, RuleUpdate u, String caller) {
        validate(u);
        Rule rule = em.find(Rule.class, id);
        if (rule == null) {
            throw ApiException.notFound("No rule with id " + id);
        }
        if (u.threshold() != null) {
            rule.setThreshold(u.threshold());
        }
        if (u.windowSeconds() != null) {
            rule.setWindowSeconds(u.windowSeconds());
        }
        if (u.cooldownSeconds() != null) {
            rule.setCooldownSeconds(u.cooldownSeconds());
        }
        if (u.enabled() != null) {
            rule.setEnabled(u.enabled());
        }
        if (u.severity() != null) {
            rule.setSeverity(u.severity());
        }
        ruleChanged.fire(new RuleChanged(rule.getType()));   // observed after the commit by RuleEngine
        LOG.info(() -> "Rule " + rule.getType() + " changed by " + caller + ": threshold=" + rule.getThreshold()
                + " window=" + rule.getWindowSeconds() + "s cooldown=" + rule.getCooldownSeconds()
                + "s enabled=" + rule.isEnabled());
        return RuleView.of(rule, alertsTodayByRule().getOrDefault(rule.getId(), 0L));
    }

    /** Sane limits, so a typo cannot switch a rule off by accident (e.g. a window of 0 s). */
    static void validate(RuleUpdate u) {
        check(u.threshold(), 1, 100_000, "threshold");
        check(u.windowSeconds(), 1, 86_400, "windowSeconds");
        check(u.cooldownSeconds(), 0, 86_400, "cooldownSeconds");
    }

    private static void check(Integer value, int min, int max, String name) {
        if (value != null && (value < min || value > max)) {
            throw ApiException.badRequest(name + " must be between " + min + " and " + max);
        }
    }
}
