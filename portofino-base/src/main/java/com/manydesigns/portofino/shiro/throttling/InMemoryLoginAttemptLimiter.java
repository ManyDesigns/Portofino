/*
 * Copyright (C) 2005-2025 ManyDesigns srl.  All rights reserved.
 * http://www.manydesigns.com/
 *
 * This is free software; you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License as
 * published by the Free Software Foundation; either version 3 of
 * the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public
 * License along with this software; if not, write to the Free
 * Software Foundation, Inc., 51 Franklin St, Fifth Floor, Boston, MA
 * 02110-1301 USA, or see the FSF site: http://www.fsf.org.
 */
package com.manydesigns.portofino.shiro.throttling;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The default {@link LoginAttemptLimiter}: counts the failures of each operation in memory, on a sliding window, per
 * user and remote address, per user and per remote address, and blocks the operation temporarily (never
 * permanently, so that an attacker cannot lock users out of their accounts) when a {@link Rule} is exceeded:
 * <table>
 *     <tr><th>Operation</th><th>Counted by</th><th>Limit</th><th>Block</th></tr>
 *     <tr><td>login</td><td>user and address</td><td>5 failures in 15 minutes</td>
 *         <td>15 minutes, doubled at each new block up to 24 hours; reset by a successful login</td></tr>
 *     <tr><td>login</td><td>user</td><td>20 failures in 15 minutes</td><td>15 minutes</td></tr>
 *     <tr><td>login</td><td>address</td><td>100 failures in 15 minutes</td><td>15 minutes</td></tr>
 *     <tr><td>password.reset.request</td><td>user (email)</td><td>3 requests in 1 hour</td><td>1 hour</td></tr>
 *     <tr><td>password.reset.request</td><td>address</td><td>20 requests in 1 hour</td><td>1 hour</td></tr>
 *     <tr><td>password.change</td><td>user</td><td>5 failures in 15 minutes</td><td>15 minutes</td></tr>
 * </table>
 * User names are compared ignoring case. Counters live in the memory of each node: in a cluster, each node counts
 * separately. Subclasses can change the rules by overriding {@link #createRules()}.
 *
 * @author Emanuele Poggi       - emanuele.poggi@manydesigns.com
 */
public class InMemoryLoginAttemptLimiter implements LoginAttemptLimiter {
    public static final String copyright =
            "Copyright (C) 2005-2025 ManyDesigns srl";

    private static final Logger logger = LoggerFactory.getLogger(InMemoryLoginAttemptLimiter.class);

    /** Above this number of counters, expired ones are removed; it bounds the memory used during an attack. */
    public static final int MAX_COUNTERS = 100_000;

    public enum Scope { USER_AND_ADDRESS, USER, ADDRESS }

    /**
     * A limit: at most maxFailures failures of an operation within window, counted by scope; then the operation is
     * blocked for blockDuration, doubled at each consecutive block up to maxBlockDuration (if greater).
     */
    public static class Rule {
        public final String operation;
        public final Scope scope;
        public final int maxFailures;
        public final Duration window;
        public final Duration blockDuration;
        public final Duration maxBlockDuration;
        public final boolean resetOnSuccess;

        public Rule(String operation, Scope scope, int maxFailures, Duration window, Duration blockDuration,
                    Duration maxBlockDuration, boolean resetOnSuccess) {
            this.operation = operation;
            this.scope = scope;
            this.maxFailures = maxFailures;
            this.window = window;
            this.blockDuration = blockDuration;
            this.maxBlockDuration = maxBlockDuration;
            this.resetOnSuccess = resetOnSuccess;
        }

        public Rule(String operation, Scope scope, int maxFailures, Duration window, Duration blockDuration) {
            this(operation, scope, maxFailures, window, blockDuration, blockDuration, false);
        }
    }

    protected static class Counter {
        final Deque<Instant> failures = new ArrayDeque<>();
        Instant blockedUntil;
        int blocks;

        boolean isExpired(Instant now, Rule rule) {
            return (blockedUntil == null || !blockedUntil.isAfter(now)) &&
                   (failures.isEmpty() || !failures.peekLast().plus(rule.window).isAfter(now)) &&
                   (blocks == 0 || blockedUntil == null || !blockedUntil.plus(rule.maxBlockDuration).isAfter(now));
        }
    }

    protected final List<Rule> rules;
    protected final Map<String, Counter> counters = new ConcurrentHashMap<>();
    protected final Clock clock;

    public InMemoryLoginAttemptLimiter() {
        this(Clock.systemUTC());
    }

    public InMemoryLoginAttemptLimiter(Clock clock) {
        this.clock = clock;
        this.rules = Collections.unmodifiableList(createRules());
    }

    /**
     * Returns the rules applied by this limiter.
     */
    protected List<Rule> createRules() {
        Duration minutes15 = Duration.ofMinutes(15);
        Duration hour = Duration.ofHours(1);
        List<Rule> rules = new ArrayList<>();
        rules.add(new Rule(LOGIN, Scope.USER_AND_ADDRESS, 5, minutes15, minutes15, Duration.ofHours(24), true));
        rules.add(new Rule(LOGIN, Scope.USER, 20, minutes15, minutes15));
        rules.add(new Rule(LOGIN, Scope.ADDRESS, 100, minutes15, minutes15));
        rules.add(new Rule(PASSWORD_RESET_REQUEST, Scope.USER, 3, hour, hour));
        rules.add(new Rule(PASSWORD_RESET_REQUEST, Scope.ADDRESS, 20, hour, hour));
        rules.add(new Rule(PASSWORD_CHANGE, Scope.USER, 5, minutes15, minutes15));
        return rules;
    }

    public List<Rule> getRules() {
        return rules;
    }

    public Duration getBlockedFor(String operation, String user, String remoteAddress) {
        Instant now = clock.instant();
        Duration result = null;
        for (Rule rule : rules) {
            String key = key(rule, operation, user, remoteAddress);
            if (key == null) {
                continue;
            }
            Counter counter = counters.get(key);
            if (counter == null) {
                continue;
            }
            synchronized (counter) {
                if (counter.blockedUntil != null && counter.blockedUntil.isAfter(now)) {
                    Duration remaining = Duration.between(now, counter.blockedUntil);
                    if (result == null || remaining.compareTo(result) > 0) {
                        result = remaining;
                    }
                }
            }
        }
        return result;
    }

    public void recordFailure(String operation, String user, String remoteAddress) {
        Instant now = clock.instant();
        for (Rule rule : rules) {
            String key = key(rule, operation, user, remoteAddress);
            if (key == null) {
                continue;
            }
            Counter counter = counters.computeIfAbsent(key, k -> new Counter());
            synchronized (counter) {
                Instant windowStart = now.minus(rule.window);
                while (!counter.failures.isEmpty() && !counter.failures.peekFirst().isAfter(windowStart)) {
                    counter.failures.removeFirst();
                }
                counter.failures.addLast(now);
                if (counter.failures.size() >= rule.maxFailures) {
                    Duration block = rule.blockDuration;
                    for (int i = 0; i < counter.blocks && block.compareTo(rule.maxBlockDuration) < 0; i++) {
                        block = block.multipliedBy(2);
                    }
                    if (block.compareTo(rule.maxBlockDuration) > 0) {
                        block = rule.maxBlockDuration;
                    }
                    counter.blockedUntil = now.plus(block);
                    counter.blocks++;
                    counter.failures.clear();
                    logger.warn("Too many attempts of {} by {} (user: {}, address: {}): blocked for {} minutes",
                                operation, rule.scope, user, remoteAddress, block.toMinutes());
                }
            }
        }
        if (counters.size() > MAX_COUNTERS) {
            purge(now);
        }
    }

    public void recordSuccess(String operation, String user, String remoteAddress) {
        for (Rule rule : rules) {
            if (rule.resetOnSuccess) {
                String key = key(rule, operation, user, remoteAddress);
                if (key != null) {
                    counters.remove(key);
                }
            }
        }
    }

    /**
     * Removes the expired counters; if there are still too many, removes those that are not blocking.
     */
    protected void purge(Instant now) {
        for (Rule rule : rules) {
            String prefix = rule.operation + "|" + rule.scope + "|";
            counters.entrySet().removeIf(e -> {
                if (!e.getKey().startsWith(prefix)) {
                    return false;
                }
                synchronized (e.getValue()) {
                    return e.getValue().isExpired(now, rule);
                }
            });
        }
        if (counters.size() > MAX_COUNTERS) {
            counters.entrySet().removeIf(e -> {
                synchronized (e.getValue()) {
                    return e.getValue().blockedUntil == null || !e.getValue().blockedUntil.isAfter(now);
                }
            });
        }
    }

    /**
     * Returns the key of the counter of the rule, or null if the rule doesn't apply.
     */
    protected String key(Rule rule, String operation, String user, String remoteAddress) {
        if (!rule.operation.equals(operation)) {
            return null;
        }
        String normalizedUser = user == null || user.trim().isEmpty() ? null : user.trim().toLowerCase(Locale.ROOT);
        switch (rule.scope) {
            case USER_AND_ADDRESS:
                return normalizedUser == null || remoteAddress == null ? null :
                       operation + "|" + rule.scope + "|" + normalizedUser + "|" + remoteAddress;
            case USER:
                return normalizedUser == null ? null : operation + "|" + rule.scope + "|" + normalizedUser;
            case ADDRESS:
                return remoteAddress == null ? null : operation + "|" + rule.scope + "|" + remoteAddress;
            default:
                return null;
        }
    }
}
