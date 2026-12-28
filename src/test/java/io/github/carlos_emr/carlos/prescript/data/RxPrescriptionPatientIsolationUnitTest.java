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
package io.github.carlos_emr.carlos.prescript.data;

import io.github.carlos_emr.carlos.commn.dao.CdsImportPreparationDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.Prescription;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportConfigurationService;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsMedicationReceiptFixture;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Set;
import java.util.function.Consumer;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;

/** Ownership is checked before converting persisted drugs into request-scoped prescription DTOs. */
@Tag("unit")
@Tag("prescription")
class RxPrescriptionPatientIsolationUnitTest extends CarlosUnitTestBase {
    @ParameterizedTest
    @CsvSource({"1001,1001,true", "2002,2002,false", "1001,2002,false", "2002,1001,false", ",1001,false", "1001,,false"})
    void shouldOnlyConvertRows_whenPersistedOwnersMatchRequestedPatient(Integer drugPatient, Integer scriptPatient, boolean expected) {
        DrugDao dao = mock(DrugDao.class);
        registerMock(DrugDao.class, dao);
        Drug drug = new Drug();
        drug.setId(55);
        drug.setScriptNo(77);
        drug.setDemographicId(drugPatient);
        drug.setBrandName("Stored medication");
        Prescription script = new Prescription();
        script.setDemographicId(scriptPatient);
        drug.setProviderNo("line-provider");
        script.setProviderNo("script-prescriber");
        script.setDigitalSignatureId(91);
        // Even inconsistent results must be checked before toPrescription overwrites demographicNo.
        registerMock(DemographicDao.class, mock(DemographicDao.class));
        List<Object[]> pairs = Collections.singletonList(new Object[] {drug, script});
        when(dao.findDrugsAndPrescriptionsByScriptNumber(77, 1001)).thenReturn(pairs);
        when(dao.findDrugsAndPrescriptions(1001)).thenReturn(pairs);

        var data = new RxPrescriptionData();
        var byNumber = data.getPrescriptionsByScriptNo(77, 1001);
        var history = data.getPrescriptionScriptsByPatient(1001);

        assertThat(byNumber).as("script by number").hasSize(expected ? 1 : 0);
        assertThat(history).as("patient script history").hasSize(expected ? 1 : 0);
        if (expected) {
            for (var result : List.of(byNumber.getFirst(), history[0])) {
                assertThat(result.getDemographicNo()).isEqualTo(1001);
                assertThat(result.getDrugId()).isEqualTo(55);
                assertThat(result.getBrandName()).isEqualTo("Stored medication");
                assertThat(result.getDigitalSignatureId()).isEqualTo(91);
                assertThat(result.getProviderNo()).isEqualTo("script-prescriber");
            }
        }
        verify(dao).findDrugsAndPrescriptionsByScriptNumber(77, 1001);
        verify(dao).findDrugsAndPrescriptions(1001);
    }

    @Test
    void shouldKeepEachScriptLineOnceInHistoryAndReprint_whenLongTermStatusChangesTwice() {
        DrugDao dao = mock(DrugDao.class);
        registerMock(DrugDao.class, dao);
        var script = new Prescription();
        script.setDemographicId(1001);
        var original = medication(1, 1001, "First medication");
        var other = medication(2, 1001, "Second medication");
        var enabled = medication(3, 1001, "First medication");
        var replacement = medication(4, 1001, "First medication");
        for (Drug drug : List.of(original, other, enabled, replacement)) {
            drug.setScriptNo(77);
            drug.setSpecial("Take once daily");
        }
        enabled.setLongTerm(true);
        original.archive(Drug.ARCHIVED_REASON_LT_ENABLED, java.sql.Date.valueOf("2026-01-02"));
        assertThat(MedicationTimeline.isVoidedOrder(original)).isFalse();
        enabled.archive(Drug.ARCHIVED_REASON_LT_DISABLED, java.sql.Date.valueOf("2026-01-03"));
        other.archive(Drug.NO_LONGER_NECESSARY, java.sql.Date.valueOf("2026-01-04"));
        var pairs = List.of(new Object[]{replacement, script}, new Object[]{enabled, script},
                new Object[]{other, script}, new Object[]{original, script});
        when(dao.findDrugsAndPrescriptions(1001)).thenReturn(pairs);
        when(dao.findDrugsAndPrescriptionsByScriptNumber(77, 1001)).thenReturn(pairs);

        var data = new RxPrescriptionData();
        assertThat(data.getPrescriptionScriptsByPatient(1001))
                .extracting(RxPrescriptionData.Prescription::getDrugId).containsExactly(4, 2);
        assertThat(data.getPrescriptionsByScriptNo(77, 1001))
                .extracting(RxPrescriptionData.Prescription::getDrugId).containsExactly(4, 2);
    }

    @Test
    void shouldKeepReprintGroupsIntact_whenManualPositionsInterleaveScripts() {
        DrugDao dao = mock(DrugDao.class);
        registerMock(DrugDao.class, dao);
        var first = medication(4, 1001, "First line");
        var other = medication(3, 1001, "Other script");
        var last = medication(2, 1001, "Second line");
        first.setScriptNo(77);
        other.setScriptNo(88);
        last.setScriptNo(77);
        var script = new Prescription();
        script.setDatePrescribed(java.sql.Date.valueOf("2026-02-02"));
        first.setRxDate(java.sql.Date.valueOf("2026-03-01"));
        last.setRxDate(java.sql.Date.valueOf("2026-04-01"));
        script.setDemographicId(1001);
        var secondScript = new Prescription();
        secondScript.setDemographicId(1001);
        when(dao.findDrugsAndPrescriptions(1001)).thenReturn(List.of(
                new Object[]{first, script}, new Object[]{other, secondScript}, new Object[]{last, script}));

        var history = new RxPrescriptionData().getPrescriptionScriptsByPatient(1001);

        assertThat(history).extracting(RxPrescriptionData.Prescription::getDrugId).containsExactly(4, 2, 3);
        assertThat(history).extracting(RxPrescriptionData.Prescription::getScript_no).containsExactly("77", "77", "88");
        assertThat(history).extracting(RxPrescriptionData.Prescription::getScriptEnteredDate)
                .containsExactly(script.getDatePrescribed(), script.getDatePrescribed(), null);
    }

    @Test
    void shouldIncludeEachParentAndChildScriptOnce_whenReviewingFromTheMiddleChart() {
        var dao = mock(DrugDao.class);
        var merges = mock(DemographicMergeResolver.class);
        var security = mock(SecurityInfoManager.class);
        registerMock(DrugDao.class, dao);
        registerMock(DemographicMergeResolver.class, merges);
        registerMock(SecurityInfoManager.class, security);
        var caller = new LoggedInInfo();
        when(merges.getTail(1001)).thenReturn(new ArrayList<>(List.of("1002", "1003")));
        when(merges.findHead(1002)).thenReturn(1001);
        for (int chart : List.of(1001, 1003)) {
            when(merges.findHead(chart)).thenReturn(1001);
            when(security.hasPrivilege(caller, "_rx", "r", chart)).thenReturn(true);
            when(security.isAllowedAccessToPatientRecord(caller, chart)).thenReturn(true);
        }
        Object[] parent = scriptLine(1, 1001);
        Object[] local = scriptLine(2, 1002);
        Object[] child = scriptLine(3, 1003);
        // A joined script owned by a different chart must be excluded even within the group.
        Object[] inconsistent = {medication(4, 1001, "Incorrect owner"), child[1]};
        when(dao.findDrugsAndPrescriptions(1002)).thenReturn(List.of(local, child));
        when(dao.findDrugsAndPrescriptions(1001)).thenReturn(List.of(parent, local, inconsistent));

        var data = new RxPrescriptionData();
        assertThat(data.getPrescriptionScriptsByPatient(caller, 1002))
                .extracting(RxPrescriptionData.Prescription::getDrugId).containsExactly(2, 3, 1);
        verify(dao, never()).findDrugsAndPrescriptions(1003);

        // A join preloaded by the merged DAO still requires a current chart access check.
        when(security.isAllowedAccessToPatientRecord(caller, 1003)).thenReturn(false);
        assertThatThrownBy(() -> data.getPrescriptionScriptsByPatient(caller, 1002))
                .isInstanceOf(SecurityException.class);
    }

    private static Object[] scriptLine(int id, int owner) {
        var drug = medication(id, owner, "Medication " + id);
        drug.setScriptNo(id + 70);
        var script = new Prescription();
        script.setDemographicId(owner);
        return new Object[]{drug, script};
    }

    @Test
    void shouldIncludeAMergedChildScriptOnlyInTheConsolidatedChart_whenBothStoredOwnersAgree() {
        DrugDao dao = mock(DrugDao.class);
        DemographicDao demographics = mock(DemographicDao.class);
        registerMock(DrugDao.class, dao);
        registerMock(DemographicDao.class, demographics);
        when(demographics.getMergedDemographics(1001)).thenReturn(List.of(2002));
        Drug drug = new Drug();
        drug.setId(55);
        drug.setDemographicId(2002);
        Prescription childScript = new Prescription();
        childScript.setDemographicId(2002);
        childScript.setDigitalSignatureId(91);
        Prescription otherScript = new Prescription();
        otherScript.setDemographicId(1001);
        var pairs = List.of(new Object[]{drug, childScript}, new Object[]{drug, otherScript});
        when(dao.findDrugsAndPrescriptions(1001)).thenReturn(pairs);
        when(dao.findDrugsAndPrescriptionsByScriptNumber(77, 1001)).thenReturn(pairs);

        var data = new RxPrescriptionData();
        assertThat(data.getPrescriptionScriptsByPatient(1001)).singleElement().satisfies(record -> {
            assertThat(record.getDrugId()).isEqualTo(55);
            assertThat(record.getDigitalSignatureId()).isEqualTo(91);
        });
        assertThat(data.getPrescriptionsByScriptNo(77, 1001)).isEmpty();
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"profile", "active", "hide deleted", "unique", "export",
            "ATC", "regional", "script", "merged script"})
    void shouldVerifyInheritedUnitsFromTheOwningChart_whenReadingPatientMedications(String view) throws Exception {
        int owner = view.equals("merged script") ? 2002 : 1001;
        Drug imported = medication(1, owner, "Synthetic medication");
        imported.setCdsCurrentness("CURRENT");
        imported.archive(Drug.REPRESCRIBED, java.sql.Timestamp.valueOf("2026-01-02 09:00:00"));
        Drug archived = medication(2, owner, "Synthetic medication");
        archived.setCreateDate(imported.getArchivedDate());
        archived.archive(Drug.REPRESCRIBED, java.sql.Timestamp.valueOf("2026-01-03 09:00:00"));
        Drug current = medication(3, owner, "Synthetic medication");
        current.setCreateDate(archived.getArchivedDate());
        current.setLongTerm(true);
        Drug different = medication(4, owner, "Other product");
        different.setLongTerm(true);
        var selected = List.of(current, different);
        var chart = List.of(different, current, archived, imported);
        var dao = mock(DrugDao.class);
        registerMock(DrugDao.class, dao);
        when(dao.findByDemographicId(owner)).thenReturn(chart);
        when(dao.findByDemographicIdOrderByPosition(owner, false)).thenReturn(selected);
        when(dao.findByDemographicIdOrderByPositionForExport(owner, null)).thenReturn(chart);
        when(dao.findByDemographicIdAndAtc(owner, "A01AA01")).thenReturn(selected);
        when(dao.findByDemographicIdAndRegion(owner, "12345678")).thenReturn(selected);
        var script = new Prescription();
        script.setDemographicId(owner);
        var pairs = List.of(new Object[]{current, script}, new Object[]{different, script});
        when(dao.findDrugsAndPrescriptionsByScriptNumber(77, owner)).thenReturn(pairs);
        when(dao.findDrugsAndPrescriptions(1001)).thenReturn(pairs);
        var demographics = mock(DemographicDao.class);
        registerMock(DemographicDao.class, demographics);
        when(demographics.getMergedDemographics(1001)).thenReturn(List.of(2002));

        var receipts = mock(CdsImportPreparationDao.class);
        registerMock(CdsImportPreparationDao.class, receipts);
        var receipt = CdsMedicationReceiptFixture.receipt(imported, "mg", null, true, "mg");
        doAnswer(call -> {
            call.<Consumer<CdsImportPreparationDao.MedicationReceipt>>getArgument(2).accept(receipt);
            return null;
        }).when(receipts).forEachMedicationReceipt(eq(owner), eq(Set.of("drugs/1")), any());
        var config = mock(CdsImportConfigurationService.class);
        registerMock(CdsImportConfigurationService.class, config);
        when(config.nativeBaselineKeys()).thenReturn(CdsMedicationReceiptFixture.KEYS);
        var data = new RxPrescriptionData();
        var rows = switch (view) {
            case "profile" -> data.getPrescriptionsByPatient(owner);
            case "active" -> data.getActivePrescriptionsByPatient(owner);
            case "hide deleted" -> data.getPrescriptionsByPatientHideDeleted(owner);
            case "unique" -> data.getUniquePrescriptionsByPatient(owner);
            case "export" -> data.getPrescriptionsByPatientForExport(owner);
            case "ATC" -> data.getPrescriptionScriptsByPatientATC(owner, "A01AA01");
            case "regional" -> data.getPrescriptionScriptsByPatientRegionalIdentifier(owner, "12345678");
            case "script" -> data.getPrescriptionsByScriptNo(77, owner).toArray(RxPrescriptionData.Prescription[]::new);
            case "merged script" -> data.getPrescriptionScriptsByPatient(1001);
            default -> throw new AssertionError(view);
        };
        assertThat(Arrays.stream(rows).filter(row -> row.getDrugId() == 3)).singleElement().satisfies(row -> {
            assertThat(row.getRecordedQuantity()).isEqualTo("100 mL");
            assertThat(row.getUnit()).isEqualTo("mg");
            assertThat(row.getRecordedUnitName()).isNull();
        });
        assertThat(Arrays.stream(rows).filter(row -> row.getDrugId() == 4)).singleElement()
                .extracting(RxPrescriptionData.Prescription::getRecordedUnitName).isEqualTo("mg");
        if (view.equals("export")) {
            assertThat(Arrays.stream(rows).filter(row -> row.getDrugId() == 2)).singleElement()
                    .extracting(RxPrescriptionData.Prescription::getRecordedUnitName).isNull();
        }
        verify(dao, times(view.equals("export") ? 0 : 1)).findByDemographicId(owner);
        verify(receipts).forEachMedicationReceipt(eq(owner), eq(Set.of("drugs/1")), any());
    }

    private static Drug medication(int id, int owner, String name) {
        var drug = new Drug();
        drug.setId(id);
        drug.setPosition(id);
        drug.setDemographicId(owner);
        drug.setCustomName(name);
        drug.setQuantity("100 mL");
        drug.setUnit("mg");
        drug.setUnitName("mg");
        return drug;
    }

    @Test
    void shouldKeepTheRecordedDispensingFields_whenLookingUpMedicationByEitherProductCode() {
        DrugDao dao = mock(DrugDao.class);
        registerMock(DrugDao.class, dao);
        Drug drug = new Drug();
        drug.setId(55);
        drug.setDemographicId(1001);
        drug.setAtc("A01AA01");
        drug.setRegionalIdentifier("12345678");
        drug.setQuantity("1/2");
        drug.setUnitName("bottle");
        when(dao.findByDemographicIdAndAtc(1001, "A01AA01")).thenReturn(List.of(drug));
        when(dao.findByDemographicIdAndRegion(1001, "12345678")).thenReturn(List.of(drug));

        var data = new RxPrescriptionData();
        for (var matches : List.of(data.getPrescriptionScriptsByPatientATC(1001, "A01AA01"),
                data.getPrescriptionScriptsByPatientRegionalIdentifier(1001, "12345678"))) {
            assertThat(matches).singleElement().satisfies(record -> {
                assertThat(record.getDrugId()).isEqualTo(55);
                assertThat(record.getRecordedQuantity()).isEqualTo("1/2");
                assertThat(record.getRecordedUnitName()).isEqualTo("bottle");
            });
        }
    }

    @Test
    void shouldIncludeCurrentMedicationAndOmitArchivedRows_inTheActiveProfile() {
        DrugDao dao = mock(DrugDao.class);
        registerMock(DrugDao.class, dao);
        Drug current = new Drug();
        current.setId(55);
        current.setDemographicId(1001);
        current.setLongTerm(true);
        current.setSpecial("Take as recorded");
        Drug archived = new Drug();
        archived.setId(56);
        archived.setDemographicId(1001);
        archived.setArchived(true);
        when(dao.findByDemographicId(1001)).thenReturn(List.of(archived, current));

        var data = new RxPrescriptionData();
        for (var profile : List.of(data.getActivePrescriptionsByPatient(1001), data.getPrescriptionsByPatientHideDeleted(1001))) {
            assertThat(profile).singleElement().satisfies(record -> {
                assertThat(record.getDrugId()).isEqualTo(55);
                assertThat(record.getSpecial()).isEqualTo("Take as recorded");
            });
        }
    }
}
