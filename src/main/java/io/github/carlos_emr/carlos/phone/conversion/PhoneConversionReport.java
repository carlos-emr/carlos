/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.conversion;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.phone.PhoneFix;
import io.github.carlos_emr.carlos.phone.PhoneStorageCheck;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Only counts and registry names may cross the command-line boundary. */
public final class PhoneConversionReport {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final Map<String, Object> counts = new LinkedHashMap<>();
    private final Map<String, Long> kinds = new LinkedHashMap<>();
    private final Map<String, Long> emptied = new LinkedHashMap<>();
    private final Map<String, Long> fixes = new LinkedHashMap<>();
    private final Map<String, Long> added = new LinkedHashMap<>();
    private final Map<Field, Long> fields = new LinkedHashMap<>();
    private final List<Skip> skipped = new ArrayList<>();

    private record Field(String table, String field, String kind) {}
    private record Skip(String table, String field, String reason) {}

    PhoneConversionReport(PhoneNumberConversion.Options options, Long runId) {
        counts.put("mode", options.mode().spelling());
        counts.put("route", options.route());
        counts.put("notStored", 0L);
        if (options.mode() == PhoneNumberConversion.Mode.CHECK) {
            return;
        }
        counts.put("runId", runId);
        for (String key : List.of("changed", "sevenDigit", "zerosOrX", "clinicSql")) {
            counts.put(key, 0L);
        }
        for (String kind : List.of("converted", "cleared", "completed", "typo-fixed", "text-moved",
                "note-added", "text-not-kept", "left", "noted", "corrected")) {
            kinds.put(kind, 0L);
        }
        for (PhoneFix fix : PhoneFix.values()) {
            fixes.put(fix.name(), 0L);
        }
        emptied.put("text-moved", 0L);
        emptied.put("text-not-kept", 0L);
        added.put("demographicExt.phone_preference", 0L);
        added.put("demographicExt.phoneComment", 0L);
        counts.put("byKind", kinds);
        counts.put("emptied", emptied);
        counts.put("byFix", fixes);
        counts.put("addedRows", added);
    }

    void check(PhoneStorageCheck.Result result) {
        counts.put("notStored", result.total());
        result.notStored().forEach(c -> fields.put(new Field(c.table(), c.field(), "not-stored"), c.count()));
        result.skipped().forEach(c -> skip(c.table(), c.field(), "column missing"));
    }

    void skip(String table, String name, String reason) {
        Skip item = new Skip(table, name, reason);
        if (!skipped.contains(item)) {
            skipped.add(item);
        }
    }

    void increment(String name, long count) {
        counts.put(name, (long) counts.get(name) + count);
    }

    void added(String key) {
        added.merge("demographicExt." + key, 1L, Long::sum);
    }

    void fix(String name) {
        fixes.merge(name, 1L, Long::sum);
    }

    void archived(String table, String field, String kind, boolean empty) {
        fields.merge(new Field(table, field, kind), 1L, Long::sum);
        kinds.merge(kind, 1L, Long::sum);
        if (!"left".equals(kind) && !"noted".equals(kind)) {
            increment("changed", 1);
        }
        if (empty && emptied.containsKey(kind)) {
            emptied.merge(kind, 1L, Long::sum);
        }
    }

    static String json(Object object) {
        try {
            return JSON.writeValueAsString(object);
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("Cannot encode phone conversion report");
        }
    }

    private Map<String, Object> document() {
        var result = new LinkedHashMap<>(counts);
        result.put("byField", fields.entrySet().stream().map(e -> Map.of(
                "table", e.getKey().table, "field", e.getKey().field,
                "kind", e.getKey().kind, "count", e.getValue())).toList());
        result.put("skipped", skipped);
        return result;
    }

    String archive(List<ClinicSqlScan.Finding> inventory) {
        var result = document();
        result.put("clinicSqlFindings", inventory);
        return json(result);
    }

    public String toJson() {
        return json(document());
    }
}
