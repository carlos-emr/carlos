/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dhdr.dto;

import java.util.List;

/**
 * One dosage instruction of a dispense. The pharmacy's own wording is kept beside the structured
 * dose and frequency because the two can disagree, and the page shows both.
 *
 * @param dose                   String the dose with its unit, or {@code null}
 * @param doseLimit              DoseLimit which limit {@code dose} is when DHDR sent only one end of a
 *                               range, or {@code null} when it is the dose itself
 * @param maximumDose            String the most to take in a period, such as "8 tablet / 1 day", or {@code null}
 * @param frequency              DhdrFrequency the structured frequency, or {@code null}
 * @param asNeeded               boolean whether DHDR marks the instruction "as needed"
 * @param route                  String the route of administration, or {@code null}
 * @param text                   String the pharmacy's wording of the instruction, or {@code null}
 * @param additionalInstructions List&lt;String&gt; instructions DHDR sends beside that wording
 * @param patientInstruction     String the instruction meant for the patient, or {@code null}
 * @since 2026-12-08
 */
public record DhdrDosage(
        String dose,
        DoseLimit doseLimit,
        String maximumDose,
        DhdrFrequency frequency,
        boolean asNeeded,
        String route,
        String text,
        List<String> additionalInstructions,
        String patientInstruction) {

    /** The end of a dose range that was sent without the other. */
    public enum DoseLimit {
        /** Only the high end: any dose up to this one. */
        UP_TO,
        /** Only the low end: this dose or more. */
        AT_LEAST
    }

    /** Copies the list so the value stays immutable. */
    public DhdrDosage {
        additionalInstructions = additionalInstructions == null ? List.of() : List.copyOf(additionalInstructions);
    }

    /**
     * An instruction with no more than a plain dose, a frequency and its wording.
     *
     * @param dose      String the dose with its unit, or {@code null}
     * @param frequency DhdrFrequency the structured frequency, or {@code null}
     * @param text      String the pharmacy's wording of the instruction, or {@code null}
     */
    public DhdrDosage(String dose, DhdrFrequency frequency, String text) {
        this(dose, null, null, frequency, false, null, text, List.of(), null);
    }
}
