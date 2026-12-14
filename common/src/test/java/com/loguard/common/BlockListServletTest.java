package com.loguard.common;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlockListServletTest {

    @Test
    void readsTheIpsArray() {
        assertEquals(List.of("192.0.2.10", "203.0.113.5"),
                BlockListServlet.parse("{\"ips\":[\"192.0.2.10\",\"203.0.113.5\"]}"));
        assertEquals(List.of(), BlockListServlet.parse("{\"ips\":[]}"));
    }

    @Test
    void refusesOtherShapes() {
        assertThrows(IllegalArgumentException.class, () -> BlockListServlet.parse(""));
        assertThrows(IllegalArgumentException.class, () -> BlockListServlet.parse("[\"192.0.2.10\"]"));
        assertThrows(IllegalArgumentException.class, () -> BlockListServlet.parse("{\"ips\":\"192.0.2.10\"}"));
        assertThrows(IllegalArgumentException.class, () -> BlockListServlet.parse("{\"ips\":[1,2]}"));
    }

    @Test
    void theControlEndpointsAndHealthAreNeverBlocked() {
        assertTrue(BlockFilter.isExempt("/sim/blocklist"));
        assertTrue(BlockFilter.isExempt("/sim/incident"));
        assertTrue(BlockFilter.isExempt("/health"));
        assertFalse(BlockFilter.isExempt("/api/login"));
        assertFalse(BlockFilter.isExempt("/"));
    }
}
