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
import io.github.carlos_emr.carlos.form.Growth0To36FormService;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Kind;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import java.io.IOException;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static io.github.carlos_emr.carlos.form.structured.row.NativeRowForm.group;

/** Growth chart contracts. Each slot is a distinct stored observation, even at identical ages. */
final class NativeGrowthWorkflow {
    private static final String WEIGHT = "weight";
    private static final String GROWTH_RULES = "growth";
    private static final String BIRTH_DATE = "birthDate";

    private NativeGrowthWorkflow() {}

    static int slots(boolean infant) { return infant ? 20 : 42; }

    private static String series(String stem, int count) {
        return IntStream.rangeClosed(1, count).mapToObj(i -> stem + "_" + i).collect(Collectors.joining(" "));
    }

    static NativeRowForm.Group[] groups(boolean infant) {
        var layout = new ArrayList<NativeRowForm.Group>();
        layout.add(group("int(10)", false, null, "ID demographic_no"));
        layout.add(group("int(10)", true, null, "provider_no"));
        layout.add(group("timestamp", false, null, "formEdited"));
        layout.add(group("date", true, null, "formCreated"));
        layout.add(group("date", true, Kind.TEXT, series("date", slots(infant))));
        layout.add(group(infant ? "varchar(80)" : "text", true, Kind.TEXT, "patientName motherStature fatherStature"));
        layout.add(group(infant ? "varchar(10)" : "text", true, Kind.TEXT, infant ? "recordNo edc" : "recordNo"));
        if (infant) layout.add(group("varchar(5)", true, Kind.TEXT, "gestationalAge"));
        layout.add(group(infant ? "varchar(5)" : "text", true, Kind.TEXT, series("age", slots(infant))));
        layout.add(group(infant ? "varchar(25)" : "text", true, Kind.TEXT, series("comment", slots(infant))));
        for (String name : infant ? List.of(WEIGHT, "length", "headCirc") : List.of(WEIGHT, "stature", "bmi")) {
            layout.add(group(infant ? "varchar(6)" : "text", true, Kind.TEXT, series(name, slots(infant))));
        }
        return layout.toArray(NativeRowForm.Group[]::new);
    }

    static Map<String, String> dates(boolean infant) {
        var dates = new HashMap<String, String>();
        if (infant) dates.put("edc", "year-first");
        for (int i = 1; i <= slots(infant); i++) dates.put("date_" + i, "year-first");
        return Map.copyOf(dates);
    }

    private static List<String> options(String name, int count) {
        return IntStream.rangeClosed(1, count).mapToObj(i -> name + i).toList();
    }

    private static List<List<String>> selectors(boolean infant) {
        return infant ? List.of(options("length", 2), options("head", 4)) : List.of(options("stature", 6), options("bmi", 6));
    }

    static Set<String> selections(NativeRowForm form) {
        if (!form.growth()) return Set.of();
        return selectors(form == NativeRowForm.GROWTH_INFANT).stream().flatMap(List::stream).collect(Collectors.toUnmodifiableSet());
    }

    static Map<String, Object> specification(boolean infant) {
        var rows = new ArrayList<Map<String, String>>();
        for (int i = 1; i <= slots(infant); i++) {
            rows.add(Map.of("date", "date_" + i, "age", "age_" + i, WEIGHT, "weight_" + i,
                    "height", (infant ? "length_" : "stature_") + i, infant ? "head" : "bmi", (infant ? "headCirc_" : "bmi_") + i));
        }
        var metadata = new HashMap<String, Object>();
        metadata.put("rows", List.copyOf(rows));
        metadata.put("parents", List.of("motherStature", "fatherStature"));
        metadata.put("selections", selectors(infant));
        if (infant) {
            metadata.put("referenceDate", "edc");
            metadata.put("agePeriodDays", 30.5);
        } else {
            metadata.put("agePeriodDays", 365);
        }
        return Map.copyOf(metadata);
    }

    static void verify(NativeRowForm form, JsonNode workflow) throws IOException {
        if (form.growth() ? !new ObjectMapper().valueToTree(specification(form == NativeRowForm.GROWTH_INFANT))
                .equals(workflow.path(GROWTH_RULES)) : workflow.has(GROWTH_RULES)) {
            throw new IOException("Invalid growth measurement slots");
        }
    }

    static Map<String, String> details(Demographic chart) {
        String sex = Objects.toString(chart.getSex(), "").trim();
        String birth = "";
        try {
            LocalDate dob = LocalDate.parse(NativeRowPrefill.birth(chart, "-"));
            if (dob.getYear() >= 1000 && !dob.isAfter(LocalDate.now())) birth = dob.toString().replace('-', '/');
        } catch (DateTimeException _) {
            // The editor shows that age calculation is unavailable until there is a valid chart DOB.
        }
        return Map.of("sex", "M".equals(sex) || "F".equals(sex) ? sex : "", BIRTH_DATE, birth);
    }

    static void project(Map<String, Object> context, NativeRowSnapshot snapshot) {
        var model = new HashMap<>(specification(snapshot.form() == NativeRowForm.GROWTH_INFANT));
        model.put("sex", snapshot.details().getOrDefault("sex", ""));
        model.put(BIRTH_DATE, snapshot.details().getOrDefault(BIRTH_DATE, ""));
        context.put(GROWTH_RULES, Map.copyOf(model));
    }

    static boolean valid(String key, String value) {
        if (value == null || value.isEmpty() || !key.matches("(?:age|stature|length|headCirc|weight|bmi)_\\d+")) return true;
        if (!value.matches("(?:\\d+(?:[.]\\d*)?|[.]\\d+)")) return false;
        BigDecimal number = new BigDecimal(value);
        return Double.isFinite(number.doubleValue()) && (key.startsWith("age_") || number.signum() > 0);
    }

    /** Preserve prior SQL nulls. The existing Spring service owns authorization, versioning and its XML archive. */
    static int appendInfant(LoggedInInfo actor, NativeRowSnapshot original, NativeRowStore store,
                            Map<String, String> candidate) throws SQLException {
        var values = new Properties();
        for (var column : original.form().insert) {
            String value = candidate.get(column.name());
            if (value == null) continue;
            if ("date".equals(column.type()) && value.startsWith("0000-")) {
                // A legacy zero date cannot pass through java.util.Date. Use the same checked row writer.
                return store.append(original.patient(), original.latest(), candidate);
            }
            values.setProperty(column.name(), value);
        }
        int saved = SpringUtils.getBean(Growth0To36FormService.class)
                .saveVersion(actor, original.patient(), original.source(), values);
        if (saved <= original.latest()) throw new IllegalStateException("Growth revision did not advance");
        var stored = store.read(original.patient(), saved, true);
        for (var column : original.form().insert) {
            if (!Objects.equals(candidate.get(column.name()), stored.get(column.name()))) {
                throw new IllegalStateException("Growth measurement changed during storage");
            }
        }
        return saved;
    }
}
