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
package io.github.carlos_emr.carlos.cleanroom.track2;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ca.uhn.fhir.context.FhirContext;
import ca.uhn.hl7v2.DefaultHapiContext;
import ca.uhn.hl7v2.model.v251.message.QBP_Q11;
import io.github.carlos_emr.carlos.integration.fhir.utils.FhirJsonCompatibility;
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayConfig;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdReturnDestination;
import io.github.carlos_emr.carlos.report.data.QueryByExampleSqlValidator;
import io.github.carlos_emr.carlos.report.data.QueryByExampleValidationException;
import java.util.Properties;
import org.hl7.fhir.r4.model.DiagnosticReport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Pure black-box characterization tests for Track 2 Batch 10a verifying pre-existing
 * CARLOS EMR platform prerequisites and public OLIS gateway / FHIR R4 / HL7 v2.5.1 /
 * QBE governance contracts.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@DisplayName("Track 2 Batch 10a — OLIS Platform & Gateway Prerequisites")
class Batch10aCharacterizationTest {

    @Test
    void shouldExposeOlisResumeDestination_inOneIdReturnDestination() {
        assertThat(OneIdReturnDestination.OLIS_RESUME.getApplicationPath()).isEqualTo("/olis/resume");
    }

    @Test
    void shouldEnforceFourMiBHardCeiling_inOneAccessGatewayConfig() {
        assertThat(OneAccessGatewayConfig.HARD_MAX_RESPONSE_BYTES).isEqualTo(4 * 1024 * 1024);
    }

    @Test
    void shouldEncodeFhirR4DiagnosticReport_viaFhirJsonCompatibility() {
        FhirContext r4 = FhirContext.forR4();
        DiagnosticReport report = new DiagnosticReport();
        report.setId("FAKE-DR-001");
        report.setStatus(DiagnosticReport.DiagnosticReportStatus.FINAL);
        String json = FhirJsonCompatibility.encode(r4, report);
        assertThat(json).contains("DiagnosticReport").contains("FAKE-DR-001");
    }

    @Test
    void shouldInstantiateHapiHl7v251QueryMessage_offlineWithoutNetwork() throws Exception {
        try (DefaultHapiContext ctx = new DefaultHapiContext()) {
            ctx.getParserConfiguration().setValidating(false);
            QBP_Q11 qbp = new QBP_Q11();
            qbp.initQuickstart("QBP", "Z01", "P");
            String encoded = ctx.getPipeParser().encode(qbp);
            assertThat(encoded).contains("QBP^Z01").contains("|2.5.1");
        }
    }

    @Test
    void shouldRejectSecuritySensitiveTables_inQueryByExampleSqlValidator() {
        assertThatThrownBy(() -> QueryByExampleSqlValidator.validate(
                "SELECT * FROM oneid_browser_grant", new Properties()))
                .isInstanceOf(QueryByExampleValidationException.class);
    }
}
