package com.example.customs.security;

import org.junit.jupiter.api.Test;

import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

class SecurityRulesTest {

    private final PasswordHasher hasher = new PasswordHasher();

    @Test
    void passwordHashRoundTrip() {
        String hash = hasher.hash("Admin@12345");
        assertTrue(hash.startsWith("pbkdf2$"));
        assertTrue(hasher.matches("Admin@12345", hash));
        assertFalse(hasher.matches("wrong", hash));
        assertNotEquals(hash, hasher.hash("Admin@12345"), "每次盐不同，哈希应不同");
    }

    @Test
    void randomPasswordIsLongEnough() {
        String pwd = hasher.randomPassword();
        assertTrue(pwd.length() >= 10);
        assertNotEquals(pwd, hasher.randomPassword());
    }

    @Test
    void antPatternMatchesDetailAndList() {
        String regex = PermissionService.antToRegex("/api/customer/**");
        assertTrue(Pattern.compile(regex).matcher("/api/customer").matches());
        assertTrue(Pattern.compile(regex).matcher("/api/customer/12").matches());
        assertTrue(Pattern.compile(regex).matcher("/api/customer/12/contacts").matches());
        assertFalse(Pattern.compile(regex).matcher("/api/mail/campaigns").matches());
    }

    @Test
    void pathVariablePatternOnlyMatchesOneSegment() {
        String regex = PermissionService.antToRegex("/api/customer/{id}/merge");
        assertTrue(Pattern.compile(regex).matcher("/api/customer/7/merge").matches());
        assertFalse(Pattern.compile(regex).matcher("/api/customer/7/8/merge").matches());
    }
}
