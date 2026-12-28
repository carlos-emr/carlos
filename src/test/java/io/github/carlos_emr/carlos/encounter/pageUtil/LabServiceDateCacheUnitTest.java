/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.pageUtil;

import java.util.Date;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link LabServiceDateCache}.
 *
 * @since 2026-12-25
 */
@Tag("unit")
@DisplayName("LabServiceDateCache unit tests")
class LabServiceDateCacheUnitTest {

    @Test
    void shouldCacheResolvedDateAndReturnDefensiveCopy_whenQueriedRepeatedly() {
        LabServiceDateCache cache = new LabServiceDateCache();
        AtomicInteger loads = new AtomicInteger();
        Date expected = new Date(1_700_000_000_000L);

        Date first = cache.getOrLoad("101", () -> {
            loads.incrementAndGet();
            return new Date(expected.getTime());
        });
        first.setTime(0L); // mutate returned Date to verify defensive copying

        Date second = cache.getOrLoad("101", () -> {
            loads.incrementAndGet();
            return new Date(999L);
        });

        assertThat(loads.get()).isEqualTo(1);
        assertThat(second).isEqualTo(expected);

        cache.invalidate("101");
        Date third = cache.getOrLoad("101", () -> {
            loads.incrementAndGet();
            return new Date(expected.getTime() + 1000L);
        });
        assertThat(loads.get()).isEqualTo(2);
        assertThat(third).isEqualTo(new Date(expected.getTime() + 1000L));
    }

    @Test
    void shouldRetryOnNextRender_whenPreviousServiceDateLookupReturnedNull() {
        LabServiceDateCache cache = new LabServiceDateCache();
        AtomicInteger loads = new AtomicInteger();

        assertThat(cache.getOrLoad("202", () -> {
            loads.incrementAndGet();
            return null;
        })).isNull();
        assertThat(cache.getOrLoad("202", () -> {
            loads.incrementAndGet();
            return new Date(1_700_000_000_000L);
        })).isEqualTo(new Date(1_700_000_000_000L));
        assertThat(loads.get()).isEqualTo(2);
        assertThat(cache.getOrLoad("202", () -> null)).isEqualTo(new Date(1_700_000_000_000L));

        cache.clear();
        assertThat(cache.getOrLoad("202", () -> {
            loads.incrementAndGet();
            return new Date(1_700_000_000_000L);
        })).isEqualTo(new Date(1_700_000_000_000L));
        assertThat(loads.get()).isEqualTo(3);
    }
}
