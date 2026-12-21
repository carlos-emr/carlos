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
package io.github.carlos_emr.carlos.integration.dhdr.support;

import java.util.Locale;
import java.util.Optional;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * The patient's gender between the EMR's one-letter codes and FHIR's administrative gender.
 *
 * @since 2026-12-08
 */
public final class DhdrGenders {

    /** FHIR administrative gender: male. */
    public static final String MALE = "male";
    /** FHIR administrative gender: female. */
    public static final String FEMALE = "female";
    /** FHIR administrative gender: other. */
    public static final String OTHER = "other";
    /** FHIR administrative gender: unknown. */
    public static final String UNKNOWN = "unknown";

    private DhdrGenders() {
    }

    /**
     * Maps the EMR's gender code to FHIR's: male, female, {@code other} for intersex, transgender
     * or other, and {@code unknown} for undisclosed and for any other code the record holds. The
     * patient record's gender is free text and older data holds codes this release does not
     * know; such a patient has a gender on record, so it is not reported as missing.
     *
     * @param emrSex String the patient record's gender code, or {@code null}
     * @return String the FHIR code, or {@code null} when the record holds no gender at all
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public static String fhirCode(String emrSex) {
        if (emrSex == null || emrSex.isBlank()) {
            return null;
        }
        return switch (emrSex.trim().toUpperCase(Locale.ROOT)) {
            case "M" -> MALE;
            case "F" -> FEMALE;
            case "X", "O", "T" -> OTHER;
            default -> UNKNOWN;
        };
    }

    /**
     * The gender a search sends: only male or female, the two values an Ontario health card
     * carries. Any other value is left out of the search.
     *
     * @param fhirCode String a FHIR gender code, or {@code null}
     * @return Optional&lt;String&gt; the value to send, or empty
     */
    public static Optional<String> searchValue(String fhirCode) {
        return MALE.equals(fhirCode) || FEMALE.equals(fhirCode) ? Optional.of(fhirCode) : Optional.empty();
    }

    /**
     * Compares the EMR's gender with the one DHDR returned (DHDR03.02). They match only when both
     * are male or both are female; any other pair with a value on both sides is shown as a
     * mismatch, so the user looks at it.
     *
     * @param emrFhirCode  String the EMR's gender as a FHIR code
     * @param dhdrFhirCode String the gender DHDR returned
     * @return boolean whether the two are the same male or female value
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public static boolean matches(String emrFhirCode, String dhdrFhirCode) {
        if (emrFhirCode == null || dhdrFhirCode == null) {
            return false;
        }
        String dhdr = dhdrFhirCode.trim().toLowerCase(Locale.ROOT);
        return (MALE.equals(emrFhirCode) || FEMALE.equals(emrFhirCode)) && emrFhirCode.equals(dhdr);
    }
}
