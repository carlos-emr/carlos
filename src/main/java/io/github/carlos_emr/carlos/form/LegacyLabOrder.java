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

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.Month;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;

/**
 * Safe draft, preset, birth-date, sex-marker, and payment-conflict helper for the three original
 * Ontario lab requisition JSPs ({@code LabReq}, {@code LabReq07}, {@code LabReq10}).
 * A stored order always wins over launch parameters.
 *
 * @since 2026-12-24
 */
public final class LegacyLabOrder {
    private static final String FORM_2007 = "LabReq07";
    private static final String FORM_2010 = "LabReq10";
    private static final String FEMALE_MARKER = "female";

    public static final String BIRTH_DATE_WARNING =
            "The saved birth date fields on this requisition conflict or are invalid. Verify the original before ordering.";

    /** Editable control kinds permitted for lab preset projection. */
    public enum ControlKind {
        TEXT,
        TEXTAREA,
        CHECKBOX
    }

    private final Properties values;
    private final List<String> warnings = new ArrayList<>();
    private final String coverageConflict;

    /**
     * Takes a detached view of the session draft or stored record before interpreting checkbox
     * values. A preset may initialize a fresh requisition only, never a pregnancy handoff or a
     * previously saved order.
     *
     * @param formClass  String the lab requisition edition ({@code LabReq}, {@code LabReq07}, or {@code LabReq10})
     * @param source     int the saved record ID ({@code 0} for a new requisition)
     * @param original   Properties the loaded record or session draft
     * @param handoff    boolean {@code true} if launched from a prenatal session handoff
     * @param draftFound boolean {@code true} if the handoff draft was present in session
     * @param preset     String optional {@code labType} preset name
     * @param dao        FrmLabReqPreSetDao DAO for active lab presets
     */
    public LegacyLabOrder(String formClass, int source, Properties original, boolean handoff, boolean draftFound,
                          String preset, FrmLabReqPreSetDao dao) {
        values = (Properties) original.clone();
        if (source != 0) {
            coverageConflict = LabCoverage.warning(formClass, values::getProperty).orElse(null);
            reviewSavedOrder(formClass);
            return;
        }
        coverageConflict = null;
        var controls = controls(formClass);
        if (handoff) {
            reviewHandoff(formClass, draftFound, preset, controls);
        } else {
            applyPreset(dao, preset, controls);
        }
    }

    private void reviewSavedOrder(String formClass) {
        if (coverageConflict != null) warnings.add(coverageConflict);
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

    private void reviewHandoff(String formClass, boolean draftFound, String preset, Map<String, ControlKind> controls) {
        LabCoverage.reviewDraft(formClass, values, warnings);
        if (!draftFound) warnings.add("The prenatal order could not be loaded. Select the required tests manually.");
        if (preset != null) warnings.add("A preset cannot replace tests from a prenatal order.");
        for (var field : controls.entrySet()) {
            String key = field.getKey();
            String value = values.getProperty(key);
            if (field.getValue() != ControlKind.CHECKBOX || value == null) continue;
            Boolean flag = LabCoverage.flag(value);
            if (flag == null) {
                warnings.add("The prenatal selection for " + key + " could not be read. Review it manually.");
            } else {
                setFlag(key, flag);
            }
        }
    }

    private void applyPreset(FrmLabReqPreSetDao dao, String preset, Map<String, ControlKind> controls) {
        if (preset == null) return;
        var choices = new TreeMap<String, Set<String>>();
        for (var row : dao.findActiveByLabType(preset)) {
            choices.computeIfAbsent(row.getPropertyName(), _ -> new TreeSet<>()).add(row.getPropertyValue());
        }
        if (choices.isEmpty()) {
            warnings.add("This lab preset has no active tests. Select the required tests manually.");
        }
        LabCoverage.reviewPreset(choices, controls.keySet(), warnings);
        choices.forEach((key, configured) -> applyChoice(key, configured, controls));
    }

    private void applyChoice(String key, Set<String> configured, Map<String, ControlKind> controls) {
        ControlKind kind = controls.get(key);
        String value = configured.iterator().next();
        if (kind == null) {
            warnings.add("This edition cannot apply the preset field " + key + ".");
        } else if (configured.size() != 1) {
            warnings.add("Conflicting defaults for " + label(key) + " (“" + String.join("” and “", configured)
                    + "”). No choice was made for this field.");
        } else if (kind == ControlKind.CHECKBOX && LabCoverage.flag(value) != null) {
            setFlag(key, LabCoverage.flag(value));
        } else if (kind == ControlKind.TEXTAREA || kind == ControlKind.TEXT && !value.contains("\n") && !value.contains("\r")) {
            values.setProperty(key, value);
        } else {
            warnings.add("Invalid default “" + value + "” for " + label(key) + ". This field was left unchanged.");
        }
    }

    private static String label(String key) {
        if (key.startsWith("o_otherTests")) return "additional test " + key.substring("o_otherTests".length());
        return "m_chlamydia".equals(key) ? "Chlamydia" : key;
    }

    /**
     * Returns the detached properties prepared for rendering the form.
     *
     * @return Properties form values
     */
    public Properties values() {
        return values;
    }

    /**
     * Returns all clinician review warnings for the opened requisition.
     *
     * @return List of warning messages
     */
    public List<String> warnings() {
        return List.copyOf(warnings);
    }

    /**
     * Returns whether the reopened requisition currently has a blocking payment-coverage conflict.
     *
     * @return boolean {@code true} if both payment options are checked or unreadable
     */
    public boolean hasCoverageConflict() {
        return coverageConflict != null;
    }

    /**
     * Returns the blocking payment-coverage conflict message if present.
     *
     * @return Optional conflict message
     */
    public Optional<String> coverageConflict() {
        return Optional.ofNullable(coverageConflict);
    }

    /**
     * Maps a chart sex code to the 2010 lab requisition checkbox name.
     * The 2010 report has only two boxes; an unrecognized chart code selects neither.
     *
     * @param sex String the demographic sex value
     * @return String {@code "female"}, {@code "male"}, or {@code null}
     */
    public static String sexMarker(String sex) {
        return switch (sex == null ? "" : sex.strip().toUpperCase(Locale.ROOT)) {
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

        SexReview(String message) {
            this.message = message;
        }

        public String message() {
            return message;
        }
    }

    /**
     * Compares only values from the same saved revision, never the current chart.
     *
     * @param sex    String stored sex code
     * @param male   String stored male marker value
     * @param female String stored female marker value
     * @return SexReview review status
     */
    public static SexReview reviewSex(String sex, String male, String female) {
        var m = male == null ? Boolean.FALSE : LabCoverage.flag(male);
        var f = female == null ? Boolean.FALSE : LabCoverage.flag(female);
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
     * Formats the chart birth date for a new requisition without rolling invalid {@code 00} parts
     * into a different calendar date.
     *
     * @param year  String chart year of birth
     * @param month String chart month of birth
     * @param day   String chart day of birth
     * @return String formatted as {@code yyyy/MM/dd}, or empty string when incomplete or invalid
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
     * Splits a stored birth date into year, month, and day parts for the hidden fields of the JSP.
     * Returns three empty strings when the date is missing or incomplete.
     *
     * @param birth String stored birth date (such as {@code 1980/05/01}), or {@code null}
     * @return String[] three-element array of year, month, day
     */
    public static String[] birthDateParts(String birth) {
        String date = birth == null ? "" : birth.strip();
        return date.matches("\\d{4}([/-])\\d{1,2}\\1\\d{1,2}") ? date.split("[/-]") : new String[] {"", "", ""};
    }

    /**
     * Projects a single revision's date fields for printing. Missing print components may come from
     * its own birth date, but a contradiction cannot be resolved automatically.
     *
     * @param birth String stored {@code birthDate}
     * @param year  String stored {@code patientBirthYear}
     * @param month String stored {@code patientBirthMth}
     * @param day   String stored {@code patientBirthDay}
     * @return Optional map of validated print fields, or empty when invalid or contradictory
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

    /**
     * Returns the editable clinical order controls permitted for presets on the given edition.
     * Excludes patient, practitioner, and payment-declaration defaults.
     *
     * @param formClass String the lab requisition edition
     * @return Map of control name to {@link ControlKind}
     */
    public static Map<String, ControlKind> controls(String formClass) {
        var fields = new HashMap<String, ControlKind>();
        fields.put("aci", ControlKind.TEXTAREA);
        switch (formClass) {
            case "LabReq" -> {
                fields.put("otherTest", ControlKind.TEXTAREA);
                add(fields, ControlKind.TEXT, "v_hepA v_hepB h_other i_other m_other");
                add(fields, ControlKind.CHECKBOX, """
                        b_glucose b_creatine b_uricAcid b_sodium b_potassium b_chloride b_ast b_alkPhosphate
                        b_bilirubin b_cholesterol b_triglyceride b_urinalysis v_acuteHepatitis v_chronicHepatitis
                        v_immune h_bloodFilmExam h_hemoglobin h_wcbCount h_hematocrit h_prothrombTime h_otherC
                        i_pregnancyTest i_heterophile i_rubella i_prenatal i_repeatPrenatal i_prenatalHepatitisB
                        i_vdrl i_otherC m_cervicalVaginal m_sputum m_throat m_urine m_stoolCulture m_otherSwabs
                        """);
            }
            case FORM_2007, FORM_2010 -> {
                add(fields, ControlKind.CHECKBOX, """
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
                add(fields, ControlKind.TEXT, """
                        b_nameDrug1 b_nameDrug2 m_chlamydiaSource m_gcSource m_woundSource
                        m_otherSwabsSource m_blankText o_otherTests1 o_otherTests2 o_otherTests3
                        o_otherTests4 o_otherTests5 o_otherTests6 o_otherTests7 o_otherTests8 o_otherTests9
                        """);
                if (FORM_2007.equals(formClass)) fields.put("o_otherTests10", ControlKind.TEXT);
            }
            default -> throw new IllegalArgumentException("Unknown lab edition");
        }
        // Recognize the edition's coverage boxes so preset review can distinguish supported vs unsupported editions.
        for (var coverage : LabCoverage.forEdition(formClass)) {
            for (String field : coverage.fields()) fields.put(field, ControlKind.CHECKBOX);
        }
        return Map.copyOf(fields);
    }

    private static void add(Map<String, ControlKind> fields, ControlKind kind, String names) {
        for (String name : names.split("\\s+")) {
            if (!name.isEmpty()) fields.put(name, kind);
        }
    }
}
