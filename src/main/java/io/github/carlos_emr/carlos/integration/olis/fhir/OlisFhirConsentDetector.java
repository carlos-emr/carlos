/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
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
package io.github.carlos_emr.carlos.integration.olis.fhir;

import io.github.carlos_emr.carlos.integration.pcoi.PcoiConsentCodes;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.hl7.fhir.r4.model.BooleanType;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.Coding;
import org.hl7.fhir.r4.model.Extension;
import org.hl7.fhir.r4.model.OperationOutcome;
import org.hl7.fhir.r4.model.Resource;
import org.hl7.fhir.r4.model.ServiceRequest;

/**
 * Inspects OLIS FHIR R4 {@link Bundle} and {@link OperationOutcome} resources for Ontario Health
 * consent-block indicators ({@code 320} Test Request Level Block, {@code 920} Patient Level Block,
 * and {@code ServiceRequest} test-request-level-block boolean extensions) and returns canonical
 * Ontario Health clinician notices without leaking PHI.
 *
 * @since 2026-12-20
 */
public class OlisFhirConsentDetector {

    /**
     * Aggregated consent-block inspection result.
     *
     * @param blocked320    boolean {@code true} if test-request-level block ({@code 320} or
     *                      {@code ServiceRequest} block extension) was detected
     * @param blocked920    boolean {@code true} if patient-level block ({@code 920}) was detected
     * @param warningCodes  List&lt;String&gt; distinct non-PHI warning codes observed
     * @param notices       List&lt;String&gt; canonical Ontario Health clinician notices
     */
    public record ConsentDetectionResult(
            boolean blocked320,
            boolean blocked920,
            List<String> warningCodes,
            List<String> notices) {

        /** Empty detection result when no consent blocks or warnings are present. */
        public static final ConsentDetectionResult NONE =
                new ConsentDetectionResult(false, false, List.of(), List.of());

        /** Defensive copies. */
        public ConsentDetectionResult {
            warningCodes = warningCodes == null ? List.of() : List.copyOf(warningCodes);
            notices = notices == null ? List.of() : List.copyOf(notices);
        }

        /**
         * Returns {@code true} when either a {@code 320} or {@code 920} consent block was detected.
         *
         * @return boolean {@code true} if any consent block applies
         */
        public boolean hasConsentBlock() {
            return blocked320 || blocked920;
        }

        /**
         * Returns the primary consent block code ({@code "920"} takes precedence over {@code "320"}).
         *
         * @return String {@code "920"}, {@code "320"}, or {@code null}
         */
        public String primaryBlockCode() {
            if (blocked920) {
                return PcoiConsentCodes.OLIS_PATIENT_BLOCK_CODE;
            }
            if (blocked320) {
                return PcoiConsentCodes.OLIS_TEST_REQUEST_BLOCK_CODE;
            }
            return null;
        }

        /**
         * Merges two detection results across paginated pages or bisected date windows.
         *
         * @param other ConsentDetectionResult other result to merge
         * @return ConsentDetectionResult combined result
         */
        public ConsentDetectionResult merge(ConsentDetectionResult other) {
            if (other == null) {
                return this;
            }
            boolean merged320 = this.blocked320 || other.blocked320;
            boolean merged920 = this.blocked920 || other.blocked920;
            Set<String> codes = new LinkedHashSet<>(this.warningCodes);
            codes.addAll(other.warningCodes);
            List<String> mergedNotices = buildCanonicalNotices(merged320, merged920);
            return new ConsentDetectionResult(merged320, merged920, new ArrayList<>(codes), mergedNotices);
        }
    }

    /**
     * Inspects a FHIR R4 {@link Bundle} for {@link OperationOutcome} consent warnings ({@code 320}
     * and {@code 920}) and {@link ServiceRequest} test-request-level block extensions.
     *
     * @param bundle Bundle parsed OLIS FHIR R4 searchset bundle (nullable)
     * @return ConsentDetectionResult detected consent blocks and canonical clinician notices
     */
    public ConsentDetectionResult inspectBundle(Bundle bundle) {
        if (bundle == null || !bundle.hasEntry()) {
            return ConsentDetectionResult.NONE;
        }
        boolean found320 = false;
        boolean found920 = false;
        Set<String> warningCodes = new LinkedHashSet<>();

        for (Bundle.BundleEntryComponent entry : bundle.getEntry()) {
            if (entry == null || !entry.hasResource()) {
                continue;
            }
            Resource resource = entry.getResource();
            if (resource instanceof OperationOutcome outcome) {
                ConsentDetectionResult sub = inspectOperationOutcome(outcome);
                found320 = found320 || sub.blocked320();
                found920 = found920 || sub.blocked920();
                warningCodes.addAll(sub.warningCodes());
            } else if (resource instanceof ServiceRequest serviceRequest) {
                if (hasTestRequestLevelBlockExtension(serviceRequest)) {
                    found320 = true;
                    warningCodes.add(PcoiConsentCodes.OLIS_TEST_REQUEST_BLOCK_CODE);
                }
            }
        }
        return new ConsentDetectionResult(
                found320,
                found920,
                new ArrayList<>(warningCodes),
                buildCanonicalNotices(found320, found920));
    }

    /**
     * Inspects a standalone FHIR R4 {@link OperationOutcome} for OLIS consent codes {@code 320}
     * and {@code 920}.
     *
     * @param outcome OperationOutcome parsed outcome (nullable)
     * @return ConsentDetectionResult detected consent blocks and canonical notices
     */
    public ConsentDetectionResult inspectOperationOutcome(OperationOutcome outcome) {
        if (outcome == null || !outcome.hasIssue()) {
            return ConsentDetectionResult.NONE;
        }
        boolean found320 = false;
        boolean found920 = false;
        Set<String> warningCodes = new LinkedHashSet<>();

        for (OperationOutcome.OperationOutcomeIssueComponent issue : outcome.getIssue()) {
            if (issue == null) {
                continue;
            }
            if (issue.hasDetails()) {
                for (Coding coding : issue.getDetails().getCoding()) {
                    if (coding != null && coding.hasCode()) {
                        String code = coding.getCode().trim();
                        if (PcoiConsentCodes.OLIS_TEST_REQUEST_BLOCK_CODE.equals(code)) {
                            found320 = true;
                            warningCodes.add(code);
                        } else if (PcoiConsentCodes.OLIS_PATIENT_BLOCK_CODE.equals(code)) {
                            found920 = true;
                            warningCodes.add(code);
                        } else if (isSafeCodeToken(code)) {
                            warningCodes.add(code);
                        }
                    }
                }
                if (issue.getDetails().hasText()) {
                    String text = issue.getDetails().getText();
                    if (containsExactCodeToken(text, PcoiConsentCodes.OLIS_TEST_REQUEST_BLOCK_CODE)) {
                        found320 = true;
                        warningCodes.add(PcoiConsentCodes.OLIS_TEST_REQUEST_BLOCK_CODE);
                    }
                    if (containsExactCodeToken(text, PcoiConsentCodes.OLIS_PATIENT_BLOCK_CODE)) {
                        found920 = true;
                        warningCodes.add(PcoiConsentCodes.OLIS_PATIENT_BLOCK_CODE);
                    }
                }
            }
            if (issue.hasDiagnostics()) {
                String diag = issue.getDiagnostics();
                if (containsExactCodeToken(diag, PcoiConsentCodes.OLIS_TEST_REQUEST_BLOCK_CODE)) {
                    found320 = true;
                    warningCodes.add(PcoiConsentCodes.OLIS_TEST_REQUEST_BLOCK_CODE);
                }
                if (containsExactCodeToken(diag, PcoiConsentCodes.OLIS_PATIENT_BLOCK_CODE)) {
                    found920 = true;
                    warningCodes.add(PcoiConsentCodes.OLIS_PATIENT_BLOCK_CODE);
                }
            }
        }
        return new ConsentDetectionResult(
                found320,
                found920,
                new ArrayList<>(warningCodes),
                buildCanonicalNotices(found320, found920));
    }

    private static boolean hasTestRequestLevelBlockExtension(ServiceRequest serviceRequest) {
        if (!serviceRequest.hasExtension()) {
            return false;
        }
        for (Extension ext : serviceRequest.getExtension()) {
            if (ext == null || ext.getUrl() == null) {
                continue;
            }
            String lowerUrl = ext.getUrl().toLowerCase(Locale.ROOT);
            if ((lowerUrl.contains("test-request-level-block")
                    || lowerUrl.contains("consent-block")
                    || lowerUrl.contains("consentblock")
                    || lowerUrl.contains("ext-blocked"))
                    && ext.getValue() instanceof BooleanType boolVal
                    && Boolean.TRUE.equals(boolVal.getValue())) {
                return true;
            }
        }
        return false;
    }

    private static List<String> buildCanonicalNotices(boolean blocked320, boolean blocked920) {
        List<String> notices = new ArrayList<>();
        if (blocked920) {
            notices.add(PcoiConsentCodes.OLIS_BLOCK_920_NOTICE);
        }
        if (blocked320) {
            notices.add(PcoiConsentCodes.OLIS_BLOCK_320_NOTICE);
        }
        return List.copyOf(notices);
    }

    private static boolean containsExactCodeToken(String text, String code) {
        if (text == null || text.isEmpty()) {
            return false;
        }
        int idx = text.indexOf(code);
        while (idx >= 0) {
            boolean leftOk = idx == 0 || !Character.isLetterOrDigit(text.charAt(idx - 1));
            int after = idx + code.length();
            boolean rightOk = after == text.length() || !Character.isLetterOrDigit(text.charAt(after));
            if (leftOk && rightOk) {
                return true;
            }
            idx = text.indexOf(code, idx + 1);
        }
        return false;
    }

    private static boolean isSafeCodeToken(String code) {
        if (code == null || code.isEmpty() || code.length() > 32) {
            return false;
        }
        for (int i = 0; i < code.length(); i++) {
            char ch = code.charAt(i);
            if (!(Character.isLetterOrDigit(ch) || ch == '-' || ch == '_' || ch == '.')) {
                return false;
            }
        }
        return true;
    }
}
