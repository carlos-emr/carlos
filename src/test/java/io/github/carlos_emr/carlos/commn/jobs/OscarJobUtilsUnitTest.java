/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.commn.jobs;

import io.github.carlos_emr.carlos.commn.model.OscarJobType;
import io.github.carlos_emr.carlos.utility.DbConnectionFilter;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.Trigger;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

import java.util.concurrent.CountDownLatch;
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

    @Test
    void shouldKeepWorkersFreeAndRespectCancellation_whenTwoRunningJobsAreRescheduled() throws Exception {
        var started = new CountDownLatch(2);
        var finish = new CountDownLatch(1);
        var attempted = new CountDownLatch(2);
        var replacementRan = new CountDownLatch(1);
        var events = new java.util.concurrent.CopyOnWriteArrayList<String>();
        Trigger once = context -> context.lastCompletion() == null ? context.getClock().instant() : null;
        Runnable original = () -> {
            started.countDown();
            try {
                assertThat(finish.await(15, TimeUnit.SECONDS)).isTrue();
            } catch (InterruptedException e) {
                throw new AssertionError(e);
            }
        };
        var scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(4);
        scheduler.initialize();
        try {
            var first = scheduler.submit(new ScheduledInvocation(51027, original, once));
            var second = scheduler.submit(new ScheduledInvocation(51028, original, once));
            assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();

            var keep = new ScheduledInvocation(51027, () -> {
                events.add("replacement");
                replacementRan.countDown();
            }, once);
            var cancel = new ScheduledInvocation(51028, () -> events.add("cancelled"), once);
            scheduler.schedule(() -> {
                keep.run();
                attempted.countDown();
            }, keep);
            var cancelledTimer = scheduler.schedule(() -> {
                cancel.run();
                attempted.countDown();
            }, cancel);
            assertThat(attempted.await(5, TimeUnit.SECONDS)).isTrue();
            scheduler.submit(new ScheduledInvocation(51029, () -> events.add("unrelated"), once))
                    .get(5, TimeUnit.SECONDS);
            assertThat(events).containsExactly("unrelated");
            assertThat(cancelledTimer.cancel(false)).isTrue();

            finish.countDown();
            first.get(5, TimeUnit.SECONDS);
            second.get(5, TimeUnit.SECONDS);
            assertThat(replacementRan.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(events).containsExactly("unrelated", "replacement");
        } finally {
            finish.countDown();
            scheduler.shutdown();
        }
    }

    @Test
    void shouldReleaseJobId_whenInvocationThrows() {
        Trigger once = context -> null;
        var failed = new ScheduledInvocation(51030, () -> {
            throw new IllegalStateException("Failed job");
        }, once);
        assertThatThrownBy(failed::run).isInstanceOf(IllegalStateException.class);
        var ran = new java.util.concurrent.atomic.AtomicBoolean();
        new ScheduledInvocation(51030, () -> ran.set(true), once).run();
        assertThat(ran).isTrue();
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
