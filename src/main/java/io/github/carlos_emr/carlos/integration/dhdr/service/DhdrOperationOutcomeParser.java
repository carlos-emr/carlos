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
package io.github.carlos_emr.carlos.integration.dhdr.service;

import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrOutcomeIssue;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrFhirSystems;
import org.hl7.fhir.r4.model.CodeableConcept;
import org.hl7.fhir.r4.model.Coding;
import org.hl7.fhir.r4.model.OperationOutcome;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Reads the issues of an OperationOutcome DHDR returned and classifies each (DHDR09.01,
 * DHDR14.01).
 *
 * <p>An issue is a consent block when its type is {@code suppressed} or its details carry the
 * code {@code CONSENT_EXISTS}; it announces a temporary unblock when its details carry
 * {@code CONSENT_TEMP_UNBLOCK}; anything else is shown as returned. The description is read
 * from the details' text and from the diagnostics, because Ontario Health's examples put it in
 * one or the other.</p>
 *
 * @since 2026-12-08
 */
@Component
@Lazy
public class DhdrOperationOutcomeParser {

    /** The longest description kept from one issue. */
    static final int MAX_DESCRIPTION_LENGTH = 1_000;

    /** The most issues read from one outcome. */
    static final int MAX_ISSUES = 50;

    /**
     * @param outcome OperationOutcome the outcome, or {@code null}
     * @return List&lt;DhdrOutcomeIssue&gt; its issues, in the order returned
     */
    public List<DhdrOutcomeIssue> parse(OperationOutcome outcome) {
        List<DhdrOutcomeIssue> issues = new ArrayList<>();
        if (outcome == null) {
            return issues;
        }
        for (OperationOutcome.OperationOutcomeIssueComponent issue : outcome.getIssue()) {
            if (issues.size() >= MAX_ISSUES) {
                break;
            }
            // The raw text of each code is read, not the enumeration: a code outside FHIR's own
            // list must still be shown.
            String severity = clean(issue.getSeverityElement().getValueAsString());
            String code = clean(issue.getCodeElement().getValueAsString());
            String detailCode = detailCode(issue.getDetails());
            issues.add(new DhdrOutcomeIssue(
                    classify(code, issue.getDetails()), severity, code, detailCode, description(issue)));
        }
        return issues;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private static DhdrOutcomeIssue.Kind classify(String code, CodeableConcept details) {
        boolean unblock = false;
        if (details != null) {
            for (Coding coding : details.getCoding()) {
                String detail = clean(coding.getCode());
                if (DhdrFhirSystems.CONSENT_EXISTS.equalsIgnoreCase(detail)) {
                    return DhdrOutcomeIssue.Kind.CONSENT_BLOCK;
                }
                if (DhdrFhirSystems.CONSENT_TEMP_UNBLOCK.equalsIgnoreCase(detail)) {
                    unblock = true;
                }
            }
        }
        if (unblock) {
            return DhdrOutcomeIssue.Kind.TEMPORARY_UNBLOCK;
        }
        return DhdrFhirSystems.ISSUE_SUPPRESSED.equalsIgnoreCase(code)
                ? DhdrOutcomeIssue.Kind.CONSENT_BLOCK
                : DhdrOutcomeIssue.Kind.OTHER;
    }

    private static String detailCode(CodeableConcept details) {
        if (details == null) {
            return null;
        }
        for (Coding coding : details.getCoding()) {
            String code = clean(coding.getCode());
            if (code != null) {
                return cut(code, 64);
            }
        }
        return null;
    }

    private static String description(OperationOutcome.OperationOutcomeIssueComponent issue) {
        CodeableConcept details = issue.getDetails();
        String text = details == null ? null : clean(details.getText());
        String diagnostics = clean(issue.getDiagnostics());
        String description;
        if (text != null && diagnostics != null && !text.equals(diagnostics)) {
            description = text + " (" + diagnostics + ")";
        } else if (text != null) {
            description = text;
        } else if (diagnostics != null) {
            description = diagnostics;
        } else {
            description = null;
            if (details != null) {
                for (Coding coding : details.getCoding()) {
                    String display = clean(coding.getDisplay());
                    if (display != null) {
                        description = display;
                        break;
                    }
                }
            }
        }
        return description == null ? null : cut(description, MAX_DESCRIPTION_LENGTH);
    }

    private static String clean(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.replaceAll("\\p{Cntrl}+", " ").trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String cut(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }
}
