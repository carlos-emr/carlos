/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: GPL-2.0-or-later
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
    void shouldDiscoverInheritedJobsWithoutInitialization() {
        var type = new OscarJobType();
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
    void shouldReleaseThreadResourcesAfterEachJobEvenOnFailure() {
        try (var database = mockStatic(DbConnectionFilter.class)) {
            OscarJobUtils.withDatabaseCleanup(() -> {}).run();
            Runnable failed = OscarJobUtils.withDatabaseCleanup(() -> { throw new IllegalStateException("failed"); });
            assertThatThrownBy(failed::run).isInstanceOf(IllegalStateException.class);
            database.verify(DbConnectionFilter::releaseAllThreadDbResources, times(2));
        }
    }
}
