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
package io.github.carlos_emr.carlos.form.structured.rourke;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;
import io.github.carlos_emr.carlos.form.structured.service.RehabSubmission;
import io.github.carlos_emr.carlos.form.structured.service.SubmissionFingerprint;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/** Compares recorded identity with usable values on the selected chart. Never mutates either source. */
public final class RourkeDemographics {
    static final String NAME = "c_pName";
    static final String BIRTH = "c_birthDate";
    static final String FSA = "c_fsa";

    private RourkeDemographics() {}

    /**
     * @param chart authorized demographic for the selected patient
     * @param previous stored field lookup for the exact revision
     * @return just the nonempty chart changes that fit the legacy schema
     */
    public static Map<String, String> changes(Demographic chart, Function<String, String> previous) {
        var updates = new HashMap<String, String>();
        if (hasText(chart.getFirstName()) && hasText(chart.getLastName())) {
            String name = chart.getFormattedName();
            if (name.length() <= 60 && name.chars().noneMatch(Character::isISOControl)) updates.put(NAME, name);
        }
        var birth = birthDate(chart);
        if (birth != null) updates.put(BIRTH, RourkeSchema.DISPLAY_DATE.format(birth));
        String postal = Objects.toString(chart.getPostal(), "").replaceAll("\\s+", "");
        if (postal.length() >= 6 && postal.substring(0, 3).matches("[A-Za-z0-9]{3}")) {
            updates.put(FSA, postal.substring(0, 3));
        }
        updates.entrySet().removeIf(entry -> entry.getValue().equals(previous.apply(entry.getKey())));
        return Map.copyOf(updates);
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    /** Preserve missing or invalid dates. A lenient Calendar could fabricate a different birthday. */
    private static LocalDate birthDate(Demographic chart) {
        String year = chart.getYearOfBirth();
        String month = chart.getMonthOfBirth();
        String day = chart.getDateOfBirth();
        if (year == null || !year.matches("[1-9]\\d{3}") || month == null || !month.matches("\\d{1,2}")
                || day == null || !day.matches("\\d{1,2}")) return null;
        try {
            var date = LocalDate.of(Integer.parseInt(year), Integer.parseInt(month), Integer.parseInt(day));
            return date.isAfter(LocalDate.now()) ? null : date;
        } catch (DateTimeException _) {
            // A partially populated chart cannot replace the saved date.
            return null;
        }
    }

    /** Bind the reviewed fields to this patient and revision, even across chart edits in another window. */
    public static String version(int patient, int source, Map<String, String> changes) {
        return SubmissionFingerprint.snapshot(new LegacyFormValues(changes, Map.of(),
                Map.of("patient", Integer.toString(patient), "source", Integer.toString(source))));
    }

    static Map<String, String> verified(RourkeSnapshot baseline, Demographic chart, String accepted) {
        return verified(baseline.patient(), baseline.source(), baseline.latest(), baseline.values().columns()::get,
                chart, accepted);
    }

    /**
     * Recompute all accepted fields under the writer's patient and revision locks.
     * @return only the authorized, still-current values for the new revision
     * @throws RehabSubmission.Stale if the source, current identity or proposal changed
     */
    public static Map<String, String> verified(int patient, int source, int latest, Function<String, String> previous,
                                               Demographic chart, String accepted) {
        var changes = changes(chart, previous);
        if (source <= 0 || latest != source || changes.isEmpty()
                || !Integer.valueOf(patient).equals(chart.getDemographicNo())
                || !version(patient, source, changes).equals(accepted)) {
            throw new RehabSubmission.Stale();
        }
        return changes;
    }
}
