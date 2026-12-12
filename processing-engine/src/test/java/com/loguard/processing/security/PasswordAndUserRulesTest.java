package com.loguard.processing.security;

import com.loguard.processing.api.ApiException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PasswordAndUserRulesTest {

    @Test
    void hashHasThePbkdf2PasswordHashFormat() {
        String[] parts = PasswordHashing.hash("admin123").split(":");
        assertEquals(4, parts.length);
        assertEquals("PBKDF2WithHmacSHA256", parts[0]);
        assertEquals("2048", parts[1]);
        assertEquals(44, parts[2].length());   // 32 bytes of salt in base64
        assertEquals(44, parts[3].length());   // 32 bytes of hash in base64
    }

    @Test
    void rightPasswordMatchesWrongOneDoesNot() {
        String stored = PasswordHashing.hash("analyst123");
        assertTrue(PasswordHashing.verify("analyst123", stored));
        assertFalse(PasswordHashing.verify("analyst124", stored));
        assertFalse(PasswordHashing.verify("analyst123", "garbage"));
    }

    @Test
    void samePasswordGivesDifferentHashes() {
        assertNotEquals(PasswordHashing.hash("secret123"), PasswordHashing.hash("secret123"));   // random salt
    }

    @Test
    void usernameRules() {
        assertDoesNotThrow(() -> UserService.checkUsername("jane.doe-2"));
        assertThrows(ApiException.class, () -> UserService.checkUsername("ab"));
        assertThrows(ApiException.class, () -> UserService.checkUsername("jane doe"));
        assertThrows(ApiException.class, () -> UserService.checkUsername(null));
    }

    @Test
    void passwordNeedsEightCharacters() {
        assertDoesNotThrow(() -> UserService.checkPassword("12345678"));
        assertThrows(ApiException.class, () -> UserService.checkPassword("1234567"));
        assertThrows(ApiException.class, () -> UserService.checkPassword(null));
    }
}
