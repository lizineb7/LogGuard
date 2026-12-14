package com.loguard.processing.block;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BlockListPusherTest {

    @Test
    void theWholeListIsSentAsOneJsonObject() {
        assertEquals("{\"ips\":[\"192.0.2.10\",\"203.0.113.5\"]}", BlockListPusher.body(List.of("192.0.2.10", "203.0.113.5")));
        assertEquals("{\"ips\":[]}", BlockListPusher.body(List.of()));
    }

    @Test
    void targetsAreACommaSeparatedListOfBaseUrls() {
        assertEquals(List.of("http://auth-service:8080", "http://web-service:8080"),
                BlockListPusher.parseTargets(" http://auth-service:8080/ , http://web-service:8080,"));
        assertEquals("auth-service", BlockListPusher.host("http://auth-service:8080"));
    }
}
