/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.commn.jobs;

import io.github.carlos_emr.carlos.commn.model.OscarJobType;
import io.github.carlos_emr.carlos.utility.DbConnectionFilter;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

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

    @Test
    void shouldSkipOnlyOverlappingInvocations_whenAJobIsRescheduledDuringExecution() {
        var runs = new java.util.concurrent.atomic.AtomicInteger();
        Runnable replacement = OscarJobUtils.scheduledInvocation(51027, runs::incrementAndGet);
        Runnable unrelated = OscarJobUtils.scheduledInvocation(51028, runs::incrementAndGet);
        try (var worker = java.util.concurrent.Executors.newSingleThreadExecutor()) {
            Runnable original = OscarJobUtils.scheduledInvocation(51027, () -> {
                java.util.concurrent.CompletableFuture.runAsync(replacement, worker).join();
                assertThat(runs.get()).isZero();
                java.util.concurrent.CompletableFuture.runAsync(unrelated, worker).join();
                assertThat(runs.get()).isOne();
                throw new IllegalStateException("Failed job");
            });
            assertThatThrownBy(original::run).isInstanceOf(IllegalStateException.class).hasMessage("Failed job");
            replacement.run();
            assertThat(runs.get()).isEqualTo(2);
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
