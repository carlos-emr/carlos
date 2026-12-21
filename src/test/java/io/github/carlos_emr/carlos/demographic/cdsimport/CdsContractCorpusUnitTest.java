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
package io.github.carlos_emr.carlos.demographic.cdsimport;

import io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeExtensionContract;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsInputLimitsDto;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsRecordDto;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsTemporalDto.Precision;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsClinicalNormalizationService;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsFieldParser;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsXmlParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.*;

/** Shared real-wire corpus for schema, native installed CLI and authenticated browser verification. */
@Tag("unit")
class CdsContractCorpusUnitTest {
    @TempDir Path temporary;

    @Test
    void shouldSelectTheNativeNameColumn_fromTheRecordedDinAndUnicodeName() throws Exception {
        var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        var input = mapper.createObjectNode();
        input.putArray("diagnostics");
        var type = io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsMedicationDto.class;
        assertThat(mapper.treeToValue(input, type).usesCustomNameColumn()).isTrue();
        input.put("name", "𐐀".repeat(120));
        assertThat(mapper.treeToValue(input, type).usesCustomNameColumn()).isTrue();
        input.put("name", "𐐀".repeat(121));
        assertThat(mapper.treeToValue(input, type).usesCustomNameColumn()).isFalse();
        input.put("name", "Recorded product");
        input.put("din", "01234567");
        assertThat(mapper.treeToValue(input, type).usesCustomNameColumn()).isFalse();
    }

    @Test
    void shouldReadTheExactPatientAlert_withEscapedWhitespace() {
        String carrier = "{\"alert\":\"Review\\u0020medication\",\"version\":1}";
        assertThat(CdsNativeExtensionContract.decodePatientAlert(carrier))
                .isEqualTo("Review medication");
    }

    @Test
    void shouldDistinguishAbsentValues_whenDecodingEmptyClinicalText() {
        assertThatThrownBy(() -> CdsNativeExtensionContract.encodeNarrative(null))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("CDS_HISTORY_NARRATIVE_ENCODING_INVALID");
        assertThat(CdsNativeExtensionContract.decodeNarrative(CdsNativeExtensionContract.encodeNarrative(""))).isEmpty();
        assertThat(CdsNativeExtensionContract.ArchiveRegimen.displayedName(null, 50)).isNull();
        assertThat(CdsNativeExtensionContract.ArchiveRegimen.matchesElement(null, null, 50)).isTrue();
        assertThat(CdsNativeExtensionContract.ArchiveRegimen.matchesElement(null, "recorded name", 50)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(ints = {0xd800, 0xdc00})
    void shouldRefuseAnUnpairedSurrogate_whenRestoringExactChartText(int codeUnit) {
        String original = "Recorded " + (char) codeUnit;
        assertThat(CdsNativeExtensionContract.isElementTextOf("Recorded \ufffd", original)).isFalse();
        assertThat(CdsNativeExtensionContract.isElementTextOf("Recorded 𐐀", "Recorded 𐐀")).isTrue();
    }

    @Test
    void shouldWithholdAStandardConcentration_whenTheRecordedDenominatorIsZero() {
        assertThat(CdsNativeExtensionContract.ArchiveStrength.from("5 mg/0 mL", "Liquid")).isNull();
        assertThat(CdsNativeExtensionContract.ArchiveStrength.from("5 mg/5 mL", "Liquid"))
                .isEqualTo(new CdsNativeExtensionContract.ArchiveStrength("5/5", "mg/mL"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
        " ", "\t", "\r", "\n", "{", "null", "[]", "{}",
        "{\"version\":2,\"alert\":\"x\"}",
        "{\"version\":\"1\",\"alert\":\"x\"}",
        "{\"version\":1,\"alert\":\"\"}",
        "{\"version\":1,\"alert\":17}",
        "{\"version\":1,\"alert\":\"x\",\"extra\":true}",
        "{\"version\":1,\"alert\":\"x\"}{}",
        "{\"version\":2,\"version\":1,\"alert\":\"x\"}",
        "{\"version\":1,\"alert\":\"first\",\"alert\":\"second\"}"
    })
    void shouldRejectUnreadablePatientAlertCarriers_withTheReviewCode(String carrier) {
        assertThatThrownBy(() -> CdsNativeExtensionContract.decodePatientAlert(carrier))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("CDS_PATIENT_ALERT_CARRIER_INVALID");
    }

    @Test
    void shouldSealEveryCategoryAndPreserveNativeInputs_whenCompleteWireCorpusIsParsed()
            throws Exception {
        Path source = temporary.resolve("source.xml");
        try (var input =
                getClass().getResourceAsStream("/demographic/cds-import-all-categories.xml")) {
            assertThat(input).isNotNull();
            Files.copy(input, source);
        }
        List<CdsRecordDto> records = new ArrayList<>();
        var parsed =
                new CdsXmlParser()
                        .parse(
                                source,
                                temporary.resolve("spool"),
                                CdsInputLimitsDto.defaults(),
                                () -> false,
                                records::add);
        assertThat(parsed.records()).isEqualTo(17);
        assertThat(records)
                .extracting(CdsRecordDto::section)
                .containsExactly(
                        "Demographics",
                        "PersonalHistory",
                        "FamilyHistory",
                        "PastHealth",
                        "ProblemList",
                        "RiskFactors",
                        "AllergiesAndAdverseReactions",
                        "MedicationsAndTreatments",
                        "Immunizations",
                        "LaboratoryResults",
                        "Appointments",
                        "ClinicalNotes",
                        "Reports",
                        "Reports",
                        "CareElements",
                        "AlertsAndSpecialNeeds",
                        "NewCategory");
        var fields = new CdsFieldParser();
        for (CdsRecordDto record : records) fields.verifyRecord(record);
        var normalization = new CdsClinicalNormalizationService(fields);
        var prevention = normalization.immunization(category(records, "Immunizations"));
        assertThat(prevention.date().precision()).isEqualTo(Precision.YEAR);
        assertThat(prevention.date().original()).isEqualTo("2020");
        assertThat(prevention.refused()).isFalse();
        var noteDate = normalization.date(category(records, "ClinicalNotes"), "EventDateTime");
        assertThat(noteDate.precision()).isEqualTo(Precision.FULL_DATE);
        assertThat(noteDate.original()).isEqualTo("2026-02-03");
        var lab = category(records, "LaboratoryResults");
        assertThat(fields.firstText(lab, "PhysiciansNotes", 100))
                .isEqualTo("PRIVATE SYNTHETIC PHYSICIAN NOTE");
        assertThat(
                        fields.firstText(
                                lab,
                                "ResultNormalAbnormalFlag/resultNormalAbnormalFlagAsPlainText",
                                50))
                .isEqualTo("H");
        assertThat(normalization.date(lab, "CollectionDateTime").original())
                .isEqualTo("2025-03-04T10:20:30.125-05:00");
        var binaryReport =
                records.stream()
                        .filter(
                                r ->
                                        r.section().equals("Reports")
                                                && r.ordinal()
                                                        == records.stream()
                                                                .filter(
                                                                        v ->
                                                                                v.section()
                                                                                        .equals(
                                                                                                "Reports"))
                                                                .mapToLong(CdsRecordDto::ordinal)
                                                                .max()
                                                                .orElseThrow())
                        .findFirst()
                        .orElseThrow();
        fields.forEachField(
                binaryReport,
                field -> {
                    if (field.kind().equals("BINARY")) {
                        try (var input = fields.openValue(binaryReport, field)) {
                            assertThat(input.readNBytes(8))
                                    .containsExactly(
                                            (byte) 137, (byte) 80, (byte) 78, (byte) 71, (byte) 13,
                                            (byte) 10, (byte) 26, (byte) 10);
                        } catch (java.io.IOException failure) {
                            throw new java.io.UncheckedIOException(failure);
                        }
                    }
                });
        assertThat(parsed.decodedBinaryBytes()).isEqualTo(68);
    }

    private static CdsRecordDto category(List<CdsRecordDto> records, String name) {
        return records.stream()
                .filter(record -> record.section().equals(name))
                .findFirst()
                .orElseThrow();
    }
}
