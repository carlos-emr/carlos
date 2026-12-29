/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.pageUtil;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.Supplier;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.google.common.collect.Lists;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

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

    private static final Logger logger = MiscUtils.getLogger();
    // Messages may contain embedded attachments. Release each group before fetching the next.
    private static final int SMALL_BATCH = 16;
    private static final int MAX_BATCH_IDS = 2_000;
    private static final int MAX_ENCODED_CHARS = 8 * 1024 * 1024;
    private static final int MAX_ENTRIES = 5_000;
    private static final long TTL_MINUTES = 10L;

    private final Hl7TextMessageDao messages;
    private Factory.MappingSnapshot mapping;
    private Cache<Integer, Long> dates;

    public LabServiceDateCache(Hl7TextMessageDao messages) {
        this.messages = messages;
    }

    static LabServiceDateCache resolve() {
        try {
            return SpringUtils.getBean(LabServiceDateCache.class);
        } catch (RuntimeException failure) {
            logger.warn("Lab date cache unavailable, loading individual reports: {}", LogSafe.exceptionTrace(failure));
            return null;
        }
    }

    /** Resolve only visible HL7 rows. A numeric ID in another source can name an unrelated report. */
    public static Function<LabResultData, Date> forDisplay(List<LabResultData> visible,
                                                           Function<LabResultData, Date> individual) {
        Map<LabResultData, Integer> ids = new LinkedHashMap<>();
        for (LabResultData lab : visible) {
            if (LabResultData.HL7TEXT.equals(lab.labType)) {
                Integer id = numericId(lab.getSegmentID());
                if (id != null) ids.put(lab, id);
            }
        }
        if (ids.isEmpty()) return LabResultData::getDateObj;
        LabServiceDateCache service = resolve();
        if (service == null) return individual;
        Map<Integer, Long> resolved = service.loadDates(new LinkedHashSet<>(ids.values()));
        return lab -> {
            Integer id = ids.get(lab);
            Long millis = id == null ? null : resolved.get(id);
            return millis == null ? lab.getDateObj() : new Date(millis);
        };
    }

    private static Integer numericId(String segmentId) {
        try {
            return Integer.valueOf(segmentId);
        } catch (NumberFormatException invalid) {
            logger.warn("Cannot use a non-numeric HL7 segment identifier for a service date");
            return null;
        }
    }

    private Map<Integer, Long> loadDates(Set<Integer> ids) {
        Factory.MappingSnapshot snapshot = Factory.bundledSnapshot();
        Cache<Integer, Long> cache = datesFor(snapshot);
        return cache == null ? loadMissing(ids, null) : cache.getAll(ids, missing -> loadMissing(missing, snapshot));
    }

    // Keep short lists on the existing one-query path. On large lists, bound the
    // payload as well as the ID count, without assuming an attachment size.
    private List<List<Integer>> messageBatches(Set<? extends Integer> missing) {
        List<List<Integer>> batches = new ArrayList<>();
        for (List<Integer> ids : Lists.partition(List.<Integer>copyOf(missing), MAX_BATCH_IDS)) {
            if (ids.size() <= SMALL_BATCH) {
                batches.add(ids);
                continue;
            }
            Map<Integer, Integer> lengths;
            try {
                lengths = messages.findEncodedLengths(ids);
            } catch (RuntimeException unavailable) {
                logger.warn("Unable to size lab messages, loading small batches: {}", LogSafe.exceptionTrace(unavailable));
                batches.addAll(Lists.partition(ids, SMALL_BATCH));
                continue;
            }
            // Missing rows fall back to their report date. Leave them uncached for the
            // next render, without spending one batch per missing message.
            List<Integer> present = ids.stream().filter(lengths::containsKey).toList();
            if (present.isEmpty()) continue;
            int start = 0;
            long size = 0;
            for (int i = 0; i < present.size(); i++) {
                int length = lengths.get(present.get(i));
                if (i > start && size + length > MAX_ENCODED_CHARS) {
                    batches.add(present.subList(start, i));
                    start = i;
                    size = 0;
                }
                size += length;
            }
            batches.add(present.subList(start, present.size()));
        }
        return batches;
    }

    private Map<Integer, Long> loadMissing(Set<? extends Integer> missing, Factory.MappingSnapshot snapshot) {
        Map<Integer, Long> result = new HashMap<>();
        for (List<Integer> ids : messageBatches(missing)) {
            Map<Integer, Hl7TextMessage> batch = new HashMap<>();
            try {
                for (Hl7TextMessage message : messages.findByIds(ids)) {
                    batch.put(message.getId(), message);
                }
            } catch (RuntimeException failure) {
                logger.warn("Unable to preload lab service dates, retrying individually: {}", LogSafe.exceptionTrace(failure));
                for (Integer id : ids) {
                    String segmentId = id.toString();
                    addDate(result, id, () -> serviceDate(snapshot == null ? Factory.getHandler(segmentId) : snapshot.getHandler(segmentId)));
                }
                continue;
            }
            for (Integer id : ids) {
                Hl7TextMessage message = batch.get(id);
                if (message != null) {
                    addDate(result, id, () -> snapshot == null ? serviceDate(Factory.getHandler(message))
                            : snapshot.serviceDate(message));
                }
            }
        }
        return result;
    }

    private static String serviceDate(MessageHandler handler) {
        return handler == null ? null : handler.getServiceDate();
    }

    private static void addDate(Map<Integer, Long> dates, Integer id, Supplier<String> loader) {
        try {
            Date date = parseServiceDate(loader.get());
            if (date != null) dates.put(id, date.getTime());
        } catch (RuntimeException failure) {
            logger.warn("Unable to read a lab service date, using the report date: {}", LogSafe.exceptionTrace(failure));
        }
    }

    static Date parseServiceDate(String value) {
        if (value == null) return null;
        for (String format : List.of("yyyy-MM-dd", "dd-MMM-yyyy")) {
            try {
                return new SimpleDateFormat(format).parse(value);
            } catch (ParseException ignored) {
                // A feed may use the other format, or supply only a report date.
            }
        }
        return null;
    }

    // Swap the entire cache so that an in-flight load for a previous deployment
    // cannot publish its result into the current mapping. Never lock during parsing.
    private synchronized Cache<Integer, Long> datesFor(Factory.MappingSnapshot current) {
        if (mapping != current) {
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
     * @param loader    resolves the date using the cache's mapping, or null for an uncached live lookup
     * @return Date resolved service date, or {@code null} when none can be determined
     */
    public Date getOrLoad(String segmentId, Function<Factory.MappingSnapshot, Date> loader) {
        Integer id = numericId(segmentId);
        if (id == null) {
            return loader.apply(null);
        }
        Factory.MappingSnapshot current = Factory.bundledSnapshot();
        Cache<Integer, Long> cache = datesFor(current);
        if (cache == null) {
            return loader.apply(null);
        }
        // Caffeine does not retain nulls. Retry missing dates and transient failures
        // on the next render, and never keep a date across a live mapping change.
        Long millis = cache.get(id, ignored -> {
            Date date = loader.apply(current);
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
        Integer id = numericId(segmentId);
        if (id != null && dates != null) {
            dates.invalidate(id);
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
