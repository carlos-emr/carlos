/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.prescript.data;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.Prescription;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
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
            }
        }
        verify(dao).findDrugsAndPrescriptionsByScriptNumber(77, 1001);
        verify(dao).findDrugsAndPrescriptions(1001);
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
