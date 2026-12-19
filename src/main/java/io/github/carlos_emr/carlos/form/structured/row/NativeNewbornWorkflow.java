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
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** Page-local BC Newborn calendar, time and chart-copy controls. */
final class NativeNewbornWorkflow {
    private static final String DAY_FIRST = "day-first";
    private static final String TIMING_KEY = "timing";

    private NativeNewbornWorkflow() {}

    private static final List<String> SYNC = List.of("c_surname", "c_givenName", "c_address", "c_city",
            "c_province", "c_postal", "c_phone");
    private static final List<List<String>> TARGETS = List.of(SYNC, suffix("_2"), suffix("_3"));
    private static final Map<String, Object> TIMING = Map.of(
            "times", List.of("pg1_delRomBirthTime", "pg1_routProEyeTime", "pg1_routProVitTime", "pg1_Time",
                    "ar2_9Test1Time", "ar2_9Test1Time_2"),
            "dateTimes", List.of(), "elapsed", List.of(), "withSeconds", true);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ROOT);
    private static final Pattern COLON_CLOCK = Pattern.compile("(?:[01]?\\d|2[0-3]):[0-5]\\d(?::[0-5]\\d)?");
    private static final Pattern COMPACT_CLOCK = Pattern.compile("(?:[01]\\d|2[0-3])[0-5]\\d");

    static List<String> options(String key) {
        return switch (key) {
            case "pg1_bloodGrpRh", "BloodGroup" -> List.of("", "O", "A", "B", "AB");
            case "pg1_bloodRh", "Rh" -> List.of("", "pos", "neg");
            case "pg1_RhAntib", "Antibodies" -> List.of("", "None", "+ve", "-ve");
            case "pg1_HBsAg" -> List.of("", "NR", "R");
            case "pg1_delRomDelType", "Section4DeliveryType" -> List.of("", "SVD", "C-section", "Vacuum",
                    "Forceps", "Vacuum and Forceps", "Forceps Trial and C-section");
            default -> List.of();
        };
    }

    static Map<String, String> revisedDates() {
        var result = new HashMap<String, String>();
        for (String name : List.of("EDD", "Section8Date", "Section4Birthdate", "pg1_formDate",
                "pg1_formDate_2", "pg1_formDate_3")) result.put(name, DAY_FIRST);
        for (String suffix : List.of("", "Pg3")) {
            for (String key : List.of("Section9Date", "Section10Date", "Section11Date", "Section12Date", "Date")) {
                result.put(key + suffix, DAY_FIRST);
            }
            for (int row = 1; row <= 3; row++) {
                result.put("Section13Note" + row + "Date" + suffix, DAY_FIRST);
                result.put("Section13Note" + row + "DateResolved" + suffix, DAY_FIRST);
            }
            for (int row = 1; row <= 8; row++) result.put("Section14Date" + row + suffix, DAY_FIRST);
        }
        return Map.copyOf(result);
    }

    private static List<String> suffix(String suffix) {
        return SYNC.stream().map(key -> key + suffix).toList();
    }

    static void verify(JsonNode workflow, NativeRowForm form) throws IOException {
        boolean timing = form == NativeRowForm.NEWBORN;
        if (!NativeBirthWorkflow.PROVIDER_TARGET.equals(workflow.path("providerTarget").textValue())
                || !JSON.valueToTree(TARGETS).equals(workflow.path("syncTargetsByPage"))
                || workflow.has("syncTargets") || workflow.has(TIMING_KEY) != timing
                || timing && !JSON.valueToTree(TIMING).equals(workflow.path(TIMING_KEY))) {
            throw new IOException("Incompatible newborn synchronization or time controls");
        }
    }

    static void project(Map<String, Object> context, NativeRowForm form, Map<String, String> sync) {
        context.put("today", LocalDate.now().toString());
        context.put("providerTarget", NativeBirthWorkflow.PROVIDER_TARGET);
        context.put("syncTargetsByPage", TARGETS);
        if (form == NativeRowForm.NEWBORN) context.put(TIMING_KEY, TIMING);
        if (!sync.isEmpty()) {
            var aliases = new HashMap<String, String>();
            for (var page : TARGETS) {
                for (int index = 0; index < SYNC.size(); index++) {
                    aliases.put(page.get(index), sync.get(SYNC.get(index)));
                }
            }
            context.put("demographicSync", Map.copyOf(aliases));
        }
    }

    static Map<String, String> demographic(Demographic chart) {
        var values = new HashMap<>(NativeBirthWorkflow.demographic(chart));
        values.keySet().retainAll(SYNC);
        return Map.copyOf(values);
    }

    static boolean validClock(String value) {
        return value == null || value.isEmpty() || COLON_CLOCK.matcher(value).matches()
                || COMPACT_CLOCK.matcher(value).matches();
    }

    /** JDBC returns TIME as HH:mm:ss. Preserve imported seconds and normalize new edits before readback. */
    static String time(String value) {
        if (value.isEmpty()) return null;
        if (!validClock(value)) throw new IllegalArgumentException("Invalid newborn clock time");
        String time = value.indexOf(':') < 0 ? value.substring(0, 2) + ":" + value.substring(2) : value;
        return TIME.format(LocalTime.parse(time.indexOf(':') == 1 ? "0" + time : time));
    }
}
