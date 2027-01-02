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
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport;
import io.github.carlos_emr.carlos.demographic.cds.contract.*;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.*;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsTemporal;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.*;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportRetainedReceiptVerificationDto.*;
import io.github.carlos_emr.carlos.utility.CdsImportKeys;
import java.nio.charset.StandardCharsets;
import java.io.*;
import java.nio.file.*;
import io.github.carlos_emr.carlos.commn.dto.CdsExportDemographicRowDto;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.*;
import java.util.*;
import org.junit.jupiter.api.*;

/** Multi-row projection/alias/deletion/mutation counterexamples; actual driver receipts are covered by the installed proof. */
public class CdsExportImmunizationFieldReconcilerUnitTest {
    @org.junit.jupiter.api.io.TempDir Path directory;
    private static final String SOURCE = "a".repeat(64),
            RUN = "123e4567-e89b-12d3-a456-426614174000",
            UNIT = "f".repeat(64),
            ADDRESS = RUN + ":" + UNIT;
    private static final ObjectMapper JSON =
            new ObjectMapper()
                    .registerModule(new JavaTimeModule())
                    .disable(
                            com.fasterxml.jackson.databind.SerializationFeature
                                    .WRITE_DATES_AS_TIMESTAMPS);
    private final CdsExportImmunizationFieldReconciler reconciler =
            new CdsExportImmunizationFieldReconciler();
    private CdsImmunizationDto source;
    private CdsExportPreventionClassifier definitions;
    private Map<String, String> oldRoot, currentRoot;
    private final Map<Integer, Map<String, String>> oldExtras = new LinkedHashMap<>(),
            currentExtras = new LinkedHashMap<>(),
            oldDates = new LinkedHashMap<>(),
            currentDates = new LinkedHashMap<>();
    private CdsExportRetainedIndexDto index;
    private CdsExportRetainedReceiptVerificationDto checked;
    private List<CdsExportNativeRowReceiptDto> witnesses;
    private boolean withBaseline = true;
    private String sourceType = "Td", nativeType = "Td";
    // #6198: the free-text provider and reminder date restored from a CARLOS sender's carrier.
    private String restoredProvider, restoredReminder;
    // The sender's own prevention type, restored from its carrier.
    private String restoredType;
    private boolean legacyPartial = true;
    private String importedNotes = "Original notes";
    private static final String CONFIGURATION =
            "<preventions><item name='Td' layout='injection' healthCanadaType='Td'/><item name='HB' layout='injection' healthCanadaType='HB'/></preventions>";
    private static final String CATCH_ALL_CONFIGURATION =
            "<preventions><item name='Td' layout='injection' healthCanadaType='Td'/><item name='HB' layout='injection' healthCanadaType='HB'/><item name='OtherA' layout='injection' headingName='Other' healthCanadaType=''/></preventions>";
    private String configuration = CONFIGURATION;

    @BeforeEach
    void prepare() throws Exception {
        prepare(CdsTemporal.parse(null, null, "2024-02-29", null, "Date"));
    }

    private void prepare(CdsTemporalDto date) throws Exception {
        var prepared =
                new CdsImmunizationDto(
                        "Original café vaccine",
                        sourceType,
                        "Original maker",
                        null,
                        "IM",
                        "Left arm",
                        "0.5 mL",
                        "00123456",
                        "DIN",
                        false,
                        "Original instructions",
                        importedNotes,
                        date,
                        restoredProvider,
                        restoredReminder,
                        List.of(),
                        restoredType);
        prepareProjection(prepared, List.of());
    }

    private void prepareProjection(
            CdsImmunizationDto prepared, List<CdsExportCapturedTextRowDto> catalogue) throws Exception {
        source = prepared;
        var date = source.date();
        definitions =
                CdsExportPreventionClassifier.fromCaptured(
                        SOURCE, configuration.getBytes(StandardCharsets.UTF_8), catalogue);
        oldRoot = new LinkedHashMap<>();
        CdsExportPatientTableReadSupport.Plan.PREVENTIONS_FULL
                .columns()
                .forEach(column -> oldRoot.put(column, null));
        oldRoot.putAll(
                Map.of(
                        "id",
                        "17",
                        "demographic_no",
                        "27",
                        "prevention_type",
                        nativeType,
                        "provider_no",
                        restoredProvider == null ? "" : "-1",
                        "deleted",
                        "0",
                        "never",
                        "0",
                        "refused",
                        "0",
                        "creator",
                        "AUDIT_ACTOR"));
        oldRoot.put("next_date", restoredReminder);
        var expected = CdsExportImmunizationDateProjection.expected(date);
        oldRoot.put(
                "prevention_date",
                expected.kind() == CdsExportImmunizationDateProjection.Kind.HISTORIC_ZONE_REQUIRED
                        ? "2024-02-29 12:34:56"
                        : expected.nativeAnchor());
        currentRoot = new LinkedHashMap<>(oldRoot);
        oldExtras.clear();
        currentExtras.clear();
        oldDates.clear();
        currentDates.clear();
        int id = 30;
        for (var entry :
                CdsExportImmunizationProjectionEvidence.expectedExtensions(source, legacyPartial).entrySet())
            if (entry.getValue() != null) {
                var row = extra(id++, entry.getKey(), entry.getValue());
                oldExtras.put(Integer.parseInt(row.get("id")), row);
                currentExtras.put(Integer.parseInt(row.get("id")), new LinkedHashMap<>(row));
            }
        if (legacyPartial && date.legacyPartialFormat() != null) {
            var row =
                    new LinkedHashMap<String, String>(
                            Map.of(
                                    "id",
                                    "70",
                                    "table_id",
                                    "17",
                                    "table_name",
                                    "4",
                                    "field_name",
                                    "7",
                                    "format",
                                    date.legacyPartialFormat()));
            oldDates.put(70, row);
            currentDates.put(70, new LinkedHashMap<>(row));
        }
    }

    /** Exercise the receipt fixture with the source and storage key from the import integration test. */
    public static void assertReexportable(
            Path directory, CdsImmunizationDto source, String storedType, String configuration,
            String picklist, String concept)
            throws Exception {
        var fixture = new CdsExportImmunizationFieldReconcilerUnitTest();
        fixture.directory = directory;
        fixture.legacyPartial = false;
        fixture.nativeType = storedType;
        fixture.configuration = configuration;
        fixture.prepareProjection(
                source,
                concept == null
                        ? List.of()
                        : List.of(CdsExportPreventionClassifierUnitTest.vaccine(1, picklist, concept)));
        var result = fixture.reconcile();
        assertThat(result.mapping().nativeRowRepresentable()).isTrue();
        assertThat(result.preparedPaths()).contains("ImmunizationType");
        for (var profile :
                io.github.carlos_emr.carlos.demographic.cds.contract.CdsLogicalProfile.values()) {
            var received = fixture.roundTrip(result.mapping().value(), profile);
            assertThat(received.date()).isEqualTo(source.date());
            assertThat(received.notes()).isEqualTo(source.notes());
            assertThat(received.type()).isEqualTo(source.type());
            assertThat(received.name()).isEqualTo(source.name());
        }
    }

    private CdsExportImmunizationFieldReconciler.Result reconcile() throws Exception {
        build();
        return invoke();
    }

    private CdsExportImmunizationFieldReconciler.Result invoke() throws Exception {
        return reconciler.reconcile(
                27,
                index,
                ADDRESS,
                checked,
                row("preventions", currentRoot),
                currentExtras.values().stream().map(value -> row("preventionsExt", value)).toList(),
                currentDates.values().stream()
                        .map(value -> row("prevention_precision", value))
                        .toList(),
                witnesses,
                definitions);
    }

    @Test
    void shouldVerifyUnchangedVerifiedProjectionUsesPreparedMeaningAndAccounts_forEveryNativeField()
            throws Exception {
        var result = reconcile();
        assertThat(result.mapping().nativeRowRepresentable()).isTrue();
        assertThat(result.mapping().value())
                .isEqualTo(new CdsExportPreparedImmunizationMapper().map(source));
        assertThat(result.mapping().fields()).hasSize(16 + 4 * oldExtras.size());
        assertThat(result.preparedPaths())
                .contains("ImmunizationName", "Date", "Notes", "ImmunizationCode");
    }

    @Test
    void shouldAccountRestoredProviderAndReminder_toTheRetainedCarrierWhileUnchanged()
            throws Exception {
        // #6198: the import restored the sender's "Other" provider and reminder date from
        // CARLOS.Prevention.Source.v1. Unchanged, they are the retained carrier's own values: the
        // re-export holds nothing and keeps the original standard elements.
        restore();
        var result = reconcile();
        assertThat(result.mapping().nativeRowRepresentable()).isTrue();
        assertThat(result.mapping().value())
                .isEqualTo(new CdsExportPreparedImmunizationMapper().map(source));
        assertThat(result.mapping().fields()).hasSize(16 + 4 * oldExtras.size());
        var provider = extensionId("providerName");
        for (var key :
                List.of(
                        parentKey("provider_no"),
                        parentKey("next_date"),
                        extensionKey(provider, "keyval"),
                        extensionKey(provider, "val"))) {
            var decision = result.mapping().fields().get(key);
            assertThat(decision.outcome())
                    .as(key.column())
                    .isEqualTo(CdsExportFieldAssessmentDto.Outcome.MAPPED);
            assertThat(decision.destination()).isEqualTo("ResidualInfo");
            assertThat(decision.rule()).isEqualTo("VERIFIED_UNCHANGED_PREPARED_FIELD_PROJECTION");
        }
    }

    @Test
    void shouldHoldARestoredProviderOrReminder_whenChangedAfterImport() throws Exception {
        // The retained carrier would restate the imported value beside a changed chart.
        for (var change :
                List.<java.util.function.Consumer<CdsExportImmunizationFieldReconcilerUnitTest>>of(
                        test -> test.currentRoot.put("next_date", "2025-03-31"),
                        test -> test.currentRoot.put("next_date", null),
                        test -> test.currentRoot.put("provider_no", "999998"),
                        test -> test.edit("providerName").put("val", "FAKE-Changed clinician"))) {
            restore();
            change.accept(this);
            var result = reconcile();
            assertThat(result.mapping().nativeRowRepresentable()).isFalse();
            assertThat(result.mapping().fields().values())
                    .anySatisfy(
                            decision ->
                                    assertThat(decision.rule())
                                            .isEqualTo(
                                                    "RESTORED_SOURCE_CONTEXT_CHANGED_REQUIRES_REVIEW"));
        }
    }

    @Test
    void shouldHoldARestoredReminder_thatTheSealedBaselineNeverHeld() throws Exception {
        restore();
        oldRoot.put("next_date", "2025-01-01");
        currentRoot.put("next_date", "2025-01-01");
        var result = reconcile();
        assertThat(result.mapping().nativeRowRepresentable()).isFalse();
        assertThat(result.mapping().fields().get(parentKey("next_date")).rule())
                .isEqualTo("PREPARED_NATIVE_PROJECTION_NOT_PROVEN");
    }

    private void restore() throws Exception {
        restoredProvider = "FAKE-Other  clinician café";
        restoredReminder = "2025-02-28";
        prepare(CdsTemporal.parse(null, null, "2024-02-29", null, "Date"));
    }

    private int extensionId(String key) {
        return currentExtras.entrySet().stream()
                .filter(entry -> key.equals(entry.getValue().get("keyval")))
                .findFirst()
                .orElseThrow()
                .getKey();
    }

    private static CdsExportNativeFieldKeyDto parentKey(String column) {
        return new CdsExportNativeFieldKeyDto(
                "preventions", CdsExportPatientTableSourceReader.key(17), column);
    }

    private static CdsExportNativeFieldKeyDto extensionKey(int id, String column) {
        return new CdsExportNativeFieldKeyDto(
                "preventionsExt", CdsExportPatientTableSourceReader.key(id), column);
    }

    /** As {@link #fixture(CdsTemporalDto, String)}, for a vaccine with restored context (#6198). */
    Fixture restoredFixture(CdsTemporalDto date, String currentNotes) throws Exception {
        restoredProvider = "FAKE-Other  clinician café";
        restoredReminder = "2025-02-28";
        prepare(date);
        return fixture(currentNotes);
    }

    @Test
    void shouldVerifyAnEditedCommentChangesOnlyNotesAndKeepsOtherProvenOriginalFields_forImmunizationFieldReconcilerContract() throws Exception {
        edit("comments").put("val", "Current café 😀\r\nnotes");
        var result = reconcile();
        assertThat(result.mapping().value().notes()).isEqualTo("Current café 😀\r\nnotes");
        assertThat(result.mapping().value().name()).isEqualTo(source.name());
        assertThat(result.mapping().value().date().lexical()).isEqualTo("2024-02-29");
        assertThat(result.currentPaths()).containsExactly("Notes");
    }

    @Test
    void shouldVerifyClearedAndEmptyCommentsDoNotResurrectOldNotes_forImmunizationFieldReconcilerContract() throws Exception {
        for (String text : Arrays.asList(null, "")) {
            edit("comments").put("val", text);
            var result = reconcile();
            // An emptied comment row is not a fact (review F5): no Notes, and never the old ones.
            assertThat(result.mapping().value().notes()).isNull();
            assertThat(result.currentPaths()).contains("Notes");
        }
    }

    @Test
    void shouldExportUnchangedImportedNotesInTheDictionaryGap_exactlyAsImported() throws Exception {
        // Owner decision (#56): Notes (text32K) the import accepted up to the schema's 32,768
        // characters are exported as imported when nobody changed them; the writer's gate held
        // them past the dictionary's 32,000 (CDS_EXPORT_IMMUNIZATION_VALUES_REQUIRES_REVIEW).
        for (int length : new int[] {32_001, 32_768}) {
            importedNotes = "n".repeat(length);
            prepare(CdsTemporal.parse(null, null, "2024-02-29", null, "Date"));
            var result = reconcile();
            assertThat(result.mapping().nativeRowRepresentable()).isTrue();
            assertThat(result.mapping().value().notes()).isEqualTo(importedNotes);
            assertThat(result.preparedPaths()).contains("Notes");
        }
        // The same length written as CARLOS text is refused at the writer: the native mapper
        // keeps CARLOS Notes within the dictionary's 32,000 (the rest exact in its carrier).
        var value = reconcile().mapping().value();
        var written =
                new io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportImmunizationDto(
                        value.name(),
                        value.type(),
                        value.manufacturer(),
                        value.lot(),
                        value.route(),
                        value.site(),
                        value.dose(),
                        value.code(),
                        value.codeSystem(),
                        value.date(),
                        value.refused(),
                        value.instructions(),
                        importedNotes);
        CdsExportImmunizationXmlWriter.validate(written, true);
        assertThatThrownBy(() -> CdsExportImmunizationXmlWriter.validate(written, false))
                .hasMessage("CDS_EXPORT_IMMUNIZATION_VALUES_REQUIRES_REVIEW");
    }

    @Test
    void shouldVerifyChangedNativeNameNeverReplaysTheOldImportedName_forImmunizationFieldReconcilerContract() throws Exception {
        edit("cdsName").put("val", "Current brand");
        assertThat(reconcile().mapping().value().name()).isEqualTo("Current brand");
    }

    @Test
    void shouldVerifyChangingRefusalDoesNotChangeUnrelatedPreparedText_forImmunizationFieldReconcilerContract() throws Exception {
        currentRoot.put("refused", "1");
        var result = reconcile();
        assertThat(result.mapping().value().refused()).isTrue();
        assertThat(result.mapping().value().notes()).isEqualTo(source.notes());
        assertThat(result.currentPaths()).contains("RefusedFlag");
    }

    @Test
    void shouldVerifyAnUnchangedDateShiftIsNotUndone_byTheOriginalDateHint() throws Exception {
        prepare(
                CdsTemporal.shift(
                        CdsTemporal.parse(null, null, "2024-02-29", null, "Date"), 1, "Date"));
        var result = reconcile();
        assertThat(result.mapping().value().date().lexical()).isEqualTo("2024-03-01");
        var hint = edit("cdsDateOriginal");
        var field =
                new CdsExportNativeFieldKeyDto(
                        "preventionsExt",
                        CdsExportPatientTableSourceReader.key(Integer.parseInt(hint.get("id"))),
                        "val");
        assertThat(result.mapping().fields().get(field).outcome())
                .isEqualTo(CdsExportFieldAssessmentDto.Outcome.OPERATIONAL);
    }

    @Test
    void shouldVerifyAnEditedUnrelatedCommentKeepsAProvenOriginalFractionalClock_forImmunizationFieldReconcilerContract() throws Exception {
        prepare(CdsTemporal.parse(null, null, null, "2024-02-29T12:34:56.1200", "Date"));
        edit("comments").put("val", "Current note");
        var result = reconcile();
        assertThat(result.mapping().value().date().lexical()).isEqualTo("2024-02-29T12:34:56.1200");
        assertThat(result.mapping().value().notes()).isEqualTo("Current note");
    }

    @Test
    void shouldVerifyEditedClockCannotSilentlyDiscardAnOriginalFraction_forImmunizationFieldReconcilerContract() throws Exception {
        prepare(CdsTemporal.parse(null, null, null, "2024-02-29T12:34:56.1200", "Date"));
        currentRoot.put("prevention_date", "2024-03-01 12:34:57");
        assertThat(reconcile().mapping().value()).isNull();
    }

    @Test
    void shouldVerifyHistoricOffsetCannotBeReconstructed_fromTheCurrentJvmZone() throws Exception {
        prepare(CdsTemporal.parse(null, null, null, "2024-02-29T12:34:56.1200-05:00", "Date"));
        assertThat(reconcile().mapping().value()).isNull();
    }

    @Test
    void shouldVerifyYearAndMonthStayPartial_insteadOfReplayingAnchorDayAndClock() throws Exception {
        for (CdsTemporalDto date :
                List.of(
                        CdsTemporal.parse("2024", null, null, null, "Date"),
                        CdsTemporal.parse(null, "2024-02", null, null, "Date"))) {
            prepare(date);
            var result = reconcile();
            assertThat(result.mapping().value().date())
                    .isEqualTo(new CdsExportPreparedTemporalMapper().map(date, true));
            assertThat(result.mapping().fields()).hasSize(16 + 4 * oldExtras.size() + 5);
        }
    }

    @Test
    void shouldRecoverSourceDateAndNotes_whenFirstDayCommentsAreProven() throws Exception {
        legacyPartial = false;
        prepare(CdsTemporal.parse(null, "2019-05", null, null, "Date"));
        assertThat(edit("comments").get("val")).startsWith("Original notes\nImported date");
        var result = reconcile();
        assertThat(result.mapping().value().date().lexical()).isEqualTo("2019-05");
        assertThat(result.mapping().value().notes()).isEqualTo(importedNotes);
        assertThat(result.preparedPaths()).contains("Date", "Notes");
    }

    @Test
    void shouldRequireReview_whenNeitherPartialRowNorPlaceholderNoteWasReceipted() throws Exception {
        prepare(CdsTemporal.parse("2019", null, null, null, "Date"));
        oldDates.clear();
        currentDates.clear();
        assertThat(reconcile().mapping().value()).isNull();
    }

    @Test
    void shouldVerifyChangedPrecisionRemainsReview_insteadOfChoosingTheAnchor() throws Exception {
        prepare(CdsTemporal.parse("2024", null, null, null, "Date"));
        currentDates.get(70).put("format", "YYYY-MM");
        assertThat(reconcile().mapping().value()).isNull();
    }

    @Test
    void shouldVerifyDeletingAnOriginalNativeChildRequiresReviewRatherThanAnEmptySuccess_forImmunizationFieldReconcilerContract() {
        currentExtras.remove(Integer.parseInt(edit("comments").get("id")));
        assertThatThrownBy(this::reconcile)
                .hasMessage("CDS_EXPORT_IMMUNIZATION_DELETION_REQUIRES_REVIEW");
    }

    @Test
    void shouldVerifyChangingAnExtensionKeyCannotMoveAnOldCommentIntoAnotherStandardField_forImmunizationFieldReconcilerContract() throws Exception {
        edit("comments").put("keyval", "instructions");
        assertThat(reconcile().mapping().value()).isNull();
    }

    @Test
    void shouldVerifyDuplicateCurrentKeysRetainReview_insteadOfFirstLastOrConcatenation() throws Exception {
        currentExtras.put(90, extra(90, "comments", "A second comment"));
        assertThat(reconcile().mapping().value()).isNull();
    }

    @Test
    void shouldVerifyANewExplicitDinMustNotBeOverwritten_withAnAbsentOldCode() throws Exception {
        source =
                new CdsImmunizationDto(
                        source.name(),
                        source.type(),
                        source.manufacturer(),
                        source.lot(),
                        source.route(),
                        source.site(),
                        source.dose(),
                        null,
                        null,
                        source.refused(),
                        source.instructions(),
                        source.notes(),
                        source.date());
        for (String key : List.of("cdsCode", "cdsCodeSystem")) {
            int id = Integer.parseInt(edit(key).get("id"));
            oldExtras.remove(id);
            currentExtras.remove(id);
        }
        currentExtras.put(90, extra(90, "din", "00987654"));
        assertThat(reconcile().mapping().value().code()).isEqualTo("00987654");
    }

    @Test
    void shouldVerifyAnAdditionalDinCannotSilentlyReplaceOrDisappearBehindAnExistingImportedDin_forImmunizationFieldReconcilerContract()
            throws Exception {
        currentExtras.put(90, extra(90, "din", "00987654"));
        assertThat(reconcile().mapping().value()).isNull();
    }

    @Test
    void shouldVerifyAChangedClinicalProviderOrUnsupportedStatusCannotBeCleared_byUnchangedPreparedFields()
            throws Exception {
        currentRoot.put("provider_name", "Recorded administering clinician");
        assertThat(reconcile().mapping().value()).isNull();
        currentRoot.put("provider_name", null);
        currentRoot.put("refused", "3");
        assertThat(reconcile().mapping().value()).isNull();
    }

    @Test
    void shouldReexportAnUnchangedVaccineWhoseTypeTheImportRestored_withoutHolding()
            throws Exception {
        // The import restored a CARLOS sender's own type, which no item here configures and the
        // untyped source element does not name. The sealed preparation proves it; today's
        // configuration has no declaration to compare.
        sourceType = null;
        nativeType = "Pertussis (O19)";
        restoredType = "Pertussis (O19)";
        prepare(CdsTemporal.parse(null, null, "2024-02-29", null, "Date"));
        var result = reconcile();
        assertThat(result.mapping().nativeRowRepresentable()).isTrue();
        assertThat(result.mapping().value().type()).isNull();
        assertThat(result.preparedPaths()).contains("ImmunizationType", "ImmunizationName");
        // A type changed in place after the import is not the restored one.
        currentRoot.put("prevention_type", "Td");
        assertThat(reconcile().mapping().value()).isNull();
    }

    @Test
    void shouldVerifyAChangedNativeTypeCannotKeepAnOldContradictoryPreparedType_forImmunizationFieldReconcilerContract() throws Exception {
        currentRoot.put("prevention_type", "HB");
        assertThat(reconcile().mapping().value()).isNull();
    }

    @Test
    void shouldVerifyMissingFieldBaselinesAllowOnlyActuallyUnchangedQualifiedLegacyReceipts_forImmunizationFieldReconcilerContract() throws Exception {
        withBaseline = false;
        assertThat(reconcile().mapping().value()).isNotNull();
        edit("comments").put("val", "Changed");
        assertThatThrownBy(this::reconcile)
                .hasMessage("CDS_EXPORT_IMMUNIZATION_FIELD_BASELINE_REQUIRED");
    }

    @Test
    void shouldVerifyAPreparedValueThatNeverProjectedIntoItsClaimedBaselineIsReview_forImmunizationFieldReconcilerContract() throws Exception {
        oldExtras
                .get(Integer.parseInt(edit("comments").get("id")))
                .put("val", "Different baseline text");
        assertThat(reconcile().mapping().value()).isNull();
    }

    @Test
    void shouldVerifyUnknownAddedClinicalExtensionsRemainExplicitlyUnmapped_forImmunizationFieldReconcilerContract() throws Exception {
        currentExtras.put(90, extra(90, "customClinicalField", "Exact value"));
        assertThat(reconcile().mapping().value()).isNull();
    }

    @Test
    void shouldVerifyAForeignCatalogueGenerationCannotSupplyOtherwiseIdenticalTypeMeaning_forImmunizationFieldReconcilerContract() throws Exception {
        build();
        definitions =
                CdsExportPreventionClassifier.fromCaptured(
                        "b".repeat(64),
                        "<preventions><item name='Td' layout='injection' healthCanadaType='Td'/></preventions>"
                                .getBytes(StandardCharsets.UTF_8),
                        List.of());
        assertThatThrownBy(this::invoke)
                .hasMessage("CDS_EXPORT_IMMUNIZATION_RECONCILIATION_SCOPE_INVALID");
    }

    @Test
    void shouldVerifyAForeignReceiptGenerationCannotBeRelabelledAsTheCurrentCapture_forImmunizationFieldReconcilerContract() throws Exception {
        build();
        checked =
                new CdsExportRetainedReceiptVerificationDto(
                        "b".repeat(64),
                        checked.units(),
                        checked.unchangedUnits(),
                        checked.reviewUnits());
        assertThatThrownBy(this::invoke)
                .hasMessage("CDS_EXPORT_IMMUNIZATION_RECONCILIATION_SCOPE_INVALID");
    }

    @Test
    void shouldVerifyNewOrdinaryOptionalFieldsMustNotDisappearBehindAbsentPreparedValues_forImmunizationFieldReconcilerContract() throws Exception {
        source =
                new CdsImmunizationDto(
                        source.name(),
                        source.type(),
                        null,
                        source.lot(),
                        source.route(),
                        source.site(),
                        source.dose(),
                        source.code(),
                        source.codeSystem(),
                        source.refused(),
                        source.instructions(),
                        source.notes(),
                        source.date());
        int id = Integer.parseInt(edit("manufacture").get("id"));
        oldExtras.remove(id);
        currentExtras.remove(id);
        currentExtras.put(90, extra(90, "manufacture", "New recorded maker"));
        assertThat(reconcile().mapping().value().manufacturer()).isEqualTo("New recorded maker");
    }

    @Test
    void shouldVerifyUnknownDateDoesNotBecomeTheNativeCreationOrModificationClock_forImmunizationFieldReconcilerContract() throws Exception {
        prepare(CdsTemporalDto.unknown());
        oldRoot.put("creation_date", "2020-01-01 12:34:56");
        oldRoot.put("lastUpdateDate", "2026-01-01 12:34:56");
        currentRoot = new LinkedHashMap<>(oldRoot);
        assertThat(reconcile().mapping().value().date().precision())
                .isEqualTo(CdsExportDateDto.Precision.ABSENT);
    }

    @Test
    void shouldVerifyNumericTimestampTransportCannotPretendItPreservedAnOriginalOffset_forImmunizationFieldReconcilerContract() throws Exception {
        prepare(CdsTemporal.parse(null, null, null, "2024-02-29T12:34:56.1200-05:00", "Date"));
        build();
        String id = CdsImportKeys.hash(RUN, UNIT);
        var tables = new TreeMap<String, Map<String, CdsExportCapturedTextRowDto>>(index.tables());
        var prior = tables.get("cds_import_preparation").get(id);
        var fields = new TreeMap<>(prior.fields());
        String numeric =
                new ObjectMapper().registerModule(new JavaTimeModule()).writeValueAsString(source);
        fields.put("payload", numeric);
        fields.put(
                "digest",
                CdsPreparationSeal.digest(
                        CdsImmunizationDto.class.getName(),
                        fields.get("source_digest"),
                        fields.get("options_digest"),
                        fields.get("ruleset_digest"),
                        numeric));
        tables.put(
                "cds_import_preparation",
                Map.of(id, new CdsExportCapturedTextRowDto("cds_import_preparation", id, fields)));
        index =
                new CdsExportRetainedIndexDto(
                        index.sourceManifestSha256(),
                        index.metadataRows(),
                        index.metadataBytes(),
                        tables,
                        index.appliedUnits(),
                        index.references(),
                        index.nativeParents());
        assertThatThrownBy(this::invoke).hasMessage("CDS_EXPORT_PREPARED_TEMPORAL_REQUIRES_REVIEW");
    }

    @Test
    void shouldVerifyReconciledCurrentNotesAndOriginalFractionReachTheActualReceivingParser_forImmunizationFieldReconcilerContract() throws Exception {
        prepare(CdsTemporal.parse(null, null, null, "2024-02-29T12:34:56.1200", "Date"));
        edit("comments").put("val", "Current café 😀\r\nnotes");
        var value = reconcile().mapping().value();
        for (var profile :
                io.github.carlos_emr.carlos.demographic.cds.contract.CdsLogicalProfile.values()) {
            var received = roundTrip(value, profile);
            assertThat(received.notes()).isEqualTo("Current café 😀\r\nnotes");
            assertThat(received.date().original()).isEqualTo("2024-02-29T12:34:56.1200");
            assertThat(received.name()).isEqualTo(source.name());
            assertThat(received.code()).isEqualTo(source.code());
        }
    }

    @Test
    void shouldVerifyReconciledDateShiftIsAppliedExactlyOnce_acrossExportAndReceivingNormalization()
            throws Exception {
        prepare(
                CdsTemporal.shift(
                        CdsTemporal.parse(null, null, "2024-02-29", null, "Date"), 1, "Date"));
        edit("comments").put("val", "");
        var received =
                roundTrip(
                        reconcile().mapping().value(),
                        io.github.carlos_emr.carlos.demographic.cds.contract.CdsLogicalProfile
                                .ONTARIO_MD_5_2);
        assertThat(received.date().original()).isEqualTo("2024-03-01");
        assertThat(received.date().earliest()).isEqualTo(source.date().earliest());
        assertThat(received.date().appliedShiftDays()).isZero();
        // The emptied comment writes no Notes element (review F5).
        assertThat(received.notes()).isNull();
    }

    @Test
    void shouldVerifyANewDinSurvivesReconciliationSerializationAndReceivingImport_forImmunizationFieldReconcilerContract() throws Exception {
        source =
                new CdsImmunizationDto(
                        source.name(),
                        source.type(),
                        source.manufacturer(),
                        source.lot(),
                        source.route(),
                        source.site(),
                        source.dose(),
                        null,
                        null,
                        source.refused(),
                        source.instructions(),
                        source.notes(),
                        source.date());
        for (String key : List.of("cdsCode", "cdsCodeSystem")) {
            int id = Integer.parseInt(edit(key).get("id"));
            oldExtras.remove(id);
            currentExtras.remove(id);
        }
        currentExtras.put(90, extra(90, "din", "00987654"));
        var received =
                roundTrip(
                        reconcile().mapping().value(),
                        io.github.carlos_emr.carlos.demographic.cds.contract.CdsLogicalProfile
                                .ONTARIO_MD_5_2);
        assertThat(received.code()).isEqualTo("00987654");
        assertThat(received.codeSystem()).isEqualTo("DIN");
    }

    @Test
    void shouldVerifyRowsEdited_afterReceiptVerificationCannotBorrowTheEarlierWitnesses() throws Exception {
        build();
        edit("comments").put("val", "Edited after receipt verification");
        assertThatThrownBy(this::invoke)
                .hasMessage("CDS_EXPORT_IMMUNIZATION_PROJECTION_EVIDENCE_INVALID");
    }

    @Test
    void shouldVerifyASecondAppliedUnitCannotClaimTheSameNativeParent_withoutAliasReview() throws Exception {
        build();
        String other = RUN + ":" + "e".repeat(64);
        var references = new TreeMap<>(index.references());
        references.put(other, references.get(ADDRESS));
        var units = new HashSet<>(index.appliedUnits());
        units.add(other);
        index =
                new CdsExportRetainedIndexDto(
                        index.sourceManifestSha256(),
                        index.metadataRows(),
                        index.metadataBytes(),
                        index.tables(),
                        units,
                        references,
                        index.nativeParents());
        var checkedUnits = new TreeMap<>(checked.units());
        checkedUnits.put(other, checkedUnits.get(ADDRESS));
        var unchanged = new HashSet<>(checked.unchangedUnits());
        unchanged.add(other);
        checked =
                new CdsExportRetainedReceiptVerificationDto(
                        checked.sourceManifestSha256(),
                        checkedUnits,
                        unchanged,
                        checked.reviewUnits());
        assertThatThrownBy(this::invoke)
                .hasMessage("CDS_EXPORT_IMMUNIZATION_ALIAS_REQUIRES_REVIEW");
    }

    /**
     * Review finding F10: the importer files a vaccine whose ImmunizationType is absent or not
     * configured as the catch-all OtherA. Its sealed baseline witnesses that projection, so the
     * original elements are exported (an absent type stays absent) and survive the receiving
     * parser; a native type change still holds the patient.
     */
    private void catchAll(String type) throws Exception {
        sourceType = type;
        nativeType = "OtherA";
        configuration = CATCH_ALL_CONFIGURATION;
        prepare();
    }

    @Test
    void shouldExportAnImportedCatchAllVaccineWithoutAType_fromItsOriginalElements() throws Exception {
        catchAll(null);
        var result = reconcile();
        assertThat(result.mapping().nativeRowRepresentable()).isTrue();
        assertThat(result.mapping().value())
                .isEqualTo(new CdsExportPreparedImmunizationMapper().map(source));
        assertThat(result.mapping().value().type()).isNull();
        assertThat(result.preparedPaths()).contains("ImmunizationType", "ImmunizationName");
        var key =
                new CdsExportNativeFieldKeyDto(
                        "preventions",
                        CdsExportPatientTableSourceReader.key(17),
                        "prevention_type");
        assertThat(result.mapping().fields().get(key).outcome())
                .isEqualTo(CdsExportFieldAssessmentDto.Outcome.MAPPED);
        for (var profile :
                io.github.carlos_emr.carlos.demographic.cds.contract.CdsLogicalProfile.values()) {
            var received = roundTrip(result.mapping().value(), profile);
            assertThat(received.type()).isNull();
            assertThat(received.name()).isEqualTo(source.name());
            assertThat(received.code()).isEqualTo(source.code());
            assertThat(received.date().original()).isEqualTo("2024-02-29");
        }
    }

    @Test
    void shouldExportAnImportedCatchAllVaccine_withItsUnconfiguredOriginalType() throws Exception {
        catchAll("Chol-O");
        edit("comments").put("val", "Current notes");
        var value = reconcile().mapping().value();
        assertThat(value).isNotNull();
        var received =
                roundTrip(
                        value,
                        io.github.carlos_emr.carlos.demographic.cds.contract.CdsLogicalProfile
                                .ONTARIO_MD_5_2);
        assertThat(received.type()).isEqualTo("Chol-O");
        assertThat(received.notes()).isEqualTo("Current notes");
    }

    @Test
    void shouldHoldAnImportedCatchAllVaccine_whenItsNativeTypeChanged() throws Exception {
        catchAll(null);
        currentRoot.put("prevention_type", "HB");
        var result = reconcile();
        assertThat(result.mapping().value()).isNull();
        var key =
                new CdsExportNativeFieldKeyDto(
                        "preventions",
                        CdsExportPatientTableSourceReader.key(17),
                        "prevention_type");
        assertThat(result.mapping().fields().get(key).rule())
                .isEqualTo("PREPARED_NATIVE_PROJECTION_NOT_PROVEN");
    }

    @Test
    void shouldReexportAnExactImportedGenericType_whenNoXmlDefinitionExists() throws Exception {
        sourceType = "DTaP";
        nativeType = "DTaP";
        prepare();
        assertThat(reconcile().mapping().value()).isNull();
        definitions = CdsExportPreventionClassifier.fromCaptured(
                SOURCE, configuration.getBytes(StandardCharsets.UTF_8),
                List.of(CdsExportPreventionClassifierUnitTest.vaccine(1, nativeType, "123")));
        var result = reconcile();
        assertThat(result.mapping().nativeRowRepresentable()).isTrue();
        assertThat(result.mapping().value().type()).isEqualTo("DTaP");
        currentRoot.put("prevention_type", "Td");
        assertThat(reconcile().mapping().value()).isNull();
    }

    @Test
    void shouldStillRequireTheDeclaredTypeToMatch_forAnImportedConfiguredVaccine() throws Exception {
        // Outside the catch-all, today's declaration must still match the original type.
        sourceType = "HB";
        prepare();
        assertThat(reconcile().mapping().value()).isNull();
    }

    private CdsImmunizationDto roundTrip(
            CdsExportImmunizationDto value,
            io.github.carlos_emr.carlos.demographic.cds.contract.CdsLogicalProfile profile)
            throws Exception {
        var patient = new LinkedHashMap<String, String>();
        CdsExportDemographicRowDto.COLUMNS.forEach(column -> patient.put(column, null));
        patient.putAll(
                Map.of(
                        "first_name",
                        "Synthetic",
                        "last_name",
                        "Fixture",
                        "year_of_birth",
                        "1980",
                        "month_of_birth",
                        "01",
                        "date_of_birth",
                        "01",
                        "patient_status",
                        "AC",
                        "sex",
                        "U"));
        var demographic =
                new CdsExportDemographicMapper().map(new CdsExportDemographicRowDto(27, patient));
        var selected =
                Set.of(
                        io.github.carlos_emr.carlos.demographic.cds.contract.CdsCategory
                                .DEMOGRAPHICS,
                        io.github.carlos_emr.carlos.demographic.cds.contract.CdsCategory
                                .IMMUNIZATIONS);
        var sections =
                List.of(
                        new CdsExportXmlComposer.Section(
                                new CdsExportIdentityDto(
                                        "a".repeat(64),
                                        io.github.carlos_emr.carlos.demographic.cds.contract
                                                .CdsCategory.DEMOGRAPHICS,
                                        "b".repeat(64)),
                                xml -> new CdsExportDemographicXmlWriter().write(demographic, xml)),
                        new CdsExportXmlComposer.Section(
                                new CdsExportIdentityDto(
                                        "a".repeat(64),
                                        io.github.carlos_emr.carlos.demographic.cds.contract
                                                .CdsCategory.IMMUNIZATIONS,
                                        "c".repeat(64)),
                                xml -> new CdsExportImmunizationXmlWriter().write(value, xml)));
        var output = new ByteArrayOutputStream();
        new CdsExportXmlComposer()
                .compose(
                        output,
                        "d".repeat(64),
                        "a".repeat(64),
                        "2026.08.0-test",
                        profile,
                        selected,
                        sections.iterator(),
                        ignored -> {},
                        1L << 20,
                        () -> {});
        new io.github.carlos_emr.carlos.demographic.cdsexport.validator.CdsExportXmlValidator()
                .validate(
                        new ByteArrayInputStream(output.toByteArray()),
                        "27",
                        selected,
                        "2026.08.0-test",
                        profile,
                        ignored -> {},
                        () -> {});
        var input =
                Files.write(directory.resolve(UUID.randomUUID() + ".xml"), output.toByteArray());
        var records = new ArrayList<CdsRecordDto>();
        new CdsXmlParser()
                .parse(
                        input,
                        directory.resolve(UUID.randomUUID().toString()),
                        CdsInputLimitsDto.defaults(),
                        () -> false,
                        records::add);
        return new CdsClinicalNormalizationService(new CdsFieldParser())
                .immunization(records.get(1));
    }

    record Fixture(
            CdsExportRetainedIndexDto index,
            CdsExportRetainedReceiptVerificationDto checked,
            CdsExportImmunizationFieldReconciler.Result decision,
            CdsImmunizationDto source,
            CdsExportCapturedTextRowDto parent,
            List<CdsExportCapturedTextRowDto> extensions,
            List<CdsExportCapturedTextRowDto> precision,
            List<CdsExportNativeRowReceiptDto> witnesses,
            CdsExportPreventionClassifier definitions) {}

    Fixture fixture(CdsTemporalDto date, String currentNotes) throws Exception {
        prepare(date);
        return fixture(currentNotes);
    }

    /** An imported vaccine filed as the catch-all OtherA, with the given original type. */
    Fixture catchAllFixture(CdsTemporalDto date, String type, String currentNotes)
            throws Exception {
        sourceType = type;
        nativeType = "OtherA";
        configuration = CATCH_ALL_CONFIGURATION;
        prepare(date);
        return fixture(currentNotes);
    }

    static String catchAllConfiguration() {
        return CATCH_ALL_CONFIGURATION;
    }

    private Fixture fixture(String currentNotes) throws Exception {
        edit("comments").put("val", currentNotes);
        var result = reconcile();
        return new Fixture(
                index,
                checked,
                result,
                source,
                row("preventions", currentRoot),
                currentExtras.values().stream().map(value -> row("preventionsExt", value)).toList(),
                currentDates.values().stream()
                        .map(value -> row("prevention_precision", value))
                        .toList(),
                witnesses,
                definitions);
    }

    private Map<String, String> edit(String key) {
        return currentExtras.values().stream()
                .filter(row -> key.equals(row.get("keyval")))
                .findFirst()
                .orElseThrow();
    }

    private void build() throws Exception {
        var oldStates = new ArrayList<CdsNativeRowState>();
        oldStates.add(state("preventions", oldRoot));
        oldExtras.values().forEach(value -> oldStates.add(state("preventionsExt", value)));
        oldDates.values().forEach(value -> oldStates.add(state("partial_date", value)));
        var current = new LinkedHashMap<String, CdsNativeRowState>();
        var states = new ArrayList<CdsNativeRowState>();
        states.add(state("preventions", currentRoot));
        currentExtras.values().forEach(value -> states.add(state("preventionsExt", value)));
        currentDates.values().forEach(value -> states.add(state("partial_date", value)));
        states.forEach(value -> current.put(value.table() + "/" + value.id(), value));
        var refs =
                oldStates.stream()
                        .map(
                                value ->
                                        new CdsExportRetainedIndexDto.Reference(
                                                value.table(), value.id(), value.digest()))
                        .toList();
        String references = JSON.writeValueAsString(Map.of("protocol", 2, "refs", refs)),
                target = sha(references),
                payload = JSON.writeValueAsString(source),
                sourceDigest = "c".repeat(64),
                options = "d".repeat(64),
                ruleset = "e".repeat(64),
                id = CdsImportKeys.hash(RUN, UNIT);
        var unit =
                new LinkedHashMap<String, String>(
                        Map.of(
                                "id",
                                id,
                                "run_id",
                                RUN,
                                "unit_key",
                                UNIT,
                                "category",
                                "Immunizations",
                                "state",
                                "COMMITTED",
                                "source_digest",
                                sourceDigest,
                                "target_references",
                                references,
                                "target_digest",
                                target));
        unit.put(
                "native_baseline",
                withBaseline ? CdsNativeBaselineCodec.encode(references, target, oldStates) : null);
        var preparation =
                Map.of(
                        "id",
                        id,
                        "run_id",
                        RUN,
                        "unit_key",
                        UNIT,
                        "source_digest",
                        sourceDigest,
                        "options_digest",
                        options,
                        "ruleset_digest",
                        ruleset,
                        "payload_type",
                        CdsImmunizationDto.class.getName(),
                        "payload",
                        payload,
                        "digest",
                        CdsPreparationSeal.digest(
                                CdsImmunizationDto.class.getName(),
                                sourceDigest,
                                options,
                                ruleset,
                                payload));
        var tables =
                Map.of(
                        "cds_import_unit",
                        Map.of(id, new CdsExportCapturedTextRowDto("cds_import_unit", id, unit)),
                        "cds_import_preparation",
                        Map.of(
                                id,
                                new CdsExportCapturedTextRowDto(
                                        "cds_import_preparation", id, preparation)),
                        "cds_import_run",
                        Map.of(
                                RUN,
                                new CdsExportCapturedTextRowDto(
                                        "cds_import_run",
                                        RUN,
                                        Map.of(
                                                "id",
                                                RUN,
                                                "options_digest",
                                                options,
                                                "ruleset_digest",
                                                ruleset))));
        index =
                new CdsExportRetainedIndexDto(
                        SOURCE, 3, 4096, tables, Set.of(ADDRESS), Map.of(ADDRESS, refs), Map.of());
        var comparisons = new ArrayList<CheckedReference>();
        boolean same = true;
        for (int i = 0; i < refs.size(); i++) {
            var ref = refs.get(i);
            var now = current.get(ref.table() + "/" + ref.id());
            if (now == null) {
                comparisons.add(new CheckedReference(ref, null, Reason.ROW_NOT_IN_CAPTURE));
                same = false;
            } else {
                boolean equal = ref.digest().equals(now.digest());
                same &= equal;
                comparisons.add(
                        new CheckedReference(
                                ref,
                                now.digest(),
                                equal ? Reason.UNCHANGED_ROW : Reason.CHANGED_ROW,
                                CdsNativeRowComparison.compare(oldStates.get(i), now)));
            }
        }
        checked =
                new CdsExportRetainedReceiptVerificationDto(
                        SOURCE,
                        Map.of(ADDRESS, comparisons),
                        same ? Set.of(ADDRESS) : Set.of(),
                        same ? Set.of() : Set.of(ADDRESS));
        witnesses =
                states.stream()
                        .map(
                                value ->
                                        new CdsExportNativeRowReceiptDto(
                                                value.table(),
                                                value.id(),
                                                CdsExportPatientTableSourceReader.key(
                                                        Integer.parseInt(value.id())),
                                                value.digest(),
                                                value))
                        .toList();
    }

    private static Map<String, String> extra(int id, String key, String value) {
        var row = new LinkedHashMap<String, String>();
        row.put("id", Integer.toString(id));
        row.put("prevention_id", "17");
        row.put("keyval", key);
        row.put("val", value);
        return row;
    }

    private static CdsExportCapturedTextRowDto row(String table, Map<String, String> value) {
        return new CdsExportCapturedTextRowDto(
                table,
                CdsExportPatientTableSourceReader.key(Integer.parseInt(value.get("id"))),
                value);
    }

    private static CdsNativeRowState state(String table, Map<String, String> value) {
        var columns = new ArrayList<CdsNativeRowDigest.Column>();
        var cells = new ArrayList<CdsNativeRowState.Cell>();
        for (var entry : new TreeMap<>(value).entrySet()) {
            columns.add(new CdsNativeRowDigest.Column(entry.getKey(), "VARCHAR", 255, 0));
            String text = entry.getValue();
            cells.add(
                    new CdsNativeRowState.Cell(
                            text == null,
                            text == null ? 0 : text.getBytes(StandardCharsets.UTF_8).length,
                            text == null ? null : sha(text)));
        }
        return new CdsNativeRowState(table, value.get("id"), columns, cells);
    }

    private static String sha(String value) {
        return HexFormat.of()
                .formatHex(CdsImportKeys.digest().digest(value.getBytes(StandardCharsets.UTF_8)));
    }
}
