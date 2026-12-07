/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.cds.security;

import java.util.Map;
import java.util.Set;

/**
 * Maps every CDS {@code NewCategory} carrier {@code CategoryName} to the authoritative CARLOS
 * clinical read security object(s) required before reading its preserved source fields or
 * re-exporting it as a retained {@code NewCategory} occurrence.
 *
 * <p>Unknown, blank, or unclassified {@code NewCategory} carriers fail closed by requiring every
 * clinical category read privilege (including {@code _lab_sensitive}), so no arbitrary carrier can
 * act as an unprivileged side channel for clinical data.</p>
 *
 * @since 2026-12-06
 */
public final class CdsNewCategoryCarrierResolver {

    /**
     * Full set of clinical read security objects required when a {@code NewCategory} carrier is
     * unknown, absent, or unclassified.
     */
    public static final Set<String> ALL_CLINICAL_READ_OBJECTS = Set.of(
            "_demographic",
            "_rx",
            "_allergy",
            "_prevention",
            "_lab",
            "_lab_sensitive",
            "_edoc",
            "_eform",
            "_appointment",
            "_measurement",
            "_eChart",
            "_casemgmt.notes");

    private static final Set<String> LAB_OBJECTS = Set.of("_lab", "_lab_sensitive");
    private static final Set<String> RX_OBJECTS = Set.of("_rx");
    private static final Set<String> APPOINTMENT_OBJECTS = Set.of("_appointment");
    private static final Set<String> MEASUREMENT_OBJECTS = Set.of("_measurement");
    private static final Set<String> ALLERGY_OBJECTS = Set.of("_allergy");
    private static final Set<String> PREVENTION_OBJECTS = Set.of("_prevention");
    private static final Set<String> NOTE_HISTORY_OBJECTS = Set.of("_eChart", "_casemgmt.notes");
    private static final Set<String> DEMOGRAPHIC_OBJECTS = Set.of("_demographic");

    private static final Map<String, Set<String>> CARRIER_OBJECTS = Map.ofEntries(
            Map.entry("CARLOS.NativeLaboratory.v1", LAB_OBJECTS),
            Map.entry("CARLOS.ImportedLaboratoryReview.v1", LAB_OBJECTS),
            Map.entry("CARLOS.NativePrescription.v1", RX_OBJECTS),
            Map.entry("CARLOS.Medication.Source.v1", RX_OBJECTS),
            Map.entry("CARLOS.Medication.CurrentSource.v1", RX_OBJECTS),
            Map.entry("CARLOS.Appointment.Source.v1", APPOINTMENT_OBJECTS),
            Map.entry("CARLOS.Appointment.v1", APPOINTMENT_OBJECTS),
            Map.entry("CARLOS.NativeAppointment.v1", APPOINTMENT_OBJECTS),
            Map.entry("CARLOS.NativeObservation.v1", MEASUREMENT_OBJECTS),
            Map.entry("CARLOS.Measurement.v1", MEASUREMENT_OBJECTS),
            Map.entry("CARLOS.Allergy.Source.v1", ALLERGY_OBJECTS),
            Map.entry("CARLOS.Allergy.Reaction.v1", ALLERGY_OBJECTS),
            Map.entry("CARLOS.Allergy.Severity.v1", ALLERGY_OBJECTS),
            Map.entry("CARLOS.Allergy.Archived.v1", ALLERGY_OBJECTS),
            Map.entry("CARLOS.Prevention.Source.v1", PREVENTION_OBJECTS),
            Map.entry("CARLOS.NativeIssues.v1", NOTE_HISTORY_OBJECTS),
            Map.entry("CARLOS.NativeHistory.v1", NOTE_HISTORY_OBJECTS),
            Map.entry("CARLOS.History.Narrative.v1", NOTE_HISTORY_OBJECTS),
            Map.entry("CARLOS.PatientAlert.v1", NOTE_HISTORY_OBJECTS),
            Map.entry("CARLOS.NativeDemographic.v1", DEMOGRAPHIC_OBJECTS),
            Map.entry("CARLOS.Demographic.v1", DEMOGRAPHIC_OBJECTS),
            Map.entry("CARLOS.MergedChart.v1", DEMOGRAPHIC_OBJECTS),
            Map.entry("CARLOS.MergeLinks.v1", DEMOGRAPHIC_OBJECTS));

    private static final Set<String> CHART_DOMAIN_CARRIERS = Set.of(
            "CARLOS.NativeIssues.v1",
            "CARLOS.NativeHistory.v1",
            "CARLOS.History.Narrative.v1",
            "CARLOS.PatientAlert.v1");

    private CdsNewCategoryCarrierResolver() {
    }

    /**
     * Returns the CARLOS security objects whose read privilege (both role-level and patient-level)
     * is required to read or re-export a {@code NewCategory} unit with the given
     * {@code CategoryName}.
     *
     * <p>An unknown, null, or blank {@code CategoryName} returns {@link #ALL_CLINICAL_READ_OBJECTS}
     * (fail-closed).</p>
     *
     * @param categoryName String the carrier {@code CategoryName}; may be null
     * @return immutable set of required CARLOS security object names
     */
    public static Set<String> requiredReadObjects(String categoryName) {
        if (categoryName == null || categoryName.isBlank()) {
            return ALL_CLINICAL_READ_OBJECTS;
        }
        return CARRIER_OBJECTS.getOrDefault(categoryName.trim(), ALL_CLINICAL_READ_OBJECTS);
    }

    /**
     * Returns whether the given {@code CategoryName} requires sensitive laboratory read access
     * ({@code _lab} + {@code _lab_sensitive}). Unknown/blank carriers return {@code true}.
     *
     * @param categoryName String the carrier {@code CategoryName}; may be null
     * @return boolean true when sensitive laboratory access is required
     */
    public static boolean requiresSensitiveLaboratoryRead(String categoryName) {
        return requiredReadObjects(categoryName).contains("_lab_sensitive");
    }

    /**
     * Returns whether the given {@code CategoryName} represents a case-management note/history
     * carrier (or an unknown carrier) requiring chart program-domain checks.
     *
     * @param categoryName String the carrier {@code CategoryName}; may be null
     * @return boolean true when chart program-domain authorization applies
     */
    public static boolean requiresChartProgramDomain(String categoryName) {
        if (categoryName == null || categoryName.isBlank()) {
            return true;
        }
        String trimmed = categoryName.trim();
        return CHART_DOMAIN_CARRIERS.contains(trimmed) || !CARRIER_OBJECTS.containsKey(trimmed);
    }

    /**
     * Returns whether a stored CDS source XPath points to a {@code NewCategory/CategoryName} field.
     *
     * @param path String absolute CDS source XPath
     * @return boolean true when the path targets a {@code NewCategory} {@code CategoryName}
     */
    public static boolean isCategoryNamePath(String path) {
        if (path == null || !path.startsWith("/") || path.contains("//")) {
            return false;
        }
        int last = path.lastIndexOf('/');
        String field = path.substring(last + 1);
        if (!field.equals("CategoryName") && !field.equals("CategoryName[1]")) {
            return false;
        }
        int start = path.lastIndexOf('/', last - 1) + 1;
        String category = "NewCategory";
        if (!path.regionMatches(start, category, 0, category.length())) {
            return false;
        }
        int suffix = start + category.length();
        if (suffix == last) {
            return true;
        }
        if (suffix + 2 >= last || path.charAt(suffix) != '[' || path.charAt(last - 1) != ']') {
            return false;
        }
        for (int i = suffix + 1; i < last - 1; i++) {
            if (path.charAt(i) < '0' || path.charAt(i) > '9') {
                return false;
            }
        }
        return true;
    }

    /**
     * Extracts the owning {@code NewCategory} occurrence prefix from a field's {@code source_path}
     * (for example, {@code /OmdCds[1]/PatientRecord[1]/NewCategory[2]/ResidualInfo[1]/Content[1]}
     * yields {@code /OmdCds[1]/PatientRecord[1]/NewCategory[2]}), or {@code null} if not a
     * {@code NewCategory} path.
     *
     * @param path String stored source XPath
     * @return String occurrence prefix, or null if not parseable
     */
    public static String newCategoryOccurrencePrefix(String path) {
        if (path == null || !path.startsWith("/")) {
            return null;
        }
        int idx = path.indexOf("/NewCategory");
        if (idx < 0) {
            return null;
        }
        int after = idx + "/NewCategory".length();
        if (after == path.length()) {
            return path;
        }
        if (path.charAt(after) == '/') {
            return path.substring(0, after);
        }
        if (path.charAt(after) == '[') {
            int close = path.indexOf(']', after + 1);
            if (close < 0) {
                return null;
            }
            if (close + 1 == path.length() || path.charAt(close + 1) == '/') {
                return path.substring(0, close + 1);
            }
        }
        return null;
    }
}
