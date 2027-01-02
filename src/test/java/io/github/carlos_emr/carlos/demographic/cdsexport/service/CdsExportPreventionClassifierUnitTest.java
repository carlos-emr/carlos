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
package io.github.carlos_emr.carlos.demographic.cdsexport.service;

import static org.assertj.core.api.Assertions.*;
import static io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportPreventionClassifier.Kind.*;
import static io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportPreventionClassifier.Rule.*;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportCapturedTextRowDto;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Independent clinical category examples and adversarial frozen-input boundaries. No database queries. */
class CdsExportPreventionClassifierUnitTest {
    private static final String SOURCE = "a".repeat(64);
    private static final String XML =
            "<preventions><item name='Td' layout='injection' healthCanadaType='Td'/><item name='H1N1' layout='h1n1' healthCanadaType='Inf'/><item name='PAP' layout='PAPMAM' headingName='Screenings'/><item name='Smoking' layout='history' headingName='Screenings'/><item name='custom' layout='future'/></preventions>";

    private static CdsExportPreventionClassifier classifier() throws IOException {
        return from(XML, List.of());
    }

    private static CdsExportPreventionClassifier from(
            String xml, Iterable<CdsExportCapturedTextRowDto> rows) throws IOException {
        return CdsExportPreventionClassifier.fromCaptured(
                SOURCE, xml.getBytes(StandardCharsets.UTF_8), rows);
    }

    @Test
    void shouldVerifyDistinguishesVaccinationIncludingH1n1_fromScreeningsAndHistory() throws Exception {
        var value = classifier();
        assertThat(value.classify("Td", null))
                .isEqualTo(
                        new CdsExportPreventionClassifier.Decision(
                                IMMUNIZATION, CONFIGURED_IMMUNIZATION));
        assertThat(value.classify("H1N1", "").kind()).isEqualTo(IMMUNIZATION);
        assertThat(value.classify("PAP", null).kind()).isEqualTo(NON_IMMUNIZATION);
        assertThat(value.classify("Smoking", "").kind()).isEqualTo(NON_IMMUNIZATION);
    }

    @Test
    void shouldVerifyUnknownTypesAndLayoutsAlwaysRequireReviewRatherThanSilentExclusion_forPreventionClassifierContract() throws Exception {
        var value = classifier();
        for (String type : Arrays.asList(null, "", "td", " Td", "Td ", "Unknown"))
            assertThat(value.classify(type, null))
                    .isEqualTo(
                            new CdsExportPreventionClassifier.Decision(
                                    REQUIRES_REVIEW, UNKNOWN_TYPE));
        assertThat(value.classify("custom", null).rule()).isEqualTo(UNSUPPORTED_LAYOUT);
        assertThat(value.classify("PAP", "not-in-frozen-catalogue").rule())
                .isEqualTo(UNRESOLVED_NON_IMMUNIZATION_CODE);
    }

    @Test
    void shouldVerifyActualBundledConfigurationKeepsMantouxScreeningAndAmbiguousInjectionsOutOfVaccinations_forPreventionClassifierContract()
            throws Exception {
        byte[] xml;
        try (var input = getClass().getResourceAsStream("/oscar/prevention/PreventionItems.xml")) {
            assertThat(input).isNotNull();
            xml = input.readAllBytes();
        }
        var value = CdsExportPreventionClassifier.fromCaptured(SOURCE, xml, List.of());
        for (String name : List.of("Td", "H1N1", "MMR", "Inf"))
            assertThat(value.classify(name, null).kind()).as(name).isEqualTo(IMMUNIZATION);
        for (String name : List.of("OtherB", "Smoking", "PAP", "Tuberculosis"))
            assertThat(value.classify(name, null).kind()).as(name).isEqualTo(NON_IMMUNIZATION);
        // A30: the shipped catch-all "Other immunization or injection" is an untyped immunization.
        assertThat(value.classify("OtherA", null))
                .isEqualTo(
                        new CdsExportPreventionClassifier.Decision(
                                IMMUNIZATION,
                                CdsExportPreventionClassifier.Rule.CATCH_ALL_INJECTION));
    }

    @Test
    void shouldVerifyExactCvcConceptOrPicklistClassifiesGenericAndTradeVaccines_withoutClaimingCodeEquivalence()
            throws Exception {
        var generic = vaccine(1, "Frozen generic vaccine", "123456789");
        var trade = changed(vaccine(2, "Frozen trade vaccine", "987654321"), "generic", "0");
        var value = from(XML, List.of(generic, trade));
        for (String name : List.of("Frozen generic vaccine", "Frozen trade vaccine"))
            assertThat(value.classify(name, null).rule()).isEqualTo(CVC_IMMUNIZATION);
        assertThat(value.classify(null, "987654321").kind()).isEqualTo(IMMUNIZATION);
        assertThat(value.classify("unrecognized", "123456789").kind()).isEqualTo(IMMUNIZATION);
        assertThat(value.classify("frozen generic vaccine", null).kind())
                .isEqualTo(REQUIRES_REVIEW);
    }

    @Test
    void shouldVerifyOldCvcNamesRequireTheCorrespondingCapturedVaccineDefinition_forPreventionClassifierContract() throws Exception {
        var value =
                from(
                        XML,
                        List.of(
                                mapping(1, "HistoricName", "123456789"),
                                vaccine(2, "NewName", "123456789"),
                                mapping(3, "DanglingName", "456789123")));
        assertThat(value.classify("HistoricName", null).rule()).isEqualTo(CVC_IMMUNIZATION);
        assertThat(value.classify("DanglingName", null).rule()).isEqualTo(UNRESOLVED_CVC_MAPPING);
    }

    @Test
    void shouldVerifyAKnownScreeningAndVaccineBindingConflictRequiresReview_forPreventionClassifierContract() throws Exception {
        var value =
                from(
                        XML,
                        List.of(
                                vaccine(1, "PAP", "123456789"),
                                mapping(2, "Smoking", "123456789")));
        for (String name : List.of("PAP", "Smoking"))
            assertThat(value.classify(name, null).rule()).isEqualTo(CONFLICTING_CATEGORY);
        assertThat(value.classify("PAP", "123456789").kind()).isEqualTo(REQUIRES_REVIEW);
    }

    @Test
    void shouldVerifyUnknownLayoutIsNotOverridden_byACvcName() throws Exception {
        assertThat(
                        from(XML, List.of(vaccine(1, "custom", "123456789")))
                                .classify("custom", null)
                                .rule())
                .isEqualTo(UNSUPPORTED_LAYOUT);
    }

    @Test
    void shouldVerifyUnresolvedMappingsDoNotFallBack_toAnotherVaccineNameOrLayout() throws Exception {
        assertThat(from(XML, List.of(mapping(1, "Td", null))).classify("Td", null).rule())
                .isEqualTo(UNRESOLVED_CVC_MAPPING);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "<other><item name='Td' layout='injection' healthCanadaType='Td'/></other>",
                "<preventions/>",
                "<preventions><item name='Td' layout='injection' healthCanadaType='Td'/><item name='Td' layout='PAPMAM'/></preventions>",
                "<preventions><item layout='injection'/></preventions>",
                "<preventions><item name='' layout='injection'/></preventions>",
                "<preventions><item name='Td'><nested/></item></preventions>",
                "<preventions xmlns='urn:foreign'><item name='Td'/></preventions>",
                "<preventions><unknown name='Td'/></preventions>",
                "<preventions>unrecognized content<item name='Td'/></preventions>",
                "<!DOCTYPE preventions [<!ENTITY x SYSTEM 'file:///must-not-read'>]><preventions><item name='&x;' layout='injection'/></preventions>",
                "<preventions><item name='Td'/></preventions><extra/>",
                "<preventions><item name='Td' layout='injection' healthCanadaType='Td' layout='PAPMAM'/></preventions>"
            })
    void shouldVerifyInvalidOrAmbiguousXmlNeverBuildsAClassifier_forPreventionClassifierContract(String xml) {
        assertThatThrownBy(() -> from(xml, List.of()))
                .isInstanceOf(IOException.class)
                .hasMessage("CDS_EXPORT_PREVENTION_CLASSIFICATION_INVALID");
    }

    @Test
    void shouldClassifyAConfigurationOfAnySize_andRefuseOnlyANameNoColumnHolds() throws Exception {
        // The clinic's own configuration: its size, an item's number of attributes and an
        // attribute's length used to stop every export (1 MiB, 64, 4,096). Only the item name
        // keeps its bound, the prevention type column it names (varchar(255)).
        String attributes =
                java.util.stream.IntStream.range(0, 65)
                        .mapToObj(i -> "a" + i + "='x' ")
                        .collect(java.util.stream.Collectors.joining());
        var items = new StringBuilder("<preventions>");
        items.append("<item name='Td' layout='injection' desc='")
                .append("X".repeat(4097))
                .append("' ")
                .append(attributes)
                .append("/>");
        while (items.length() <= 1_048_576)
            items.append("<item name='Item").append(items.length()).append("' layout='injection'/>");
        items.append("</preventions>");
        byte[] large = items.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(large.length).isGreaterThan(1_048_576);
        var classifier = CdsExportPreventionClassifier.fromCaptured(SOURCE, large, List.of());
        assertThat(classifier).isNotNull();
        assertThatThrownBy(
                        () ->
                                from(
                                        "<preventions><item name='"
                                                + "X".repeat(256)
                                                + "'/></preventions>",
                                        List.of()))
                .isInstanceOf(IOException.class);
    }

    @Test
    void shouldVerifySchemaKeysBooleanStatesAndForeignCatalogueTablesAreRejected_forPreventionClassifierContract() {
        var row = vaccine(1, "Vaccine", "123456789");
        for (var invalid :
                List.of(
                        new CdsExportCapturedTextRowDto("provider", row.recordKey(), row.fields()),
                        new CdsExportCapturedTextRowDto(row.table(), "foreign", row.fields()),
                        changed(row, "id", "01"),
                        changed(row, "generic", "2"),
                        changed(row, "ispa", "true"),
                        changed(row, "picklistName", "X".repeat(256))))
            assertThatThrownBy(() -> from(XML, List.of(invalid))).isInstanceOf(IOException.class);
        var fields = new TreeMap<>(row.fields());
        fields.put("unknown", "value");
        assertThatThrownBy(
                        () ->
                                from(
                                        XML,
                                        List.of(
                                                new CdsExportCapturedTextRowDto(
                                                        row.table(), row.recordKey(), fields))))
                .isInstanceOf(IOException.class);
        assertThatThrownBy(() -> from(XML, Arrays.asList((CdsExportCapturedTextRowDto) null)))
                .isInstanceOf(IOException.class);
    }

    @Test
    void shouldRejectMalformedRows_whenIdentityIsDuplicatedOrTheMappingNameIsMissing() {
        var row = vaccine(1, "Vaccine", "123456789");
        assertThatThrownBy(() -> from(XML, List.of(row, row))).isInstanceOf(IOException.class);
        for (String name : Arrays.asList(null, ""))
            assertThatThrownBy(() -> from(XML, List.of(mapping(1, name, "123"))))
                    .isInstanceOf(IOException.class);
    }

    @Test
    void shouldKeepConfiguredPlacementWithoutInventingAType_whenMappingsAreUnresolved()
            throws Exception {
        var value = from(XML.replace("</preventions>",
                        "<item name='OtherA' layout='injection' headingName='Other'/></preventions>"),
                List.of(mapping(1, "Td", "123"), mapping(2, "OtherA", "123"),
                        mapping(3, "Generic influenza", "123"), vaccine(4, "Generic influenza", "456")));
        for (var name : List.of("Td", "OtherA", "Generic influenza")) {
            assertThat(value.classify(name, null).rule()).isEqualTo(UNRESOLVED_CVC_MAPPING);
            assertThat(value.place(name, null).kind()).isEqualTo(IMMUNIZATION);
        }
        assertThat(value.place("Td", null).rule()).isEqualTo(CONFIGURED_IMMUNIZATION);
        assertThat(value.place("OtherA", null).rule()).isEqualTo(CATCH_ALL_INJECTION);
        assertThat(value.place("Generic influenza", null).rule()).isEqualTo(CVC_IMMUNIZATION);
        assertThat(value.importedType("Generic influenza")).isNull();
        assertThat(value.place(null, null).rule()).isEqualTo(UNCONFIGURED_TYPE);
        assertThat(value.definition(null)).isEmpty();
    }

    @Test
    void shouldUseOnlyExactUnambiguousGenericNames_whenProvingAnImportedType() throws Exception {
        var value = from(XML, List.of(
                vaccine(1, "DTaP", "123"), vaccine(2, "DTaP", "123"),
                vaccine(3, "Flu", "123"), vaccine(4, "Flu", "456"),
                vaccine(5, "H1N1", "123"), vaccine(6, "PAP", "123"),
                vaccine(7, "Unresolved", "123"), mapping(8, "Unresolved", "789"),
                changed(vaccine(9, "Trade", "123"), "generic", "0"),
                vaccine(10, "MissingCode", null), vaccine(11, " ", "123"),
                mapping(12, "Alias", "123"),
                vaccine(13, "Mixed", "123"), vaccine(14, "Mixed", null),
                vaccine(15, "Reverse", "  "), vaccine(16, "Reverse", "123")));
        assertThat(value.importedType("DTaP")).isEqualTo("DTaP");
        assertThat(value.definition("DTaP")).isEmpty();
        assertThat(value.importedType("H1N1")).isEqualTo("Inf");
        for (String name : Arrays.asList(null, "Flu", "PAP", "Unresolved", "Trade", "MissingCode",
                " ", "Alias", "dtap", "Mixed", "Reverse"))
            assertThat(value.importedType(name)).as(name).isNull();
    }

    @Test
    void shouldKeepAnExactHistoricalGenericSeparateFromInf_whenClinicAliasesDisagree() throws Exception {
        var xml = "<preventions><item name='Inf' layout='injection' healthCanadaType='Inf'/></preventions>";
        for (var retired : List.of(
                mapping(2, "Flu", "456"), changed(mapping(2, "Flu", "123"), "preferCVC", "1"))) {
            var value = from(xml, List.of(
                    mapping(1, "Inf", "123"), retired, vaccine(3, "Generic influenza", "123"),
                    vaccine(4, "Other vaccine", "456")));
            assertThat(value.importedType("Inf")).isEqualTo("Inf");
            assertThat(value.importedType("Generic influenza")).isEqualTo("Generic influenza");
            assertThat(value.importedType("Flu")).isNull();
        }
    }

    @Test
    void shouldBindEveryMappingRowToTheDigest_whenDuplicateNamesAgree() throws Exception {
        var first = mapping(1, "Flu", "123");
        var second = mapping(2, "Flu", "123");
        var vaccine = vaccine(3, "Generic flu", "123");
        var value = from(XML, List.of(first, second, vaccine));
        assertThat(value.classify("Flu", null).rule()).isEqualTo(CVC_IMMUNIZATION);
        assertThat(value.catalogueSha256())
                .isNotEqualTo(from(XML, List.of(first, vaccine)).catalogueSha256())
                .isEqualTo(from(XML, List.of(vaccine, second, first)).catalogueSha256());
    }

    @Test
    void shouldLeaveOnlyTheAliasUnresolved_whenCodesOrNullablePreferencesDisagree() throws Exception {
        var first = mapping(1, "Flu", "123");
        var second = mapping(2, "Flu", "123");
        for (var conflict : List.of(
                mapping(2, "Flu", "456"),
                changed(second, "preferCVC", "1"),
                changed(second, "preferCVC", null))) {
            var value = from(XML, List.of(
                    first, conflict, mapping(3, "Flu", "123"),
                    vaccine(4, "Generic flu", "123"), vaccine(5, "Other vaccine", "456")));
            assertThat(value.classify("Flu", null).rule()).isEqualTo(UNRESOLVED_CVC_MAPPING);
            assertThat(value.place("Flu", null).rule()).isEqualTo(UNCONFIGURED_TYPE);
            assertThat(value.classify("PAP", null).rule()).isEqualTo(CONFIGURED_NON_IMMUNIZATION);
        }
    }

    @Test
    void shouldVerifyCatalogueHashIsOrderedAndBindsAllValuesIncludingNullVersusEmpty_forPreventionClassifierContract() throws Exception {
        var first = vaccine(1, "Vaccine", "123456789");
        var second = mapping(2, "old", "123456789");
        var a = from(XML, List.of(first, second));
        var b = from(XML, List.of(second, first));
        assertThat(a.catalogueSha256()).isEqualTo(b.catalogueSha256()).hasSize(64);
        assertThat(
                        from(XML, List.of(changed(first, "parentConceptId", ""), second))
                                .catalogueSha256())
                .isNotEqualTo(a.catalogueSha256());
        assertThat(
                        from(XML, List.of(changed(first, "displayName", "Changed"), second))
                                .catalogueSha256())
                .isNotEqualTo(a.catalogueSha256());
    }

    @Test
    void shouldVerifyEvidenceIdentityAndOriginalConfigurationRemainImmutableAndProtected_forPreventionClassifierContract() throws Exception {
        byte[] bytes = XML.getBytes(StandardCharsets.UTF_8);
        var value = CdsExportPreventionClassifier.fromCaptured(SOURCE, bytes, List.of());
        var digest = value.configurationSha256();
        Arrays.fill(bytes, (byte) 'X');
        assertThat(value.configurationSha256()).isEqualTo(digest);
        assertThat(value.sourceManifestSha256()).isEqualTo(SOURCE);
        assertThat(value.toString()).doesNotContain("Td", "PAP", SOURCE);
        assertThat(from(XML + "\n", List.of()).configurationSha256()).isNotEqualTo(digest);
        assertThatThrownBy(
                        () ->
                                CdsExportPreventionClassifier.fromCaptured(
                                        "invalid", XML.getBytes(StandardCharsets.UTF_8), List.of()))
                .isInstanceOf(IOException.class);
    }

    @Test
    void shouldClassifyEveryVaccine_whenTheCatalogueHoldsMoreThanTenThousandRows() throws Exception {
        // Before: the 10,001st catalogue row, or 4 MiB of catalogue text, refused every patient
        // of the clinic (CDS_EXPORT_PREVENTION_CLASSIFICATION_INVALID). The catalogue is the
        // clinic's vocabulary: no count or size of it refuses a chart, and none of it is dropped.
        var catalogue = new ArrayList<CdsExportCapturedTextRowDto>();
        for (int id = 1; id <= 10_001; id++)
            catalogue.add(vaccine(id, "Vaccine " + id, Integer.toString(100_000_000 + id)));
        var value = from(XML, catalogue);
        var shorter = from(XML, catalogue.subList(0, 10_000));
        // The last row is part of the evidence, not a silently unused suffix.
        assertThat(value.catalogueSha256()).isNotEqualTo(shorter.catalogueSha256());
        assertThat(value.classify("Unconfigured", "100010001").rule()).isEqualTo(CVC_IMMUNIZATION);
        assertThat(shorter.classify("Unconfigured", "100010001").kind()).isEqualTo(REQUIRES_REVIEW);
    }

    @Test
    void shouldVerifyAnInjectionLayoutDoesNotProveVaccinationButExplicitVaccineEvidenceCanResolveIt_forPreventionClassifierContract()
            throws Exception {
        String xml =
                "<preventions><item name='Tuberculosis' layout='injection' headingName='Screenings'/><item name='OtherA' layout='injection' headingName='Other'/><item name='B12' layout='injection' headingName='Other'/></preventions>";
        var value = from(xml, List.of(vaccine(1, "Verified vaccine", "123456789")));
        assertThat(value.classify("Tuberculosis", null).kind()).isEqualTo(NON_IMMUNIZATION);
        // Only the catch-all OtherA under Other is placed by name; any other injection item and an
        // OtherA filed elsewhere still need explicit vaccine evidence.
        assertThat(value.classify("OtherA", null).rule())
                .isEqualTo(CdsExportPreventionClassifier.Rule.CATCH_ALL_INJECTION);
        assertThat(value.classify("B12", null).rule()).isEqualTo(CATEGORY_NOT_PROVEN);
        var elsewhere =
                from(
                        "<preventions><item name='OtherA' layout='injection' headingName='Screenings'/><item name='Td' layout='injection' healthCanadaType='Td'/></preventions>",
                        List.of());
        assertThat(elsewhere.classify("OtherA", null).kind()).isEqualTo(NON_IMMUNIZATION);
        var unheaded =
                from(
                        "<preventions><item name='OtherA' layout='injection'/></preventions>",
                        List.of());
        assertThat(unheaded.classify("OtherA", null).rule()).isEqualTo(CATEGORY_NOT_PROVEN);
        assertThat(value.classify("OtherA", "123456789").kind()).isEqualTo(IMMUNIZATION);
        assertThat(value.classify("Tuberculosis", "123456789").rule())
                .isEqualTo(CONFLICTING_CATEGORY);
    }

    @Test
    void shouldExportAnRhImmuneGlobulinInjection_asAnImmunizationUnlessConfiguredOtherwise()
            throws Exception {
        // The Rh Immune Globulin form saves type RH, which PreventionRecordController accepts without a
        // configured item; it was held as UNKNOWN_TYPE. A configured RH item still decides.
        var shipped = from(XML, List.of());
        assertThat(shipped.classify("RH", null))
                .isEqualTo(
                        new CdsExportPreventionClassifier.Decision(
                                IMMUNIZATION,
                                CdsExportPreventionClassifier.Rule.RH_IMMUNE_GLOBULIN));
        assertThat(shipped.classify("UNCONFIGURED", null).rule()).isEqualTo(UNKNOWN_TYPE);
        var configured =
                from(
                        "<preventions><item name='RH' layout='injection' headingName='Screenings'/></preventions>",
                        List.of());
        assertThat(configured.classify("RH", null).kind()).isEqualTo(NON_IMMUNIZATION);
    }

    @Test
    void shouldVerifyConflictingScreeningAndImmunizationDeclarationsRequireReview_forPreventionClassifierContract() throws Exception {
        var value =
                from(
                        "<preventions><item name='ambiguous' layout='injection' headingName='Screenings' healthCanadaType='Inf'/></preventions>",
                        List.of());
        assertThat(value.classify("ambiguous", null).rule()).isEqualTo(CONFLICTING_CATEGORY);
    }

    static CdsExportCapturedTextRowDto vaccine(int id, String name, String code) {
        var fields = new TreeMap<String, String>();
        fields.put("id", Integer.toString(id));
        fields.put("picklistName", name);
        fields.put("snomedConceptId", code);
        fields.put("displayName", "Frozen vaccine display");
        fields.put("generic", "1");
        fields.put("ispa", "0");
        fields.put("parentConceptId", null);
        fields.put("prevalence", null);
        fields.put("versionId", "42");
        return new CdsExportCapturedTextRowDto(
                "CVCImmunization", CdsExportPatientTableSourceReader.key(id), fields);
    }

    private static CdsExportCapturedTextRowDto mapping(int id, String name, String code) {
        var fields = new TreeMap<String, String>();
        fields.put("id", Integer.toString(id));
        fields.put("oscarName", name);
        fields.put("cvcSnomedId", code);
        fields.put("preferCVC", "0");
        return new CdsExportCapturedTextRowDto(
                "CVCMapping", CdsExportPatientTableSourceReader.key(id), fields);
    }

    private static CdsExportCapturedTextRowDto changed(
            CdsExportCapturedTextRowDto row, String column, String value) {
        var fields = new TreeMap<>(row.fields());
        fields.put(column, value);
        return new CdsExportCapturedTextRowDto(row.table(), row.recordKey(), fields);
    }
}
