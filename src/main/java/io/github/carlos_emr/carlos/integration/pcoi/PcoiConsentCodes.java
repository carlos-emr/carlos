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
package io.github.carlos_emr.carlos.integration.pcoi;

import java.util.Optional;

/**
 * Shared Ontario Health PCOI and OLIS consent directive warning codes, canonical clinician notices,
 * and structured override enumerations.
 *
 * @since 2026-12-20
 */
public final class PcoiConsentCodes {

    /** OLIS FHIR OperationOutcome warning code for a Test Request Level Consent Block. */
    public static final String OLIS_TEST_REQUEST_BLOCK_CODE = "320";

    /** OLIS FHIR OperationOutcome warning code for a Patient Level Consent Block. */
    public static final String OLIS_PATIENT_BLOCK_CODE = "920";

    /** Canonical Ontario Health clinician notice for OLIS warning code {@code 320}. */
    public static final String OLIS_BLOCK_320_NOTICE =
            "Warning: Some or all of the requested laboratory information was not returned due to a "
                    + "patient consent directive. If appropriate, the query may be resubmitted with an override.";

    /** Canonical Ontario Health clinician notice for OLIS warning code {@code 920}. */
    public static final String OLIS_BLOCK_920_NOTICE =
            "Warning: At the time the query was submitted to OLIS, a patient-level block consent "
                    + "directive was in effect.";

    /** Canonical OLIS FHIR DiagnosticReport profile URL used as CMS consent target. */
    public static final String OLIS_CONSENT_TARGET =
            "http://ehealthontario.ca/StructureDefinition/ca-on-lab-profile-DiagnosticReport";

    /** PCOI viewlet utility return code indicating clinician cancellation. */
    public static final String VIEWLET_CANCELLED_CODE = "PCOI_CONSENT_CANCELLED";

    private PcoiConsentCodes() {
    }

    /** Clinician decision at a consent block prompt. */
    public enum Decision {
        CONTINUE,
        REFUSE,
        CANCEL;

        /**
         * Parses an exact decision code.
         *
         * @param code String candidate code
         * @return Optional&lt;Decision&gt; matching decision or empty
         */
        public static Optional<Decision> fromCode(String code) {
            return parseEnum(Decision.class, code);
        }
    }

    /** PHIPA legal basis recorded for a temporary consent block override. */
    public enum ConsentBasis {
        PATIENT_EXPRESS,
        SDM_EXPRESS,
        EMERGENCY;

        /**
         * Parses an exact consent basis code.
         *
         * @param code String candidate code
         * @return Optional&lt;ConsentBasis&gt; matching basis or empty
         */
        public static Optional<ConsentBasis> fromCode(String code) {
            return parseEnum(ConsentBasis.class, code);
        }
    }

    /** Category of provincial consent block encountered. */
    public enum BlockType {
        TEST_REQUEST_320,
        PATIENT_920,
        HL7_BLOCKED;

        /**
         * Parses an exact block type code or canonical numeric OLIS code ({@code 320}, {@code 920}).
         *
         * @param code String candidate code
         * @return Optional&lt;BlockType&gt; matching block type or empty
         */
        public static Optional<BlockType> fromCode(String code) {
            if (code == null) {
                return Optional.empty();
            }
            String trimmed = code.trim();
            if (OLIS_PATIENT_BLOCK_CODE.equals(trimmed)) {
                return Optional.of(PATIENT_920);
            }
            if (OLIS_TEST_REQUEST_BLOCK_CODE.equals(trimmed)) {
                return Optional.of(TEST_REQUEST_320);
            }
            return parseEnum(BlockType.class, trimmed);
        }
    }

    private static <E extends Enum<E>> Optional<E> parseEnum(Class<E> type, String code) {
        if (code == null) {
            return Optional.empty();
        }
        String trimmed = code.trim();
        for (E value : type.getEnumConstants()) {
            if (value.name().equals(trimmed)) {
                return Optional.of(value);
            }
        }
        return Optional.empty();
    }
}
