/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.demographic.cdsimport.service;

import static io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportedDispenseUnitResolver.State.*;

import static org.assertj.core.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;

import io.github.carlos_emr.carlos.commn.dao.CdsImportPreparationDao.MedicationReceipt;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeBaselineCodec;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeRowDigest;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeRowState;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsPreparationSeal;
import io.github.carlos_emr.carlos.demographic.cds.security.CdsNativeBaselineKeys;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsMedicationNativeDto;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter;
import io.github.carlos_emr.carlos.utility.CdsImportKeys;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

@Tag("unit")
class CdsImportedDispenseUnitResolverUnitTest {
    static final ObjectMapper JSON = new ObjectMapper();
    static final CdsNativeBaselineKeys KEYS =
            CdsNativeBaselineKeys.of("test", Map.of("test", new byte[32]));

    static Drug drug(int id, int patient, String dose, String dispense) {
        Drug d = new Drug();
        d.setId(id);
        d.setDemographicId(patient);
        d.setProviderNo("test");
        d.setBrandName("Test medicine");
        d.setCdsCurrentness("CURRENT");
        d.setCdsDoseText("1");
        d.setTakeMin(1f);
        d.setTakeMax(1f);
        d.setCdsProjectionIncomplete(false);
        d.setNoSubs(false);
        d.setNonAuthoritative(false);
        d.setQuantity("1");
        d.setUnit(dose);
        d.setUnitName(dispense);
        d.setRepeat(0);
        d.setSpecial("Take as directed");
        return d;
    }

    static String hash(String value) {
        return HexFormat.of()
                .formatHex(CdsImportKeys.digest().digest(value.getBytes(StandardCharsets.UTF_8)));
    }

    static MedicationReceipt receipt(
            Drug d, String dose, String dispense, boolean withBaseline, String baselineUnit)
            throws Exception {
        return receipt(d, dose, dispense, withBaseline, baselineUnit, "unitName");
    }

    private static MedicationReceipt receipt(Drug d, String dose, String dispense, boolean withBaseline,
            String baselineUnit, String baselineUnitColumn) throws Exception {
        var payload = JSON.createObjectNode();
        var source = payload.putObject("source").putNull("durationDays").put("doseUnit", dose);
        if (dispense != null) source.put("quantityUnit", dispense);
        var names = List.of("demographic_no", "drugid", baselineUnitColumn);
        var columns =
                names.stream()
                        .map(n -> new CdsNativeRowDigest.Column(n, "VARCHAR", 255, 0))
                        .toList();
        var cells = new ArrayList<CdsNativeRowState.Cell>();
        for (String value :
                new String[] {
                    d.getDemographicId().toString(), d.getId().toString(), baselineUnit
                }) {
            cells.add(
                    value == null
                            ? new CdsNativeRowState.Cell(true, 0, null)
                            : new CdsNativeRowState.Cell(
                                    false,
                                    value.getBytes(StandardCharsets.UTF_8).length,
                                    hash(value)));
        }
        var row = new CdsNativeRowState("drugs", d.getId().toString(), columns, cells);
        String references =
                JSON.writeValueAsString(
                        Map.of(
                                "protocol",
                                2,
                                "refs",
                                List.of(
                                        Map.of(
                                                "table",
                                                "drugs",
                                                "id",
                                                d.getId().toString(),
                                                "digest",
                                                row.digest()))));
        String target = hash(references);
        String sealed =
                withBaseline
                        ? CdsNativeBaselineCodec.seal(references, target, List.of(row), KEYS)
                        : null;
        String type = CdsMedicationNativeDto.class.getName(),
                content = JSON.writeValueAsString(payload);
        String src = hash("source"), options = hash("options"), rules = hash("rules");
        return new MedicationReceipt(
                references,
                target,
                sealed,
                src,
                src,
                options,
                rules,
                type,
                content,
                CdsPreparationSeal.digest(type, src, options, rules, content));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"{}", "{\"source\":null}", "{\"source\":1}"})
    void shouldRequireReview_whenASealedPreparationHasNoMedicationSource(String payload) throws Exception {
        var row = drug(9, 151, "puff", "puff");
        var good = receipt(row, "puff", null, true, "puff");
        var malformed = new MedicationReceipt(good.references(), good.targetDigest(), good.baseline(), good.unitSource(),
                good.preparedSource(), good.options(), good.ruleset(), good.type(), payload,
                CdsPreparationSeal.digest(good.type(), good.preparedSource(), good.options(), good.ruleset(), payload));
        var result = CdsImportedDispenseUnitResolver.resolve(List.of(row), (patient, accept) -> accept.accept(malformed), () -> KEYS);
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
                        (p, rows) -> fail("Unexpected ledger read"),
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
                        (patient, rows) -> {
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
                        List.of(row), (id, rows) -> rows.accept(record), () -> KEYS);
        assertThat(resolved.state(row)).isEqualTo(state);
        assertThat(row.getUnitName()).isEqualTo(current);
    }

    @Test
    void shouldRequireReview_whenTheAuthenticatedBaselineContainsOnlyTheDoseUnit() throws Exception {
        Drug row = drug(7, 23, "mg", "tablet");
        var oldSchema = receipt(row, "tablet", null, true, "tablet", "unit");
        var resolved = CdsImportedDispenseUnitResolver.resolve(
                List.of(row), (patient, rows) -> rows.accept(oldSchema), () -> KEYS);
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
                (patient, rows) -> rows.accept(damaged), () -> { throw new AssertionError("Unexpected key read"); });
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
                (id, rows) -> { rows.accept(repeated); rows.accept(original); }, () -> KEYS);
        assertThat(resolved.state(drug)).isEqualTo("same".equals(replay) ? CONFIRMED : UNCONFIRMED);
    }

    @Test
    void shouldRequireReviewWithoutAChartLookup_whenAnImportedRowLacksItsIdentity() {
        Drug missingMedication = drug(7, 23, "mg", "tablet");
        missingMedication.setId(null);
        Drug missingPatient = drug(8, 23, "mg", "tablet");
        missingPatient.setDemographicId(null);
        var resolved = CdsImportedDispenseUnitResolver.resolve(List.of(missingMedication, missingPatient),
                (patient, rows) -> fail("Unexpected ledger read"), () -> { throw new AssertionError("Unexpected key read"); });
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
                            (patient, rows) -> rows.accept(evidence),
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
                            List.of(row), (id, rows) -> receipts.forEach(rows), () -> KEYS);
            assertThat(resolved.state(row)).isEqualTo(UNCONFIRMED);
            assertThat(resolved.state(row).effectiveUnit(row)).isNull();
        }
    }
}
