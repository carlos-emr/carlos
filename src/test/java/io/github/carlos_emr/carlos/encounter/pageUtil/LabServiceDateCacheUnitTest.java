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

import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

/**
 * Unit tests for {@link LabServiceDateCache}.
 *
 * @since 2026-12-25
 */
@Tag("unit")
@DisplayName("LabServiceDateCache unit tests")
class LabServiceDateCacheUnitTest {

    @Test
    void shouldUseTheLoaderWithoutCaching_whenTheSegmentIsInvalid() {
        var cache = new LabServiceDateCache(mock(Hl7TextMessageDao.class));
        assertThat(cache.getOrLoad("invalid", ignored -> new Date(10))).isEqualTo(new Date(10));
        cache.invalidate("invalid");
        assertThat(cache.getOrLoad("invalid", ignored -> null)).isNull();
    }

    @Test
    void shouldReloadDates_whenMappingIsReplacedOverriddenOrRestored() {
        LabServiceDateCache cache = new LabServiceDateCache(mock(Hl7TextMessageDao.class));
        try (var factory = mockStatic(Factory.class)) {
            var first = mock(Factory.MappingSnapshot.class);
            var second = mock(Factory.MappingSnapshot.class);
            factory.when(Factory::bundledSnapshot).thenReturn(first);
            assertThat(cache.getOrLoad("101", ignored -> new Date(1))).isEqualTo(new Date(1));
            factory.when(Factory::bundledSnapshot).thenReturn(second);
            assertThat(cache.getOrLoad("101", ignored -> new Date(2))).isEqualTo(new Date(2));
            factory.when(Factory::bundledSnapshot).thenReturn(null);
            assertThat(cache.getOrLoad("101", ignored -> new Date(3))).isEqualTo(new Date(3));
            assertThat(cache.getOrLoad("101", ignored -> new Date(4))).isEqualTo(new Date(4));
            factory.when(Factory::bundledSnapshot).thenReturn(second);
            assertThat(cache.getOrLoad("101", ignored -> new Date(5))).isEqualTo(new Date(5));
        }
    }

    @Test
    void shouldCacheResolvedDateAndReturnDefensiveCopy_whenQueriedRepeatedly() {
        LabServiceDateCache cache = new LabServiceDateCache(mock(Hl7TextMessageDao.class));
        AtomicInteger loads = new AtomicInteger();
        Date expected = new Date(1_700_000_000_000L);

        Date first = cache.getOrLoad("101", ignored -> {
            loads.incrementAndGet();
            return new Date(expected.getTime());
        });
        first.setTime(0L); // mutate returned Date to verify defensive copying

        Date second = cache.getOrLoad("101", ignored -> {
            loads.incrementAndGet();
            return new Date(999L);
        });

        assertThat(loads.get()).isEqualTo(1);
        assertThat(second).isEqualTo(expected);

        cache.invalidate("101");
        Date third = cache.getOrLoad("101", ignored -> {
            loads.incrementAndGet();
            return new Date(expected.getTime() + 1000L);
        });
        assertThat(loads.get()).isEqualTo(2);
        assertThat(third).isEqualTo(new Date(expected.getTime() + 1000L));
    }

    @Test
    void shouldRetryOnNextRender_whenPreviousServiceDateLookupReturnedNull() {
        LabServiceDateCache cache = new LabServiceDateCache(mock(Hl7TextMessageDao.class));
        AtomicInteger loads = new AtomicInteger();

        assertThat(cache.getOrLoad("202", ignored -> {
            loads.incrementAndGet();
            return null;
        })).isNull();
        assertThat(cache.getOrLoad("202", ignored -> {
            loads.incrementAndGet();
            return new Date(1_700_000_000_000L);
        })).isEqualTo(new Date(1_700_000_000_000L));
        assertThat(loads.get()).isEqualTo(2);
        assertThat(cache.getOrLoad("202", ignored -> null)).isEqualTo(new Date(1_700_000_000_000L));

        cache.clear();
        assertThat(cache.getOrLoad("202", ignored -> {
            loads.incrementAndGet();
            return new Date(1_700_000_000_000L);
        })).isEqualTo(new Date(1_700_000_000_000L));
        assertThat(loads.get()).isEqualTo(3);
    }
}
