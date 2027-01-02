/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.cdsimport.service;

import static org.assertj.core.api.Assertions.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeExtensionContract;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

@Tag("unit")
class CdsHistoryResidualReaderUnitTest {
    @TempDir Path directory;
    private final CdsFieldParser fields = new CdsFieldParser();

    private CdsRecordDto parsed(String category, String residual) throws Exception {
        String fixture;
        try (var input =
                getClass().getResourceAsStream("/demographic/cds-import-all-categories.xml")) {
            fixture = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
        int start = fixture.indexOf("<" + category + ">"),
                end = fixture.indexOf("</" + category + ">") + category.length() + 3;
        String xml =
                fixture.substring(0, start)
                        + "<"
                        + category
                        + ">"
                        + residual
                        + "</"
                        + category
                        + ">"
                        + fixture.substring(end);
        Path root = Files.createTempDirectory(directory, "history-");
        var records = new ArrayList<CdsRecordDto>();
        new CdsXmlParser()
                .parse(
                        Files.writeString(root.resolve("patient.xml"), xml),
                        root.resolve("parsed"),
                        CdsInputLimitsDto.defaults(),
                        () -> false,
                        records::add);
        return records.stream().filter(r -> r.section().equals(category)).findFirst().orElseThrow();
    }

    private static String element(String name, String type, String content) {
        return "<cdsd:DataElement><cdsd:Name>"
                + name
                + "</cdsd:Name><cdsd:DataType>"
                + type
                + "</cdsd:DataType><cdsd:Content>"
                + content
                + "</cdsd:Content></cdsd:DataElement>";
    }

    @Test
    void shouldRecognizeScreenings_onlyForCompletePastHealthStringMarkers() throws Exception {
        var reader = new CdsHistoryResidualReader(fields);
        String marker = CdsNativeExtensionContract.PREVENTION_SOURCE_CONTEXT;
        String valid = "<ResidualInfo>" + element(marker, "string", "{}") + "</ResidualInfo>";
        assertThat(reader.read(parsed("PastHealth", valid)).screening()).isTrue();
        assertThat(reader.read(parsed("ProblemList", valid)).screening()).isFalse();
        for (String other : List.of(
                element("Other.Vendor.Prevention", "string", "{}"),
                element(marker, "boolean", "true"),
                element(marker, "unrecognized", "{}"),
                element(marker + ".Other".repeat(20), "string", "{}"))) {
            var history = parsed("PastHealth", "<ResidualInfo>" + other + "</ResidualInfo>");
            assertThat(reader.read(history).screening()).isFalse();
        }
        var incomplete = CdsClinicalFixture.record(directory, "PastHealth", java.util.Map.of(
                "ResidualInfo/DataElement/Name", marker,
                "ResidualInfo/DataElement/DataType", "string"));
        assertThat(reader.read(incomplete).screening()).isFalse();
    }

    @Test
    void shouldPreserveExplicitArchivedAndActiveStates_forAllSixCppCategories() throws Exception {
        for (String category :
                List.of(
                        "PersonalHistory",
                        "FamilyHistory",
                        "PastHealth",
                        "ProblemList",
                        "RiskFactors",
                        "AlertsAndSpecialNeeds"))
            for (String value : List.of("true", "1", "false", "0")) {
                var record =
                        parsed(
                                category,
                                "<ResidualInfo>"
                                        + element(
                                                CdsNativeExtensionContract.HISTORY_ARCHIVED,
                                                "boolean",
                                                value)
                                        + "</ResidualInfo>");
                assertThat(new CdsHistoryResidualReader(fields).read(record).archived())
                        .isEqualTo(value.equals("true") || value.equals("1"));
            }
    }

    @Test
    void shouldRestoreTheExactPersonalNarrative_fromItsSchemaPermittedResidualCarrier()
            throws Exception {
        var record =
                parsed(
                        "PersonalHistory",
                        "<ResidualInfo>"
                                + element(
                                        CdsNativeExtensionContract.HISTORY_PERSONAL_NARRATIVE,
                                        "string",
                                        "Exact café 😀 &amp; clinical history")
                                + "</ResidualInfo>");
        var result = new CdsHistoryResidualReader(fields).read(record);
        assertThat(fields.readLogicalText(record, result.personalNarrative(), 1000))
                .isEqualTo("Exact café 😀 & clinical history");
    }

    @Test
    void shouldRefuseMalformedOrDuplicateKnownArchiveMarkers_insteadOfReactivatingTheRecord()
            throws Exception {
        var valid = element(CdsNativeExtensionContract.HISTORY_ARCHIVED, "boolean", "true");
        for (String content :
                List.of(
                        valid + valid,
                        element(CdsNativeExtensionContract.HISTORY_ARCHIVED, "string", "true"),
                        element(CdsNativeExtensionContract.HISTORY_ARCHIVED, "boolean", "yes"))) {
            var record = parsed("FamilyHistory", "<ResidualInfo>" + content + "</ResidualInfo>");
            assertThatThrownBy(() -> new CdsHistoryResidualReader(fields).read(record))
                    .hasMessageContaining("CDS_HISTORY_NATIVE_STATE_REQUIRES_REVIEW");
        }
    }

    @Test
    void shouldRejectAPersonalNarrativeCarrier_inAnotherHistoryCategory() throws Exception {
        var record =
                parsed(
                        "FamilyHistory",
                        "<ResidualInfo>"
                                + element(
                                        CdsNativeExtensionContract.HISTORY_PERSONAL_NARRATIVE,
                                        "string",
                                        "Personal text")
                                + "</ResidualInfo>");
        assertThatThrownBy(() -> new CdsHistoryResidualReader(fields).read(record))
                .hasMessageContaining("CDS_HISTORY_NATIVE_STATE_REQUIRES_REVIEW");
    }

    @Test
    void shouldRestoreANarrative_fromTheEncodedCarrierInEveryCppCategory() throws Exception {
        for (String category :
                List.of(
                        "PersonalHistory",
                        "FamilyHistory",
                        "PastHealth",
                        "ProblemList",
                        "RiskFactors")) {
            var record =
                    parsed(
                            category,
                            "<ResidualInfo>"
                                    + element(
                                            CdsNativeExtensionContract.HISTORY_NARRATIVE,
                                            "string",
                                            "Long native narrative café 😀")
                                    + "</ResidualInfo>");
            var result = new CdsHistoryResidualReader(fields).read(record);
            assertThat(fields.readLogicalText(record, result.narrative(), 1000))
                    .isEqualTo("Long native narrative café 😀");
            assertThat(result.personalNarrative()).isNull();
        }
    }

    @Test
    void shouldRestoreThePersonalNarrativeFromItsCarrier_andNeverFromItsPlainTextCopy()
            throws Exception {
        // A CARLOS export writes PersonalHistory's narrative twice: exactly in the encoded
        // carrier, and whitespace collapsed in CARLOS.History.NarrativeText.v1 for other EMRs.
        String narrative = "FAKE lives alone.\n  Walks   daily";
        var record =
                parsed(
                        "PersonalHistory",
                        "<ResidualInfo>"
                                + element(
                                        CdsNativeExtensionContract.HISTORY_NARRATIVE,
                                        "string",
                                        CdsNativeExtensionContract.encodeNarrative(narrative))
                                + element(
                                        CdsNativeExtensionContract.HISTORY_NARRATIVE_TEXT,
                                        "string",
                                        "FAKE lives alone. Walks daily Start Date: 2010")
                                + "</ResidualInfo>");
        var result = new CdsHistoryResidualReader(fields).read(record);
        assertThat(
                        CdsNativeExtensionContract.decodeNarrative(
                                fields.readLogicalText(record, result.narrative(), 1000)))
                .isEqualTo(narrative);
        assertThat(result.personalNarrative()).isNull();
        // The copy alone is not a narrative carrier: the importer files no second value from it.
        var copyOnly =
                parsed(
                        "PersonalHistory",
                        "<ResidualInfo>"
                                + element(
                                        CdsNativeExtensionContract.HISTORY_NARRATIVE_TEXT,
                                        "string",
                                        "FAKE plain copy")
                                + "</ResidualInfo>");
        var ignored = new CdsHistoryResidualReader(fields).read(copyOnly);
        assertThat(ignored.narrative()).isNull();
        assertThat(ignored.personalNarrative()).isNull();
    }

    private CdsRecordDto alertRecord(byte[] document) throws Exception {
        Path root = Files.createTempDirectory(directory, "alert-");
        var records = new ArrayList<CdsRecordDto>();
        new CdsXmlParser()
                .parse(
                        Files.write(root.resolve("patient.xml"), document),
                        root.resolve("parsed"),
                        CdsInputLimitsDto.defaults(),
                        () -> false,
                        records::add);
        return records.stream()
                .filter(r -> r.section().equals("AlertsAndSpecialNeeds"))
                .findFirst()
                .orElseThrow();
    }

    private CdsFieldDto alertDescription(CdsRecordDto record) throws Exception {
        CdsFieldDto[] found = {null};
        fields.forEachField(
                record,
                field -> {
                    if (CdsFieldParser.unindexed(field.path()).equals("AlertDescription"))
                        found[0] = field;
                });
        return found[0];
    }

    private CdsHistoryPersister persister() {
        return new CdsHistoryPersister(
                fields,
                null,
                null,
                null,
                null,
                org.mockito.Mockito.mock(
                        io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO.class),
                org.mockito.Mockito.mock(
                        io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementIssueDAO.class),
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.casemgmt.dao.IssueDAO.class),
                org.mockito.Mockito.mock(
                        io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteExtDAO.class));
    }

    @Test
    void shouldRestoreTheExactAlert_fromTheDocumentTheExporterWrites() throws Exception {
        // A bell, a vertical tab, a lone surrogate and U+FFFF: none can stand in an XML
        // document. The exporter shows each as U+FFFD in AlertDescription and carries the
        // stored text in CARLOS.PatientAlert.v1; the importer must file the stored text.
        String stored = "Latex\u0007 allergy;\u000b needs  interpreter \ud83d \uffff\r\nline two";
        var record =
                alertRecord(
                        io.github.carlos_emr.carlos.demographic.cdsexport.service
                                .CdsExportPatientAlertFixture.document(stored));
        var state = new CdsHistoryResidualReader(fields).read(record);
        var element = alertDescription(record);
        assertThat(state.alert()).isNotNull();
        assertThat(fields.readLogicalText(record, element, 1000))
                .isEqualTo(CdsNativeExtensionContract.xmlElementText(stored))
                .isNotEqualTo(stored);
        var notices = new ArrayList<CdsClinicalDiagnosticDto>();

        String restored =
                persister().carriedAlert(record, state.alert(), element, 262144, notices::add);

        assertThat(restored).isEqualTo(stored);
        assertThat(notices).isEmpty();
    }

    @Test
    void shouldWriteNoCarrier_whenTheElementHoldsTheAlertExactly() throws Exception {
        var record =
                alertRecord(
                        io.github.carlos_emr.carlos.demographic.cdsexport.service
                                .CdsExportPatientAlertFixture.document("Needs interpreter"));
        assertThat(new CdsHistoryResidualReader(fields).read(record).alert()).isNull();
        assertThat(fields.readLogicalText(record, alertDescription(record), 1000))
                .isEqualTo("Needs interpreter");
    }

    @Test
    void shouldReportAndNeverUseACarrier_thatItsElementDoesNotProve() throws Exception {
        // The carrier says one thing and AlertDescription another: nothing is guessed.
        var record =
                parsed(
                        "AlertsAndSpecialNeeds",
                        "<ResidualInfo>"
                                + element(
                                        CdsNativeExtensionContract.PATIENT_ALERT,
                                        "string",
                                        "{\"version\":1,\"alert\":\"Penicillin\\u0007\"}")
                                + "</ResidualInfo><AlertDescription>Latex\uFFFD</AlertDescription>");
        var state = new CdsHistoryResidualReader(fields).read(record);
        var notices = new ArrayList<CdsClinicalDiagnosticDto>();

        String restored =
                persister()
                        .carriedAlert(
                                record, state.alert(), alertDescription(record), 262144, notices::add);

        assertThat(restored).isNull();
        assertThat(notices)
                .extracting(CdsClinicalDiagnosticDto::code)
                .containsExactly("CDS_PATIENT_ALERT_CARRIER_NOT_APPLIED");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
        "{\"version\":2,\"alert\":\"x\"}",
        "{\"version\":1,\"alert\":\"other\",\"alert\":\"x\"}"
    })
    void shouldKeepTheStandardAlertAndReportARejectedCarrier(String carrier) throws Exception {
        var malformed =
                parsed(
                        "AlertsAndSpecialNeeds",
                        "<ResidualInfo>"
                                + element(
                                        CdsNativeExtensionContract.PATIENT_ALERT,
                                        "string",
                                        carrier)
                                + "</ResidualInfo><AlertDescription>x</AlertDescription>");
        var notices = new ArrayList<CdsClinicalDiagnosticDto>();
        assertThat(
                        persister()
                                .carriedAlert(
                                        malformed,
                                        new CdsHistoryResidualReader(fields).read(malformed).alert(),
                                        alertDescription(malformed),
                                        262144,
                                        notices::add))
                .isNull();
        assertThat(notices).extracting(CdsClinicalDiagnosticDto::code)
                .containsExactly("CDS_PATIENT_ALERT_CARRIER_NOT_APPLIED");
        assertThat(fields.readLogicalText(malformed, alertDescription(malformed), 1000)).isEqualTo("x");
    }

    @Test
    void shouldRejectAnAlertCarrier_inAnotherHistoryCategory() throws Exception {
        var record =
                parsed(
                        "PersonalHistory",
                        "<ResidualInfo>"
                                + element(
                                        CdsNativeExtensionContract.PATIENT_ALERT,
                                        "string",
                                        "{\"version\":1,\"alert\":\"x\"}")
                                + "</ResidualInfo>");
        assertThatThrownBy(() -> new CdsHistoryResidualReader(fields).read(record))
                .hasMessageContaining("CDS_HISTORY_NATIVE_STATE_REQUIRES_REVIEW");
    }

    @Test
    void shouldEncodeNarrativeWhitespace_soTokenNormalizationCannotChangeIt() {
        String text = "Line one\n\tLine  two\r\n \"quoted\" café 😀 ";
        String encoded = CdsNativeExtensionContract.encodeNarrative(text);
        assertThat(encoded).doesNotContain(" ", "\n", "\r", "\t");
        assertThat(CdsNativeExtensionContract.decodeNarrative(encoded)).isEqualTo(text);
        for (String malformed : List.of("", "plain text", "\"a\"\"b\"", "{\"a\":1}", "\"open", "42"))
            assertThatThrownBy(() -> CdsNativeExtensionContract.decodeNarrative(malformed))
                    .hasMessage("CDS_HISTORY_NARRATIVE_ENCODING_INVALID");
    }

    @Test
    void shouldKeepUnmarkedHistoricalImportsCompatible_andLeaveUnrelatedLargeResidualTextStreamed()
            throws Exception {
        var record =
                parsed(
                        "PersonalHistory",
                        "<ResidualInfo>"
                                + element("Foreign.Vendor.Value", "string", "x".repeat(1_000_000))
                                + "</ResidualInfo>");
        var state = new CdsHistoryResidualReader(fields).read(record);
        assertThat(state.archived()).isFalse();
        assertThat(state.personalNarrative()).isNull();
        assertThat(Files.size(record.valuesFile())).isGreaterThan(1_000_000);
    }

    @Test
    void shouldPreserveOldSealedJsonBytes_whenTheOptionalArchiveFlagIsAbsentOrFalse()
            throws Exception {
        var dto =
                new CdsHistoryNativeDto(
                        "Original", "FamHistory", null, null, null, null, null, List.of());
        var json = new ObjectMapper();
        String encoded = json.writeValueAsString(dto);
        assertThat(json.readTree(encoded).has("archived")).isFalse();
        assertThat(json.readValue(encoded, CdsHistoryNativeDto.class).archived()).isFalse();
        var archived =
                new CdsHistoryNativeDto(
                        "Original", "FamHistory", null, null, null, null, null, List.of(), true);
        assertThat(
                        json.readValue(json.writeValueAsString(archived), CdsHistoryNativeDto.class)
                                .archived())
                .isTrue();
    }

    @Test
    void shouldHonorAuditedEffectiveArchiveCorrections_withoutChangingTheOriginalSpool()
            throws Exception {
        var record =
                parsed(
                        "FamilyHistory",
                        "<ResidualInfo>"
                                + element(
                                        CdsNativeExtensionContract.HISTORY_ARCHIVED,
                                        "boolean",
                                        "true")
                                + "</ResidualInfo>");
        var corrected =
                CdsClinicalFixture.corrected(record, "ResidualInfo/DataElement/Content", "false");
        assertThat(new CdsHistoryResidualReader(fields).read(record).archived()).isTrue();
        assertThat(new CdsHistoryResidualReader(fields).read(corrected).archived()).isFalse();
    }
}
