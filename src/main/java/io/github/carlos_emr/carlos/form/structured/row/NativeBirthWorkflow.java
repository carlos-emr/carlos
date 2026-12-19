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
import io.github.carlos_emr.carlos.commn.model.Demographic;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Approved timing and synchronization contracts for the two BC Labour and Birth Summary editions. */
final class NativeBirthWorkflow {
    private static final String SURNAME = "c_surname";
    private static final String HEALTH_NUMBER = "c_phn";
    private static final String PHONE = "c_phone";
    private static final String DAY_FIRST = "day-first";

    private NativeBirthWorkflow() {}

    static final String PROVIDER = "/form/formbcarpg1namepopup?fieldname=c_phyMid&nativeProvider=1";
    static final String PROVIDER_TARGET = "c_phyMid";
    static final List<String> SYNC_TARGETS = List.of(SURNAME, "c_givenName", "c_address", "c_city",
            "c_province", "c_postal", HEALTH_NUMBER, PHONE);
    private static final String ADMIT = "admisDateTime";
    private static final String DISCHARGE = "dischargeDateTime";
    private static final List<String> TIMES = List.of("birTimeHour1", "birTimeHour2", "birTimeHour3",
            "birTimeHour4", "birTimeHour5");
    private static final List<String> COMBINED = List.of(ADMIT, DISCHARGE);
    private static final List<String> STAGES = List.of("birTimeDate1", "birTimeDate2", "birTimeDate3",
            "birTimeDate4", "birTimeDate5");
    private static final List<Map<String, Object>> ELAPSED = List.of(split(1), split(2), split(3),
            interval(stamp(1), stamp(4), List.of("birDurRupHour"), "clock"),
            interval(stamp(5), List.of(DISCHARGE), List.of("ppLos"), "hours"),
            interval(List.of(ADMIT), List.of(DISCHARGE), List.of("conLos"), "hours"));
    private static final ObjectMapper JSON = new ObjectMapper();

    private static String additionalTime(NativeRowForm form) {
        return form == NativeRowForm.BIRTH_2008 ? "delDecisionHrs" : "labAmnFluTimeMeco";
    }

    private static List<String> stamp(int stage) {
        return List.of(STAGES.get(stage - 1), TIMES.get(stage - 1));
    }

    private static Map<String, Object> interval(List<String> start, List<String> end, List<String> outputs,
                                                 String format) {
        return Map.of("start", start, "end", end, "outputs", outputs, "format", format);
    }

    private static Map<String, Object> split(int index) {
        return interval(stamp(index + 1), stamp(index + 2),
                List.of("birDurHour" + index, "birDurMin" + index), "split");
    }

    static Map<String, Object> timing(NativeRowForm form) {
        var times = new java.util.ArrayList<>(TIMES);
        times.add(additionalTime(form));
        return Map.of("times", List.copyOf(times), "dateTimes", COMBINED, "elapsed", ELAPSED);
    }

    static void verify(JsonNode workflow, NativeRowForm form) throws IOException {
        if (!form.birth()) {
            if (workflow.has("timing") || workflow.has("providerTarget") || workflow.has("syncTargets")) {
                throw new IOException("Unexpected native timing or lookup policy");
            }
            return;
        }
        if (!JSON.valueToTree(timing(form)).equals(workflow.path("timing"))
                || !PROVIDER_TARGET.equals(workflow.path("providerTarget").textValue())
                || !JSON.valueToTree(SYNC_TARGETS).equals(workflow.path("syncTargets"))) {
            throw new IOException("Incompatible birth timing or lookup policy");
        }
    }

    static Map<String, String> dates(boolean revised) {
        var fields = new HashMap<String, String>();
        for (String stage : STAGES) fields.put(stage, DAY_FIRST);
        fields.put("pg1_formDate", DAY_FIRST);
        if (revised) {
            fields.put("pg1_EDD", DAY_FIRST);
            fields.put("delDecisionDate", DAY_FIRST);
        } else {
            fields.put("birFHR", DAY_FIRST);
        }
        return Map.copyOf(fields);
    }

    /** Validate edits only. Existing imported clock spellings remain intact when another field changes. */
    static boolean valid(NativeRowForm form, String key, String value) {
        if (value == null || value.isEmpty()) return true;
        if (TIMES.contains(key) || additionalTime(form).equals(key)) return clock(value);
        if (!COMBINED.contains(key)) return true;
        int split = value.indexOf(' ');
        return split > 0 && NativeRowSnapshot.date(value.substring(0, split), DAY_FIRST, 9900) != null
                && clock(value.substring(split + 1));
    }

    private static boolean clock(String value) {
        return value.matches("(?:(?:[01]?\\d|2[0-3]):|(?:[01]\\d|2[0-3]))[0-5]\\d");
    }

    private static String text(String value) { return Objects.requireNonNullElse(value, "").trim(); }

    static Map<String, String> demographic(Demographic chart) {
        return Map.of(SURNAME, text(chart.getLastName()), "c_givenName", text(chart.getFirstName()),
                "c_address", text(chart.getAddress()), "c_city", text(chart.getCity()), "c_province", text(chart.getProvince()),
                "c_postal", text(chart.getPostal()), HEALTH_NUMBER, text(chart.getHin()), PHONE, text(chart.getPhone()));
    }

    /** Offer an explicit copy into the draft. Reading a historical row never applies new chart details. */
    static Map<String, String> offer(Demographic chart, Map<String, String> stored) {
        var current = demographic(chart);
        if (current.get(SURNAME).isEmpty()) return Map.of();
        for (var entry : current.entrySet()) {
            if (HEALTH_NUMBER.equals(entry.getKey())) continue;
            String old = Objects.requireNonNullElse(stored.get(entry.getKey()), "");
            if (PHONE.equals(entry.getKey())) old = old.trim();
            if (!old.equals(entry.getValue())) return current;
        }
        return Map.of();
    }
}
