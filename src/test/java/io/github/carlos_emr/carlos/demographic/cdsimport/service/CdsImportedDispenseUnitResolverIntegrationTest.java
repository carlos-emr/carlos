/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.demographic.cdsimport.service;

import static io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsMedicationReceiptFixture.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ca.uhn.hl7v2.model.v26.message.OMP_O09;
import ca.uhn.hl7v2.parser.PipeParser;

import io.github.carlos_emr.carlos.commn.dao.CdsImportPreparationDao;
import io.github.carlos_emr.carlos.commn.dao.CdsImportPreparationDao.MedicationReceipt;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.hl7.v2.OmpO09Builder;
import io.github.carlos_emr.carlos.commn.model.CdsImportPatient;
import io.github.carlos_emr.carlos.commn.model.CdsImportRun;
import io.github.carlos_emr.carlos.commn.model.CdsImportPreparation;
import io.github.carlos_emr.carlos.commn.model.CdsImportUnit;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.Prescription;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportDrugReferenceLookupService;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter.ConflictingInstructionsException;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

@Tag("integration")
@Tag("dao")
@Transactional
class CdsImportedDispenseUnitResolverIntegrationTest extends CarlosTestBase {
    @Autowired private DrugDao drugs;
    @Autowired private javax.sql.DataSource dataSource;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager em;

    @Test
    void shouldReadReceiptsOncePerPatient_withoutMutatingOriginalDrugsOrSeals()
            throws Exception {
        int patient = 7721;
        String run = persistRun("COMPLETE_WITH_NONLOSSY_WARNINGS"), patientKey = hash("patient");
        CdsImportPatient chart = new CdsImportPatient();
        chart.setId(hash(run));
        chart.setRunId(run);
        chart.setPatientKey(patientKey);
        chart.setTargetDemographicNo(patient);
        chart.setSourcePatientId("test");
        chart.setCopyKey(hash("copy"));
        chart.setLineageKey(hash("lineage"));
        chart.setSourceDigest(hash("patient source"));
        chart.setState("COMPLETE_WITH_NONLOSSY_WARNINGS");
        chart.setHeld(false);
        em.persist(chart);
        var originals = new ArrayList<Drug>();
        var receipts = new ArrayList<MedicationReceipt>();
        var unitIds = new ArrayList<String>();
        var physicalRows = new ArrayList<List<String>>();
        for (int i = 0; i < 4; i++) {
            String unit = i == 2 ? "tablet" : "puff";
            Drug drug = drug(i + 1, patient, unit, unit);
            drug.setId(null);
            drug.setRxDate(new Date());
            drug.setEndDate(new Date());
            drug.setWrittenDate(new Date());
            drug.setCreateDate(new Date());
            drug.setArchived(false);
            drug.setPosition(0);
            em.persist(drug);
            em.flush();
            originals.add(drug);
            var receipt = receipt(drug, unit, i == 2 ? unit : null, i == 1 || i == 2, unit);
            receipts.add(receipt);
            String key = hash("unit-" + i);
            var u = new CdsImportUnit();
            unitIds.add(key);
            u.setId(key);
            u.setRunId(run);
            u.setPatientKey(patientKey);
            u.setUnitKey(key);
            u.setLineageKey(key);
            u.setCategory("MedicationsAndTreatments");
            u.setOrdinal(i + 1);
            u.setSourceDigest(receipt.unitSource());
            u.setSpoolLocation("synthetic");
            u.setState(i == 2 ? "ALREADY_COMPLETE" : "COMMITTED");
            u.setTargetReferences(receipt.references());
            u.setTargetDigest(receipt.targetDigest());
            u.setNativeBaseline(receipt.baseline());
            em.persist(u);
            if (i == 2) {
                // The resumed import reuses the native row of a previously abandoned attempt.
                var abandonedRun = persistRun("ABANDONED");
                var abandonedPatient = new CdsImportPatient();
                org.springframework.beans.BeanUtils.copyProperties(chart, abandonedPatient);
                abandonedPatient.setId(hash(abandonedRun));
                abandonedPatient.setRunId(abandonedRun);
                abandonedPatient.setState("ABANDONED");
                em.persist(abandonedPatient);
                var abandonedUnit = new CdsImportUnit();
                org.springframework.beans.BeanUtils.copyProperties(u, abandonedUnit);
                abandonedUnit.setId(hash(abandonedRun + key));
                abandonedUnit.setRunId(abandonedRun);
                abandonedUnit.setState("COMMITTED");
                em.persist(abandonedUnit);
            }
            if (i < 3) {
                var prep = new CdsImportPreparation();
                prep.setId(key);
                prep.setRunId(run);
                prep.setUnitKey(key);
                prep.setSourceDigest(receipt.preparedSource());
                prep.setOptionsDigest(receipt.options());
                prep.setRulesetDigest(receipt.ruleset());
                prep.setPayloadType(receipt.type());
                prep.setPayload(receipt.payload());
                prep.setDigest(receipt.preparationDigest());
                em.persist(prep);
                if (i == 0 || i == 2) {
                    String replayRun = persistRun("COMPLETE");
                    var replayChart = new CdsImportPatient();
                    org.springframework.beans.BeanUtils.copyProperties(chart, replayChart);
                    replayChart.setId(hash(replayRun + patientKey));
                    replayChart.setRunId(replayRun);
                    replayChart.setState("ALREADY_COMPLETE");
                    em.persist(replayChart);
                    var replayUnit = new CdsImportUnit();
                    org.springframework.beans.BeanUtils.copyProperties(u, replayUnit);
                    replayUnit.setId(hash(replayRun + key));
                    replayUnit.setRunId(replayRun);
                    replayUnit.setState("ALREADY_COMPLETE");
                    em.persist(replayUnit);
                    var replayPrep = new CdsImportPreparation();
                    org.springframework.beans.BeanUtils.copyProperties(prep, replayPrep);
                    replayPrep.setId(hash(replayRun + key));
                    replayPrep.setRunId(replayRun);
                    em.persist(replayPrep);
                }
            }
        }
        var older = receipt(drug(1234567, patient, "puff", "puff"), "puff", null, false, null);
        for (int i = 0; i < 65; i++) {
            String key = hash("unrelated-" + i);
            var unit = new CdsImportUnit();
            // These unrelated receipts sort before the requested drug and fill the first page.
            unit.setId(String.format("%064x", i + 1));
            unit.setRunId(run);
            unit.setPatientKey(patientKey);
            unit.setUnitKey(key);
            unit.setLineageKey(key);
            unit.setCategory("MedicationsAndTreatments");
            unit.setOrdinal(10 + i);
            unit.setSourceDigest(older.unitSource());
            unit.setSpoolLocation("synthetic");
            unit.setState("COMMITTED");
            unit.setTargetReferences(older.references());
            unit.setTargetDigest(older.targetDigest());
            em.persist(unit);
        }
        em.flush();
        // Historical edits changed only the administration unit after the import receipt was sealed.
        originals.get(0).setUnit("mg");
        originals.get(2).setUnit("mg");
        originals.get(3).setUnit("mg");
        em.flush();
        originals.forEach(drug -> physicalRows.add(physicalRow(drug.getId())));
        em.clear();
        var dao = new CdsImportPreparationDao();
        ReflectionTestUtils.setField(dao, "entityManager", em);
        var loaded = new ArrayList<MedicationReceipt>();
        dao.forEachMedicationReceipt(patient, java.util.Set.of("drugs/" + originals.getFirst().getId()), loaded::add);
        assertThat(loaded).hasSize(2).allSatisfy(row ->
                assertThat(row.references()).isEqualTo(receipts.getFirst().references()));
        var receiptDao = Mockito.spy(dao);
        var count = new AtomicInteger();
        var resolved =
                CdsImportedDispenseUnitResolver.resolve(
                        originals,
                        (id, targets, rows) -> {
                            count.incrementAndGet();
                            dao.forEachMedicationReceipt(id, targets, rows);
                        },
                        () -> KEYS);
        assertThat(count.get()).isOne();
        assertThat(originals.stream().map(resolved::state))
                .containsExactly(
                        CdsImportedDispenseUnitResolver.State.HISTORICAL_DOSE_COPY,
                                CdsImportedDispenseUnitResolver.State.HISTORICAL_DOSE_COPY,
                        CdsImportedDispenseUnitResolver.State.CONFIRMED,
                                CdsImportedDispenseUnitResolver.State.UNCONFIRMED);
        var data = new RxPrescriptionData();
        assertThat(
                        originals.stream()
                                .map(
                                        d ->
                                                data.toPrescription(d, patient, resolved)
                                                        .getRecordedUnitName()))
                .containsExactly(null, null, "tablet", null);
        try (var spring = Mockito.mockStatic(SpringUtils.class)) {
            spring.when(() -> SpringUtils.getBean(DrugDao.class)).thenReturn(drugs);
            spring.when(() -> SpringUtils.getBean(CdsImportPreparationDao.class)).thenReturn(receiptDao);
            var configuration = Mockito.mock(CdsImportConfigurationService.class);
            Mockito.when(configuration.nativeBaselineKeys()).thenReturn(KEYS);
            spring.when(() -> SpringUtils.getBean(CdsImportConfigurationService.class))
                    .thenReturn(configuration);
            var ids = new ArrayList<>(originals.stream().map(Drug::getId).toList());
            ids.add(ids.getFirst());
            ids.add(-27);
            assertThat(data.getRenewalSelection(patient, List.of())).isEmpty();
            assertThat(data.getRenewalSelection(patient + 1, ids)).isEmpty();
            var selected = data.getRenewalSelection(patient, ids);
            assertThat(selected.keySet()).containsExactlyInAnyOrderElementsOf(originals.stream().map(Drug::getId).toList());
            assertThat(selected.get(ids.get(0)).getRecordedUnitName()).isNull();
            assertThat(selected.get(ids.get(1)).getUnconfirmedDispenseUnit()).isNull();
            assertThat(selected.get(ids.get(2)).getRecordedUnitName()).isEqualTo("tablet");
            assertThat(selected.get(ids.get(3)).getUnconfirmedDispenseUnit()).isEqualTo("puff");
            Mockito.verify(receiptDao).forEachMedicationReceipt(Mockito.eq(patient), Mockito.anySet(), Mockito.any());
            Mockito.verifyNoMoreInteractions(receiptDao);
            // Every sealed receipt, including the replay of the confirmed unit, is authenticated.
            Mockito.verify(configuration, Mockito.times(3)).nativeBaselineKeys();
            var exported = data.getPrescriptionsByPatientForExport(patient);
            assertThat(exported).hasSize(4);
            assertThat(
                            Arrays.stream(exported)
                                    .map(RxPrescriptionData.Prescription::getRecordedUnitName))
                    .containsExactlyInAnyOrder(null, null, null, "tablet");
            var renewalSource = data.getPrescription(originals.get(0).getId());
            renewalSource.requireSafeImportedRenewal();
            assertThat(renewalSource.getRecordedUnitName()).isNull();
            var clinic = new Clinic();
            clinic.setClinicName("Test clinic");
            var prescriber = new Provider();
            prescriber.setProviderNo("772");
            var receiver = new Demographic();
            receiver.setDemographicNo(patient);
            receiver.setFirstName("Test");
            receiver.setLastName("Patient");
            receiver.setSex("F");
            var script = new Prescription();
            script.setDatePrescribed(new Date());
            for (int index : List.of(0, 1, 2)) {
                var source = data.getPrescription(originals.get(index).getId());
                var renewal = data.newPrescription("test", patient, source);
                assertThat(renewal.Save()).isTrue();
                em.flush();
                Drug issued = drugs.find(renewal.getDrugId());
                assertThat(issued.getCdsCurrentness()).isNull();
                assertThat(issued.getUnitName()).isEqualTo(index == 2 ? "tablet" : null);
                var message =
                        OmpO09Builder.makeOmpO09(
                                clinic, prescriber, receiver, script, List.of(issued),
                                OmpO09Builder.Dependencies.of(
                                        drugs,
                                        Mockito.mock(CdsExportDrugReferenceLookupService.class),
                                        receiptDao,
                                        configuration));
                var parser = new PipeParser();
                var received = ((OMP_O09) parser.parse(parser.encode(message))).getORDER().getRXO();
                assertThat(received.getRequestedGiveUnits().getText().getValue())
                        .isEqualTo(issued.getUnit());
                assertThat(received.getRequestedDispenseAmount().getValue()).isEqualTo("1");
                assertThat(received.getRequestedDispenseUnits().getText().getValue())
                        .isEqualTo(issued.getUnitName());
            }
            var missing = data.getPrescriptionIfPresent(originals.get(3).getId());
            assertThatThrownBy(missing::requireSafeImportedRenewal)
                    .isInstanceOf(ConflictingInstructionsException.class);
            missing.setLongTerm(true);
            assertThat(missing.saveRecordedCopy(null)).isTrue();
            em.flush();
            var statusCopy = data.getPrescription(missing.getDrugId());
            assertThat(statusCopy.getUnconfirmedDispenseUnit()).isEqualTo("puff");
            assertThat(statusCopy.getRecordedUnitName()).isNull();
            assertThatThrownBy(statusCopy::requireSafeImportedRenewal)
                    .isInstanceOf(ConflictingInstructionsException.class);
        }
        em.flush();
        em.clear();
        for (int i = 0; i < originals.size(); i++) {
            var original = originals.get(i);
            var stored = em.find(Drug.class, original.getId());
            assertThat(physicalRow(original.getId())).isEqualTo(physicalRows.get(i));
            assertThat(stored.getUnitName()).isEqualTo(original.getUnitName());
            assertThat(stored.getUnit()).isEqualTo(original.getUnit());
            assertThat(stored.getRowVersion()).isEqualTo(original.getRowVersion());
            var ledger = em.find(CdsImportUnit.class, unitIds.get(i));
            var before = receipts.get(i);
            assertThat(ledger.getTargetReferences()).isEqualTo(before.references());
            assertThat(ledger.getTargetDigest()).isEqualTo(before.targetDigest());
            assertThat(ledger.getNativeBaseline()).isEqualTo(before.baseline());
        }
        var term = new io.github.carlos_emr.carlos.managers.RxSourceVersionValidator(dataSource);
        org.springframework.test.util.ReflectionTestUtils.setField(term, "entities", em);
        var confirmed = originals.get(2);
        int id = confirmed.getId();
        long version = confirmed.getRowVersion();
        try (var audit = Mockito.mockStatic(io.github.carlos_emr.carlos.log.LogAction.class)) {
            assertThatThrownBy(() -> term.updateImportedLongTerm("001", patient + 1, id, version, true))
                    .isInstanceOf(io.github.carlos_emr.carlos.managers.RxSourceVersionValidator.Conflict.class);
            var managed = em.find(Drug.class, id);
            term.updateImportedLongTerm("001", patient, id, version, true);
            assertThat(managed.getLongTerm()).isTrue();
            assertThat(managed.getRowVersion()).isEqualTo(version + 1);
            assertThatThrownBy(() -> term.updateImportedLongTerm("001", patient, id, version, false))
                    .isInstanceOf(io.github.carlos_emr.carlos.managers.RxSourceVersionValidator.Conflict.class);
            em.clear();
            var updated = em.find(Drug.class, id);
            assertThat(updated.getLongTerm()).isTrue();
            assertThat(updated.getShortTerm()).isFalse();
            assertThat(updated.getRowVersion()).isEqualTo(version + 1);
            var evidence = CdsImportedDispenseUnitResolver.resolve(List.of(updated), dao::forEachMedicationReceipt, () -> KEYS);
            assertThat(evidence.state(updated)).isEqualTo(CdsImportedDispenseUnitResolver.State.CONFIRMED);
            assertThat(data.toPrescription(updated, patient, evidence).getRecordedUnitName()).isEqualTo("tablet");
            var ledger = em.find(CdsImportUnit.class, unitIds.get(2));
            assertThat(ledger.getTargetReferences()).isEqualTo(receipts.get(2).references());
            assertThat(ledger.getNativeBaseline()).isEqualTo(receipts.get(2).baseline());
            term.updateImportedLongTerm("001", patient, id, version + 1, true);
            term.updateImportedLongTerm("001", patient, id, version + 1, false);
            em.clear();
            assertThat(em.find(Drug.class, id).getLongTerm()).isFalse();
            assertThat(em.find(Drug.class, id).getRowVersion()).isEqualTo(version + 2);
        }
    }

    private String persistRun(String state) {
        String id = UUID.randomUUID().toString();
        var run = new CdsImportRun();
        run.setId(id);
        run.setSubmissionKey(id);
        run.setOperator("fixture");
        run.setProviderNo("999998");
        run.setSourceNamespace("fixture");
        run.setProfile("CDS");
        run.setSourceDigest(hash("source"));
        run.setOptionsDigest(hash("options"));
        run.setRulesetDigest(hash("rules"));
        run.setSnapshotLocation("synthetic");
        run.setState(state);
        run.setReportState("DELIVERED");
        run.setCleanupState("COMPLETE");
        run.setCreatedAt(java.time.Instant.now());
        run.setUpdatedAt(run.getCreatedAt());
        em.persist(run);
        em.flush();
        return id;
    }

    private List<String> physicalRow(int drugId) {
        return em.unwrap(org.hibernate.Session.class)
                .doReturningWork(
                        connection -> {
                            try (var select =
                                    connection.prepareStatement(
                                            "select * from drugs where drugid = ?")) {
                                select.setInt(1, drugId);
                                try (var row = select.executeQuery()) {
                                    assertThat(row.next()).isTrue();
                                    var columns = new ArrayList<String>();
                                    int count = row.getMetaData().getColumnCount();
                                    for (int i = 1; i <= count; i++) columns.add(row.getString(i));
                                    return columns;
                                }
                            }
                        });
    }
}
