package com.loguard.common;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlockListTest {

    @Test
    void blocksOnlyTheListedIpsWhateverTheirWriting() {
        BlockList list = new BlockList();
        assertFalse(list.contains("192.0.2.10"));
        list.replace(List.of("192.0.2.10", "2001:db8::1"));
        assertTrue(list.contains("192.0.2.10"));
        assertTrue(list.contains("192.000.002.010"));
        assertTrue(list.contains("2001:DB8:0:0:0:0:0:1"));
        assertFalse(list.contains("192.0.2.11"));
        assertFalse(list.contains(null));
        assertFalse(list.contains("not an ip"));
    }

    @Test
    void replaceSaysWhetherTheListChanged() {
        BlockList list = new BlockList();
        assertTrue(list.replace(List.of("192.0.2.10")));
        assertFalse(list.replace(List.of("192.0.2.10")), "the same list again (resync every 20 s) is no change");
        assertTrue(list.replace(List.of()));
        assertEquals(Set.of(), list.snapshot());
    }

    @Test
    void aBadEntryLeavesTheListUnchanged() {
        BlockList list = new BlockList();
        list.replace(List.of("192.0.2.10"));
        assertThrows(IllegalArgumentException.class, () -> list.replace(List.of("192.0.2.11", "evil.example")));
        assertEquals(Set.of("192.0.2.10"), list.snapshot());
    }
}
