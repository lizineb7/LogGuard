package com.loguard.processing.block;

import com.loguard.processing.api.ApiException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlockedIpServiceTest {

    @Test
    void anIpIsStoredInItsCanonicalForm() {
        assertEquals("192.0.2.10", BlockedIpService.checkIp(" 192.0.2.010 "));
        assertEquals("2001:db8:0:0:0:0:0:1", BlockedIpService.checkIp("2001:DB8::1"));
    }

    @Test
    void textThatIsNotAnIpIsA400() {
        ApiException e = assertThrows(ApiException.class, () -> BlockedIpService.checkIp("auth-service"));
        assertEquals(400, e.getStatus());
        assertEquals(400, assertThrows(ApiException.class, () -> BlockedIpService.checkIp("")).getStatus());
        assertEquals(400, assertThrows(ApiException.class, () -> BlockedIpService.checkIp(null)).getStatus());
    }

    @Test
    void localAddressesCanNeverBeBlocked() {
        for (String ip : new String[]{"127.0.0.1", "127.1.2.3", "0.0.0.0", "::1", "::"}) {
            ApiException e = assertThrows(ApiException.class, () -> BlockedIpService.checkIp(ip), ip);
            assertTrue(e.getMessage().contains("local address"), e.getMessage());
        }
    }
}
