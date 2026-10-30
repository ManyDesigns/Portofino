package com.manydesigns.portofino.shiro.throttling;

import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static com.manydesigns.portofino.shiro.throttling.LoginAttemptLimiter.*;
import static org.testng.Assert.*;

public class InMemoryLoginAttemptLimiterTest {

    static class MutableClock extends Clock {
        Instant now = Instant.parse("2026-10-30T10:00:00Z");
        public ZoneId getZone() { return ZoneOffset.UTC; }
        public Clock withZone(ZoneId zone) { return this; }
        public Instant instant() { return now; }
        void advance(Duration duration) { now = now.plus(duration); }
    }

    MutableClock clock;
    InMemoryLoginAttemptLimiter limiter;

    @BeforeMethod
    public void setUp() {
        clock = new MutableClock();
        limiter = new InMemoryLoginAttemptLimiter(clock);
    }

    void fail(String user, String address, int times) {
        for (int i = 0; i < times; i++) {
            limiter.recordFailure(LOGIN, user, address);
        }
    }

    @Test
    public void testUserAndAddressWithDoubling() {
        fail("ada", "10.0.0.1", 4);
        assertNull(limiter.getBlockedFor(LOGIN, "ada", "10.0.0.1"));
        fail("ada", "10.0.0.1", 1);
        assertEquals(limiter.getBlockedFor(LOGIN, "ada", "10.0.0.1"), Duration.ofMinutes(15));
        //Same user from another address, another user from the same address: not blocked
        assertNull(limiter.getBlockedFor(LOGIN, "ada", "10.0.0.2"));
        assertNull(limiter.getBlockedFor(LOGIN, "bob", "10.0.0.1"));
        //User names are compared ignoring case
        assertNotNull(limiter.getBlockedFor(LOGIN, "ADA", "10.0.0.1"));

        clock.advance(Duration.ofMinutes(15));
        assertNull(limiter.getBlockedFor(LOGIN, "ada", "10.0.0.1"));
        fail("ada", "10.0.0.1", 5);
        assertEquals(limiter.getBlockedFor(LOGIN, "ada", "10.0.0.1"), Duration.ofMinutes(30));
        clock.advance(Duration.ofMinutes(30));
        fail("ada", "10.0.0.1", 5);
        assertEquals(limiter.getBlockedFor(LOGIN, "ada", "10.0.0.1"), Duration.ofMinutes(60));

        //A successful login resets the counter and the doubling
        clock.advance(Duration.ofMinutes(60));
        limiter.recordSuccess(LOGIN, "ada", "10.0.0.1");
        fail("ada", "10.0.0.1", 5);
        assertEquals(limiter.getBlockedFor(LOGIN, "ada", "10.0.0.1"), Duration.ofMinutes(15));
    }

    @Test
    public void testMaximumBlock() {
        for (int i = 0; i < 12; i++) {
            fail("ada", "10.0.0.1", 5);
            Duration blocked = limiter.getBlockedFor(LOGIN, "ada", "10.0.0.1");
            assertTrue(blocked.compareTo(Duration.ofHours(24)) <= 0, blocked.toString());
            clock.advance(blocked);
        }
        fail("ada", "10.0.0.1", 5);
        assertEquals(limiter.getBlockedFor(LOGIN, "ada", "10.0.0.1"), Duration.ofHours(24));
    }

    @Test
    public void testSlidingWindow() {
        fail("ada", "10.0.0.1", 4);
        clock.advance(Duration.ofMinutes(16));
        fail("ada", "10.0.0.1", 1);
        assertNull(limiter.getBlockedFor(LOGIN, "ada", "10.0.0.1"));
    }

    @Test
    public void testDistributedAttackOnOneUser() {
        for (int i = 0; i < 20; i++) {
            limiter.recordFailure(LOGIN, "ada", "10.0.1." + i);
        }
        assertEquals(limiter.getBlockedFor(LOGIN, "ada", "192.168.1.1"), Duration.ofMinutes(15));
        assertNull(limiter.getBlockedFor(LOGIN, "bob", "10.0.1.1"));
    }

    @Test
    public void testPasswordSprayingFromOneAddress() {
        for (int i = 0; i < 100; i++) {
            limiter.recordFailure(LOGIN, "user" + i, "10.0.0.9");
        }
        assertEquals(limiter.getBlockedFor(LOGIN, "someone-else", "10.0.0.9"), Duration.ofMinutes(15));
        assertNull(limiter.getBlockedFor(LOGIN, "someone-else", "10.0.0.10"));
    }

    @Test
    public void testPasswordResetRequests() {
        for (int i = 0; i < 3; i++) {
            assertNull(limiter.getBlockedFor(PASSWORD_RESET_REQUEST, "ada@example.com", "10.0.0.1"));
            limiter.recordFailure(PASSWORD_RESET_REQUEST, "ada@example.com", "10.0.0.1");
        }
        assertEquals(limiter.getBlockedFor(PASSWORD_RESET_REQUEST, "ada@example.com", "10.0.0.2"), Duration.ofHours(1));
        //Operations are counted separately
        assertNull(limiter.getBlockedFor(LOGIN, "ada@example.com", "10.0.0.1"));
        clock.advance(Duration.ofHours(1));
        assertNull(limiter.getBlockedFor(PASSWORD_RESET_REQUEST, "ada@example.com", "10.0.0.1"));
    }

    @Test
    public void testPasswordChange() {
        for (int i = 0; i < 5; i++) {
            limiter.recordFailure(PASSWORD_CHANGE, "42", null);
        }
        assertEquals(limiter.getBlockedFor(PASSWORD_CHANGE, "42", "10.0.0.1"), Duration.ofMinutes(15));
    }

    @Test
    public void testMissingUserOrAddress() {
        fail(null, null, 200);
        assertNull(limiter.getBlockedFor(LOGIN, null, null));
        assertTrue(limiter.counters.isEmpty());
    }

    @Test
    public void testPurge() {
        for (int i = 0; i < 10; i++) {
            limiter.recordFailure(LOGIN, "user" + i, "10.0.2." + i);
        }
        assertFalse(limiter.counters.isEmpty());
        clock.advance(Duration.ofHours(25));
        limiter.purge(clock.instant());
        assertTrue(limiter.counters.isEmpty(), limiter.counters.keySet().toString());
    }

    @Test
    public void testCustomRules() {
        InMemoryLoginAttemptLimiter strict = new InMemoryLoginAttemptLimiter(clock) {
            @Override
            protected java.util.List<Rule> createRules() {
                return java.util.Collections.singletonList(
                        new Rule(LOGIN, Scope.USER, 2, Duration.ofMinutes(5), Duration.ofMinutes(1)));
            }
        };
        strict.recordFailure(LOGIN, "ada", "10.0.0.1");
        strict.recordFailure(LOGIN, "ada", "10.0.0.2");
        assertEquals(strict.getBlockedFor(LOGIN, "ada", null), Duration.ofMinutes(1));
    }
}
