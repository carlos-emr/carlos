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
package io.github.carlos_emr.carlos.integration.hrm.ingest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.carlos.hospitalReportManager.HRMReport;
import io.github.carlos_emr.carlos.integration.hrm.ingest.HrmSchemaValidationException.Reason;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link HrmSchemaValidator} verifying OntarioMD HRM 1.1.2 XSD validation,
 * 9-character CNO {@code DeliverToUserID}, large Base64 binary attachments under JDK 25
 * limits, and strict XXE / DOCTYPE rejection.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@Tag("hrm")
@DisplayName("HRM 1.1.2 XML Schema Validator")
class HrmSchemaValidatorUnitTest {

    private final HrmSchemaValidator validator = new HrmSchemaValidator();

    @Test
    void shouldValidateAndUnmarshal_whenValidEightDigitCnoDeliverToUserIdProvided() throws Exception {
        byte[] xml = buildTextReportXml("N12345678", "FAKE-CLINICAL-TEXT").getBytes(StandardCharsets.UTF_8);

        HRMReport report = validator.validateAndUnmarshal(xml, 25 * 1024 * 1024, "FAKE-report.xml");

        assertThat(report).isNotNull();
        assertThat(report.getDeliverToUserId()).isEqualTo("N12345678");
        assertThat(report.getSendingFacilityId()).isEqualTo("FAKE");
        assertThat(report.getSendingFacilityReportNo()).isEqualTo("FAKE-RPT-100");
        assertThat(report.getFirstReportTextContent()).isEqualTo("FAKE-CLINICAL-TEXT");
    }

    @Test
    void shouldValidateMultiMegabyteBase64BinaryAttachment_underJdk25Limits() throws Exception {
        // 2.5 MiB binary payload (~3.33 MiB Base64) verifying JDK 25 XML size limits do not reject valid PDFs.
        byte[] syntheticPdfBytes = new byte[2_500_000];
        syntheticPdfBytes[0] = '%';
        syntheticPdfBytes[1] = 'P';
        syntheticPdfBytes[2] = 'D';
        syntheticPdfBytes[3] = 'F';
        String base64 = Base64.getEncoder().encodeToString(syntheticPdfBytes);
        byte[] xml = buildBinaryReportXml("D123456", base64).getBytes(StandardCharsets.UTF_8);

        assertThatCode(() -> validator.validate(xml)).doesNotThrowAnyException();
        HRMReport report = validator.validateAndUnmarshal(xml, 25 * 1024 * 1024, null);
        assertThat(report.isBinary()).isTrue();
        assertThat(report.getBinaryContent()).hasSize(syntheticPdfBytes.length);
    }

    @Test
    void shouldRejectSchemaViolation_whenDeliverToUserIdExceedsNineCharacters() {
        byte[] invalidXml = buildTextReportXml("N123456789", "FAKE-TEXT").getBytes(StandardCharsets.UTF_8);

        assertThatThrownBy(() -> validator.validate(invalidXml))
                .isInstanceOf(HrmSchemaValidationException.class)
                .extracting("reason").isEqualTo(Reason.SCHEMA_VIOLATION);
    }

    @Test
    void shouldRejectXxeAndDoctypePayloads_failClosed() {
        String xxePayload = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<!DOCTYPE OmdCds [<!ENTITY xxe SYSTEM \"file:///etc/passwd\">]>\n"
                + "<OmdCds xmlns=\"cds\"><PatientRecord>&xxe;</PatientRecord></OmdCds>";

        assertThatThrownBy(() -> validator.validate(xxePayload.getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(HrmSchemaValidationException.class)
                .extracting("reason").isEqualTo(Reason.XXE_OR_DOCTYPE_REJECTED);
    }

    @Test
    void shouldRejectInvalidPayloads_whenEmptyOversizedOrMalformed() {
        assertThatThrownBy(() -> validator.validate(new byte[0]))
                .isInstanceOf(HrmSchemaValidationException.class)
                .extracting("reason").isEqualTo(Reason.EMPTY_XML);

        byte[] xml = buildTextReportXml("D12345", "FAKE-TEXT").getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> validator.validate(xml, 64))
                .isInstanceOf(HrmSchemaValidationException.class)
                .extracting("reason").isEqualTo(Reason.PAYLOAD_TOO_LARGE);

        assertThatThrownBy(() -> validator.validate("<OmdCds><unclosed".getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(HrmSchemaValidationException.class)
                .extracting("reason").isIn(Reason.MALFORMED_XML, Reason.SCHEMA_VIOLATION);
    }

    private static String buildTextReportXml(String deliverToUserId, String textContent) {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<OmdCds xmlns=\"cds\" xmlns:cdsd=\"cds_dt\">\n"
                + "  <PatientRecord>\n"
                + "    <Demographics>\n"
                + "      <Names>\n"
                + "        <cdsd:LegalName namePurpose=\"L\">\n"
                + "          <cdsd:FirstName><cdsd:Part>FAKE-Pat</cdsd:Part><cdsd:PartType>GIV</cdsd:PartType></cdsd:FirstName>\n"
                + "          <cdsd:LastName><cdsd:Part>FAKE-Sample</cdsd:Part><cdsd:PartType>FAMC</cdsd:PartType></cdsd:LastName>\n"
                + "        </cdsd:LegalName>\n"
                + "      </Names>\n"
                + "      <DateOfBirth><cdsd:FullDate>1985-06-15</cdsd:FullDate></DateOfBirth>\n"
                + "      <HealthCard><cdsd:Number>9999999999</cdsd:Number><cdsd:Version>AB</cdsd:Version><cdsd:ProvinceCode>CA-ON</cdsd:ProvinceCode></HealthCard>\n"
                + "      <Gender>F</Gender>\n"
                + "      <UniqueVendorIdSequence>1</UniqueVendorIdSequence>\n"
                + "      <PersonStatusCode>A</PersonStatusCode>\n"
                + "    </Demographics>\n"
                + "    <ReportsReceived>\n"
                + "      <Media>Download</Media>\n"
                + "      <Format>Text</Format>\n"
                + "      <FileExtensionAndVersion>.txt</FileExtensionAndVersion>\n"
                + "      <Content><cdsd:TextContent>" + textContent + "</cdsd:TextContent></Content>\n"
                + "      <Class>Medical Records Report</Class>\n"
                + "      <SubClass>Discharge Summary</SubClass>\n"
                + "      <EventDateTime><cdsd:FullDate>2026-12-01</cdsd:FullDate></EventDateTime>\n"
                + "      <ReceivedDateTime><cdsd:FullDate>2026-12-02</cdsd:FullDate></ReceivedDateTime>\n"
                + "      <SendingFacility>FAKE</SendingFacility>\n"
                + "      <SendingFacilityReportNumber>FAKE-RPT-100</SendingFacilityReportNumber>\n"
                + "      <ResultStatus>S</ResultStatus>\n"
                + "    </ReportsReceived>\n"
                + "    <TransactionInformation>\n"
                + "      <MessageUniqueID>FAKE-MSG-100</MessageUniqueID>\n"
                + "      <DeliverToUserID>" + deliverToUserId + "</DeliverToUserID>\n"
                + "      <Provider><cdsd:FirstName>FAKE-Clin</cdsd:FirstName><cdsd:LastName>FAKE-Provider</cdsd:LastName></Provider>\n"
                + "    </TransactionInformation>\n"
                + "  </PatientRecord>\n"
                + "</OmdCds>\n";
    }

    private static String buildBinaryReportXml(String deliverToUserId, String base64Media) {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<OmdCds xmlns=\"cds\" xmlns:cdsd=\"cds_dt\">\n"
                + "  <PatientRecord>\n"
                + "    <Demographics>\n"
                + "      <Names>\n"
                + "        <cdsd:LegalName namePurpose=\"L\">\n"
                + "          <cdsd:FirstName><cdsd:Part>FAKE-Bin</cdsd:Part><cdsd:PartType>GIV</cdsd:PartType></cdsd:FirstName>\n"
                + "          <cdsd:LastName><cdsd:Part>FAKE-Patient</cdsd:Part><cdsd:PartType>FAMC</cdsd:PartType></cdsd:LastName>\n"
                + "        </cdsd:LegalName>\n"
                + "      </Names>\n"
                + "      <DateOfBirth><cdsd:FullDate>1980-01-01</cdsd:FullDate></DateOfBirth>\n"
                + "      <HealthCard><cdsd:Number>8888888888</cdsd:Number><cdsd:Version>CD</cdsd:Version><cdsd:ProvinceCode>CA-ON</cdsd:ProvinceCode></HealthCard>\n"
                + "      <Gender>M</Gender>\n"
                + "      <UniqueVendorIdSequence>1</UniqueVendorIdSequence>\n"
                + "      <PersonStatusCode>A</PersonStatusCode>\n"
                + "    </Demographics>\n"
                + "    <ReportsReceived>\n"
                + "      <Media>Download</Media>\n"
                + "      <Format>Binary</Format>\n"
                + "      <FileExtensionAndVersion>.pdf</FileExtensionAndVersion>\n"
                + "      <Content><cdsd:Media>" + base64Media + "</cdsd:Media></Content>\n"
                + "      <Class>Diagnostic Imaging Report</Class>\n"
                + "      <SubClass>CT</SubClass>\n"
                + "      <EventDateTime><cdsd:FullDate>2026-12-01</cdsd:FullDate></EventDateTime>\n"
                + "      <ReceivedDateTime><cdsd:FullDate>2026-12-02</cdsd:FullDate></ReceivedDateTime>\n"
                + "      <SendingFacility>FAKE</SendingFacility>\n"
                + "      <SendingFacilityReportNumber>FAKE-BIN-200</SendingFacilityReportNumber>\n"
                + "      <ResultStatus>S</ResultStatus>\n"
                + "    </ReportsReceived>\n"
                + "    <TransactionInformation>\n"
                + "      <MessageUniqueID>FAKE-MSG-200</MessageUniqueID>\n"
                + "      <DeliverToUserID>" + deliverToUserId + "</DeliverToUserID>\n"
                + "      <Provider><cdsd:FirstName>FAKE-Clin</cdsd:FirstName><cdsd:LastName>FAKE-Doc</cdsd:LastName></Provider>\n"
                + "    </TransactionInformation>\n"
                + "  </PatientRecord>\n"
                + "  </OmdCds>\n";
    }
}
