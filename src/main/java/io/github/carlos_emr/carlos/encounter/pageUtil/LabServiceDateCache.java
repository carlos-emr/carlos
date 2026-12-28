/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.pageUtil;

import java.util.Arrays;
import java.util.Date;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;

/**
 * Spring-managed bounded cache for parsed HL7 lab service dates resolved by
 * {@link EctDisplayLabAction22Action.ServiceDateLoader} and
 * {@link EctDisplayLabAction2.ServiceDateLoader}.
 *
 * <p>Caching inside a Spring singleton bean (rather than a static field) avoids cross-context test
 * pollution when H2 auto-increment segment IDs restart across test suites, while eliminating
 * repeated Base64 HL7 message parsing on every E-Chart open for the same lab segment.</p>
 *
 * @since 2026-12-25
 */
@Service
public class LabServiceDateCache {

    private static final int MAX_ENTRIES = 5_000;
    private static final long TTL_MINUTES = 10L;

    private byte[] mapping;
    private Cache<String, Long> dates;

    // Swap the entire cache so that an in-flight load for a previous deployment
    // cannot publish its result into the current mapping. Never lock during parsing.
    private synchronized Cache<String, Long> datesFor(byte[] current) {
        if (!Arrays.equals(mapping, current)) {
            mapping = current;
            dates = current == null ? null : Caffeine.newBuilder()
                    .maximumSize(MAX_ENTRIES)
                    .expireAfterWrite(TTL_MINUTES, TimeUnit.MINUTES)
                    .build();
        }
        return dates;
    }

    /**
     * Returns the cached service date for {@code segmentId}, or computes and caches it via
     * {@code loader} on a miss. Returns a defensive {@link Date} copy on every call.
     *
     * @param segmentId String HL7 lab segment identifier
     * @param loader    Supplier&lt;Date&gt; loader invoked on cache miss
     * @return Date resolved service date, or {@code null} when none can be determined
     */
    public Date getOrLoad(String segmentId, Supplier<Date> loader) {
        if (segmentId == null || segmentId.isBlank()) {
            return loader.get();
        }
        byte[] current = Factory.readCacheableMapping();
        Cache<String, Long> cache = datesFor(current);
        if (cache == null) {
            return loader.get();
        }
        // Caffeine does not retain nulls. Retry missing dates and transient failures
        // on the next render, and never keep a date across a live mapping change.
        Long millis = cache.get(segmentId, ignored -> {
            Date date = loader.get();
            return date == null ? null : date.getTime();
        });
        return millis == null ? null : new Date(millis);
    }

    /**
     * Evicts a single cached segment ID (for example after a lab update).
     *
     * @param segmentId String HL7 lab segment identifier
     */
    public synchronized void invalidate(String segmentId) {
        if (segmentId != null && dates != null) {
            dates.invalidate(segmentId);
        }
    }

    /**
     * Clears all entries from the cache (intended for administrative invalidation and tests).
     */
    public synchronized void clear() {
        mapping = null;
        dates = null;
    }
}
