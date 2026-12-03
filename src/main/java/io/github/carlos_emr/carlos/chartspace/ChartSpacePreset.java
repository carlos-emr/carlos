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
package io.github.carlos_emr.carlos.chartspace;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The built-in ChartSpace layouts a clinic or a provider can choose (#4349). The {@link #id()} is
 * what is stored, so it must never change once released; the label comes from
 * {@code chartspace.layout.<id>} in the resource bundles.
 *
 * @since 2026-11-30
 */
public enum ChartSpacePreset {

    /**
     * The legacy eChart's arrangement: the four history boxes above the notes; Family Doctor,
     * Preventions, Ticklers, Messenger, Documents, Labs, HRM, Measurements, Consultations, Forms and
     * eForms on the left; Disease Registry, Family History, Allergies, Medications, Other Meds, Risk
     * Factors, the issue lists, Decision Support Alerts and the Health Care Team on the right. The
     * default for a clinic that has chosen nothing.
     */
    FAMILY_PRACTICE("familyPractice",
            List.of("socialHistory", "medicalHistory", "concerns", "reminders"),
            List.of("familyDoctor", "preventions", "ticklers", "messenger", "documents", "labs", "hrm", "measurements",
                    "consultations", "forms", "eforms"),
            List.of("diseaseRegistry", "familyHistory", "allergies", "medications", "otherMeds", "riskFactors",
                    "unresolvedIssues", "resolvedIssues", "dsAlerts", "careTeam"),
            Map.of()),

    /**
     * Eye care, a first draft from the clinical feedback on #4064 and #4342: one sidebar instead of
     * two, the eye-relevant history above the notes, and the boxes not relevant to an eye visit in
     * "More boxes". The eye-specific
     * blocks (Ocular Medications, Ocular History, IOP) are added here as they are built.
     */
    EYE_CARE("eyeCare",
            List.of("medicalHistory", "concerns", "familyHistory", "reminders"),
            List.of(),
            List.of("allergies", "medications", "labs", "documents", "consultations", "measurements", "forms",
                    "eforms", "ticklers", "preventions", "socialHistory", "otherMeds", "riskFactors", "familyDoctor",
                    "messenger", "hrm", "diseaseRegistry", "unresolvedIssues", "resolvedIssues", "dsAlerts", "careTeam"),
            Map.ofEntries(Map.entry("preventions", ChartSpaceBoxMode.TUCK), Map.entry("socialHistory", ChartSpaceBoxMode.TUCK),
                    Map.entry("otherMeds", ChartSpaceBoxMode.TUCK), Map.entry("riskFactors", ChartSpaceBoxMode.TUCK),
                    Map.entry("familyDoctor", ChartSpaceBoxMode.TUCK), Map.entry("messenger", ChartSpaceBoxMode.TUCK),
                    Map.entry("hrm", ChartSpaceBoxMode.TUCK), Map.entry("diseaseRegistry", ChartSpaceBoxMode.TUCK),
                    Map.entry("unresolvedIssues", ChartSpaceBoxMode.TUCK), Map.entry("resolvedIssues", ChartSpaceBoxMode.TUCK),
                    Map.entry("dsAlerts", ChartSpaceBoxMode.TUCK), Map.entry("careTeam", ChartSpaceBoxMode.TUCK)));

    /** The layout used when neither the provider nor the clinic has chosen one. */
    public static final ChartSpacePreset DEFAULT = FAMILY_PRACTICE;

    private final String id;
    private final ChartSpaceLayout layout;

    ChartSpacePreset(String id, List<String> top, List<String> left, List<String> right,
                     Map<String, ChartSpaceBoxMode> modes) {
        this.id = id;
        this.layout = ChartSpaceLayout.preset(id, top, left, right, modes);
    }

    /** @return the stored id, also the suffix of the label key */
    public String id() {
        return id;
    }

    public ChartSpaceLayout layout() {
        return layout;
    }

    /** @return the resource bundle key of the preset's name */
    public String labelKey() {
        return "chartspace.layout." + id;
    }

    /**
     * @param id a stored or submitted id, compared exactly (surrounding blanks ignored)
     * @return the preset, or empty for {@code null}, blank or unknown
     */
    public static Optional<ChartSpacePreset> fromId(String id) {
        if (id == null) {
            return Optional.empty();
        }
        String trimmed = id.trim();
        return Arrays.stream(values()).filter(preset -> preset.id.equals(trimmed)).findFirst();
    }
}
