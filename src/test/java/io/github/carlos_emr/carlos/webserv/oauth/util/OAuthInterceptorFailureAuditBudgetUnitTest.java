/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.webserv.oauth.util;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.LongSupplier;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.webserv.oauth.util.OAuthInterceptor.FailureAuditBudget;
import io.github.carlos_emr.carlos.webserv.oauth.util.OAuthInterceptor.FailureAuditBudget.Decision;

import static org.assertj.core.api.Assertions.assertThat;

/** The bound on OAUTH_LOGIN_FAILURE audit rows (#4429), driven with a fixed clock. */
@DisplayName("OAuthInterceptor failure audit budget")
@Tag("unit")
@Tag("security")
class OAuthInterceptorFailureAuditBudgetUnitTest {

    private final AtomicLong now = new AtomicLong(5_000_000L);
    private final FailureAuditBudget budget = new FailureAuditBudget(now::get);

    @Test
    @DisplayName("should audit up to the per-address limit, then one notice, then nothing")
    void shouldSuppressAddress_afterLimit() {
        List<Decision> decisions = new ArrayList<>();
        for (int i = 0; i < FailureAuditBudget.PER_ADDRESS_LIMIT + 3; i++) {
            decisions.add(budget.admit("198.51.100.1"));
        }

        assertThat(decisions.subList(0, FailureAuditBudget.PER_ADDRESS_LIMIT)).containsOnly(Decision.AUDIT);
        assertThat(decisions.get(FailureAuditBudget.PER_ADDRESS_LIMIT)).isEqualTo(Decision.SUPPRESS_ADDRESS_FROM_NOW);
        assertThat(decisions.subList(FailureAuditBudget.PER_ADDRESS_LIMIT + 1, decisions.size()))
                .containsOnly(Decision.SUPPRESS);
    }

    @Test
    @DisplayName("should keep separate budgets for separate addresses")
    void shouldAuditOtherAddress_whenOneIsSuppressed() {
        for (int i = 0; i < FailureAuditBudget.PER_ADDRESS_LIMIT + 2; i++) {
            budget.admit("198.51.100.1");
        }

        assertThat(budget.admit("198.51.100.2")).isEqualTo(Decision.AUDIT);
    }

    @Test
    @DisplayName("should treat a missing address as one shared address")
    void shouldShareBudget_forMissingAddresses() {
        for (int i = 0; i < FailureAuditBudget.PER_ADDRESS_LIMIT; i++) {
            budget.admit(i % 2 == 0 ? null : " ");
        }

        assertThat(budget.admit(null)).isEqualTo(Decision.SUPPRESS_ADDRESS_FROM_NOW);
    }

    @Test
    @DisplayName("should cap rows server-wide when every request comes from a new address")
    void shouldSuppressAll_afterServerWideLimit() {
        List<Decision> decisions = new ArrayList<>();
        for (int i = 0; i < FailureAuditBudget.SERVER_WIDE_LIMIT + 3; i++) {
            decisions.add(budget.admit("2001:db8::" + Integer.toHexString(i)));
        }

        assertThat(decisions.subList(0, FailureAuditBudget.SERVER_WIDE_LIMIT)).containsOnly(Decision.AUDIT);
        assertThat(decisions.get(FailureAuditBudget.SERVER_WIDE_LIMIT)).isEqualTo(Decision.SUPPRESS_ALL_FROM_NOW);
        assertThat(decisions.subList(FailureAuditBudget.SERVER_WIDE_LIMIT + 1, decisions.size()))
                .containsOnly(Decision.SUPPRESS);
    }

    @Test
    @DisplayName("should open a fresh window once the window length has passed")
    void shouldResetBudget_whenWindowElapses() {
        for (int i = 0; i < FailureAuditBudget.PER_ADDRESS_LIMIT + 2; i++) {
            budget.admit("198.51.100.1");
        }

        now.addAndGet(FailureAuditBudget.WINDOW_MILLIS - 1);
        assertThat(budget.admit("198.51.100.1")).isEqualTo(Decision.SUPPRESS);
        now.addAndGet(1);
        assertThat(budget.admit("198.51.100.1")).isEqualTo(Decision.AUDIT);
    }

    @Test
    @DisplayName("should count a sample older than the open window in that window, not reopen it")
    void shouldKeepAddressWindow_whenSampleIsOlderThanWindowStart() {
        for (int i = 0; i < FailureAuditBudget.PER_ADDRESS_LIMIT + 2; i++) {
            budget.admit("198.51.100.1");
        }

        now.addAndGet(-1_000L);
        assertThat(budget.admit("198.51.100.1")).isEqualTo(Decision.SUPPRESS);
    }

    @Test
    @DisplayName("should keep the server-wide window closed for a call that read the clock before it opened")
    void shouldKeepServerWindow_whenStaleSampleArrivesAfterItOpened() {
        // A call reads the clock, then is paused; meanwhile other addresses open and exhaust a
        // server-wide window a moment later. The late call must not reopen it with a fresh allowance.
        long staleSample = now.get();
        now.addAndGet(1L);
        for (int i = 0; i <= FailureAuditBudget.SERVER_WIDE_LIMIT; i++) {
            budget.admit("2001:db8::" + Integer.toHexString(i));
        }

        now.set(staleSample);
        assertThat(budget.admit("203.0.113.9")).isEqualTo(Decision.SUPPRESS);
        now.set(staleSample + 1L);
        assertThat(budget.admit("203.0.113.10")).isEqualTo(Decision.SUPPRESS);
    }

    @Test
    @DisplayName("should count a sample a whole window older than the open window in it, not reopen it")
    void shouldKeepAddressWindow_whenSampleIsAWholeWindowOlderThanStart() {
        // A call delayed a full window or more between reading the clock and counting must not
        // reopen the window, and the next current reading must not reopen it a second time.
        for (int i = 0; i < FailureAuditBudget.PER_ADDRESS_LIMIT + 2; i++) {
            budget.admit("198.51.100.1");
        }
        long current = now.get();

        now.set(current - FailureAuditBudget.WINDOW_MILLIS);
        assertThat(budget.admit("198.51.100.1")).isEqualTo(Decision.SUPPRESS);
        now.set(current);
        assertThat(budget.admit("198.51.100.1")).isEqualTo(Decision.SUPPRESS);
    }

    @Test
    @DisplayName("should keep the server-wide window closed for a call delayed a whole window or more")
    void shouldKeepServerWindow_whenSampleIsAWholeWindowOlderThanStart() {
        for (int i = 0; i <= FailureAuditBudget.SERVER_WIDE_LIMIT; i++) {
            budget.admit("2001:db8::" + Integer.toHexString(i));
        }
        long current = now.get();

        now.set(current - 2 * FailureAuditBudget.WINDOW_MILLIS);
        assertThat(budget.admit("203.0.113.9")).isEqualTo(Decision.SUPPRESS);
        now.set(current);
        assertThat(budget.admit("203.0.113.10")).isEqualTo(Decision.SUPPRESS);
    }

    @Test
    @DisplayName("should read the monotonic clock, which never runs backwards")
    void shouldReadNonDecreasingClock_forMonotonicMillis() {
        long previous = FailureAuditBudget.monotonicMillis();
        for (int i = 0; i < 10_000; i++) {
            long reading = FailureAuditBudget.monotonicMillis();
            assertThat(reading).isGreaterThanOrEqualTo(previous);
            previous = reading;
        }
    }

    @Test
    @DisplayName("should build the production budget on the monotonic clock, not the wall clock")
    void shouldUseMonotonicClock_forDefaultBudget() throws Exception {
        // Every production interceptor uses the no-argument constructor. Its clock is private, so
        // it is read here directly: System.currentTimeMillis() would land nowhere near this interval.
        Field clockField = FailureAuditBudget.class.getDeclaredField("clock");
        clockField.setAccessible(true);
        LongSupplier clock = (LongSupplier) clockField.get(new FailureAuditBudget());

        long before = FailureAuditBudget.monotonicMillis();
        long reading = clock.getAsLong();
        long after = FailureAuditBudget.monotonicMillis();

        assertThat(reading).isBetween(before, after);
    }

    @Test
    @DisplayName("should take the clock reading inside the window lock, so a racing call waits rather than opening the window first")
    void shouldReadClockInsideWindowLock_whenCallsRace() throws Exception {
        // The race this guards: call A reads the clock and pauses; call B opens the window; A
        // then arrives with an older time. A clock read under the window's lock makes that
        // impossible: while A is reading, B cannot reach the window, let alone the clock.
        CountDownLatch aIsReading = new CountDownLatch(1);
        CountDownLatch releaseA = new CountDownLatch(1);
        List<String> readers = Collections.synchronizedList(new ArrayList<>());
        long opened = now.get();
        FailureAuditBudget raced = new FailureAuditBudget(() -> {
            String name = Thread.currentThread().getName();
            readers.add(name);
            if (name.equals("budget-a") && aIsReading.getCount() > 0) {
                aIsReading.countDown();
                try {
                    if (!releaseA.await(10, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("call A was never released");
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(e);
                }
                return opened;
            }
            return opened + 1L;
        });
        AtomicReference<Decision> aDecision = new AtomicReference<>();
        AtomicReference<Decision> bDecision = new AtomicReference<>();
        Thread a = new Thread(() -> aDecision.set(raced.admit("198.51.100.1")), "budget-a");
        Thread b = new Thread(() -> bDecision.set(raced.admit("198.51.100.1")), "budget-b");

        a.start();
        assertThat(aIsReading.await(10, TimeUnit.SECONDS)).isTrue();
        b.start();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (b.getState() != Thread.State.BLOCKED && b.isAlive() && System.nanoTime() < deadline) {
            Thread.onSpinWait();
        }
        try {
            assertThat(b.getState()).isEqualTo(Thread.State.BLOCKED);
            assertThat(readers).containsExactly("budget-a");
        } finally {
            releaseA.countDown();
            a.join(10_000);
            b.join(10_000);
        }

        assertThat(readers.get(0)).isEqualTo("budget-a");
        assertThat(aDecision.get()).isEqualTo(Decision.AUDIT);
        assertThat(bDecision.get()).isEqualTo(Decision.AUDIT);
        // Both raced calls counted in the one window A opened: the rest of the allowance, then the notice.
        for (int i = 2; i < FailureAuditBudget.PER_ADDRESS_LIMIT; i++) {
            assertThat(raced.admit("198.51.100.1")).isEqualTo(Decision.AUDIT);
        }
        assertThat(raced.admit("198.51.100.1")).isEqualTo(Decision.SUPPRESS_ADDRESS_FROM_NOW);
    }

    @Test
    @DisplayName("should hand out exactly one suppression notice per window under concurrency")
    void shouldIssueOneNotice_whenAdmittedConcurrently() throws Exception {
        int threads = 8;
        int perThread = 50;
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(threads);
        java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
        List<java.util.concurrent.Future<List<Decision>>> futures = new ArrayList<>();
        try {
            for (int t = 0; t < threads; t++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    List<Decision> mine = new ArrayList<>();
                    for (int i = 0; i < perThread; i++) {
                        mine.add(budget.admit("198.51.100.9"));
                    }
                    return mine;
                }));
            }
            start.countDown();
            List<Decision> all = new ArrayList<>();
            for (java.util.concurrent.Future<List<Decision>> f : futures) {
                all.addAll(f.get());
            }

            assertThat(all).filteredOn(d -> d == Decision.AUDIT).hasSize(FailureAuditBudget.PER_ADDRESS_LIMIT);
            assertThat(all).filteredOn(d -> d == Decision.SUPPRESS_ADDRESS_FROM_NOW).hasSize(1);
        } finally {
            pool.shutdownNow();
        }
    }
}
