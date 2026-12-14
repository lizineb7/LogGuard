package com.loguard.processing.api;

import com.loguard.processing.report.ReportExceptionMapper;
import com.loguard.processing.report.ReportResource;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * getClasses() runs when WildFly deploys the WAR. Set.of(...) throws IllegalArgumentException if a class is
 * listed twice (easy to do when resolving a merge conflict in that list), and then the whole REST API is down.
 */
class PlatformApiTest {

    @Test
    void theClassListHasNoDuplicateAndContainsEveryResource() {
        Set<Class<?>> classes = assertDoesNotThrow(() -> new PlatformApi().getClasses());
        for (Class<?> c : new Class<?>[]{AuthResource.class, AlertResource.class, RuleResource.class,
                UserResource.class, LogSearchResource.class, StatsResource.class, SystemResource.class,
                ReportResource.class, BlockedIpResource.class, ApiExceptionMapper.class,
                ReportExceptionMapper.class}) {
            assertTrue(classes.contains(c), c.getSimpleName() + " is not registered");
        }
    }
}
