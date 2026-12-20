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
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.SxmlMisc;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Kind;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/** BC antenatal chart defaults, explicit chart-copy actions and approved screening instruments. */
final class NativeAntenatalWorkflow {
    private static final String SURNAME = "c_surname";
    private static final String GIVEN_NAME = "c_givenName";
    private static final String SECOND_ALTERNATE_PHONE = "c_phoneAlt2";
    private static final String SECONDARY_PROVIDER = "secondaryProvider";
    private static final String SCORES_KEY = "scores";
    private static final String SYNC_TARGETS_BY_PAGE = "syncTargetsByPage";
    private static final String BIRTH_DATE = "pg1_dateOfBirth";
    private static final String MOTHER_NAME = "pg1_moName";

    private NativeAntenatalWorkflow() {}

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String PRIMARY = "pg1_priCare";
    private static final List<String> CHART = List.of(SURNAME, GIVEN_NAME, "c_address", "c_city",
            "c_province", "c_postal", "c_phone", "c_phn", "c_phoneAlt1", SECOND_ALTERNATE_PHONE);
    private static final Set<String> ORIGINAL_TEXT_DATES = Set.of("pg1_formDate", "pg1_signDate", "pg1_quitDate",
            "pg2_formDate", "ar2_lmpDate", "pg3_formDate", "ar2_lmpDate_2");

    private static final Pattern HEIGHT = Pattern.compile("pg[23]_ht\\d+");
    private static final Pattern NON_NEGATIVE = Pattern.compile("[+]?(?:\\d+(?:[.]\\d*)?|[.]\\d+)");
    private static final Pattern VISIT_DATE = Pattern.compile("pg[23]_date\\d+");

    static boolean height(String key) { return HEIGHT.matcher(key).matches(); }

    static boolean nonNegative(String value) { return NON_NEGATIVE.matcher(value).matches(); }

    static boolean validHeight(String key, String value) {
        return value == null || value.isEmpty() || !height(key) || nonNegative(value);
    }

    static boolean visitDate(String key) { return VISIT_DATE.matcher(key).matches(); }

    static boolean chartKey(String key) { return CHART.contains(key.replaceFirst("_[23]$", "")); }

    private static List<List<String>> targets(NativeRowForm form) {
        List<String> keys = form.screening() ? CHART : CHART.subList(0, 8);
        return List.of(keys, keys.stream().map(k -> k + "_2").toList(), keys.stream().map(k -> k + "_3").toList());
    }

    static void verify(NativeRowForm form, JsonNode workflow) throws IOException {
        if (!form.antenatal()) {
            if (workflow.has("manualDates") || workflow.has(SCORES_KEY) || workflow.has(SECONDARY_PROVIDER)) {
                throw new IOException("Unexpected antenatal controls");
            }
            return;
        }
        var expected = form.dates.keySet().stream().filter(k -> visitDate(k) || BIRTH_DATE.equals(k)
                || "pg1_eddByDate".equals(k) || !form.screening() && ORIGINAL_TEXT_DATES.contains(k)).toList();
        var dates = workflow.path("manualDates");
        if (!dates.isArray() || dates.size() != expected.size()
                || !dates.valueStream().map(JsonNode::textValue).toList().containsAll(expected)
                || !PRIMARY.equals(workflow.path("providerTarget").textValue())
                || (form.screening() ? workflow.has(SECONDARY_PROVIDER)
                    : !NativeBirthWorkflow.PROVIDER_TARGET.equals(workflow.path(SECONDARY_PROVIDER).textValue()))
                || workflow.has("syncTargets") || workflow.has("timing")
                || (form == NativeRowForm.BCAR2012 ? workflow.has(SYNC_TARGETS_BY_PAGE)
                    : !JSON.valueToTree(targets(form)).equals(workflow.path(SYNC_TARGETS_BY_PAGE)))
                || (form.screening() ? !JSON.valueToTree(NativeAntenatalScreening.SCORES).equals(workflow.path(SCORES_KEY))
                    : workflow.has(SCORES_KEY))) {
            throw new IOException("Incompatible antenatal date, chart or screening instructions");
        }
    }

    static String cell(int patient) {
        Map<String, String> ext = SpringUtils.getBean(DemographicExtDao.class).getAllValuesForDemo(patient);
        return Objects.requireNonNullElse(ext.get("demo_cell"), "");
    }

    private static Map<String, String> chart(NativeRowForm form, Demographic patient) {
        var values = new HashMap<>(NativeBirthWorkflow.demographic(patient));
        if (form.screening()) {
            values.put("c_phoneAlt1", Objects.requireNonNullElse(patient.getPhone2(), "").trim());
            values.put(SECOND_ALTERNATE_PHONE, "");
        }
        return values;
    }

    static void fresh(NativeRowForm form, Map<String, String> values, Demographic patient, LocalDate today) {
        values.putAll(chart(form, patient));
        // The legacy page defaults the editable name only when creating the draft.
        var parts = List.of(values.get(SURNAME), values.get(GIVEN_NAME));
        values.put(MOTHER_NAME, String.join(", ", parts.stream().filter(name -> !name.isBlank()).toList()));
        applyDefaultChoices(form, values);
        var birth = NativeRowPrefill.birth(patient, "-");
        // Keep partial or impossible chart dates visible in the draft. Parsing here would prevent
        // opening the form. Validate again before insertion, including sparse page submissions.
        values.put(BIRTH_DATE, birth.isBlank() ? null : birth);
        String family = patient.getFamilyDoctor();
        values.put("pg1_famPhy", family == null ? "" : Objects.requireNonNullElse(SxmlMisc.getXmlContent(family, "rd"), ""));
        if (!form.screening()) {
            for (int i = 1; i <= 3; i++) values.put("pg" + i + "_formDate", today.toString());
        } else {
            // Neither an unasked EPDS question nor the absence of a score means a zero answer.
            for (var column : form.columns.values()) {
                if (column.type().startsWith("int(") && column.kind() != null) values.put(column.name(), null);
            }
        }
    }

    private static void applyDefaultChoices(NativeRowForm form, Map<String, String> values) {
        // These selects have no blank option. A new native HTML form displayed and submitted
        // their first option. Apply this only when creating a draft, never when reading an old row.
        for (var entry : form.controls.entrySet()) {
            if (entry.getValue().kind() == Kind.SELECT) {
                var options = form.choices(entry.getKey());
                if (!options.contains("")) values.put(entry.getValue().name(), options.getFirst());
            }
        }
    }

    static Map<String, String> offer(NativeRowForm form, Demographic patient, Map<String, String> raw) {
        var values = chart(form, patient);
        if (form.screening()) values.put(SECOND_ALTERNATE_PHONE, cell(patient.getDemographicNo()));
        return values.entrySet().stream().anyMatch(e -> !e.getValue().equals(Objects.requireNonNullElse(raw.get(e.getKey()), "")))
                ? values : Map.of();
    }

    static String chartWarning(NativeRowForm form, Map<String, String> values, boolean draft) {
        String names = nameWarning(form, values);
        String birth = values.get(BIRTH_DATE);
        if (!draft || birth == null || NativeRowSnapshot.date(birth, "year-first", form.maxYear()) != null) {
            return names;
        }
        String warning = "The chart date of birth is incomplete or invalid. Review it on page 1 and "
                + "correct or clear the form field before saving. This does not change the chart.";
        return names == null ? warning : warning + " " + names;
    }

    /** The chart can hold longer names than the antenatal tables. Never abbreviate a patient identity. */
    private static String nameWarning(NativeRowForm form, Map<String, String> values) {
        var fields = new ArrayList<String>();
        if (!form.columns.get(SURNAME).fits(values.get(SURNAME))) fields.add("Surname (30 characters)");
        if (!form.columns.get(GIVEN_NAME).fits(values.get(GIVEN_NAME))) fields.add("Given Name (30 characters)");
        boolean locked = !fields.isEmpty() && form == NativeRowForm.BCAR2012;
        if (!form.columns.get(MOTHER_NAME).fits(values.get(MOTHER_NAME))) fields.add("Mother's Name (60 characters)");
        if (fields.isEmpty()) return null;
        String action = locked
                ? "A chart field is read-only. Contact support before entering more information."
                : "Review the name fields on page 1 before saving. Contact support if the full name does not fit.";
        return "This form cannot save names over the limit for " + String.join(", ", fields) + ". " + action;
    }

    static void project(Map<String, Object> context, NativeRowSnapshot row) {
        var form = row.form();
        if (row.source() == 0) {
            String warning = chartWarning(form, row.raw(), true);
            if (warning != null) context.put("chartWarning", warning);
        }
        context.put("today", LocalDate.now().toString());
        context.put("providerTarget", PRIMARY);
        String url = NativeBirthWorkflow.PROVIDER + "&demographic_no=" + row.patient();
        context.put("providerLookupUrl", url.replace(NativeBirthWorkflow.PROVIDER_TARGET, PRIMARY));
        if (form.screening()) context.put(SCORES_KEY, NativeAntenatalScreening.SCORES);
        else {
            context.put(SECONDARY_PROVIDER, NativeBirthWorkflow.PROVIDER_TARGET);
            context.put("secondaryProviderUrl", url);
        }
        var settings = CarlosProperties.getInstance();
        var hospital = settings.containsKey("BCAR_hospital") ? settings.getProperty("BCAR_hospital") : null;
        if (hospital != null && !hospital.isBlank() && hospital.length() <= 60
                && hospital.codePoints().noneMatch(Character::isISOControl)) context.put("hospitalDefault", hospital);
        projectChartChanges(context, row, form);
    }

    private static void projectChartChanges(Map<String, Object> context, NativeRowSnapshot row, NativeRowForm form) {
        if (form == NativeRowForm.BCAR2012) {
            if (!row.demographicSync().isEmpty()) {
                context.put("chartWarning", "The chart has changed. This record retains the demographics saved with it.");
            }
        } else {
            var targets = targets(form);
            context.put(SYNC_TARGETS_BY_PAGE, targets);
            if (!row.demographicSync().isEmpty()) {
                var aliases = new HashMap<String, String>();
                for (var page : targets) {
                    for (int i = 0; i < page.size(); i++) aliases.put(page.get(i), row.demographicSync().get(CHART.get(i)));
                }
                context.put("demographicSync", Map.copyOf(aliases));
            }
        }
    }
}
