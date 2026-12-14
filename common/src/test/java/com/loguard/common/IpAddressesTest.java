package com.loguard.common;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class IpAddressesTest {

    @Test
    void ipv4IsKeptAndLeadingZerosAreRemoved() {
        assertEquals("192.0.2.10", IpAddresses.normalize("192.0.2.10"));
        assertEquals("192.0.2.10", IpAddresses.normalize(" 192.000.002.010 "));
    }

    @Test
    void ipv6GetsOneCanonicalForm() {
        assertEquals(IpAddresses.normalize("2001:db8:0:0:0:0:0:1"), IpAddresses.normalize("2001:DB8::1"));
        assertEquals(IpAddresses.normalize("2001:db8::1"), IpAddresses.normalize("[2001:db8::1]"));
    }

    @Test
    void anythingElseIsRefusedWithoutDnsLookup() {
        assertNull(IpAddresses.normalize(null));
        assertNull(IpAddresses.normalize(""));
        assertNull(IpAddresses.normalize("256.1.1.1"));
        assertNull(IpAddresses.normalize("192.0.2"));
        assertNull(IpAddresses.normalize("auth-service"));
        assertNull(IpAddresses.normalize("example.com"));
        assertNull(IpAddresses.normalize("192.0.2.10; DROP TABLE"));
    }
}
