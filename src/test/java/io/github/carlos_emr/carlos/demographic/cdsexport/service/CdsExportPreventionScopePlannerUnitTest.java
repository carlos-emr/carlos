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
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportCapturedTextRowDto;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/** Independent complete partitions, clinical category ambiguity, restriction and raw-source boundaries. */
class CdsExportPreventionScopePlannerUnitTest {
    private static CdsExportPreventionClassifier classifier() throws IOException {
        return CdsExportPreventionClassifier.fromCaptured(
                "a".repeat(64),
                "<preventions><item name='Td' layout='injection' healthCanadaType='Td'/><item name='H1N1' layout='h1n1' healthCanadaType='Inf'/><item name='PAP' layout='PAPMAM' headingName='Screenings'/><item name='Smoking' layout='history' headingName='Screenings'/><item name='future' layout='unknown'/></preventions>"
                        .getBytes(StandardCharsets.UTF_8),
                List.of());
    }

    private static CdsExportPreventionScopePlanner.Result plan(
            List<CdsExportCapturedTextRowDto> rows) throws IOException {
        return new CdsExportPreventionScopePlanner().plan(27, classifier(), rows);
    }

    // otherPreventions is the PastHealth screening selection, captured and exported as PastHealth
    // procedures; it is not an excluded remainder (review findings F1/P1).
    @Test
    void shouldVerifyPartitionsEveryNativeMetadataOccurrenceIncludingH1n1AndUnknownTypes_forPreventionScopePlannerContract() throws Exception {
        var result =
                plan(
                        List.of(
                                row(-1, "Td", "0", null),
                                row(0, "PAP", "0", null),
                                row(1, "H1N1", null, null),
                                row(2, "Smoking", "0", null),
                                row(3, "unknown", "0", null)));
        // A type no item configures (OSCAR 19 data the migration left unmapped) is placed as an
        // immunization (CdsExportPreventionClassifier.place); it held the patient (UNKNOWN_TYPE).
        assertThat(result.immunizations()).containsExactlyInAnyOrder(-1, 1, 3);
        assertThat(result.otherPreventions()).containsExactlyInAnyOrder(0, 2);
        assertThat(result.reviews()).isEmpty();
        assertThat(result.rows()).isEqualTo(5);
        assertThat(result.representable()).isTrue();
    }

    @Test
    void shouldSelectEveryBundledScreeningType_forPastHealthCapture() throws Exception {
        byte[] xml;
        try (var input = getClass().getResourceAsStream("/oscar/prevention/PreventionItems.xml")) {
            assertThat(input).isNotNull();
            xml = input.readAllBytes();
        }
        var bundled = CdsExportPreventionClassifier.fromCaptured("a".repeat(64), xml, List.of());
        var names =
                List.of(
                        "Tuberculosis", "PAP", "HPV-CERVIX", "MAM", "PSA", "FOBT", "AAA",
                        "COLONOSCOPY", "LDCT", "BMD", "HIV", "HepB screen", "HepC screen", "VDRL",
                        "chlamydia", "ghonorrhea PCR", "PHV", "Smoking", "OtherB");
        var rows = new ArrayList<CdsExportCapturedTextRowDto>();
        for (int i = 0; i < names.size(); i++) rows.add(row(i + 1, names.get(i), "0", null));
        var result = new CdsExportPreventionScopePlanner().plan(27, bundled, rows);
        assertThat(result.otherPreventions()).hasSize(19);
        assertThat(result.immunizations()).isEmpty();
        assertThat(result.representable()).isTrue();
    }

    @Test
    void shouldVerifyAnEmptyCompleteMetadataSourceStaysEmptyRatherThanInventingAZeroDateOrFact_forPreventionScopePlannerContract()
            throws Exception {
        var result = plan(List.of());
        assertThat(result.rows()).isZero();
        assertThat(result.representable()).isTrue();
        assertThat(result.immunizations()).isEmpty();
        assertThat(result.otherPreventions()).isEmpty();
    }

    @Test
    void shouldVerifyExplicitFalseAndLegacyNull_withoutAProgramAreDistinctPreservedUnrestrictedStates()
            throws Exception {
        var result = plan(List.of(row(1, "Td", "0", "999"), row(2, "Td", null, null)));
        assertThat(result.immunizations()).containsExactlyInAnyOrder(1, 2);
        assertThat(result.reviews()).isEmpty();
        assertThat(plan(List.of(row(1, "Td", "0", null))).scopeSha256())
                .isNotEqualTo(plan(List.of(row(1, "Td", null, null))).scopeSha256());
    }

    // A malformed flag cannot be read under the chart's program rule, so it never provides
    // program authority, whatever the program.
    @ParameterizedTest
    @ValueSource(strings = {"2", "-1", "true", ""})
    void shouldVerifyUnknownRestrictionStatesNeverProvideProgramAuthority_forPreventionScopePlannerContract(String flag)
            throws Exception {
        for (String program : Arrays.asList("1", null)) {
            var result = plan(List.of(row(1, "Td", flag, program)));
            assertThat(result.immunizations()).isEmpty();
            assertThat(result.reviews())
                    .containsEntry(1, CdsExportPreventionScopePlanner.Review.PROGRAM_SCOPE);
            assertThat(result.representable()).isFalse();
        }
    }

    // OPEN-6: these rows used to be PROGRAM_SCOPE reviews that held the chart. The readers now
    // read them only after every exporting identity is known to work in the program (and the
    // mappers check it again), so the restriction is not a classification fact any more.
    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource(
            value = {"1,1", "NULL,1", "1,NULL", "1,-1"},
            nullValues = "NULL")
    void shouldClassifyARowRestrictedToAProgram_likeAnyOtherRow(String flag, String program)
            throws Exception {
        var result = plan(List.of(row(1, "Td", flag, program), row(2, "PAP", flag, program)));
        assertThat(result.immunizations()).containsExactly(1);
        assertThat(result.otherPreventions()).containsExactly(2);
        assertThat(result.reviews()).isEmpty();
    }

    @Test
    void shouldReadTheChartsProgramRule_forEveryFlagAndProgram() {
        var rule = new LinkedHashMap<List<String>, CdsExportPreventionScopePlanner.ProgramRestriction>();
        rule.put(Arrays.asList("1", "57"), new CdsExportPreventionScopePlanner.ProgramRestriction(false, "57"));
        rule.put(Arrays.asList(null, "57"), new CdsExportPreventionScopePlanner.ProgramRestriction(false, "57"));
        rule.put(Arrays.asList("1", "0"), new CdsExportPreventionScopePlanner.ProgramRestriction(false, "0"));
        rule.put(Arrays.asList("1", null), CdsExportPreventionScopePlanner.ProgramRestriction.NONE);
        rule.put(Arrays.asList("1", "-1"), CdsExportPreventionScopePlanner.ProgramRestriction.NONE);
        rule.put(Arrays.asList("0", "57"), CdsExportPreventionScopePlanner.ProgramRestriction.NONE);
        rule.put(Arrays.asList("0", "x"), CdsExportPreventionScopePlanner.ProgramRestriction.NONE);
        rule.put(Arrays.asList(null, null), CdsExportPreventionScopePlanner.ProgramRestriction.NONE);
        rule.put(Arrays.asList("2", null), CdsExportPreventionScopePlanner.ProgramRestriction.MALFORMED);
        rule.put(Arrays.asList("2", "57"), CdsExportPreventionScopePlanner.ProgramRestriction.MALFORMED);
        rule.put(Arrays.asList("1", "+57"), CdsExportPreventionScopePlanner.ProgramRestriction.MALFORMED);
        rule.put(Arrays.asList("1", "4294967296"), CdsExportPreventionScopePlanner.ProgramRestriction.MALFORMED);
        rule.forEach(
                (input, expected) ->
                        assertThat(
                                        CdsExportPreventionScopePlanner.ProgramRestriction.of(
                                                input.get(0), input.get(1)))
                                .as(String.valueOf(input))
                                .isEqualTo(expected));
    }

    @ParameterizedTest
    @NullAndEmptySource
    void shouldPlaceAMissingTypeAsAnImmunization_neverAsAnExcludedScreening(String type)
            throws Exception {
        var result = plan(List.of(row(1, type, "0", null)));
        assertThat(result.reviews()).isEmpty();
        assertThat(result.immunizations()).containsExactly(1);
        assertThat(result.otherPreventions()).isEmpty();
    }

    @Test
    void shouldPlaceAnUnknownLayoutAndAScreeningWithACode_byTheirConfiguredHeadingAndForm()
            throws Exception {
        // Both held the patient (UNSUPPORTED_LAYOUT, UNRESOLVED_NON_IMMUNIZATION_CODE). An item of
        // a form no layout renders, outside Screenings, is an immunization; a configured
        // screening stays a screening, its SNOMED concept carried.
        var withCode = changed(row(2, "PAP", "0", null), "snomedId", "not-in-frozen-catalogue");
        var result = plan(List.of(row(1, "future", "0", null), withCode));
        assertThat(result.reviews()).isEmpty();
        assertThat(result.immunizations()).containsExactly(1);
        assertThat(result.otherPreventions()).containsExactly(2);
    }

    @Test
    void shouldVerifyDuplicateOrReorderedMetadataCannotSilentlyCollapseIntoSets_forPreventionScopePlannerContract() {
        assertThatThrownBy(() -> plan(List.of(row(1, "Td", "0", null), row(1, "Td", "0", null))))
                .isInstanceOf(IOException.class);
        assertThatThrownBy(() -> plan(List.of(row(2, "Td", "0", null), row(1, "Td", "0", null))))
                .isInstanceOf(IOException.class);
    }

    @Test
    void shouldVerifyForeignOwnersWrongKeysExtraColumnsAndNoncanonicalIdsAreRejected_forPreventionScopePlannerContract() {
        var row = row(1, "Td", "0", null);
        var fields = new TreeMap<>(row.fields());
        fields.put("extra", "value");
        for (var invalid :
                List.of(
                        changed(row, "demographic_no", "28"),
                        changed(row, "id", "01"),
                        changed(row, "programNo", "+1"),
                        new CdsExportCapturedTextRowDto(
                                "preventions", row.recordKey(), row.fields()),
                        new CdsExportCapturedTextRowDto(row.table(), "wrong", row.fields()),
                        new CdsExportCapturedTextRowDto(row.table(), row.recordKey(), fields)))
            assertThatThrownBy(() -> plan(List.of(invalid)))
                    .isInstanceOf(IOException.class)
                    .hasMessage("CDS_EXPORT_PREVENTION_SCOPE_INVALID");
    }

    @Test
    void shouldVerifyAnEarlierReviewNeverHidesAForeignOrCorruptLaterRow_forPreventionScopePlannerContract() {
        assertThatThrownBy(
                        () ->
                                plan(
                                        List.of(
                                                row(1, "unknown", "0", null),
                                                changed(
                                                        row(2, "Td", "0", null),
                                                        "demographic_no",
                                                        "28"))))
                .isInstanceOf(IOException.class);
    }

    @Test
    void shouldVerifyInputFailure_afterAnEarlierReviewPropagatesRatherThanReturningAPartialPartition() {
        Iterable<CdsExportCapturedTextRowDto> failing =
                () ->
                        new Iterator<>() {
                            boolean first = true;

                            public boolean hasNext() {
                                if (!first) throw new IllegalStateException("LATE_SOURCE_FAILURE");
                                return true;
                            }

                            public CdsExportCapturedTextRowDto next() {
                                first = false;
                                return row(1, "unknown", "0", null);
                            }
                        };
        assertThatThrownBy(
                        () -> new CdsExportPreventionScopePlanner().plan(27, classifier(), failing))
                .hasMessage("LATE_SOURCE_FAILURE");
    }

    @Test
    void shouldVerifyHashesBindTheCompleteMetadataAndClassificationDefinitions_forPreventionScopePlannerContract() throws Exception {
        var rows = List.of(row(1, "Td", "0", null));
        var result = plan(rows);
        assertThat(result.scopeSha256()).hasSize(64);
        assertThat(result.sourceManifestSha256()).isEqualTo("a".repeat(64));
        var changed =
                CdsExportPreventionClassifier.fromCaptured(
                        "b".repeat(64),
                        "<preventions><item name='Td' layout='injection' healthCanadaType='Td'/></preventions>"
                                .getBytes(StandardCharsets.UTF_8),
                        List.of());
        assertThat(new CdsExportPreventionScopePlanner().plan(27, changed, rows).scopeSha256())
                .isNotEqualTo(result.scopeSha256());
        assertThat(result.toString()).doesNotContain("27", "Td", result.scopeSha256());
    }

    /**
     * A clinic configuration that files OtherA outside the Other heading, so the classification
     * alone cannot prove it a vaccine (the shipped placement is CATCH_ALL_INJECTION).
     */
    private static CdsExportPreventionClassifier withCatchAll() throws IOException {
        return CdsExportPreventionClassifier.fromCaptured(
                "a".repeat(64),
                "<preventions><item name='Td' layout='injection' healthCanadaType='Td'/><item name='OtherA' layout='injection' healthCanadaType=''/><item name='OtherB' layout='PAPMAM' headingName='Other'/></preventions>"
                        .getBytes(StandardCharsets.UTF_8),
                List.of());
    }

    @Test
    void shouldSelectANativeShippedCatchAllRow_asAnImmunizationWithoutAReceipt() throws Exception {
        // A30: the shipped OtherA ("Other immunization or injection", injection layout under
        // Other) is exported as an untyped immunization, never held, and needs no receipt.
        var shipped =
                CdsExportPreventionClassifier.fromCaptured(
                        "a".repeat(64),
                        "<preventions><item name='Td' layout='injection' healthCanadaType='Td'/><item name='OtherA' layout='injection' headingName='Other' healthCanadaType=''/><item name='OtherB' layout='PAPMAM' headingName='Other'/></preventions>"
                                .getBytes(StandardCharsets.UTF_8),
                        List.of());
        var result =
                new CdsExportPreventionScopePlanner()
                        .plan(
                                27,
                                shipped,
                                List.of(row(1, "OtherA", "0", null), row(2, "OtherB", "0", null)),
                                candidates -> {
                                    // A screening may still be an imported vaccine; the
                                    // classified catch-all is never asked about.
                                    assertThat(candidates).containsExactly(2);
                                    return Set.of();
                                });
        assertThat(result.immunizations()).containsExactly(1);
        assertThat(result.otherPreventions()).containsExactly(2);
        assertThat(result.reviews()).isEmpty();
        assertThat(result.representable()).isTrue();
    }

    // Review finding F10: the importer files a vaccine with an absent or unconfigured
    // ImmunizationType as OtherA, which the classification alone cannot prove in a configuration
    // that files OtherA elsewhere.
    @Test
    void shouldSelectAReceiptProvenImportedCatchAllVaccine_asAnImmunization() throws Exception {
        var asked = new ArrayList<Set<Integer>>();
        var result =
                new CdsExportPreventionScopePlanner()
                        .plan(
                                27,
                                withCatchAll(),
                                List.of(row(1, "OtherA", null, null), row(2, "Td", "0", null)),
                                candidates -> {
                                    asked.add(candidates);
                                    return Set.of(1);
                                });
        assertThat(asked).containsExactly(Set.of(1));
        assertThat(result.immunizations()).containsExactlyInAnyOrder(1, 2);
        assertThat(result.reviews()).isEmpty();
        assertThat(result.representable()).isTrue();
        assertThat(result.scopeSha256())
                .isNotEqualTo(
                        new CdsExportPreventionScopePlanner()
                                .plan(
                                        27,
                                        withCatchAll(),
                                        List.of(
                                                row(1, "OtherA", null, null),
                                                row(2, "Td", "0", null)))
                                .scopeSha256());
    }

    @Test
    void shouldPlaceAnUnprovenCatchAllRowAndAnUnknownType_asImmunizationsWithoutAReceipt()
            throws Exception {
        // They held the patient (CATEGORY_NOT_PROVEN, UNKNOWN_TYPE). OtherA filed outside Other
        // is recorded with the injection form, so it is an immunization by its form.
        var result =
                new CdsExportPreventionScopePlanner()
                        .plan(
                                27,
                                withCatchAll(),
                                List.of(row(1, "OtherA", "0", null), row(2, "unknown", "0", null)),
                                candidates -> Set.of());
        assertThat(result.reviews()).isEmpty();
        assertThat(result.immunizations()).containsExactlyInAnyOrder(1, 2);
        assertThat(result.representable()).isTrue();
    }

    @Test
    void shouldSelectAReceiptProvenImportedVaccine_whoseTypeTheConfigurationFilesAsAScreening()
            throws Exception {
        // A clinic that files the catch-all as a screening still has the vaccines its import
        // wrote there: the receipt makes the row an immunization, as it was imported.
        var asked = new ArrayList<Set<Integer>>();
        var result =
                new CdsExportPreventionScopePlanner()
                        .plan(
                                27,
                                withCatchAll(),
                                List.of(row(2, "OtherB", "0", null), row(3, "Td", "0", null)),
                                candidates -> {
                                    asked.add(candidates);
                                    return Set.of(2);
                                });
        assertThat(asked).containsExactly(Set.of(2));
        assertThat(result.immunizations()).containsExactlyInAnyOrder(2, 3);
        assertThat(result.otherPreventions()).isEmpty();
    }

    @Test
    void shouldNeverLetAnImportReceiptOverrideAProgramRestrictionOrAPlacedImmunization_forPreventionScopePlannerContract()
            throws Exception {
        var asked = new ArrayList<Set<Integer>>();
        var result =
                new CdsExportPreventionScopePlanner()
                        .plan(
                                27,
                                withCatchAll(),
                                List.of(
                                        row(1, "OtherA", "2", "5"),
                                        row(2, "OtherB", "0", null),
                                        row(3, "Td", "0", null)),
                                candidates -> {
                                    asked.add(candidates);
                                    return Set.of();
                                });
        // Only the screening is a candidate: neither the malformed restriction nor the
        // configured immunization is ever asked about.
        assertThat(asked).containsExactly(Set.of(2));
        assertThat(result.reviews())
                .containsExactlyEntriesOf(
                        Map.of(1, CdsExportPreventionScopePlanner.Review.PROGRAM_SCOPE));
        assertThat(result.otherPreventions()).containsExactly(2);
        assertThat(result.immunizations()).containsExactly(3);
    }

    @Test
    void shouldRefuseAReceiptProofForARowThatWasNotACandidate_forPreventionScopePlannerContract()
            throws IOException {
        var classifier = withCatchAll();
        var rows = List.of(row(1, "OtherA", "0", null), row(2, "Td", "0", null));
        assertThatThrownBy(
                        () ->
                                new CdsExportPreventionScopePlanner()
                                        .plan(27, classifier, rows, candidates -> Set.of(1, 2)))
                .isInstanceOf(IOException.class)
                .hasMessage("CDS_EXPORT_PREVENTION_SCOPE_INVALID");
    }

    @Test
    void shouldRefuseACorruptLaterRow_beforeAnyReceiptIsConsulted() throws IOException {
        var classifier = withCatchAll();
        var rows =
                List.of(
                        row(1, "OtherA", "0", null),
                        changed(row(2, "Td", "0", null), "demographic_no", "28"));
        assertThatThrownBy(
                        () ->
                                new CdsExportPreventionScopePlanner()
                                        .plan(
                                                27,
                                                classifier,
                                                rows,
                                                candidates -> {
                                                    throw new AssertionError("Consulted early");
                                                }))
                .isInstanceOf(IOException.class)
                .hasMessage("CDS_EXPORT_PREVENTION_SCOPE_INVALID");
    }

    private static CdsExportCapturedTextRowDto row(
            int id, String type, String flag, String program) {
        var values = new TreeMap<String, String>();
        values.put("id", Integer.toString(id));
        values.put("demographic_no", "27");
        values.put("prevention_type", type);
        values.put("snomedId", null);
        values.put("restrictToProgram", flag);
        values.put("programNo", program);
        return new CdsExportCapturedTextRowDto(
                "preventions_scope", CdsExportPatientTableSourceReader.key(id), values);
    }

    private static CdsExportCapturedTextRowDto changed(
            CdsExportCapturedTextRowDto row, String key, String value) {
        var fields = new TreeMap<>(row.fields());
        fields.put(key, value);
        return new CdsExportCapturedTextRowDto(row.table(), row.recordKey(), fields);
    }
}
