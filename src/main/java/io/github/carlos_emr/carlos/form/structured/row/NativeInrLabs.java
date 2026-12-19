/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.structured.row;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

/**
 * BC final INR observations for the current chart. Suggestions are separate from persisted
 * answers, participate in the editor fingerprint and are only copied by a clinician's save.
 */
record NativeInrLabs(List<Suggestion> suggestions, String warning) {
    private static final String LAB_ROWS = "labRows";

    static final NativeInrLabs NONE = new NativeInrLabs(List.of(), "");
    private static final int SLOTS = 20;
    private static final DateTimeFormatter DISPLAY = DateTimeFormatter.ofPattern("dd/MM/uuuu", Locale.ROOT);
    private static final LocalDate LEGACY_CUTOFF = LocalDate.of(2002, java.time.Month.APRIL, 20);
    private static final List<Map<String, String>> ROWS = IntStream.rangeClosed(1, SLOTS)
            .mapToObj(row -> Map.of("date", "date" + row, "value", "inr" + row)).toList();
    private static final Pattern VALUE = Pattern.compile("[<>]?\\d+(?:[.]\\d+)?");
    private static final String UNAVAILABLE = "INR results are unavailable. Review the laboratory report before entering a result.";
    private static final String AMBIGUOUS = "Multiple INR results on one day need review in the laboratory report.";
    private static final String INVALID = "An INR result or date needs review in the laboratory report.";
    private static final String FULL = "Additional INR results are available. No empty rows remain on this sheet.";

    record Suggestion(int row, String date, String value, long observation) {
        @Override public String toString() { return "Suggestion[redacted]"; }
    }
    private record Result(long id, String stamp, String value) {
        @Override public String toString() { return "Result[redacted]"; }
    }

    NativeInrLabs {
        suggestions = List.copyOf(suggestions);
    }

    @Override public String toString() { return "NativeInrLabs[redacted]"; }

    static void verify(JsonNode workflow, NativeRowForm form) throws IOException {
        if (form == NativeRowForm.BC_INR
                ? !new ObjectMapper().valueToTree(ROWS).equals(workflow.path(LAB_ROWS))
                : workflow.has(LAB_ROWS)) throw new IOException("Invalid laboratory row bindings");
    }

    void project(Map<String, Object> context) {
        context.put(LAB_ROWS, ROWS);
        context.put("labSuggestions", suggestions.stream()
                .map(s -> Map.of("row", s.row(), "date", s.date(), "value", s.value())).toList());
        if (!warning.isEmpty()) context.put("labWarning", warning);
    }

    void fingerprint(Map<String, String> metadata) {
        metadata.put("laboratory", warning);
        for (var item : suggestions) {
            String key = "lab." + item.row();
            metadata.put(key + ".observation", Long.toString(item.observation()));
            metadata.put(key + ".date", item.date());
            metadata.put(key + ".value", item.value());
        }
    }

    static NativeInrLabs load(Connection connection, SecurityInfoManager access, LoggedInInfo actor,
                               int patient, int source, int latest, Map<String, String> draft) throws SQLException {
        if (source <= 0 || source != latest) return NONE;
        String chart = Integer.toString(patient);
        if (!access.hasPrivilege(actor, "_form", "w", chart)) return NONE;
        if (!access.hasPrivilege(actor, "_lab", "r", null) || !access.hasPrivilege(actor, "_lab", "r", chart)
                || !access.isAllowedAccessToPatientRecord(actor, patient)) return new NativeInrLabs(List.of(), UNAVAILABLE);
        return current(connection, patient, draft, LocalDate.now());
    }

    // Check all OBR groups. Do not present a message routed to another chart or containing a second PID.
    private static final String QUERY = """
            SELECT x.obx_id, x.observation_identifier, x.observation_date_time, x.observation_results,
                   CASE WHEN EXISTS (SELECT 1 FROM patientLabRouting r
                                     WHERE r.lab_type='BCP' AND r.lab_no=p.message_id
                                       AND (r.demographic_no IS NULL OR r.demographic_no<>?))
                          OR EXISTS (SELECT 1 FROM hl7_pid other
                                     WHERE other.message_id=p.message_id AND other.pid_id<>p.pid_id)
                        THEN 1 ELSE 0 END
            FROM hl7_pid p
            JOIN hl7_obr b ON b.pid_id=p.pid_id
            JOIN hl7_obx x ON x.obr_id=b.obr_id
            WHERE x.observation_result_status='F'
              AND (UPPER(TRIM(x.observation_identifier))='INR'
                OR UPPER(TRIM(x.observation_identifier)) LIKE '%^INR'
                OR UPPER(x.observation_identifier) LIKE '%^INR^%')
              AND EXISTS (SELECT 1 FROM patientLabRouting mine
                          WHERE mine.lab_type='BCP' AND mine.demographic_no=? AND mine.lab_no=p.message_id)
            ORDER BY x.observation_date_time, x.obx_id
            """;

    private static NativeInrLabs current(Connection connection, int patient, Map<String, String> draft,
                                          LocalDate today) throws SQLException {
        var vacant = new ArrayList<Integer>();
        var cutoff = LEGACY_CUTOFF;
        var recordedValues = new TreeMap<LocalDate, Set<String>>();
        for (int slot = 1; slot <= SLOTS; slot++) {
            String date = draft.get("date" + slot);
            if (date == null || date.isEmpty()) {
                if (vacant(draft, slot)) vacant.add(slot);
                continue;
            }
            try {
                var recorded = LocalDate.parse(date);
                if (recorded.getYear() < 1900 || recorded.isAfter(today)) throw new DateTimeException("Invalid date");
                recordedValues.computeIfAbsent(recorded, _ -> new HashSet<>()).add(draft.get("inr" + slot));
                if (recorded.isAfter(cutoff)) cutoff = recorded;
            } catch (DateTimeException _) {
                return new NativeInrLabs(List.of(), "Review the saved INR dates before importing new results.");
            }
        }

        var observations = new TreeMap<LocalDate, Result>();
        var ambiguous = new HashSet<LocalDate>();
        var warnings = new LinkedHashSet<String>();
        try (var query = connection.prepareStatement(QUERY)) {
            query.setInt(1, patient);
            query.setInt(2, patient);
            try (var rows = query.executeQuery()) {
                while (rows.next()) {
                    collect(rows, today, cutoff, recordedValues, observations, ambiguous, warnings);
                }
            }
        }

        return suggestions(observations, ambiguous, vacant, warnings);
    }

    private static void collect(java.sql.ResultSet rows, LocalDate today, LocalDate cutoff,
                                Map<LocalDate, Set<String>> recordedValues, Map<LocalDate, Result> observations,
                                Set<LocalDate> ambiguous, Set<String> warnings) throws SQLException {
        String name = rows.getString(2);
        if (name == null || !inr(name)) return;
        if (rows.getInt(5) != 0) {
            warnings.add(UNAVAILABLE);
            return;
        }
        String stamp = rows.getString(3);
        LocalDate day;
        try {
            if (stamp == null || stamp.length() < 10) throw new DateTimeException("Missing date");
            day = LocalDate.parse(stamp.substring(0, 10));
            if (day.getYear() < 1900 || day.isAfter(today)) throw new DateTimeException("Invalid date");
        } catch (DateTimeException _) {
            warnings.add(INVALID);
            return;
        }
        String value = rows.getString(4);
        if (!day.isAfter(cutoff)) {
            if (recordedValues.containsKey(day) && !recordedValues.get(day).contains(value)) {
                warnings.add("A laboratory INR differs from a saved result on the same day. Review both records.");
            }
            return;
        }
        addResult(rows, day, stamp, value, observations, ambiguous, warnings);
    }

    private static void addResult(java.sql.ResultSet rows, LocalDate day, String stamp, String value,
                                  Map<LocalDate, Result> observations, Set<LocalDate> ambiguous,
                                  Set<String> warnings) throws SQLException {
        if (value == null || value.length() > 6 || !VALUE.matcher(value).matches()) {
            warnings.add(INVALID);
            ambiguous.add(day);
            return;
        }
        var previous = observations.putIfAbsent(day, new Result(rows.getLong(1), stamp, value));
        if (previous != null && (!previous.value().equals(value) || !previous.stamp().equals(stamp))) {
            warnings.add(AMBIGUOUS);
            ambiguous.add(day);
        }
    }

    private static NativeInrLabs suggestions(Map<LocalDate, Result> observations, Set<LocalDate> ambiguous,
                                              List<Integer> vacant, Set<String> warnings) {
        var entries = new ArrayList<Suggestion>();
        for (var entry : observations.entrySet()) {
            if (!ambiguous.contains(entry.getKey())) {
                if (entries.size() >= vacant.size()) {
                    warnings.add(FULL);
                    break;
                }
                var result = entry.getValue();
                entries.add(new Suggestion(vacant.get(entries.size()), DISPLAY.format(entry.getKey()),
                        result.value(), result.id()));
            }
        }
        return new NativeInrLabs(entries, String.join(" ", warnings));
    }

    private static boolean inr(String name) {
        String[] components = name.split("\\^", 3);
        return "INR".equalsIgnoreCase(components[components.length > 1 ? 1 : 0].strip());
    }

    private static boolean vacant(Map<String, String> row, int index) {
        for (String key : Set.of("inr", "wason", "changeto", "repeat", "bill")) {
            String value = row.get(key + index);
            if (value != null && !value.isEmpty()) return false;
        }
        String notified = row.get("notified" + index);
        return notified == null || "0".equals(notified);
    }
}
