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
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.commn.model.CdsClinicalException;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeExtensionContract;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@Tag("unit")
class CdsMedicationResidualReaderUnitTest {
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

    @ParameterizedTest
    @CsvSource({"requiresReconciliation,1", "requiresReconciliation,\"false\"", "recordedStrength,42",
            "recordedStrength,null", "recordedStrength,\"\""})
    void shouldRequireReview_whenAnArchiveUsesTheWrongTypeOrAnEmptyStrength(String field, String value) throws Exception {
        var mapper = new ObjectMapper();
        var regimen = new CdsNativeExtensionContract.ArchiveRegimen("Synthetic", null, "10", null, null, null);
        var archive = (ObjectNode) mapper.readTree(regimen.encode());
        archive.set(field, mapper.readTree(value));
        var record = parsed("MedicationsAndTreatments", "<ResidualInfo>"
                + element(CdsNativeExtensionContract.MEDICATION_ARCHIVE_REGIMEN, "string", archive.toString())
                + "</ResidualInfo>");

        assertThatThrownBy(() -> new CdsMedicationResidualReader(fields).read(record))
                .isInstanceOfSatisfying(CdsClinicalException.class, failure -> {
                    assertThat(failure.code()).isEqualTo("CDS_MEDICATION_NATIVE_STATE_REQUIRES_REVIEW");
                    assertThat(failure.field()).isEqualTo("ResidualInfo");
                });
    }

    @ParameterizedTest
    @CsvSource({"32768,true", "32769,false"})
    void shouldKeepTheOriginalArchiveStrength_withinItsCharacterCapacity(int length, boolean fits) throws Exception {
        String strength = "x".repeat(length - 1) + "\uD835\uDF07";
        var regimen = new CdsNativeExtensionContract.ArchiveRegimen("Synthetic", null, "10", null,
                null, null, null, false, strength);
        var record = parsed("MedicationsAndTreatments", "<ResidualInfo>"
                + element(CdsNativeExtensionContract.MEDICATION_ARCHIVE_REGIMEN, "string", regimen.encode())
                + "</ResidualInfo>");
        var reader = new CdsMedicationResidualReader(fields);

        if (fits) {
            assertThat(reader.read(record).archiveRegimen().recordedStrength()).isEqualTo(strength);
        } else {
            assertThatThrownBy(() -> reader.read(record)).isInstanceOfSatisfying(CdsClinicalException.class,
                    failure -> assertThat(failure.code()).isEqualTo("CDS_MEDICATION_NATIVE_STATE_REQUIRES_REVIEW"));
        }
    }

    @Test
    void shouldReadOnlyTheExactKnownArchiveCarrier_andRejectMalformedOrDuplicateMarkers()
            throws Exception {
        String name = CdsNativeExtensionContract.MEDICATION_ARCHIVED;
        for (String value : List.of("true", "1", "false", "0")) {
            var record =
                    parsed(
                            "MedicationsAndTreatments",
                            "<ResidualInfo>" + element(name, "boolean", value) + "</ResidualInfo>");
            assertThat(new CdsMedicationResidualReader(fields).read(record).archived())
                    .isEqualTo(value.equals("true") || value.equals("1"));
        }
        for (String content :
                List.of(
                        element(name, "string", "true"),
                        element(name, "boolean", "yes"),
                        element(name, "boolean", "true") + element(name, "boolean", "false"))) {
            var record =
                    parsed(
                            "MedicationsAndTreatments",
                            "<ResidualInfo>" + content + "</ResidualInfo>");
            assertThatThrownBy(() -> new CdsMedicationResidualReader(fields).read(record))
                    .hasMessageContaining("CDS_MEDICATION_NATIVE_STATE_REQUIRES_REVIEW");
        }
        assertThat(
                        new CdsMedicationResidualReader(fields)
                                .read(
                                        parsed(
                                                "MedicationsAndTreatments",
                                                "<ResidualInfo>"
                                                        + element(
                                                                "Unknown.Vendor", "string", "true")
                                                        + "</ResidualInfo>"))
                                .archived())
                .isFalse();
    }

    @ParameterizedTest
    @CsvSource({"Original,5,mg,5 mg,true", "Substitute,5,mg,5 mg,false",
            "Original,10,mg,5 mg,false", "Original,5,g,5 mg,false", "Original,5,mg,10 mg,false",
            "Original,5,mg,,false"})
    void shouldRestoreLegacyIngredientsOnlyForTheSameProduct_whenThereIsNoProductFingerprint(
            String name, String amount, String unit, String description, boolean matches) throws Exception {
        String ingredients = "[{\"name\":\"Synthetic component\",\"strength\":\"5\",\"unit\":\"mg\"}]";
        var row = new LinkedHashMap<String, String>();
        row.put("BN", "Original");
        row.put("dosage", "5 mg");
        row.put("medication_components", ingredients);
        for (String field : List.of("quantity", "unit", "unitName", "prn")) row.put(field, null);
        String carrier = new ObjectMapper().writeValueAsString(Map.of("version", 1, "fields", row))
                .replace(" ", "\\u0020");
        String standard = "<DrugName>" + name + "</DrugName><Strength><cdsd:Amount>" + amount
                + "</cdsd:Amount><cdsd:UnitOfMeasure>" + unit + "</cdsd:UnitOfMeasure></Strength>";
        if (description != null) standard += "<DrugDescription>" + description + "</DrugDescription>";
        var record = parsed("MedicationsAndTreatments", "<ResidualInfo>"
                + element(CdsNativeExtensionContract.MEDICATION_SOURCE_CONTEXT, "string", carrier)
                + "</ResidualInfo>" + standard);
        var result = new CdsClinicalNormalizationService(fields).medication(record);
        assertThat(result.medicationComponents()).isEqualTo(matches ? ingredients : null);
        var diagnostics = result.diagnostics().stream().map(item -> item.code()).toList();
        assertThat(diagnostics.contains("CDS_RX_COMPONENTS_REQUIRE_REVIEW")).isEqualTo(!matches);
    }

    @Test
    void shouldRefuseAnOriginalSource_whenItDeclaresAnUnrelatedUnitAbsent() throws Exception {
        String carrier = """
                {"version":1,"quantityUnit":null,"fields":{"quantity":"30","unit":"caplet",
                "unitName":"tablet","prn":null}}
                """;
        var record = parsed("MedicationsAndTreatments", "<ResidualInfo>"
                + element(CdsNativeExtensionContract.MEDICATION_SOURCE_CONTEXT, "string", carrier)
                + "</ResidualInfo>");
        assertThatThrownBy(() -> new CdsMedicationResidualReader(fields).read(record))
                .hasMessageContaining("CDS_MEDICATION_NATIVE_STATE_REQUIRES_REVIEW");
    }

    @ParameterizedTest
    @CsvSource(nullValues = "ABSENT", value = {"mg,mg", "ABSENT,ABSENT"})
    void shouldRequireConsistentEvidence_whenTheDispenseUnitOriginIsUnconfirmed(String stored, String declared) throws Exception {
        var document = new ObjectMapper().createObjectNode().put("version", 1).put("quantityUnit", declared);
        document.putObject("fields").put("quantity", "30").put("unit", "mg").put("unitName", stored)
                .putNull("prn").put("cds_dispense_unit_copied", CdsNativeExtensionContract.UNCONFIRMED_DISPENSE_UNIT_ORIGIN);
        var record = parsed("MedicationsAndTreatments", "<ResidualInfo>"
                + element(CdsNativeExtensionContract.MEDICATION_SOURCE_CONTEXT, "string", document.toString())
                + "</ResidualInfo>");
        assertThatThrownBy(() -> new CdsMedicationResidualReader(fields).read(record))
                .hasMessageContaining("CDS_MEDICATION_NATIVE_STATE_REQUIRES_REVIEW");
    }

    @Test
    void shouldRequireReconciliation_whenAnInheritedUnitDiffersFromTheDoseUnit() throws Exception {
        String carrier = """
                {"version":1,"quantityUnit":null,"fields":{"quantity":"30","unit":"caplet",
                "unitName":"tablet","prn":null,"cds_dispense_unit_copied":"1"}}
                """;
        var record = parsed("MedicationsAndTreatments", "<ResidualInfo>"
                + element(CdsNativeExtensionContract.MEDICATION_SOURCE_CONTEXT, "string", carrier)
                + "</ResidualInfo><DrugName>Synthetic medication</DrugName>"
                + "<DosageUnitOfMeasure>caplet</DosageUnitOfMeasure><Quantity>30</Quantity>");

        var retained = new CdsMedicationResidualReader(fields).read(record);
        assertThat(retained.dispensing().unitName()).isEqualTo("tablet");
        assertThat(retained.dispensing().quantityUnit("30")).isNull();
        var imported = new CdsClinicalNormalizationService(fields).medication(record);
        assertThat(imported.quantity()).isEqualTo("30");
        assertThat(imported.quantityUnit()).isNull();
        assertThat(imported.sourceRequiresReconciliation()).isTrue();
        assertThat(imported.diagnostics()).extracting(diagnostic -> diagnostic.code())
                .contains(io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsMedicationDto.UNCONFIRMED_DISPENSE_UNIT);
    }

    @ParameterizedTest
    @CsvSource({"30,30 tablet,true", "30,30 tablets,false", "30,30,false", "30,,false", ",30 tablet,false"})
    void shouldRequireIndependentQuantityEvidence_whenAHistoricalCarrierHasEqualUnits(
            String quantity, String publishedQuantity, boolean confirmed) throws Exception {
        var mapper = new ObjectMapper();
        var content = mapper.createObjectNode().put("version", 1);
        var row = content.putObject("fields");
        row.put("quantity", quantity);
        row.put("unit", "tablet");
        row.put("unitName", "tablet");
        row.putNull("prn");
        var record = parsed("MedicationsAndTreatments", "<ResidualInfo>"
                + element(CdsNativeExtensionContract.MEDICATION_SOURCE_CONTEXT, "string", content.toString())
                + "</ResidualInfo>");
        var source = new CdsMedicationResidualReader(fields).read(record).source();

        assertThat(source.quantityUnit(publishedQuantity)).isEqualTo(confirmed ? "tablet" : null);
        assertThat(source.unit()).isEqualTo("tablet");
        assertThat(source.unitName()).isEqualTo("tablet");
        assertThat(source.quantity()).isEqualTo(quantity);
    }

    @Test
    void shouldReadTheRestorableSourceColumns_besideTheArchiveCarrier() throws Exception {
        // Read the native dispense fields and ingredient detail from the same versioned carrier.
        var row = new LinkedHashMap<String, String>();
        row.put("BN", "Synthetic  brand");
        row.put("quantity", "100");
        row.put("unit", "");
        row.put("unitName", "mL");
        row.put("prn", "1");
        String ingredients = "[{\"name\":\"A\",\"strength\":\"1\",\"unit\":\"g/100 g\"}]";
        row.put("medication_components", ingredients);
        String content =
                new ObjectMapper()
                        .writeValueAsString(Map.of("version", 1, "fields", row))
                        .replace(" ", "\\u0020");
        var state =
                new CdsMedicationResidualReader(fields)
                        .read(
                                parsed(
                                        "MedicationsAndTreatments",
                                        "<ResidualInfo>"
                                                + element(
                                                        CdsNativeExtensionContract
                                                                .MEDICATION_SOURCE_CONTEXT,
                                                        "string",
                                                        content)
                                                + element(
                                                        CdsNativeExtensionContract
                                                                .MEDICATION_ARCHIVED,
                                                        "boolean",
                                                        "true")
                                                + "</ResidualInfo>"));
        assertThat(state.archived()).isTrue();
        assertThat(state.source().quantity()).isEqualTo("100");
        assertThat(state.source().quantityUnit(null)).isEqualTo("mL");
        assertThat(state.source().prn()).isEqualTo("1");
        assertThat(state.source().medicationComponents()).isEqualTo(ingredients);
        assertThat(state.source().toString()).doesNotContain("mL");
        // On an older equal pair only the standard quantity can independently identify the dispense unit.
        var legacy = new CdsMedicationResidualReader.SourceContext("100", "mL", "mL", "0", null, null, false);
        assertThat(legacy.quantityUnit("100 mL")).isEqualTo("mL");
        assertThat(
                        new CdsMedicationResidualReader.SourceContext("100", "mL", "mL", "0", null, null, false)
                                .quantityUnit(null))
                .isNull();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {0, 0xd800, 0xdc00, 0x1f48a})
    void shouldPreserveOnlyStorableIngredientText_whenReadingBothCarrierGenerations(int character) throws Exception {
        String value = new String(Character.toChars(character));
        var escaped = new StringBuilder();
        for (char unit : value.toCharArray()) escaped.append(String.format("\\u%04x", (int) unit));
        String carrier = "{\"version\":1,\"quantityUnit\":null,\"fields\":{\"quantity\":\"2\",\"unit\":null,"
                + "\"unitName\":null,\"prn\":null,\"medication_components\":\"" + escaped + "\"}}";
        for (String name : List.of(CdsNativeExtensionContract.MEDICATION_SOURCE_CONTEXT, CdsNativeExtensionContract.MEDICATION_CURRENT_SOURCE)) {
            var record = parsed("MedicationsAndTreatments", "<ResidualInfo>" + element(name, "string", carrier) + "</ResidualInfo>");
            var reader = new CdsMedicationResidualReader(fields);
            if (character == 0x1f48a) {
                assertThat(reader.read(record).medicationComponents()).isEqualTo(value);
            } else if (name.equals(CdsNativeExtensionContract.MEDICATION_SOURCE_CONTEXT)) {
                assertThatThrownBy(() -> reader.read(record)).isInstanceOf(CdsClinicalException.class);
            } else {
                var state = reader.read(record);
                assertThat(state.medicationComponents()).isNull();
                assertThat(state.invalidCurrentComponents()).isTrue();
            }
        }
    }

    @Test
    void shouldRequireReview_whenAnOlderNativeCarrierDeclaresAnImportedUnitWithoutItsReceipt() throws Exception {
        for (String dose : List.of("tablet", "mg")) {
            String carrier = "{\"version\":1,\"quantityUnit\":\"tablet\",\"fields\":{\"quantity\":\"30\","
                    + "\"unit\":\"" + dose + "\",\"unitName\":\"tablet\",\"prn\":null,\"cds_currentness\":\"CURRENT\"}}";
            var record = parsed("MedicationsAndTreatments", "<ResidualInfo>"
                    + element(CdsNativeExtensionContract.MEDICATION_SOURCE_CONTEXT, "string", carrier) + "</ResidualInfo>");
            assertThatThrownBy(() -> new CdsMedicationResidualReader(fields).read(record))
                    .hasMessageContaining("CDS_MEDICATION_NATIVE_STATE_REQUIRES_REVIEW");
        }
    }

    @Test
    void shouldIgnoreUnrelatedCurrentCarrier_whenAnOriginalIngredientListIsAvailable() throws Exception {
        String original = "{\"version\":1,\"fields\":{\"quantity\":\"2\",\"unit\":null,\"unitName\":null,\"prn\":null,\"medication_components\":\"old\"}}";
        var record = parsed("MedicationsAndTreatments", "<ResidualInfo>"
                + element(CdsNativeExtensionContract.MEDICATION_SOURCE_CONTEXT, "string", original)
                + element(CdsNativeExtensionContract.MEDICATION_CURRENT_SOURCE, "string", "{\"version\":1,\"unrelated\":true}")
                + "</ResidualInfo>");
        var state = new CdsMedicationResidualReader(fields).read(record);
        assertThat(state.medicationComponents()).isEqualTo("old");
        assertThat(state.invalidCurrentComponents()).isFalse();
    }

    @Test
    void shouldRestoreCurrentIngredients_whenTheyChangedOrWereClearedAfterImport() throws Exception {
        String original = "{\"version\":1,\"fields\":{\"quantity\":\"2\",\"unit\":null,\"unitName\":null,\"prn\":null,\"medication_components\":\"old\"}}";
        for (String value : List.of("\"new\"", "null", "[]")) {
            String current = "{\"version\":1,\"fields\":{\"medication_components\":" + value + "}}";
            var record = parsed("MedicationsAndTreatments", "<ResidualInfo>"
                    + element(CdsNativeExtensionContract.MEDICATION_SOURCE_CONTEXT, "string", original)
                    + element(CdsNativeExtensionContract.MEDICATION_CURRENT_SOURCE, "string", current) + "</ResidualInfo>");
            var state = new CdsMedicationResidualReader(fields).read(record);
            assertThat(state.medicationComponents()).isEqualTo(value.equals("\"new\"") ? "new" : null);
            assertThat(state.invalidCurrentComponents()).isEqualTo(value.equals("[]"));
        }
    }

    @Test
    void shouldReadACarrierPastTheFormerSixteenMillionCharacterBound_withoutHoldingIt()
            throws Exception {
        // A prescription whose instructions fill a MEDIUMTEXT column makes a carrier longer than
        // the 16,777,216 characters both sides once allowed; the import refused the record. The
        // carrier is now read as a stream: the long column is skipped where it stands and the
        // four restorable columns are returned. The file is written in pieces so the test never
        // holds the carrier in memory either.
        long filler = 17_000_000L;
        String fixture;
        try (var input =
                getClass().getResourceAsStream("/demographic/cds-import-all-categories.xml")) {
            fixture = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
        String category = "MedicationsAndTreatments";
        int start = fixture.indexOf("<" + category + ">"),
                end = fixture.indexOf("</" + category + ">") + category.length() + 3;
        Path root = Files.createTempDirectory(directory, "large-");
        Path xml = root.resolve("patient.xml");
        try (var out = Files.newBufferedWriter(xml, StandardCharsets.UTF_8)) {
            out.write(fixture.substring(0, start));
            out.write("<" + category + "><ResidualInfo><cdsd:DataElement><cdsd:Name>");
            out.write(CdsNativeExtensionContract.MEDICATION_SOURCE_CONTEXT);
            out.write("</cdsd:Name><cdsd:DataType>string</cdsd:DataType><cdsd:Content>");
            out.write("{\"version\":1,\"fields\":{\"BN\":\"Synthetic\",\"special\":\"");
            char[] block = new char[1 << 16];
            Arrays.fill(block, 'x');
            for (long written = 0; written < filler; written += block.length)
                out.write(block, 0, (int) Math.min(block.length, filler - written));
            out.write(
                    "\",\"quantity\":\"100\",\"unit\":\"\",\"unitName\":\"mL\",\"prn\":\"1\"}}");
            out.write("</cdsd:Content></cdsd:DataElement></ResidualInfo></" + category + ">");
            out.write(fixture.substring(end));
        }
        assertThat(Files.size(xml)).isGreaterThan(1L << 24);
        var records = new ArrayList<CdsRecordDto>();
        new CdsXmlParser()
                .parse(
                        xml,
                        root.resolve("parsed"),
                        CdsInputLimitsDto.defaults(),
                        () -> false,
                        records::add);
        var record =
                records.stream().filter(r -> r.section().equals(category)).findFirst().orElseThrow();
        var state = new CdsMedicationResidualReader(fields).read(record);
        assertThat(state.source().quantity()).isEqualTo("100");
        assertThat(state.source().quantityUnit(null)).isEqualTo("mL");
        assertThat(state.source().prn()).isEqualTo("1");
    }

    @Test
    void shouldRefuseARestorableColumnLongerThanAnyColumnCouldHold_notTheCarriersSize()
            throws Exception {
        // What is refused is a value the importer would restore that no column could hold (here
        // a "quantity" of 200,000 characters), which a CARLOS export cannot contain.
        String content =
                "{\"version\":1,\"fields\":{\"quantity\":\""
                        + "9".repeat(200_000)
                        + "\",\"unit\":\"\",\"unitName\":\"mL\",\"prn\":\"1\"}}";
        var record =
                parsed(
                        "MedicationsAndTreatments",
                        "<ResidualInfo>"
                                + element(
                                        CdsNativeExtensionContract.MEDICATION_SOURCE_CONTEXT,
                                        "string",
                                        content)
                                + "</ResidualInfo>");
        assertThatThrownBy(() -> new CdsMedicationResidualReader(fields).read(record))
                .hasMessageContaining("CDS_MEDICATION_NATIVE_STATE_REQUIRES_REVIEW");
        // A repeated restorable member and content after the document are still refused.
        for (String invalid :
                List.of(
                        "{\"version\":1,\"fields\":{\"quantity\":\"1\",\"quantity\":\"2\","
                                + "\"unit\":\"\",\"unitName\":\"mL\",\"prn\":\"1\"}}",
                        "{\"version\":1,\"fields\":{\"quantity\":\"1\",\"unit\":\"\","
                                + "\"unitName\":\"mL\",\"prn\":\"1\"}}{}",
                        "{\"version\":2,\"fields\":{\"quantity\":\"1\",\"unit\":\"\","
                                + "\"unitName\":\"mL\",\"prn\":\"1\"}}")) {
            var bad =
                    parsed(
                            "MedicationsAndTreatments",
                            "<ResidualInfo>"
                                    + element(
                                            CdsNativeExtensionContract.MEDICATION_SOURCE_CONTEXT,
                                            "string",
                                            invalid)
                                    + "</ResidualInfo>");
            assertThatThrownBy(() -> new CdsMedicationResidualReader(fields).read(bad))
                    .hasMessageContaining("CDS_MEDICATION_NATIVE_STATE_REQUIRES_REVIEW");
        }
    }

    @Test
    void shouldCollapseTokenWhitespaceAsAStream_exactlyAsTheBoundedReaderDoes() throws Exception {
        var record =
                parsed(
                        "MedicationsAndTreatments",
                        "<ResidualInfo>"
                                + element("Vendor.custom", "string", " \n a  b\t\tc \n")
                                + "</ResidualInfo>");
        var content = new java.util.concurrent.atomic.AtomicReference<CdsFieldDto>();
        fields.forEachField(
                record,
                field -> {
                    if (CdsFieldParser.unindexed(field.path())
                            .equals("ResidualInfo/DataElement/Content")) content.set(field);
                });
        var streamed = new StringBuilder();
        try (var reader = fields.openToken(record, content.get())) {
            char[] one = new char[1];
            while (reader.read(one, 0, 1) == 1) streamed.append(one[0]);
        }
        assertThat(streamed.toString())
                .isEqualTo("a b c")
                .isEqualTo(fields.readToken(record, content.get(), 100));
    }

    @Test
    void shouldKeepLegacyPreparedBytesStable_andPreserveExplicitArchiveState() throws Exception {
        var mapper = new ObjectMapper();
        var legacy = new CdsMedicationNativeDto(null, null);
        assertThat(mapper.writeValueAsString(legacy)).doesNotContain("archived");
        var archived = new CdsMedicationNativeDto(null, null, true);
        assertThat(
                        mapper.readValue(
                                        mapper.writeValueAsString(archived),
                                        CdsMedicationNativeDto.class)
                                .archived())
                .isTrue();
        var defaults =
                io.github.carlos_emr.carlos.demographic.cds.contract.CdsPreparedHistoryDefaults
                        .apply(mapper.readTree("{\"source\":null,\"provider\":null}"));
        assertThat(mapper.treeToValue(defaults, CdsMedicationNativeDto.class).archived()).isFalse();
    }
}
