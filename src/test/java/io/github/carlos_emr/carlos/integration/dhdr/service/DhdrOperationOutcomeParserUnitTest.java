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
import org.hl7.fhir.r4.model.CodeableConcept;
import org.hl7.fhir.r4.model.OperationOutcome;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The classification and wording of the issues an OperationOutcome carries (DHDR09.01,
 * DHDR14.01).
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
class DhdrOperationOutcomeParserUnitTest {

    private final DhdrOperationOutcomeParser parser = new DhdrOperationOutcomeParser();

    private static OperationOutcome.OperationOutcomeIssueComponent issue(
            OperationOutcome.IssueSeverity severity, OperationOutcome.IssueType type) {
        OperationOutcome.OperationOutcomeIssueComponent issue = new OperationOutcome.OperationOutcomeIssueComponent();
        issue.setSeverity(severity);
        issue.setCode(type);
        return issue;
    }

    @Test
    @DisplayName("should classify a consent block by its type or its detail code")
    void shouldClassifyConsentBlock_byTypeOrDetail() {
        OperationOutcome outcome = new OperationOutcome();
        outcome.addIssue(issue(OperationOutcome.IssueSeverity.ERROR, OperationOutcome.IssueType.SUPPRESSED));
        OperationOutcome.OperationOutcomeIssueComponent byDetail =
                issue(OperationOutcome.IssueSeverity.WARNING, OperationOutcome.IssueType.PROCESSING);
        byDetail.setDetails(new CodeableConcept().addCoding(
                new org.hl7.fhir.r4.model.Coding().setCode("consent_exists")));
        outcome.addIssue(byDetail);

        List<DhdrOutcomeIssue> issues = parser.parse(outcome);

        assertThat(issues).extracting(DhdrOutcomeIssue::kind)
                .containsExactly(DhdrOutcomeIssue.Kind.CONSENT_BLOCK, DhdrOutcomeIssue.Kind.CONSENT_BLOCK);
        assertThat(issues.get(1).detailCode()).isEqualTo("consent_exists");
    }

    @Test
    @DisplayName("should combine the details' text and the diagnostics, and fall back to the coding's display")
    void shouldDescribeIssue_fromEverySource() {
        OperationOutcome outcome = new OperationOutcome();
        OperationOutcome.OperationOutcomeIssueComponent both =
                issue(OperationOutcome.IssueSeverity.INFORMATION, OperationOutcome.IssueType.INFORMATIONAL);
        both.setDetails(new CodeableConcept().setText("FAKE text").addCoding(
                new org.hl7.fhir.r4.model.Coding().setCode("CONSENT_TEMP_UNBLOCK")));
        both.setDiagnostics("FAKE diagnostics");
        outcome.addIssue(both);
        OperationOutcome.OperationOutcomeIssueComponent display =
                issue(OperationOutcome.IssueSeverity.WARNING, OperationOutcome.IssueType.PROCESSING);
        display.setDetails(new CodeableConcept().addCoding(
                new org.hl7.fhir.r4.model.Coding().setCode("W9").setDisplay("FAKE display")));
        outcome.addIssue(display);

        List<DhdrOutcomeIssue> issues = parser.parse(outcome);

        assertThat(issues.get(0).kind()).isEqualTo(DhdrOutcomeIssue.Kind.TEMPORARY_UNBLOCK);
        assertThat(issues.get(0).description()).isEqualTo("FAKE text (FAKE diagnostics)");
        assertThat(issues.get(0).severity()).isEqualTo("information");
        assertThat(issues.get(0).isError()).isFalse();
        assertThat(issues.get(1).description()).isEqualTo("FAKE display");
        assertThat(issues.get(1).kind()).isEqualTo(DhdrOutcomeIssue.Kind.OTHER);
    }

    @Test
    @DisplayName("should read no more than the issue limit and nothing from no outcome")
    void shouldBoundIssues_toLimit() {
        OperationOutcome outcome = new OperationOutcome();
        for (int i = 0; i < DhdrOperationOutcomeParser.MAX_ISSUES + 5; i++) {
            outcome.addIssue(issue(OperationOutcome.IssueSeverity.FATAL, OperationOutcome.IssueType.EXCEPTION));
        }

        List<DhdrOutcomeIssue> issues = parser.parse(outcome);

        assertThat(issues).hasSize(DhdrOperationOutcomeParser.MAX_ISSUES);
        assertThat(issues.get(0).isError()).isTrue();
        assertThat(parser.parse(null)).isEmpty();
    }
}
