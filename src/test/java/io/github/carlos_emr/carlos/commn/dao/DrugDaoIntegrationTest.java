/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.DrugReason;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.commn.model.Prescription;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.*;

/**
 * Integration tests for {@link DrugDao} query methods.
 *
 * <p>Validates JPQL queries for prescription drug data against H2. Covers
 * demographic-based lookups, ATC code queries, archived filtering, and
 * date-based searches critical for Hibernate 6 migration.</p>
 *
 * @since 2026-03-05
 * @see DrugDao
 * @see DrugDaoImpl
 */
@DisplayName("DrugDao Integration Tests")
@Tag("integration")
@Tag("dao")
@Tag("drug")
@Transactional
public class DrugDaoIntegrationTest extends CarlosTestBase {

    @Autowired
    private DrugDao drugDao;

    @Autowired
    private DemographicDao demographicDao;

    @Autowired
    private DrugReasonDao drugReasonDao;

    @Autowired
    private PartialDateDao partialDateDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private static final String PROVIDER_NO = "999001";
    private static final int DEMO_NO = 100;
    private static final int DEMO_NO_2 = 101;

    private Date today;
    private Date yesterday;
    private Date lastWeek;
    private Date nextWeek;
    private Date tomorrow;

    @BeforeEach
    void setUp() {
        Calendar cal = Calendar.getInstance();
        cal.set(2026, Calendar.MARCH, 4, 0, 0, 0);
        cal.set(Calendar.MILLISECOND, 0);
        today = cal.getTime();

        cal.add(Calendar.DAY_OF_MONTH, -1);
        yesterday = cal.getTime();

        cal.setTime(today);
        cal.add(Calendar.DAY_OF_MONTH, 1);
        tomorrow = cal.getTime();

        cal.setTime(today);
        cal.add(Calendar.DAY_OF_MONTH, -7);
        lastWeek = cal.getTime();

        cal.setTime(today);
        cal.add(Calendar.DAY_OF_MONTH, 7);
        nextWeek = cal.getTime();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"2 times weekly,twice weekly", "5 times daily,5 times daily"})
    void shouldRoundTripTheCountedSchedule_whenPersistingDirections(String schedule, String expected) {
        var rx = new RxPrescriptionData.Prescription(0, "000000", DEMO_NO);
        rx.setSpecial("Take 1 tablet " + schedule + " for 2 weeks");
        RxUtil.instrucParser(rx);
        Drug drug = createAndPersist(DEMO_NO, "Synthetic product", "", false);
        drug.setFreqCode(rx.getFrequencyCode());
        drug.setSpecial(rx.getSpecial());
        entityManager.flush();
        entityManager.clear();

        Drug stored = drugDao.find(drug.getId());
        assertThat(stored.getFreqCode()).isEqualTo(expected);
        assertThat(stored.getSpecial()).isEqualTo(rx.getSpecial());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource(nullValues = "missing", value = {
            "missing,0,missing,'',missing,true", "missing,0,missing,TABLET,12345,true",
            "72,72,missing,TABLET,missing,true", "missing,0,missing,TABLET,missing,false",
            "72,72,CAPSULE,TABLET,12345,false", "72,99,missing,missing,missing,false"
    })
    void shouldCopyTheIndicationOnlyForTheSameProduct_whenSourceDefaultsAreMissing(
            String oldGcn, String newGcn, String oldForm, String newForm, String din, boolean copy) {
        Drug source = createAndPersist(DEMO_NO, "Recorded product", "", false);
        Drug renewal = createAndPersist(DEMO_NO, "Recorded product", "", false);
        source.setGcnSeqNo(oldGcn); source.setDrugForm(oldForm); source.setRegionalIdentifier(din);
        renewal.setGcnSeqNo(newGcn); renewal.setDrugForm(newForm); renewal.setRegionalIdentifier(din);
        DrugReason reason = new DrugReason();
        reason.setDrugId(source.getId());
        reason.setDemographicNo(DEMO_NO);
        reason.setProviderNo("FAKE");
        reason.setArchivedFlag(false);
        reason.setPrimaryReasonFlag(false);
        reason.setCode("SYNTHETIC");
        entityManager.persist(reason);
        drugDao.copyVersionDetails(source.getId(), renewal.getId(), false, false);
        entityManager.flush();
        var copies = entityManager.createQuery("from DrugReason where drugId = :id", DrugReason.class)
                .setParameter("id", renewal.getId()).getResultList();
        assertThat(copies).hasSize(copy ? 1 : 0);
    }

    @Test
    void mergedPrescriptionOverloadsReturnEachSourceRowOnce() {
        int head = 73110, child = 73111, unrelated = 73112;
        var first = createAndPersist(head, "Synthetic linked medication", "X", false);
        var second = createAndPersist(child, "Synthetic linked medication", "X", false);
        first.setGcnSeqNo("101");
        second.setGcnSeqNo("102");
        createAndPersist(unrelated, "Synthetic unrelated", "X", false);
        MergedClinicHistoryFixture.link(entityManager, head, child);
        entityManager.flush();
        var merged = new DrugMergedDemographicDaoImpl();
        merged.entityManager = entityManager;
        merged.setDemographicDao(demographicDao);
        assertThat(merged.findByDemographicId(head)).containsExactlyInAnyOrder(first, second);
        assertThat(merged.getPrescriptions(String.valueOf(head))).containsExactlyInAnyOrder(first, second);
        assertThat(merged.getPrescriptions(String.valueOf(head), true)).containsExactlyInAnyOrder(first, second);
        assertThat(merged.getPrescriptions(String.valueOf(head), false)).containsExactlyInAnyOrder(first, second);
        assertThat(merged.findByDemographicIdSimilarDrugOrderByDate(head, null, null, "Synthetic linked medication"))
                .containsExactlyInAnyOrder(first, second);
    }

    @Test
    void shouldReadOnlySelectedPatientRows_whenIdsRepeatOrSpanTwoBatches() {
        Drug first = createAndPersist(DEMO_NO, "First", "", false);
        Drug last = createAndPersist(DEMO_NO, "Last", "", false);
        Drug foreign = createAndPersist(DEMO_NO_2, "Other patient", "", false);
        var requested = new java.util.ArrayList<>(List.of(first.getId(), foreign.getId(), first.getId()));
        for (int i = 1; i <= 500; i++) requested.add(-i);
        requested.add(last.getId());
        assertThat(drugDao.findSelectedForPatient(DEMO_NO, List.of())).isEmpty();
        assertThat(drugDao.findSelectedForPatient(DEMO_NO, requested)).extracting(Drug::getId)
                .containsExactlyInAnyOrder(first.getId(), last.getId());
    }

    @Test
    void shouldCopyActiveIndicationsAndUnchangedDatePrecision_whenReplacingDrug() {
        Drug original = createAndPersist(DEMO_NO, "Synthetic", "", false);
        Drug replacement = createAndPersist(DEMO_NO, "Synthetic", "", false);
        DrugReason reason = new DrugReason();
        reason.setDrugId(original.getId());
        reason.setDemographicNo(DEMO_NO);
        reason.setProviderNo("FAKE");
        reason.setArchivedFlag(false);
        reason.setPrimaryReasonFlag(true);
        reason.setCode("SYNTHETIC");
        entityManager.persist(reason);
        for (int patient : List.of(DEMO_NO, DEMO_NO + 1)) {
            var excluded = new DrugReason();
            org.springframework.beans.BeanUtils.copyProperties(reason, excluded, "id");
            excluded.setDemographicNo(patient);
            excluded.setArchivedFlag(patient == DEMO_NO);
            entityManager.persist(excluded);
        }
        for (Integer field : List.of(PartialDate.DRUGS_WRITTENDATE, PartialDate.DRUGS_STARTDATE)) {
            entityManager.persist(new PartialDate(PartialDate.DRUGS, original.getId(), field, PartialDate.YEARMONTH));
        }
        drugDao.copyVersionDetails(original.getId(), replacement.getId(), true, false);
        entityManager.flush();
        entityManager.clear();
        assertThat(entityManager.createQuery("from DrugReason where drugId = :id", DrugReason.class)
                .setParameter("id", replacement.getId()).getResultList())
                .singleElement().satisfies(copy -> {
                    assertThat(copy.getId()).isNotEqualTo(reason.getId());
                    assertThat(copy.getCode()).isEqualTo("SYNTHETIC");
                    assertThat(copy.getPrimaryReasonFlag()).isTrue();
                });
        assertThat(entityManager.createQuery("from PartialDate where tableName = :table and tableId = :id", PartialDate.class)
                .setParameter("table", PartialDate.DRUGS).setParameter("id", replacement.getId()).getResultList())
                .singleElement().satisfies(copy -> {
                    assertThat(copy.getFieldName()).isEqualTo(PartialDate.DRUGS_WRITTENDATE);
                    assertThat(copy.getFormat()).isEqualTo(PartialDate.YEARMONTH);
                });
    }

    @Test
    void shouldReturnDistinctDirections_forThisPatientAndPrescriber() {
        for (int index = 0; index < 55; index++) {
            Drug row = createDrug(DEMO_NO, "Synthetic", "X01", false);
            row.setSpecial("Take " + index + " with food.");
            entityManager.persist(row);
        }
        Drug duplicate = createDrug(DEMO_NO, "Synthetic", "X01", false);
        duplicate.setSpecial("Take 54 with food.");
        entityManager.persist(duplicate);
        Drug otherPatient = createDrug(DEMO_NO_2, "Synthetic", "X01", false);
        otherPatient.setSpecial("Other patient");
        entityManager.persist(otherPatient);
        Drug otherProvider = createDrug(DEMO_NO, "Synthetic", "X01", false);
        otherProvider.setProviderNo("998877");
        otherProvider.setSpecial("Other provider");
        entityManager.persist(otherProvider);
        entityManager.flush();
        var rows = drugDao.findByParameter("BN", "Synthetic", DEMO_NO, PROVIDER_NO);
        assertThat(rows).hasSize(50);
        assertThat(rows.stream().map(row -> row[0].toString()).toList())
                .doesNotHaveDuplicates().doesNotContain("Other patient", "Other provider")
                .startsWith("Take 54 with food.");
        assertThat(drugDao.findByParameter("BN", "Missing", DEMO_NO, PROVIDER_NO)).isEmpty();
        assertThat(drugDao.findByParameter("BN", "Synthetic", DEMO_NO, "")).isEmpty();
    }

    @Test
    void shouldSkipVoidedAndReplacedOrders_forInstructionExamplesAndAutomaticDoseReuse() {
        String brand = "Synthetic directions";
        String custom = "Custom directions";
        String din = "12345678";
        var valid = createDrug(DEMO_NO, brand, "X01", true);
        valid.setArchivedReason(Drug.REPRESCRIBED);
        valid.setCustomName(custom);
        valid.setRegionalIdentifier(din);
        valid.setSpecial("Take one tablet daily");
        entityManager.persist(valid);

        for (String reason : List.of(Drug.DELETED, "enteredInError", "cds:Nullified", Drug.PRESCRIBING_ERROR,
                Drug.ARCHIVED_REASON_LT_ENABLED, Drug.ARCHIVED_REASON_LT_DISABLED, "Nullified")) {
            boolean archived = !"Nullified".equals(reason);
            var correction = createDrug(DEMO_NO, brand, "X01", archived);
            if (archived) correction.setArchivedReason(reason);
            else correction.setRxStatus("nUlLiFiEd");
            correction.setCustomName(custom);
            correction.setRegionalIdentifier(din);
            correction.setSpecial("Incorrect directions " + reason);
            entityManager.persist(correction);
        }
        entityManager.flush();

        java.util.Map.of("BN", brand, "customName", custom, "regional_identifier", din).forEach((field, value) ->
                assertThat(drugDao.findByParameter(field, value, DEMO_NO, PROVIDER_NO))
                        .extracting(row -> row[0]).containsExactly(valid.getSpecial()));
        assertThat(drugDao.findByRegionBrandDemographicAndProvider(din, brand, DEMO_NO, PROVIDER_NO))
                .containsExactly(valid);
        assertThat(drugDao.findByBrandNameDemographicAndProvider(brand, DEMO_NO, PROVIDER_NO)).isEqualTo(valid);
        assertThat(drugDao.findByCustomNameDemographicIdAndProviderNo(custom, DEMO_NO, PROVIDER_NO)).isEqualTo(valid);

        valid.setRxStatus("Nullified");
        entityManager.flush();
        assertThat(drugDao.findByParameter("BN", brand, DEMO_NO, PROVIDER_NO)).isEmpty();
        assertThat(drugDao.findByRegionBrandDemographicAndProvider(din, brand, DEMO_NO, PROVIDER_NO)).isEmpty();
        assertThat(drugDao.findByBrandNameDemographicAndProvider(brand, DEMO_NO, PROVIDER_NO)).isNull();
        assertThat(drugDao.findByCustomNameDemographicIdAndProviderNo(custom, DEMO_NO, PROVIDER_NO)).isNull();
    }


    @Test
    void shouldLoadOnlyThePatientsMedicationDateMarkers_inUpdateOrder() {
        Drug own = createDrug(DEMO_NO, "Product", "ATC1", false);
        Drug other = createDrug(DEMO_NO_2, "Product", "ATC1", false);
        drugDao.persist(own);
        drugDao.persist(other);
        partialDateDao.persist(new PartialDate(PartialDate.DRUGS, own.getId(), PartialDate.DRUGS_STARTDATE, PartialDate.YEARONLY));
        partialDateDao.persist(new PartialDate(PartialDate.DRUGS, other.getId(), PartialDate.DRUGS_STARTDATE, PartialDate.YEARONLY));
        partialDateDao.persist(new PartialDate(PartialDate.ALLERGIES, own.getId(), PartialDate.ALLERGIES_STARTDATE, PartialDate.YEARONLY));
        partialDateDao.persist(new PartialDate(PartialDate.DRUGS, own.getId(), PartialDate.DRUGS_STARTDATE, null));
        entityManager.flush();
        assertThat(partialDateDao.findMedicationDates(java.util.Set.of(DEMO_NO)))
                .filteredOn(date -> date.getTableId().equals(own.getId()) || date.getTableId().equals(other.getId()))
                .extracting(PartialDate::getFormat).containsExactly(PartialDate.YEARONLY, null);
    }

    @Test
    void shouldKeepTheRenewalSourceVersion_whenOnlyCppVisibilityChanges() {
        Drug source = createAndPersist(DEMO_NO, "Synthetic product", "", false);
        entityManager.flush();
        entityManager.clear();
        Drug profile = drugDao.find(source.getId());
        Long stagedVersion = profile.getRowVersion();
        entityManager.detach(profile);
        profile.setHideFromCpp(true);
        drugDao.merge(profile);
        entityManager.flush();
        entityManager.clear();

        Drug stored = drugDao.find(source.getId());
        assertThat(stored.getHideFromCpp()).isTrue();
        assertThat(stored.getRowVersion()).isEqualTo(stagedVersion);
    }

    private Drug createDrug(int demoNo, String brandName, String atc, boolean archived) {
        Drug drug = new Drug();
        drug.setDemographicId(demoNo);
        drug.setProviderNo(PROVIDER_NO);
        drug.setBrandName(brandName);
        drug.setAtc(atc);
        drug.setArchived(archived);
        drug.setRxDate(today);
        drug.setEndDate(nextWeek);
        drug.setWrittenDate(today);
        drug.setSpecial("1 tab PO daily");
        drug.setCustomName("");
        drug.setGenericName("");
        drug.setRegionalIdentifier("");
        drug.setGcnSeqNo("0");
        drug.setFreqCode("OD");
        drug.setDuration("30");
        drug.setDurUnit("D");
        drug.setQuantity("30");
        drug.setUnitName("tab");
        drug.setNoSubs(false);
        drug.setPrn(false);
        drug.setCreateDate(today);
        drug.setPosition(0);
        return drug;
    }

    @Test
    void shouldCopyOnlyTheIndicationsOfAnExistingSamePatientSameProductRenewal() {
        var source = createAndPersist(DEMO_NO, "Synthetic A", "", false);
        var renewal = createAndPersist(DEMO_NO, "Synthetic A", "", false);
        var foreign = createAndPersist(DEMO_NO + 1, "Synthetic A", "", false);
        var substitute = createAndPersist(DEMO_NO, "Synthetic B", "", false);
        var reason = new DrugReason();
        reason.setDrugId(source.getId());
        reason.setDemographicNo(DEMO_NO);
        reason.setProviderNo("FAKE");
        reason.setCode("SYNTHETIC");
        reason.setArchivedFlag(false);
        reason.setPrimaryReasonFlag(true);
        entityManager.persist(reason);
        entityManager.persist(new PartialDate(PartialDate.DRUGS, source.getId(), PartialDate.DRUGS_STARTDATE, PartialDate.YEARMONTH));
        drugDao.copyVersionDetails(-1, renewal.getId(), false, false);
        drugDao.copyVersionDetails(source.getId(), -1, false, false);
        drugDao.copyVersionDetails(source.getId(), foreign.getId(), true, true);
        drugDao.copyVersionDetails(source.getId(), substitute.getId(), true, true);
        drugDao.copyVersionDetails(source.getId(), renewal.getId(), false, false);
        entityManager.flush();
        var targets = List.of(renewal.getId(), foreign.getId(), substitute.getId());
        assertThat(entityManager.createQuery("select drugId from DrugReason where drugId in :ids", Integer.class)
                .setParameter("ids", targets).getResultList()).containsExactly(renewal.getId());
        assertThat(entityManager.createQuery("from PartialDate where tableName = :table and tableId in :ids", PartialDate.class)
                .setParameter("table", PartialDate.DRUGS).setParameter("ids", targets).getResultList()).isEmpty();
    }

    private Drug createAndPersist(int demoNo, String brandName, String atc, boolean archived) {
        Drug drug = createDrug(demoNo, brandName, atc, archived);
        entityManager.persist(drug);
        entityManager.flush();
        return drug;
    }

    @Test
    void shouldReadStoredLegacyValuesWithoutChangingThem_whenBuildingBpmhForSeveralMedications() {
        int patient = 821006;
        Drug later = createDrug(patient, "Medication B", "", false);
        later.setPosition(10);
        later.setSpecial("Medication B\nFirst step\nSecond step\nQty:30.0 mL Repeats:0");
        later.setQuantity("30.0");
        later.setUnitName("mL");
        Drug first = createDrug(patient, "Medication A", "", false);
        first.setPosition(2);
        entityManager.persist(later);
        entityManager.persist(first);
        entityManager.flush();
        entityManager.clear();

        var handler = new io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.business.BpmhForm2Handler();
        handler.setBpmhFormBean(new io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.bean.BpmhForm2Bean());
        handler.setDemographicNo(patient);
        handler.setDrugDao(drugDao);
        handler.setDrugReasonDao(drugReasonDao);
        handler.setFormBeanDrugList(null);
        var rows = handler.getBpmhFormBean().getDrugs();
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).getId()).isEqualTo(first.getId().toString());
        assertThat(rows.get(1).getHow()).isEqualTo("First step\nSecond step");
        entityManager.flush();
        entityManager.clear();
        Drug reloaded = drugDao.find(later.getId());
        assertThat(reloaded.getSpecial()).isEqualTo(later.getSpecial());
        assertThat(reloaded.getQuantity()).isEqualTo("30.0");
        assertThat(reloaded.getUnitName()).isEqualTo("mL");
        assertThat(reloaded.getRowVersion()).isEqualTo(later.getRowVersion());
    }

    @Test
    void shouldExcludeUncertainImportedHistoryFromActiveQueries_whenAllHistoryRemainsAvailable() {
        int patient = 821004;
        Drug legacy = createDrug(patient, "Synthetic native medication", "", false);
        Drug active = createDrug(patient, "Synthetic imported active", "", false);
        active.setCdsCurrentness("CURRENT");
        Drug uncertain = createDrug(patient, "Synthetic imported unknown", "", false);
        uncertain.setCdsCurrentness("UNKNOWN");
        uncertain.setLongTerm(true);
        Drug suspended = createDrug(patient, "Synthetic imported suspended", "", false);
        suspended.setCdsCurrentness("SUSPENDED");
        for (Drug drug : List.of(legacy, active, uncertain, suspended)) entityManager.persist(drug);
        entityManager.flush();
        entityManager.clear();

        assertThat(drugDao.findByDemographicId(patient, false)).extracting(Drug::getId)
                .containsExactlyInAnyOrder(legacy.getId(), active.getId());
        assertThat(drugDao.findByDemographicIdOrderByPosition(patient, false)).extracting(Drug::getId)
                .containsExactlyInAnyOrder(legacy.getId(), active.getId());
        assertThat(drugDao.findLongTermDrugsByDemographic(patient)).isEmpty();
        assertThat(drugDao.findByDemographicId(patient, null)).extracting(Drug::getId)
                .containsExactlyInAnyOrder(legacy.getId(), active.getId(), uncertain.getId(), suspended.getId());
        assertThat(drugDao.findByDemographicIdOrderByPositionForExport(patient, null)).hasSize(4);
    }

    @Test
    void shouldPersistUnknownSourceIndicatorsAndDates_whenImportDoesNotSupplyThem() {
        Drug drug = createDrug(821005, "Synthetic unknown clinical history", "", false);
        drug.setCdsCurrentness("UNKNOWN");
        drug.setCdsDoseText("1/2–1");
        drug.setNoSubs((Boolean) null);
        drug.setNonAuthoritative(null);
        drug.setRxDate(null);
        drug.setEndDate(null);
        drug.setWrittenDate(null);
        entityManager.persist(drug);
        entityManager.flush();
        int id = drug.getId();
        entityManager.clear();

        Drug loaded = drugDao.find(id);
        assertThat(loaded.getNoSubs()).isNull();
        assertThat(loaded.getNonAuthoritative()).isNull();
        assertThat(loaded.getRxDate()).isNull();
        assertThat(loaded.getEndDate()).isNull();
        assertThat(loaded.getWrittenDate()).isNull();
        assertThat(loaded.getDosageDisplay()).isEqualTo("1/2–1");
        assertThat(loaded.isCurrent()).isFalse();
    }

    @Test
    void shouldPreserveTheFirstDiscontinuation_whenAStaleRequestRetries() {
        Drug drug = createDrug(DEMO_NO, "Synthetic medication", "J01CA04", false);
        Date sourceDate = new Date(today.getTime() - 86_400_000L);
        drug.setArchivedDate(sourceDate);
        drug.setArchivedReason("source history");
        entityManager.persist(drug);
        entityManager.flush();
        int id = drug.getId();
        entityManager.clear();
        assertThat(drugDao.archiveIfActive(id, DEMO_NO, "doseChange", today)).isEqualTo(1);
        assertThat(drugDao.archiveIfActive(id, DEMO_NO, "allergy", tomorrow)).isZero();
        entityManager.clear();
        Drug stored = drugDao.find(id);
        assertThat(stored.isArchived()).isTrue();
        assertThat(stored.getArchivedReason()).isEqualTo("doseChange");
        assertThat(stored.getArchivedDate().getTime()).isEqualTo(today.getTime());
        assertThat(stored.getLastUpdateDate().getTime()).isEqualTo(today.getTime());
        Object[] history = archiveHistory(id);
        assertThat(history[0]).isEqualTo(false);
        assertThat(((Date) history[1]).getTime()).isEqualTo(sourceDate.getTime());
        assertThat(history[2]).isEqualTo("source history");
    }

    /** Issue #6480: a replaced row is archived at its replacement's creation time. */
    @Test
    void shouldRecordTheArchiveTimeAndTheUpdateTimeSeparately_whenAReplacedRowIsArchived() {
        Drug drug = createAndPersist(DEMO_NO, "Synthetic medication", "J01CA04", false);
        int id = drug.getId();
        entityManager.clear();

        assertThat(drugDao.archiveIfActive(id, DEMO_NO, "represcribed", today, tomorrow)).isOne();

        entityManager.clear();
        Drug stored = drugDao.find(id);
        assertThat(stored.getArchivedDate().getTime()).isEqualTo(today.getTime());
        assertThat(stored.getLastUpdateDate().getTime()).isEqualTo(tomorrow.getTime());
    }

    @Test
    void shouldPreserveSourceArchiveValues_whenAManagedDrugIsReplacedAndArchivedAgain() {
        Drug drug = createAndPersist(DEMO_NO, "Synthetic medication", "J01CA04", false);
        int id = drug.getId();
        drug.setSpecial("Unrelated update");
        entityManager.flush();
        assertThat(archiveHistory(id)).containsExactly(null, null, null);

        drug.archive(Drug.REPRESCRIBED, today);
        entityManager.flush();
        entityManager.clear();
        Drug stored = drugDao.find(id);
        stored.archive(Drug.DELETED, tomorrow);
        entityManager.flush();

        assertThat(archiveHistory(id)).containsExactly(false, null, null);
        assertThat(stored.getArchivedReason()).isEqualTo(Drug.DELETED);
        assertThat(stored.getSpecial()).isEqualTo("Unrelated update");
    }

    private Object[] archiveHistory(int id) {
        return entityManager.createQuery("select d.archivedBeforeLifecycle, d.archivedDateBeforeLifecycle,"
                        + " d.archivedReasonBeforeLifecycle from Drug d where d.id = :id", Object[].class)
                .setParameter("id", id).getSingleResult();
    }

    @Test
    void shouldRefuseToArchive_whenTheDrugBelongsToAnotherPatient() {
        Drug drug = createAndPersist(DEMO_NO, "Synthetic medication", "J01CA04", false);
        int id = drug.getId();
        entityManager.clear();
        assertThat(drugDao.archiveIfActive(id, DEMO_NO_2, "allergy", today)).isZero();
        entityManager.clear();
        assertThat(drugDao.find(id).isArchived()).isFalse();
    }

    @Test
    @DisplayName("should require both prescription and drug ownership when loading a patient's script")
    void shouldScopeScriptLookup_toPersistedPatientOwnership() {
        Prescription script = new Prescription();
        script.setDemographicId(DEMO_NO);
        script.setProviderNo(PROVIDER_NO);
        script.setDatePrescribed(today);
        script.setDatePrinted(today);
        entityManager.persist(script);
        entityManager.flush();

        Drug owned = createDrug(DEMO_NO, "Owned medication", "", false);
        owned.setScriptNo(script.getId());
        entityManager.persist(owned);
        // Inconsistent historical data must not leak another patient's drug through this script.
        Drug foreign = createDrug(DEMO_NO_2, "Foreign medication", "", false);
        foreign.setScriptNo(script.getId());
        entityManager.persist(foreign);
        entityManager.flush();
        entityManager.clear();

        List<Object[]> ownedRows = drugDao.findDrugsAndPrescriptionsByScriptNumber(script.getId(), DEMO_NO);

        assertThat(ownedRows).hasSize(1);
        assertThat(((Drug) ownedRows.getFirst()[0]).getId()).isEqualTo(owned.getId());
        assertThat(((Prescription) ownedRows.getFirst()[1]).getDemographicId()).isEqualTo(DEMO_NO);
        // The foreign drug's own demographic cannot read a prescription belonging to DEMO_NO.
        assertThat(drugDao.findDrugsAndPrescriptionsByScriptNumber(script.getId(), DEMO_NO_2)).isEmpty();

        assertThat(drugDao.findDrugsAndPrescriptions(DEMO_NO))
                .extracting(pair -> ((Drug) pair[0]).getId()).containsExactly(owned.getId());
        assertThat(drugDao.findDrugsAndPrescriptions(DEMO_NO_2)).isEmpty();
        // The historical medication remains in its own patient's chart for reconciliation.
        assertThat(drugDao.findByDemographicId(DEMO_NO_2)).extracting(Drug::getId).contains(foreign.getId());
    }

    @Test
    void shouldAcceptDeliberateChangesToAnImportedMedicationWithMissingValues() {
        Drug source = createAndPersist(DEMO_NO, "Recorded product", "", false);
        entityManager.createNativeQuery("UPDATE drugs SET takemin=NULL,takemax=NULL,custom_instructions=NULL,"
                + "hide_cpp=NULL,start_date_unknown=NULL,hide_from_drug_profile=NULL WHERE drugid=:id")
                .setParameter("id", source.getId()).executeUpdate();
        entityManager.clear();
        Drug stored = drugDao.find(source.getId());
        Drug edited = new Drug();
        edited.setBrandName(stored.getBrandName());
        edited.setGenericName(stored.getGenericName());
        edited.setCustomName(stored.getCustomName());
        edited.setDrugForm(stored.getDrugForm());
        edited.setRegionalIdentifier(stored.getRegionalIdentifier());
        edited.setGcnSeqNo(stored.getGcnSeqNo());
        edited.setTakeMin(0.5f);
        edited.setTakeMax(2f);
        edited.setCustomInstructions(true);
        edited.setHideFromCpp(true);
        edited.setStartDateUnknown(true);
        edited.setSpecial("Updated directions");
        edited.setSpecialInstruction("Updated pharmacy note");
        edited.setRoute("PO");
        edited.setFreqCode("BID");
        edited.setMethod("Take");
        edited.preserveUnchangedMedicationValues(stored);
        assertThat(edited.getSpecial()).isEqualTo("Updated directions");
        assertThat(edited.getSpecialInstruction()).isEqualTo("Updated pharmacy note");
        assertThat(edited.getRoute()).isEqualTo("PO");
        assertThat(edited.getFreqCode()).isEqualTo("BID");
        assertThat(edited.getMethod()).isEqualTo("Take");
        assertThat(edited.getTakeMin()).isEqualTo(0.5f);
        assertThat(edited.getTakeMax()).isEqualTo(2f);
        assertThat(edited.isCustomInstructions()).isTrue();
        assertThat(edited.getHideFromCpp()).isTrue();
        assertThat(edited.getStartDateUnknown()).isTrue();
        assertThat(stored.isHideFromDrugProfile()).isFalse();
        assertThat(stored.toString()).doesNotContain("Recorded product");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"0,,false", "375,tablet,true", "0,tablet,false", ",tablet,false"})
    void shouldCarryTheStoredFormOnlyOnAMatchingProduct_whenAnOldChartHasABlankForm(
            String catalogueId, String selectedForm, boolean knownProduct) {
        var source = createDrug(DEMO_NO, "Synthetic product", "", false);
        if (catalogueId != null) source.setGcnSeqNo(catalogueId);
        entityManager.persist(source);
        entityManager.flush();
        entityManager.createNativeQuery("UPDATE drugs SET drug_form='  ' WHERE drugid=:id")
                .setParameter("id", source.getId()).executeUpdate();
        entityManager.clear();
        var original = drugDao.find(source.getId());
        var edited = new Drug();
        edited.setBrandName(original.getBrandName());
        edited.setGcnSeqNo(catalogueId);
        edited.setDrugForm(selectedForm);

        assertThat(edited.hasSameProduct(original)).isEqualTo(selectedForm == null || knownProduct);
        edited.preserveUnchangedMedicationValues(original);

        assertThat(edited.getDrugForm()).isEqualTo(selectedForm == null ? "  " : selectedForm);
        assertThat(original.getDrugForm()).isEqualTo("  ");
    }

    @Test
    void shouldRetainExactFormWhitespace_whenALegacyPrescriptionCardSubmitsAnotherBlank() {
        var source = createAndPersist(DEMO_NO, "Synthetic product", "", false);
        entityManager.createNativeQuery("UPDATE drugs SET drug_form='  ' WHERE drugid=:id")
                .setParameter("id", source.getId()).executeUpdate();
        entityManager.clear();
        var original = drugDao.find(source.getId());
        var card = new io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData()
                .getPrescriptionIfPresent(source.getId());
        card.setDrugForm(" ");
        var edited = new Drug(card);
        assertThat(edited.getDrugForm()).isEqualTo(" ");
        assertThat(edited.hasSameProduct(original)).isTrue();

        edited.preserveUnchangedMedicationValues(original);

        assertThat(edited.getDrugForm()).isEqualTo("  ");
        assertThat(original.getDrugForm()).isEqualTo("  ");
    }

    @Test
    void shouldCopyOriginalTextBytes_whenRestEchoesATrimmedProjection() throws Exception {
        Drug source = createAndPersist(DEMO_NO, "Synthetic medication", "", false);
        entityManager.createNativeQuery("UPDATE drugs SET quantity=' 30.0 ', unitName='mL ', "
                + "dosage='250.0 mg ', special='  first line  ', BN='Synthetic medication ' WHERE drugid=:id")
                .setParameter("id", source.getId()).executeUpdate();
        entityManager.clear();
        Drug stored = drugDao.find(source.getId());
        var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl();
        var info = new io.github.carlos_emr.carlos.utility.LoggedInInfo();
        var dto = converter.getAsTransferObject(info, stored);
        dto.setExternalProvider("New provider");
        Drug replacement = converter.getAsDomainObject(info, dto);
        replacement.preserveUnchangedMedicationValues(stored);
        assertThat(replacement.getQuantity()).isEqualTo(" 30.0 ");
        assertThat(replacement.getUnitName()).isEqualTo("mL ");
        assertThat(replacement.getDosage()).isEqualTo("250.0 mg ");
        assertThat(replacement.getSpecial()).isEqualTo("  first line  ");
        assertThat(replacement.getBrandName()).isEqualTo("Synthetic medication ");
    }

    @Test
    void shouldKeepSqlNullsDistinctFromZero_whenReadingAndUpdatingAnUnrelatedMedicationField() {
        Drug source = createAndPersist(DEMO_NO, "Synthetic medication", "", false);
        int id = source.getId();
        entityManager.createNativeQuery("UPDATE drugs SET takemin=NULL, takemax=NULL, "
                + "custom_instructions=NULL, hide_cpp=NULL, start_date_unknown=NULL WHERE drugid=:id")
                .setParameter("id", id).executeUpdate();
        entityManager.clear();
        Drug loaded = drugDao.find(id);
        assertThat(loaded.getTakeMin()).isZero();
        assertThat(loaded.isCustomInstructions()).isFalse();
        loaded.setComment("Updated note");
        Drug copy = createDrug(DEMO_NO, "Synthetic medication", "", false);
        copy.preserveUnchangedMedicationValues(loaded);
        entityManager.persist(copy);
        entityManager.flush();
        assertThat(((Number) entityManager.createNativeQuery("SELECT COUNT(*) FROM drugs "
                + "WHERE drugid IN (:source,:successor) AND takemin IS NULL AND takemax IS NULL "
                + "AND custom_instructions IS NULL AND hide_cpp IS NULL AND start_date_unknown IS NULL")
                .setParameter("source", id).setParameter("successor", copy.getId()).getSingleResult()).intValue())
                .isEqualTo(2);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "UPDATE drugs SET takemin=NULL WHERE drugid=:id",
            "UPDATE drugs SET takemax=NULL WHERE drugid=:id",
            "UPDATE drugs SET custom_instructions=NULL WHERE drugid=:id",
            "UPDATE drugs SET hide_cpp=NULL WHERE drugid=:id",
            "UPDATE drugs SET start_date_unknown=NULL WHERE drugid=:id"})
    @DisplayName("should load schema-legal null prescription fields using existing primitive defaults")
    void shouldLoadDefaultValues_whenLegacyDrugFieldIsNull(String query) {
        Drug stored = createAndPersist(DEMO_NO, "Legacy synthetic drug", "TEST", false);
        // Statements are fixed literals above; the fixture identifier remains bound.
        entityManager.createNativeQuery(query)
                .setParameter("id", stored.getId()).executeUpdate();
        entityManager.clear();
        Drug loaded = drugDao.find(stored.getId());
        assertThat(loaded.getTakeMin()).isZero();
        assertThat(loaded.getTakeMax()).isZero();
        assertThat(loaded.isCustomInstructions()).isFalse();
        assertThat(loaded.getHideFromCpp()).isFalse();
        assertThat(loaded.getStartDateUnknown()).isFalse();
        assertThat(loaded.getSpecial()).isEqualTo("1 tab PO daily");
        loaded.setTakeMin(0.5f);
        loaded.setTakeMax(2.5f);
        loaded.setCustomInstructions(true);
        loaded.setHideFromCpp(true);
        loaded.setStartDateUnknown(true);
        entityManager.flush();
        entityManager.clear();
        Drug reloaded = drugDao.find(stored.getId());
        assertThat(reloaded.getTakeMin()).isEqualTo(0.5f);
        assertThat(reloaded.getTakeMax()).isEqualTo(2.5f);
        assertThat(reloaded.isCustomInstructions()).isTrue();
        assertThat(reloaded.getHideFromCpp()).isTrue();
        assertThat(reloaded.getStartDateUnknown()).isTrue();
        assertThat(reloaded.getSpecial()).isEqualTo("1 tab PO daily");
    }

    // ========================================================================
    // findByDemographicId
    // ========================================================================

    @Nested
    @DisplayName("findByDemographicId")
    @Tag("read")
    class FindByDemographicId {

        @Test
        @DisplayName("should return all drugs for demographic")
        void shouldReturnAllDrugs_whenDemographicHasDrugs() {
            // Given
            createAndPersist(DEMO_NO, "Aspirin", "B01AC06", false);
            createAndPersist(DEMO_NO, "Metformin", "A10BA02", false);

            // When
            List<Drug> result = drugDao.findByDemographicId(DEMO_NO);

            // Then
            assertThat(result).hasSize(2);
        }

        @Test
        @DisplayName("should return empty list when no drugs for demographic")
        void shouldReturnEmptyList_whenNoDrugs() {
            // When
            List<Drug> result = drugDao.findByDemographicId(99999);

            // Then
            assertThat(result).isEmpty();
        }

        @Test
        @DisplayName("should filter by archived status")
        void shouldFilterByArchived_whenBooleanProvided() {
            // Given
            Drug active = createAndPersist(DEMO_NO, "Aspirin", "B01AC06", false);
            Drug archived = createAndPersist(DEMO_NO, "OldDrug", "X99XX99", true);

            // When
            List<Drug> activeResult = drugDao.findByDemographicId(DEMO_NO, false);
            List<Drug> archivedResult = drugDao.findByDemographicId(DEMO_NO, true);

            // Then
            assertThat(activeResult).extracting(Drug::getId).contains(active.getId());
            assertThat(activeResult).extracting(Drug::getId).doesNotContain(archived.getId());
            assertThat(archivedResult).extracting(Drug::getId).contains(archived.getId());
        }
    }

    // ========================================================================
    // findByAtc
    // ========================================================================

    @Nested
    @DisplayName("findByAtc")
    @Tag("read")
    class FindByAtc {

        @Test
        @DisplayName("should return drugs matching ATC code")
        void shouldReturnDrugs_whenAtcMatches() {
            // Given
            createAndPersist(DEMO_NO, "Aspirin", "B01AC06", false);
            createAndPersist(DEMO_NO_2, "Aspirin 325mg", "B01AC06", false);

            // When
            List<Drug> result = drugDao.findByAtc("B01AC06");

            // Then
            assertThat(result).hasSizeGreaterThanOrEqualTo(2);
            assertThat(result).allSatisfy(d -> assertThat(d.getAtc()).isEqualTo("B01AC06"));
        }

        @Test
        @DisplayName("should return drugs matching any ATC in list")
        void shouldReturnDrugs_whenAnyAtcInListMatches() {
            // Given
            createAndPersist(DEMO_NO, "Aspirin", "B01AC06", false);
            createAndPersist(DEMO_NO, "Metformin", "A10BA02", false);

            // When
            List<Drug> result = drugDao.findByAtc(Arrays.asList("B01AC06", "A10BA02"));

            // Then
            assertThat(result).hasSizeGreaterThanOrEqualTo(2);
        }

        @Test
        @DisplayName("should return empty list for non-existent ATC")
        void shouldReturnEmptyList_whenAtcDoesNotExist() {
            // When
            List<Drug> result = drugDao.findByAtc("Z99ZZ99");

            // Then
            assertThat(result).isEmpty();
        }
    }

    // ========================================================================
    // findByDemographicIdOrderByPosition
    // ========================================================================

    @Nested
    @DisplayName("findByDemographicIdOrderByPosition")
    @Tag("read")
    class FindByDemographicIdOrderByPosition {

        @Test
        @DisplayName("should return drugs ordered by position")
        void shouldReturnDrugsOrdered_byPosition() {
            // Given
            Drug first = createDrug(DEMO_NO, "Aspirin", "B01AC06", false);
            first.setPosition(1);
            entityManager.persist(first);

            Drug second = createDrug(DEMO_NO, "Metformin", "A10BA02", false);
            second.setPosition(2);
            entityManager.persist(second);
            entityManager.flush();

            // When
            List<Drug> result = drugDao.findByDemographicIdOrderByPosition(DEMO_NO, false);

            // Then
            assertThat(result).hasSizeGreaterThanOrEqualTo(2);
        }
    }

    // ========================================================================
    // findByDemographicIdSimilarDrugOrderByDate
    // ========================================================================

    @Nested
    @DisplayName("findByDemographicIdSimilarDrugOrderByDate")
    @Tag("read")
    class FindByDemographicIdSimilarDrug {

        @Test
        @DisplayName("should find drugs with same regional identifier")
        void shouldFindDrugs_withSameRegionalIdentifier() {
            // Given
            Drug drug = createDrug(DEMO_NO, "Aspirin", "B01AC06", false);
            drug.setRegionalIdentifier("00123456");
            entityManager.persist(drug);
            entityManager.flush();

            // When
            List<Drug> result = drugDao.findByDemographicIdSimilarDrugOrderByDate(
                    DEMO_NO, "00123456", "");

            // Then
            assertThat(result).hasSize(1);
            assertThat(result.get(0).getRegionalIdentifier()).isEqualTo("00123456");
            assertThat(result.get(0).getBrandName()).isEqualTo("Aspirin");
        }
    }

    // ========================================================================
    // findByDemographicIdUpdatedAfterDate
    // ========================================================================

    @Nested
    @DisplayName("findByDemographicIdUpdatedAfterDate")
    @Tag("read")
    class FindByDemographicIdUpdatedAfterDate {

        @Test
        @DisplayName("should return drugs updated after date")
        void shouldReturnDrugs_whenUpdatedAfterDate() {
            // Given
            createAndPersist(DEMO_NO, "Aspirin", "B01AC06", false);

            // When
            List<Drug> result = drugDao.findByDemographicIdUpdatedAfterDate(DEMO_NO, lastWeek);

            // Then
            assertThat(result).hasSize(1);
            assertThat(result.get(0).getBrandName()).isEqualTo("Aspirin");
            assertThat(result.get(0).getDemographicId()).isEqualTo(DEMO_NO);
        }

        @Test
        @DisplayName("should return empty list when none updated after date")
        void shouldReturnEmptyList_whenNoneUpdatedAfterDate() {
            // When
            List<Drug> result = drugDao.findByDemographicIdUpdatedAfterDate(DEMO_NO, nextWeek);

            // Then
            assertThat(result).isEmpty();
        }
    }

    // ========================================================================
    // findByDemographicIdAndAtc
    // ========================================================================

    @Nested
    @DisplayName("findByDemographicIdAndAtc")
    @Tag("read")
    class FindByDemographicIdAndAtc {

        @Test
        @DisplayName("should return drugs matching demographic and ATC")
        void shouldReturnDrugs_whenDemoAndAtcMatch() {
            // Given
            createAndPersist(DEMO_NO, "Aspirin", "B01AC06", false);
            createAndPersist(DEMO_NO, "Metformin", "A10BA02", false);

            // When
            List<Drug> result = drugDao.findByDemographicIdAndAtc(DEMO_NO, "B01AC06");

            // Then
            assertThat(result).hasSize(1);
            assertThat(result.get(0).getAtc()).isEqualTo("B01AC06");
        }
    }

    // ========================================================================
    // findLongTermDrugsByDemographic
    // ========================================================================

    @Nested
    @DisplayName("findLongTermDrugsByDemographic")
    @Tag("read")
    class FindLongTermDrugsByDemographic {

        @Test
        @DisplayName("should return only long-term drugs")
        void shouldReturnOnlyLongTermDrugs() {
            // Given
            Drug longTerm = createDrug(DEMO_NO, "Metformin", "A10BA02", false);
            longTerm.setLongTerm(true);
            entityManager.persist(longTerm);

            Drug shortTerm = createDrug(DEMO_NO, "Amoxicillin", "J01CA04", false);
            shortTerm.setLongTerm(false);
            entityManager.persist(shortTerm);
            entityManager.flush();

            // When
            List<Drug> result = drugDao.findLongTermDrugsByDemographic(DEMO_NO);

            // Then
            assertThat(result).extracting(Drug::getId).contains(longTerm.getId());
            assertThat(result).extracting(Drug::getId).doesNotContain(shortTerm.getId());
        }
    }

    // ========================================================================
    // getMaxPosition
    // ========================================================================

    @Nested
    @DisplayName("getMaxPosition")
    @Tag("read")
    class GetMaxPosition {

        @Test
        @DisplayName("should return highest position value for demographic")
        void shouldReturnMaxPosition_forDemographic() {
            // Given
            Drug d1 = createDrug(DEMO_NO, "Aspirin", "B01AC06", false);
            d1.setPosition(5);
            entityManager.persist(d1);

            Drug d2 = createDrug(DEMO_NO, "Metformin", "A10BA02", false);
            d2.setPosition(10);
            entityManager.persist(d2);
            entityManager.flush();

            // When
            int maxPos = drugDao.getMaxPosition(DEMO_NO);

            // Then
            assertThat(maxPos).isGreaterThanOrEqualTo(10);
        }
    }

    // ========================================================================
    // addNewDrug
    // ========================================================================

    @Nested
    @DisplayName("addNewDrug")
    @Tag("create")
    class AddNewDrug {

        @Test
        @DisplayName("should persist new drug and return true")
        void shouldPersistNewDrug_andReturnTrue() {
            // Given
            Drug drug = createDrug(DEMO_NO, "NewDrug", "C03AA01", false);

            // When
            boolean result = drugDao.addNewDrug(drug);

            // Then
            assertThat(result).isTrue();
            assertThat(drug.getId()).isPositive();
        }
    }

    // ========================================================================
    // getNumberOfDemographicsWithRxForProvider (COUNT - migration critical)
    // ========================================================================

    @Nested
    @DisplayName("getNumberOfDemographicsWithRxForProvider")
    @Tag("aggregate")
    class GetNumberOfDemographicsWithRxForProvider {

        @Test
        @DisplayName("should return count of demographics with prescriptions")
        void shouldReturnCount_ofDemographicsWithRx() {
            // Given
            createAndPersist(DEMO_NO, "Aspirin", "B01AC06", false);
            createAndPersist(DEMO_NO_2, "Metformin", "A10BA02", false);

            // When
            int count = drugDao.getNumberOfDemographicsWithRxForProvider(
                    PROVIDER_NO, lastWeek, nextWeek, true);

            // Then
            assertThat(count).isGreaterThanOrEqualTo(2);
        }
    }

    // ========================================================================
    // findByScriptNo
    // ========================================================================

    @Nested
    @DisplayName("findByScriptNo")
    @Tag("read")
    class FindByScriptNo {

        @Test
        @DisplayName("should return drugs matching script number")
        void shouldReturnDrugs_whenScriptNoMatches() {
            // Given
            Drug drug = createDrug(DEMO_NO, "Aspirin", "B01AC06", false);
            drug.setScriptNo(12345);
            entityManager.persist(drug);
            entityManager.flush();

            // When
            List<Drug> result = drugDao.findByScriptNo(12345, false);

            // Then
            assertThat(result).hasSize(1);
            assertThat(result.get(0).getScriptNo()).isEqualTo(12345);
            assertThat(result.get(0).getBrandName()).isEqualTo("Aspirin");
        }
    }

    // ========================================================================
    // findDemographicIdsUpdatedAfterDate (integrator sync)
    // ========================================================================

    @Nested
    @DisplayName("findDemographicIdsUpdatedAfterDate")
    @Tag("read")
    class FindDemographicIdsUpdatedAfterDate {

        @Test
        @DisplayName("should return demographic IDs with drugs updated after date")
        void shouldReturnDemoIds_whenDrugsUpdatedAfterDate() {
            // Given
            createAndPersist(DEMO_NO, "Aspirin", "B01AC06", false);

            // When
            List<Integer> result = drugDao.findDemographicIdsUpdatedAfterDate(lastWeek);

            // Then
            assertThat(result).contains(DEMO_NO);
        }
    }

    @Test
    void shouldRefreshTheManagedRowAndTrimTheReasonWhenArchiving() {
        Drug managed = createAndPersist(DEMO_NO, "Synthetic managed", "", false);
        Integer id = managed.getId();
        managed = entityManager.find(Drug.class, id);
        assertThat(drugDao.archiveIfActive(id, DEMO_NO, "  clinical review  ", new Date())).isOne();
        assertThat(managed.isArchived()).isTrue();
        assertThat(managed.getArchivedReason()).isEqualTo("clinical review");
        assertThat(drugDao.archiveIfActive(id, DEMO_NO, "next", new Date())).isZero();
        assertThat(managed.getArchivedReason()).isEqualTo("clinical review");
    }

}
