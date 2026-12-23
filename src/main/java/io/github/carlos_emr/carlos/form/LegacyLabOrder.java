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
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.commn.dao.FrmLabReqPreSetDao;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Kind;
import io.github.carlos_emr.carlos.form.structured.service.LabCoverage;
import io.github.carlos_emr.carlos.form.structured.service.LabOrderPresets;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.Month;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.stream.Stream;

/** Temporary bridge for the three original lab JSPs. A stored order always wins over launch parameters. */
public final class LegacyLabOrder {
    private static final String FORM_2007 = "LabReq07";

    private static final String FEMALE_MARKER = "female";

    private static final String FORM_2010 = "LabReq10";

    public static final String BIRTH_DATE_WARNING =
            "The saved birth date fields on this requisition conflict or are invalid. Verify the original before ordering.";

    private final Properties values;
    private final List<String> warnings = new ArrayList<>();

    /**
     * Take a detached view of the session draft before interpreting checkbox values. A preset may
     * initialize a fresh requisition only, never a pregnancy handoff or a previously saved order.
     */
    public LegacyLabOrder(String formClass, int source, Properties original, boolean handoff, boolean draftFound,
                          String preset, FrmLabReqPreSetDao dao) {
        values = (Properties) original.clone();
        if (source != 0) {
            reviewSavedOrder(formClass);
            return;
        }
        var controls = controls(formClass);
        if (handoff) {
            reviewHandoff(formClass, draftFound, preset, controls);
        } else {
            var projection = LabOrderPresets.resolve(dao, source, preset, controls);
            warnings.addAll(projection.warnings());
            values.putAll(projection.defaults().columns());
            projection.defaults().flags().forEach(this::setFlag);
        }
    }

    private void reviewSavedOrder(String formClass) {
        LabCoverage.warning(formClass, values::getProperty).ifPresent(warnings::add);
        if (FORM_2010.equals(formClass)) {
            var review = reviewSex(values.getProperty("sex"), values.getProperty("male"), values.getProperty(FEMALE_MARKER));
            if (review != SexReview.NONE) warnings.add(review.message());
        }
        if ((FORM_2007.equals(formClass) || FORM_2010.equals(formClass))
                && birthDateForPrint(values.getProperty("birthDate"), values.getProperty("patientBirthYear"),
                values.getProperty("patientBirthMth"), values.getProperty("patientBirthDay")).isEmpty()) {
            warnings.add(BIRTH_DATE_WARNING);
        }
    }

    private void reviewHandoff(String formClass, boolean draftFound, String preset, Map<String, Kind> controls) {
        LabCoverage.reviewDraft(formClass, values, warnings);
        if (!draftFound) warnings.add("The prenatal order could not be loaded. Select the required tests manually.");
        if (preset != null) warnings.add("A preset cannot replace tests from a prenatal order.");
        for (var field : controls.entrySet()) {
            String key = field.getKey();
            String value = values.getProperty(key);
            if (field.getValue() != Kind.CHECKBOX || value == null) continue;
            Boolean flag = LabOrderPresets.flag(value);
            if (flag == null) {
                warnings.add("The prenatal selection for " + key + " could not be read. Review it manually.");
            } else {
                setFlag(key, flag);
            }
        }
    }

    public Properties values() { return values; }
    public List<String> warnings() { return List.copyOf(warnings); }

    /** The 2010 report has only two boxes. An unrecognized chart code cannot select either. */
    public static String sexMarker(String sex) {
        return switch (sex == null ? "" : sex.strip().toUpperCase(java.util.Locale.ROOT)) {
            case "F", "FEMALE" -> FEMALE_MARKER;
            case "M", "MALE" -> "male";
            default -> null;
        };
    }

    public enum SexReview {
        NONE(""),
        UNCONFIRMED("The saved sex marker cannot be verified from this requisition. Review the original before ordering."),
        CONFLICT("The saved sex fields on this requisition conflict. Verify the original before ordering.");

        private final String message;
        SexReview(String message) { this.message = message; }
        public String message() { return message; }
    }

    /** Compare only values from the same saved revision, never the current chart. */
    public static SexReview reviewSex(String sex, String male, String female) {
        var m = male == null ? Boolean.FALSE : LabOrderPresets.flag(male);
        var f = female == null ? Boolean.FALSE : LabOrderPresets.flag(female);
        if (m == null || f == null) return SexReview.CONFLICT;
        boolean maleSelected = m;
        boolean femaleSelected = f;
        if (maleSelected && femaleSelected) return SexReview.CONFLICT;
        if (!maleSelected && !femaleSelected) return SexReview.NONE;
        String expected = sexMarker(sex);
        if (expected == null) return SexReview.UNCONFIRMED;
        String selected = maleSelected ? "male" : FEMALE_MARKER;
        return expected.equals(selected) ? SexReview.NONE : SexReview.CONFLICT;
    }

    /**
     * The birth date of a chart for a new requisition. A chart can hold {@code 00} or a word where the month or the day is
     * not known. A lenient reading makes another date of it, so only a day of the calendar counts.
     *
     * @return the date as {@code 1980/05/01}, or an empty text when the three parts are not a complete date
     */
    public static String birthDate(String year, String month, String day) {
        var parts = Stream.of(year, month, day).map(part -> part == null ? "" : part.strip()).toList();
        if (!parts.get(0).matches("(?!0000)\\d{4}") || !parts.get(1).matches("\\d{1,2}") || !parts.get(2).matches("\\d{1,2}")) return "";
        try {
            return LocalDate.of(Integer.parseInt(parts.get(0)), Integer.parseInt(parts.get(1)), Integer.parseInt(parts.get(2))).toString().replace('-', '/');
        } catch (DateTimeException _) {
            return "";
        }
    }

    /**
     * The year, month and day of the birth date for the hidden fields of an original page. A chart without a complete
     * birth date hands over an empty text: the requisition then opens with three empty parts, and the page says so.
     *
     * @param birth the birth date of the record, such as {@code 1980/05/01}, or {@code null}
     * @return three texts, all of them empty when the date is missing or incomplete
     */
    public static String[] birthDateParts(String birth) {
        String date = birth == null ? "" : birth.strip();
        return date.matches("\\d{4}([/-])\\d{1,2}\\1\\d{1,2}") ? date.split("[/-]") : new String[] {"", "", ""};
    }

    /**
     * Only project a single revision's date fields. Missing print components may come from its
     * own date, but a contradiction cannot be resolved by choosing either value automatically.
     */
    public static Optional<Map<String, String>> birthDateForPrint(String birth, String year, String month, String day) {
        String y = year == null ? "" : year.strip();
        String m = month == null ? "" : month.strip();
        String d = day == null ? "" : day.strip();
        if (birth != null && !birth.isBlank()) {
            if (!birth.matches("\\d{4}(-\\d{2}-|/\\d{2}/)\\d{2}")) return Optional.empty();
            if (y.isEmpty()) y = birth.substring(0, 4);
            if (m.isEmpty()) m = birth.substring(5, 7);
            if (d.isEmpty()) d = birth.substring(8);
        }
        if (invalidBirthParts(y, m, d)) return Optional.empty();
        return checkedBirthDate(birth, y, m, d);
    }

    private static boolean invalidBirthParts(String y, String m, String d) {
        return !y.isEmpty() && (!y.matches("\\d{4}") || y.equals("0000"))
                || !m.isEmpty() && !m.matches("0?[1-9]|1[0-2]")
                || !d.isEmpty() && !d.matches("0?[1-9]|[12]\\d|3[01]");
    }

    private static Optional<Map<String, String>> checkedBirthDate(String birth, String y, String m, String d) {
        try {
            // A missing year permits February 29. It can never make February 31 a valid day.
            if (y.isEmpty() && !m.isEmpty() && !d.isEmpty()
                    && Integer.parseInt(d) > Month.of(Integer.parseInt(m)).maxLength()) {
                return Optional.empty();
            }
            if (!y.isEmpty() && !m.isEmpty() && !d.isEmpty()) {
                var split = LocalDate.of(Integer.parseInt(y), Integer.parseInt(m), Integer.parseInt(d));
                if (birth != null && !birth.isBlank() && !split.toString().equals(birth.replace('/', '-'))) {
                    return Optional.empty();
                }
            }
            return Optional.of(Map.of("patientBirthYear", y, "patientBirthMth", m, "patientBirthDay", d));
        } catch (DateTimeException _) {
            return Optional.empty();
        }
    }

    private void setFlag(String key, boolean value) {
        values.setProperty(key, value ? "checked='checked'" : "");
    }

    /** Limit the legacy bridge to editable clinical order controls. No patient or practitioner data. */
    public static Map<String, Kind> controls(String formClass) {
        var fields = new HashMap<String, Kind>();
        fields.put("aci", Kind.TEXTAREA);
        switch (formClass) {
            case "LabReq" -> {
                fields.put("otherTest", Kind.TEXTAREA);
                add(fields, Kind.TEXT, "v_hepA v_hepB h_other i_other m_other");
                add(fields, Kind.CHECKBOX, """
                        b_glucose b_creatine b_uricAcid b_sodium b_potassium b_chloride b_ast b_alkPhosphate
                        b_bilirubin b_cholesterol b_triglyceride b_urinalysis v_acuteHepatitis v_chronicHepatitis
                        v_immune h_bloodFilmExam h_hemoglobin h_wcbCount h_hematocrit h_prothrombTime h_otherC
                        i_pregnancyTest i_heterophile i_rubella i_prenatal i_repeatPrenatal i_prenatalHepatitisB
                        i_vdrl i_otherC m_cervicalVaginal m_sputum m_throat m_urine m_stoolCulture m_otherSwabs
                        """);
            }
            case FORM_2007, FORM_2010 -> {
                add(fields, Kind.CHECKBOX, """
                        b_glucose b_glucose_random b_glucose_fasting b_hba1c b_tsh b_creatinine b_uricAcid
                        b_sodium b_potassium b_chloride b_ck b_alt b_alkPhosphatase b_bilirubin b_albumin
                        b_lipidAssessment b_vitaminB12 b_ferritin b_acRatioUrine b_urinalysis b_neonatalBilirubin
                        b_therapeuticDrugMonitoring h_cbc h_prothrombinTime i_pregnancyTest i_mononucleosisScreen
                        i_rubella i_prenatal i_repeatPrenatalAntibodies m_cervical m_vaginal m_vaginalRectal
                        m_chlamydia m_gc m_sputum m_throat m_wound m_urine m_stoolCulture m_stoolOvaParasites
                        m_otherSwabsPus m_blank v_acuteHepatitis v_chronicHepatitis v_immuneStatus
                        v_immune_HepatitisA v_immune_HepatitisB v_immune_HepatitisC psa_free psa_total
                        fobt_nonCCC fobt_CCC
                        """);
                add(fields, Kind.TEXT, """
                        b_nameDrug1 b_nameDrug2 m_chlamydiaSource m_gcSource m_woundSource
                        m_otherSwabsSource m_blankText o_otherTests1 o_otherTests2 o_otherTests3
                        o_otherTests4 o_otherTests5 o_otherTests6 o_otherTests7 o_otherTests8 o_otherTests9
                        """);
                if (FORM_2007.equals(formClass)) fields.put("o_otherTests10", Kind.TEXT);
            }
            default -> throw new IllegalArgumentException("Unknown lab edition");
        }
        // Both projections recognize the edition's coverage boxes, but neither may default them.
        for (var coverage : LabCoverage.forEdition(formClass)) {
            for (String field : coverage.fields()) fields.put(field, Kind.CHECKBOX);
        }
        return Map.copyOf(fields);
    }

    private static void add(Map<String, Kind> fields, Kind kind, String names) {
        for (String name : names.split("\\s+")) fields.put(name, kind);
    }
}
