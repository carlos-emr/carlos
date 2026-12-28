/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.commn.jobs;

import io.github.carlos_emr.carlos.commn.model.OscarJobType;
import io.github.carlos_emr.carlos.utility.DbConnectionFilter;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static io.github.carlos_emr.carlos.commn.jobs.OscarJobUtils.ScheduledInvocation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;

@Tag("unit")
class OscarJobUtilsUnitTest {
    private static boolean initialized;

    public static class InheritedJob extends TestJob {
        static {
            initialized = true;
        }
    }

    @Test
    void shouldDiscoverInheritedJobs_whenClassesAreUninitialized() {
        var type = new OscarJobType();
        assertThat(OscarJobUtils.isJobTypeCurrentlyValid(null)).isFalse();
        assertThat(OscarJobUtils.isJobTypeCurrentlyValid(type)).isFalse();
        type.setClassName(OscarJobUtils.class.getName());
        assertThat(OscarJobUtils.isJobTypeCurrentlyValid(type)).isFalse();
        type.setClassName(InheritedJob.class.getName());
        assertThat(OscarJobUtils.isJobTypeCurrentlyValid(type)).isTrue();
        assertThat(initialized).isFalse();
        type.setClassName(OscarRunnable.class.getName());
        assertThat(OscarJobUtils.isJobTypeCurrentlyValid(type)).isFalse();
        type.setClassName(String.class.getName());
        assertThat(OscarJobUtils.isJobTypeCurrentlyValid(type)).isFalse();
        type.setClassName(OscarJobUtils.class.getName() + "Missing");
        assertThat(OscarJobUtils.isJobTypeCurrentlyValid(type)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldDeferOnlyTheSameJobUnlessCancelled_whenRescheduledDuringExecution(boolean cancel) throws Exception {
        var events = new java.util.concurrent.CopyOnWriteArrayList<String>();
        var started = new CountDownLatch(1);
        var finish = new CountDownLatch(1);
        var original = new ScheduledInvocation(51027, () -> {
            started.countDown();
            try {
                assertThat(finish.await(10, TimeUnit.SECONDS)).isTrue();
            } catch (InterruptedException e) {
                throw new AssertionError(e);
            }
            events.add("original");
            throw new IllegalStateException("Failed job");
        });
        var replacement = new ScheduledInvocation(51027, () -> events.add("replacement"));
        var unrelated = new ScheduledInvocation(51028, () -> events.add("unrelated"));
        try (var workers = Executors.newFixedThreadPool(3); var scheduler = Executors.newSingleThreadScheduledExecutor()) {
            var timer = scheduler.schedule(() -> {}, 1, TimeUnit.HOURS);
            replacement.timer = timer;
            try {
                var running = workers.submit(original);
                assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
                var pending = workers.submit(replacement);
                workers.submit(unrelated).get(5, TimeUnit.SECONDS);
                assertThat(events).containsExactly("unrelated");
                assertThat(pending.isDone()).isFalse();
                if (cancel) {
                    timer.cancel(false);
                    pending.get(5, TimeUnit.SECONDS);
                    assertThat(running.isDone()).isFalse();
                }
                finish.countDown();
                assertThatThrownBy(() -> running.get(5, TimeUnit.SECONDS)).hasCauseInstanceOf(IllegalStateException.class);
                pending.get(5, TimeUnit.SECONDS);
                if (cancel) {
                    assertThat(events).containsExactly("unrelated", "original");
                } else {
                    assertThat(events).containsExactly("unrelated", "original", "replacement");
                }
            } finally {
                timer.cancel(false);
                finish.countDown();
            }
        }
    }

    @Test
    void shouldReleaseThreadResourcesAfterEachJob_evenOnFailure() {
        try (var database = mockStatic(DbConnectionFilter.class)) {
            var events = new java.util.ArrayList<String>();
            database.when(DbConnectionFilter::releaseAllThreadDbResources).thenAnswer(ignored -> {
                events.add("release");
                return null;
            });
            OscarJobUtils.withDatabaseCleanup(() -> events.add("done")).run();
            Runnable failed = OscarJobUtils.withDatabaseCleanup(() -> {
                events.add("failed");
                throw new IllegalStateException("failed");
            });
            assertThatThrownBy(failed::run).isInstanceOf(IllegalStateException.class);
            assertThat(events).containsExactly("done", "release", "failed", "release");
            database.verify(DbConnectionFilter::releaseAllThreadDbResources, times(2));
        }
    }
}
