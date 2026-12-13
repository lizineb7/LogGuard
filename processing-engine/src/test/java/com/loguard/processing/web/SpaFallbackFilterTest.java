package com.loguard.processing.web;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpaFallbackFilterTest {

    private static final String HTML = "text/html,application/xhtml+xml,*/*;q=0.8";

    @Test
    void screensOfTheReactAppAreServedIndexHtml() {
        assertTrue(SpaFallbackFilter.isAppRoute("GET", "/alerts", HTML));
        assertTrue(SpaFallbackFilter.isAppRoute("GET", "/alerts/12", HTML));
        assertTrue(SpaFallbackFilter.isAppRoute("GET", "/login", HTML));
        assertTrue(SpaFallbackFilter.isAppRoute("GET", "/users", null));
    }

    @Test
    void apiWebSocketFilesAndOtherMethodsPassThrough() {
        assertFalse(SpaFallbackFilter.isAppRoute("GET", "/api/alerts", HTML));
        assertFalse(SpaFallbackFilter.isAppRoute("GET", "/ws/alerts", HTML));
        assertFalse(SpaFallbackFilter.isAppRoute("GET", "/assets/index-abc.js", "*/*"));
        assertFalse(SpaFallbackFilter.isAppRoute("GET", "/favicon.svg", HTML));
        assertFalse(SpaFallbackFilter.isAppRoute("GET", "/", HTML));
        assertFalse(SpaFallbackFilter.isAppRoute("POST", "/alerts", HTML));
        assertFalse(SpaFallbackFilter.isAppRoute("GET", "/alerts", "application/json"));
    }
}
