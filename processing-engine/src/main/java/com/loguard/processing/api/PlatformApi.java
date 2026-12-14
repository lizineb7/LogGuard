package com.loguard.processing.api;

import com.loguard.processing.report.ReportExceptionMapper;
import com.loguard.processing.report.ReportResource;
import jakarta.ws.rs.ApplicationPath;
import jakarta.ws.rs.core.Application;

import java.util.Set;

/**
 * The platform's REST API, under /api (guide 12.2). Who may call what is decided by web.xml (logged in as
 * ANALYST or ADMIN for everything except /api/auth/login) and by @RolesAllowed on the EJB services
 * (ADMIN only for rule changes and user management).
 *
 * Classes are listed explicitly (no classpath scanning), as in the simulated services.
 */
@ApplicationPath("/api")
public class PlatformApi extends Application {

    @Override
    public Set<Class<?>> getClasses() {
        return Set.of(
                AuthResource.class,          // B: /api/auth/login, /logout, /me
                AlertResource.class,         // B: /api/alerts
                RuleResource.class,          // B: /api/rules
                UserResource.class,          // B: /api/users
                LogSearchResource.class,     // A: /api/logs/search
                StatsResource.class,         // A: /api/stats/summary, /api/stats/timeseries
                SystemResource.class,        // B: /api/system/health, /api/system/simulate-attack
                ReportResource.class,        // B: /api/reports/summary.pdf
                BlockedIpResource.class,     // A: /api/blocked-ips
                ApiExceptionMapper.class,
                ReportExceptionMapper.class);
    }
}
