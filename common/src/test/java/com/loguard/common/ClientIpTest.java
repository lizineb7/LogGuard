package com.loguard.common;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ClientIpTest {

    @Test
    void usesFirstForwardedForEntry() {
        assertEquals("203.0.113.66", ClientIp.of("203.0.113.66, 10.0.0.2", "172.18.0.5"));
    }

    @Test
    void fallsBackToSocketAddress() {
        assertEquals("172.18.0.5", ClientIp.of(null, "172.18.0.5"));
        assertEquals("172.18.0.5", ClientIp.of("  ", "172.18.0.5"));
    }
}
