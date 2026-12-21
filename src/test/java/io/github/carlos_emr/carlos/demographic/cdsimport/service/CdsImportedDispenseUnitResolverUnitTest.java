/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.demographic.cdsimport.service;

import static io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportedDispenseUnitResolver.State.*;
import static io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsMedicationReceiptFixture.*;

import static org.assertj.core.api.Assertions.*;

import io.github.carlos_emr.carlos.commn.dao.CdsImportPreparationDao.MedicationReceipt;
import io.github.carlos_emr.carlos.commn.dao.CdsImportPreparationDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsPreparationSeal;
import io.github.carlos_emr.carlos.demographic.cds.security.CdsNativeBaselineKeys;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.mockito.Mockito;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Tag("unit")
class CdsImportedDispenseUnitResolverUnitTest {
    @ParameterizedTest
    @CsvSource({
        Drug.ARCHIVED_REASON_LT_ENABLED + ",false,HISTORICAL_DOSE_COPY",
        Drug.ARCHIVED_REASON_LT_DISABLED + ",false,UNCONFIRMED",
        Drug.ARCHIVED_REASON_LT_ENABLED + ",true,UNCONFIRMED",
        Drug.ARCHIVED_REASON_LT_DISABLED + ",true,HISTORICAL_DOSE_COPY",
        Drug.ARCHIVED_REASON_LT_DISABLED + ",false,CONFIRMED"
    })
    void shouldKeepTheOriginalDispensingEvidence_whenALongTermToggleCopiesAnOrder(
            String archiveReason, boolean afterRenewal, CdsImportedDispenseUnitResolver.State expected)
            throws Exception {
        Drug original = drug(1, 27, "mg", "mg");
        var firstCopy = java.sql.Timestamp.valueOf("2026-01-02 10:00:00");
        var secondCopy = java.sql.Timestamp.valueOf("2026-01-03 10:00:00");
        original.archive(afterRenewal ? Drug.REPRESCRIBED : archiveReason, firstCopy);
        var history = new java.util.ArrayList<>(List.of(original));
        if (afterRenewal) {
            Drug renewal = drug(2, 27, "mg", "mg");
            renewal.setCdsCurrentness(null);
            renewal.setCreateDate(firstCopy);
            renewal.archive(archiveReason, secondCopy);
            history.add(renewal);
        }
        Drug statusCopy = drug(3, 27, "mg", "mg");
        statusCopy.setCdsCurrentness(null);
        statusCopy.setCreateDate(afterRenewal ? secondCopy : firstCopy);
        var receipts = Mockito.mock(CdsImportPreparationDao.class);
        if (expected != UNCONFIRMED) {
            var recorded = receipt(original, "mg", expected == CONFIRMED ? "mg" : null, true, "mg");
            Mockito.doAnswer(call -> {
                call.<java.util.function.Consumer<MedicationReceipt>>getArgument(2).accept(recorded);
                return null;
            }).when(receipts).forEachMedicationReceipt(Mockito.eq(27), Mockito.anySet(), Mockito.any());
        }
        var config = Mockito.mock(CdsImportConfigurationService.class);
        Mockito.when(config.nativeBaselineKeys()).thenReturn(KEYS);
        try (var beans = Mockito.mockStatic(SpringUtils.class)) {
            beans.when(() -> SpringUtils.getBean(CdsImportPreparationDao.class)).thenReturn(receipts);
            beans.when(() -> SpringUtils.getBean(CdsImportConfigurationService.class)).thenReturn(config);
            var evidence = CdsImportedDispenseUnitResolver.resolveWithHistory(List.of(statusCopy), patient -> history);
            assertThat(evidence.state(statusCopy)).isEqualTo(expected);
        }
    }

    @ParameterizedTest
    @CsvSource({"tablets,false,HISTORICAL_DOSE_COPY", "mg,true,UNCONFIRMED"})
    void shouldVerifyOlderSources_whenOrdersForTheSameProductOverlap(
            String interveningUnit, boolean alsoImported, CdsImportedDispenseUnitResolver.State expected)
            throws Exception {
        var original = drug(1, 27, "mg", "mg");
        var event = java.sql.Timestamp.valueOf("2026-01-03 10:00:00");
        original.archive(Drug.REPRESCRIBED, event);
        var intervening = drug(2, 27, "mg", interveningUnit);
        if (alsoImported) intervening.archive(Drug.REPRESCRIBED, event);
        else intervening.setCdsCurrentness(null);
        var renewal = drug(3, 27, "mg", "mg");
        renewal.setCdsCurrentness(null);
        renewal.setCreateDate(event);
        var historical = receipt(original, "mg", null, true, "mg");
        var explicit = receipt(intervening, "mg", interveningUnit, true, interveningUnit);
        var receipts = Mockito.mock(CdsImportPreparationDao.class);
        Mockito.doAnswer(call -> {
            var accept = call.<java.util.function.Consumer<MedicationReceipt>>getArgument(2);
            accept.accept(historical);
            if (alsoImported) accept.accept(explicit);
            return null;
        }).when(receipts).forEachMedicationReceipt(Mockito.eq(27), Mockito.anySet(), Mockito.any());
        var config = Mockito.mock(CdsImportConfigurationService.class);
        Mockito.when(config.nativeBaselineKeys()).thenReturn(KEYS);
        try (var beans = Mockito.mockStatic(SpringUtils.class)) {
            beans.when(() -> SpringUtils.getBean(CdsImportPreparationDao.class)).thenReturn(receipts);
            beans.when(() -> SpringUtils.getBean(CdsImportConfigurationService.class)).thenReturn(config);
            var evidence = CdsImportedDispenseUnitResolver.resolveWithHistory(
                    List.of(renewal, intervening), patient -> List.of(intervening, original));
            assertThat(evidence.state(renewal)).isEqualTo(expected);
            assertThat(evidence.state(intervening)).isEqualTo(CONFIRMED);
        }
    }

    @Test
    void shouldMatchEachRenewalToItsUnit_whenTwoVariantsOfAProductAreArchivedTogether() {
        var event = java.sql.Timestamp.valueOf("2026-01-03 10:00:00");
        var first = drug(1, 27, "mg", "mg");
        var second = drug(2, 27, "mg", "mL");
        first.archive(Drug.REPRESCRIBED, event);
        second.archive(Drug.REPRESCRIBED, event);
        var volumeRenewal = drug(3, 27, "mg", "mL");
        var massRenewal = drug(4, 27, "mg", "mg");
        for (Drug renewal : List.of(volumeRenewal, massRenewal)) {
            renewal.setCdsCurrentness(null);
            renewal.setCreateDate(event);
        }

        var events = new CdsMedicationRenewalHistory.ArchiveEvents();
        List.of(first, second, volumeRenewal, massRenewal).forEach(events::observeOrder);
        var history = events.history();
        history.recordOrder(first);
        history.recordOrder(second);
        assertThat(history.recordOrder(volumeRenewal)).isEqualTo(new CdsMedicationRenewalHistory.Origin(second, false));
        assertThat(history.recordOrder(massRenewal)).isEqualTo(new CdsMedicationRenewalHistory.Origin(first, false));
    }

    private static Drug nativeRenewal(int id, String created) {
        var renewal = drug(id, 27, "mg", "mg");
        renewal.setCdsCurrentness(null);
        renewal.setCreateDate(java.sql.Timestamp.valueOf(created));
        return renewal;
    }

    private static CdsImportedDispenseUnitResolver resolveWithReceipts(
            List<Drug> selected, List<Drug> chart, Drug... provenSources) throws Exception {
        var receipts = Mockito.mock(CdsImportPreparationDao.class);
        Mockito.doAnswer(call -> {
            var accept = call.<java.util.function.Consumer<MedicationReceipt>>getArgument(2);
            for (Drug proven : provenSources) accept.accept(receipt(proven, "mg", "mg", true, "mg"));
            return null;
        }).when(receipts).forEachMedicationReceipt(Mockito.eq(27), Mockito.anySet(), Mockito.any());
        var config = Mockito.mock(CdsImportConfigurationService.class);
        Mockito.when(config.nativeBaselineKeys()).thenReturn(KEYS);
        try (var beans = Mockito.mockStatic(SpringUtils.class)) {
            beans.when(() -> SpringUtils.getBean(CdsImportPreparationDao.class)).thenReturn(receipts);
            beans.when(() -> SpringUtils.getBean(CdsImportConfigurationService.class)).thenReturn(config);
            return CdsImportedDispenseUnitResolver.resolveWithHistory(selected, patient -> chart);
        }
    }

    /** Issue #6480: the insert and the archive of one renewal are separate clock reads. */
    @ParameterizedTest
    @CsvSource({"true,CONFIRMED", "false,UNCONFIRMED"})
    void shouldFollowTheSourceEvidence_whenARenewalAndItsArchiveFallInDifferentSeconds(
            boolean sourceProven, CdsImportedDispenseUnitResolver.State expected) throws Exception {
        var source = drug(1, 27, "mg", "mg");
        source.archive(Drug.REPRESCRIBED, java.sql.Timestamp.valueOf("2026-01-03 10:00:01.001"));
        var renewal = nativeRenewal(2, "2026-01-03 10:00:00.999");
        var later = nativeRenewal(3, "2026-01-04 09:00:00");
        renewal.archive(Drug.REPRESCRIBED, java.sql.Timestamp.valueOf("2026-01-04 09:00:00.500"));

        var evidence = resolveWithReceipts(List.of(renewal, later), List.of(source, renewal, later),
                sourceProven ? new Drug[] {source} : new Drug[0]);

        assertThat(evidence.state(renewal)).isEqualTo(expected);
        assertThat(evidence.state(later)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"true,true,CONFIRMED", "true,false,UNCONFIRMED", "false,false,UNCONFIRMED"})
    void shouldProveTheUnitOnlyFromProvenSources_whenOneSaveRenewsTwoImportedRowsOfTheSameUnit(
            boolean firstProven, boolean secondProven, CdsImportedDispenseUnitResolver.State expected)
            throws Exception {
        var event = java.sql.Timestamp.valueOf("2026-01-03 10:00:00");
        var first = drug(1, 27, "mg", "mg");
        var second = drug(2, 27, "mg", "mg");
        first.archive(Drug.REPRESCRIBED, event);
        second.archive(Drug.REPRESCRIBED, event);
        var firstRenewal = nativeRenewal(3, "2026-01-03 10:00:00");
        var secondRenewal = nativeRenewal(4, "2026-01-03 10:00:00");
        var proven = new ArrayList<Drug>();
        if (firstProven) proven.add(first);
        if (secondProven) proven.add(second);

        var evidence = resolveWithReceipts(List.of(firstRenewal, secondRenewal),
                List.of(first, second, firstRenewal, secondRenewal), proven.toArray(Drug[]::new));

        assertThat(evidence.state(firstRenewal)).isEqualTo(expected);
        assertThat(evidence.state(secondRenewal)).isEqualTo(expected);
    }

    @Test
    void shouldKeepEveryCandidateSource_whenARenewalCannotBeTiedToOneOfThem() {
        var event = java.sql.Timestamp.valueOf("2026-01-03 10:00:00");
        var first = drug(1, 27, "mg", "mg");
        var second = drug(2, 27, "mg", "mg");
        first.archive(Drug.REPRESCRIBED, event);
        second.archive(Drug.REPRESCRIBED, event);
        var renewal = nativeRenewal(3, "2026-01-03 10:00:00");

        var events = new CdsMedicationRenewalHistory.ArchiveEvents();
        List.of(first, second, renewal).forEach(events::observeOrder);
        var history = events.history();
        history.recordOrder(first);
        history.recordOrder(second);
        var origin = history.recordOrder(renewal);

        assertThat(origin.ambiguous()).isTrue();
        assertThat(origin.source()).isNull();
        assertThat(origin.sources()).containsExactlyInAnyOrder(first, second);
    }

    /**
     * Issue #6480 review: agreeing historical dose copies do not show that an order which cannot be
     * tied to one of them copied its unit; it may have been prescribed independently.
     */
    @ParameterizedTest
    @CsvSource({"CONFIRMED,CONFIRMED,CONFIRMED", "HISTORICAL_DOSE_COPY,HISTORICAL_DOSE_COPY,UNCONFIRMED",
            "CONFIRMED,HISTORICAL_DOSE_COPY,UNCONFIRMED", "CONFIRMED,UNCONFIRMED,UNCONFIRMED"})
    void shouldConfirmTheUnitOnlyWhenEveryCandidateConfirmsIt_whenTheSourceIsAmbiguous(
            CdsImportedDispenseUnitResolver.State firstState, CdsImportedDispenseUnitResolver.State secondState,
            CdsImportedDispenseUnitResolver.State expected) {
        var first = drug(1, 27, "mg", "mg");
        var second = drug(2, 27, "mg", "mg");
        var states = java.util.Map.of(first, firstState, second, secondState);

        var state = CdsImportedDispenseUnitResolver.renewalState(
                new CdsMedicationRenewalHistory.Origin(null, true, List.of(first, second)), states::get);

        assertThat(state).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"CONFIRMED", "HISTORICAL_DOSE_COPY", "UNCONFIRMED"})
    void shouldPassOnTheSourceState_whenTheOrderHasOneIdentifiedSource(CdsImportedDispenseUnitResolver.State sourceState) {
        var source = drug(1, 27, "mg", "mg");

        assertThat(CdsImportedDispenseUnitResolver.renewalState(
                new CdsMedicationRenewalHistory.Origin(source, false), ignored -> sourceState)).isEqualTo(sourceState);
        assertThat(CdsImportedDispenseUnitResolver.renewalState(
                new CdsMedicationRenewalHistory.Origin(null, true), ignored -> sourceState))
                .isEqualTo(CdsImportedDispenseUnitResolver.State.UNCONFIRMED);
    }

    /** A source whose own archive predates the order cannot be its parent, whatever its variant's other archives. */
    @Test
    void shouldIgnoreAnUnmatchedSourceArchivedBeforeTheOrder_whenAnotherSourceOfTheVariantCouldBeItsParent()
            throws Exception {
        var earlier = drug(1, 27, "mg", "mg");
        earlier.archive(Drug.REPRESCRIBED, java.sql.Timestamp.valueOf("2026-01-03 10:00:01"));
        var later = drug(2, 27, "mg", "mg");
        later.archive(Drug.REPRESCRIBED, java.sql.Timestamp.valueOf("2026-01-04 10:00:01"));
        var renewal = nativeRenewal(4, "2026-01-04 10:00:00");
        var chart = List.of(earlier, later, renewal);

        var events = new CdsMedicationRenewalHistory.ArchiveEvents();
        chart.forEach(events::observeOrder);
        var history = events.history();
        history.recordOrder(earlier);
        history.recordOrder(later);
        var origin = history.recordOrder(renewal);

        assertThat(origin.ambiguous()).isTrue();
        assertThat(origin.sources()).containsExactly(later);
        assertThat(resolveWithReceipts(List.of(renewal), chart, later).state(renewal))
                .isEqualTo(CdsImportedDispenseUnitResolver.State.CONFIRMED);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"{}", "{\"source\":null}", "{\"source\":1}"})
    void shouldRequireReview_whenASealedPreparationHasNoMedicationSource(String payload) throws Exception {
        var row = drug(9, 151, "puff", "puff");
        var good = receipt(row, "puff", null, true, "puff");
        var malformed = new MedicationReceipt(good.references(), good.targetDigest(), good.baseline(), good.unitSource(),
                good.preparedSource(), good.options(), good.ruleset(), good.type(), payload,
                CdsPreparationSeal.digest(good.type(), good.preparedSource(), good.options(), good.ruleset(), payload));
        var result = CdsImportedDispenseUnitResolver.resolve(List.of(row), (patient, targets, accept) -> accept.accept(malformed), () -> KEYS);
        assertThat(result.state(row)).isEqualTo(UNCONFIRMED);
        assertThat(row.getUnitName()).isEqualTo("puff");
    }

    @Test
    void shouldQueryOnlyAffectedPatients_whenImportedDispensingUnitsAreRecorded()
            throws Exception {
        Drug nativeDrug = drug(1, 17, "tablet", "tablet");
        nativeDrug.setCdsCurrentness(null);
        Drug absent = drug(2, 17, "puff", null), different = drug(3, 17, "puff", "canisters");
        var fast =
                CdsImportedDispenseUnitResolver.resolve(
                        List.of(nativeDrug, absent),
                        (p, targets, rows) -> fail("Unexpected ledger read"),
                        () -> {
                            throw new AssertionError("Unexpected key read");
                        });
        assertThat(fast.state(nativeDrug).effectiveUnit(nativeDrug)).isEqualTo("tablet");
        assertThat(fast.state(absent).effectiveUnit(absent)).isNull();
        Drug old = drug(4, 17, "mg", "puff"),
                confirmed = drug(5, 17, "tablet", "tablet"),
                unknown = drug(6, 18, "mL", "g");
        var prior = receipt(old, "puff", null, false, null);
        var explicit = receipt(confirmed, "tablet", "tablet", true, "tablet");
        var distinct = receipt(different, "puff", "canisters", false, null);
        var patients = new ArrayList<Integer>();
        var resolved =
                CdsImportedDispenseUnitResolver.resolve(
                        List.of(nativeDrug, old, confirmed, unknown, different),
                        (patient, targets, rows) -> {
                            patients.add(patient);
                            if (patient == 17) {
                                rows.accept(prior);
                                rows.accept(explicit);
                                rows.accept(distinct);
                            }
                        },
                        () -> KEYS);
        assertThat(patients).containsExactlyInAnyOrder(17, 18);
        assertThat(resolved.state(different).effectiveUnit(different)).isEqualTo("canisters");
        assertThat(resolved.state(old)).isEqualTo(HISTORICAL_DOSE_COPY);
        assertThat(resolved.state(confirmed)).isEqualTo(CONFIRMED);
        assertThat(resolved.state(unknown)).isEqualTo(UNCONFIRMED);
        assertThat(old.getUnitName()).isEqualTo("puff");
        var data = new RxPrescriptionData();
        var oldCard = data.toPrescription(old, 17, resolved);
        oldCard.requireSafeImportedRenewal();
        assertThat(oldCard.getRecordedUnitName()).isNull();
        assertThat(oldCard.getUnconfirmedDispenseUnit()).isNull();
        assertThat(data.toPrescription(confirmed, 17, resolved).getRecordedUnitName())
                .isEqualTo("tablet");
        var unknownCard = data.toPrescription(unknown, 18, resolved);
        assertThat(unknownCard.getUnconfirmedDispenseUnit()).isEqualTo("g");
        assertThatThrownBy(unknownCard::requireSafeImportedRenewal)
                .isInstanceOf(PrescriptionDispensingFooter.ConflictingInstructionsException.class);
    }

    @ParameterizedTest
    @CsvSource(
            nullValues = "NULL",
            value = {
                "puff,NULL,puff,puff,HISTORICAL_DOSE_COPY",
                "tablet,tablet,tablet,tablet,CONFIRMED",
                "puff,NULL,puff,canister,CONFIRMED",
                "puff,NULL,canister,canister,CONFIRMED",
                "puff,NULL,NULL,puff,CONFIRMED",
                "NULL,NULL,puffs,puffs,CONFIRMED",
                "puff,NULL,' puff ',' puff ',HISTORICAL_DOSE_COPY",
                "puff,NULL,puff,' puff ',HISTORICAL_DOSE_COPY"
            })
    void shouldUseTheAuthenticatedBaseline_whenOneExists(
            String dose,
            String explicit,
            String baseline,
            String current,
            CdsImportedDispenseUnitResolver.State state)
            throws Exception {
        Drug row = drug(7, 23, current, current);
        // Imported and restored historical database rows can retain padding that the current writer
        // trims.
        row.setExactMedicationDetails(row.getQuantity(), current, row.getDosage(), null);
        var record = receipt(row, dose, explicit, true, baseline);
        var resolved =
                CdsImportedDispenseUnitResolver.resolve(
                        List.of(row), (id, targets, rows) -> rows.accept(record), () -> KEYS);
        assertThat(resolved.state(row)).isEqualTo(state);
        assertThat(row.getUnitName()).isEqualTo(current);
    }

    @Test
    void shouldRequireReview_whenTheAuthenticatedBaselineContainsOnlyTheDoseUnit() throws Exception {
        Drug row = drug(7, 23, "mg", "tablet");
        var oldSchema = receipt(row, "tablet", null, true, "tablet", "unit");
        var resolved = CdsImportedDispenseUnitResolver.resolve(
                List.of(row), (patient, targets, rows) -> rows.accept(oldSchema), () -> KEYS);
        assertThat(resolved.state(row)).isEqualTo(UNCONFIRMED);
        assertThat(resolved.state(row).effectiveUnit(row)).isNull();
        assertThat(row.getUnitName()).isEqualTo("tablet");
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "type", "payload", "unitSource", "preparedSource", "options", "ruleset", "preparationDigest"
    })
    void shouldLeaveTheUnitUnconfirmed_whenARequiredReceiptFieldIsMissing(String field) throws Exception {
        Drug row = drug(7, 23, "mg", "tablet");
        var fields = JSON.valueToTree(receipt(row, "mg", "tablet", true, "tablet"));
        ((com.fasterxml.jackson.databind.node.ObjectNode) fields).remove(field);
        var damaged = JSON.treeToValue(fields, MedicationReceipt.class);
        var resolved = CdsImportedDispenseUnitResolver.resolve(List.of(row),
                (patient, targets, rows) -> rows.accept(damaged), () -> { throw new AssertionError("Unexpected key read"); });
        assertThat(resolved.state(row)).isEqualTo(UNCONFIRMED);
        assertThat(row.getUnitName()).isEqualTo("tablet");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"same", "differentUnit", "badPayload", "noKey", "invalidKey"})
    void shouldCombineOnlyVerifiedEvidence_whenReceiptsShareACheckpoint(String replay) throws Exception {
        var drug = drug(7, 23, "mg", "tablet");
        var first = JSON.valueToTree(receipt(drug, "mg", "tablet", true, "tablet"));
        ((com.fasterxml.jackson.databind.node.ObjectNode) first).put("checkpointKey", hash("same checkpoint"));
        var duplicate = (com.fasterxml.jackson.databind.node.ObjectNode) first.deepCopy();
        if ("differentUnit".equals(replay)) duplicate.put("checkpointKey", hash("another checkpoint"));
        if ("badPayload".equals(replay)) duplicate.put("payload", "{}");
        if ("noKey".equals(replay)) duplicate.remove("checkpointKey");
        if ("invalidKey".equals(replay)) {
            ((com.fasterxml.jackson.databind.node.ObjectNode) first).put("checkpointKey", "");
            duplicate.put("checkpointKey", "");
        }
        var original = JSON.treeToValue(first, MedicationReceipt.class);
        var repeated = JSON.treeToValue(duplicate, MedicationReceipt.class);
        var resolved = CdsImportedDispenseUnitResolver.resolve(List.of(drug),
                (id, targets, rows) -> { rows.accept(repeated); rows.accept(original); }, () -> KEYS);
        assertThat(resolved.state(drug)).isEqualTo("same".equals(replay) ? CONFIRMED : UNCONFIRMED);
    }

    @Test
    void shouldRequireReviewWithoutAChartLookup_whenAnImportedRowLacksItsIdentity() {
        Drug missingMedication = drug(7, 23, "mg", "tablet");
        missingMedication.setId(null);
        Drug missingPatient = drug(8, 23, "mg", "tablet");
        missingPatient.setDemographicId(null);
        var resolved = CdsImportedDispenseUnitResolver.resolve(List.of(missingMedication, missingPatient),
                (patient, targets, rows) -> fail("Unexpected ledger read"), () -> { throw new AssertionError("Unexpected key read"); });
        assertThat(resolved.state(missingMedication)).isEqualTo(UNCONFIRMED);
        assertThat(resolved.state(missingPatient)).isEqualTo(UNCONFIRMED);
    }

    @Test
    void shouldRequireReview_whenThePreparationOrKeyCannotConfirmTheUnit()
            throws Exception {
        Drug row = drug(9, 23, "puff", "puff");
        var explicitOther = receipt(row, "puff", "canister", false, null);
        var differentDose = receipt(row, "tablet", null, false, null);
        var sealed = receipt(row, "puff", null, true, "puff");
        var unavailable = CdsNativeBaselineKeys.of("different", Map.of("different", new byte[32]));
        for (var evidence : List.of(explicitOther, differentDose, sealed)) {
            var resolution =
                    CdsImportedDispenseUnitResolver.resolve(
                            List.of(row),
                            (patient, targets, rows) -> rows.accept(evidence),
                            () -> unavailable);
            assertThat(resolution.state(row)).isEqualTo(UNCONFIRMED);
        }
    }

    @Test
    void shouldLeaveTheDispensingUnitUnconfirmed_whenReceiptsAreMissingDamagedDuplicatedOrForeign() throws Exception {
        Drug row = drug(9, 23, "puff", "puff");
        var good = receipt(row, "puff", null, true, "puff");
        var wrong = receipt(drug(9, 151, "puff", "puff"), "puff", null, true, "puff");
        var invalid =
                new MedicationReceipt(
                        good.references(),
                        good.targetDigest(),
                        good.baseline(),
                        good.unitSource(),
                        good.preparedSource(),
                        good.options(),
                        good.ruleset(),
                        good.type(),
                        good.payload() + " ",
                        good.preparationDigest());
        var changedReceipt =
                new MedicationReceipt(
                        good.references() + " ",
                        good.targetDigest(),
                        null,
                        good.unitSource(),
                        good.preparedSource(),
                        good.options(),
                        good.ruleset(),
                        good.type(),
                        good.payload(),
                        good.preparationDigest());
        for (List<MedicationReceipt> receipts :
                List.of(
                        List.<MedicationReceipt>of(),
                        List.of(wrong),
                        List.of(invalid),
                        List.of(changedReceipt),
                        List.of(good, good))) {
            var resolved =
                    CdsImportedDispenseUnitResolver.resolve(
                            List.of(row), (id, targets, rows) -> receipts.forEach(rows), () -> KEYS);
            assertThat(resolved.state(row)).isEqualTo(UNCONFIRMED);
            assertThat(resolved.state(row).effectiveUnit(row)).isNull();
        }
    }
}
