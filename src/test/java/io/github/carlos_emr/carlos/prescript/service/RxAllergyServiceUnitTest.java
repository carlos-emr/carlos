/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.service;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("The changes of a patient's allergies")
@Tag("unit")
@Tag("rx")
class RxAllergyServiceUnitTest extends CarlosUnitTestBase {

    private static final int PATIENT = 4242;
    private static final int OTHER_PATIENT = 9999;
    private static final int ALLERGY = 501;

    private final AllergyDao allergyDao = mock(AllergyDao.class);
    private final PartialDateDao partialDateDao = mock(PartialDateDao.class);
    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final RxAllergyService allergies = new RxAllergyService(allergyDao, partialDateDao);
    private RxPatientData.Patient patient;

    @BeforeEach
    void setUp() {
        registerMock(AllergyDao.class, allergyDao);
        registerMock(PlatformTransactionManager.class, transactions);
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        DemographicMergeResolver merges = mock(DemographicMergeResolver.class);
        when(merges.findHead(PATIENT)).thenReturn(PATIENT);
        registerMock(DemographicMergeResolver.class, merges);
        Demographic demographic = new Demographic();
        demographic.setDemographicNo(PATIENT);
        DemographicDao charts = mock(DemographicDao.class);
        when(charts.findForUpdate(PATIENT)).thenReturn(demographic);
        registerMock(DemographicDao.class, charts);
        patient = new RxPatientData.Patient(demographic);
    }

    private Allergy stored(int demographicNo) {
        Allergy allergy = new Allergy();
        allergy.setId(ALLERGY);
        allergy.setDemographicNo(demographicNo);
        allergy.setDescription("PENICILLIN");
        when(allergyDao.find(ALLERGY)).thenReturn(allergy);
        return allergy;
    }

    private static Allergy entered() {
        Allergy allergy = new Allergy();
        allergy.setTypeCode(14);
        allergy.setDescription("LATEX");
        return allergy;
    }

    @Test
    void shouldReturnTheStartDateAsItWasTyped_forAnAllergyOfThePatient() {
        Allergy allergy = stored(PATIENT);
        PartialDate year = new PartialDate();
        year.setFormat(PartialDate.YEARONLY);
        when(partialDateDao.getPartialDate(PartialDate.ALLERGIES, ALLERGY, PartialDate.ALLERGIES_STARTDATE))
                .thenReturn(year);

        assertThat(allergies.getAllergy(PATIENT, ALLERGY)).isSameAs(allergy);

        assertThat(allergy.getStartDateFormat()).isEqualTo(PartialDate.YEARONLY);
    }

    @Test
    void shouldReturnNull_forTheAllergyOfAnotherPatient() {
        stored(OTHER_PATIENT);

        assertThat(allergies.getAllergy(PATIENT, ALLERGY)).isNull();

        verifyNoInteractions(partialDateDao);
    }

    @Test
    void shouldReturnNull_forAnAllergyThatDoesNotExist() {
        assertThat(allergies.getAllergy(PATIENT, ALLERGY)).isNull();
    }

    @Test
    void shouldArchiveTheAllergy_whenItIsInactivated() {
        stored(PATIENT);
        when(allergyDao.archiveIfActive(ALLERGY, PATIENT)).thenReturn(1);

        assertThat(allergies.inactivateAllergy(PATIENT, ALLERGY)).isTrue();

        // Never the whole row: it may hold what another user has replaced since it was read.
        verify(allergyDao).archiveIfActive(ALLERGY, PATIENT);
        verify(allergyDao, never()).merge(any());
    }

    @Test
    void shouldPutTheAllergyBackOnTheList_whenItIsReactivated() {
        Allergy allergy = stored(PATIENT);
        allergy.setArchived(true);

        when(allergyDao.activateIfArchived(ALLERGY, PATIENT)).thenReturn(1);

        assertThat(allergies.reactivateAllergy(user, patient, allergy)).isTrue();

        verify(allergyDao).activateIfArchived(ALLERGY, PATIENT);
        verify(allergyDao, never()).merge(any());
    }

    @Test
    void shouldSucceed_whenTheAllergyHasTheWantedStatusAlready() {
        Allergy allergy = stored(PATIENT);

        assertThat(allergies.inactivateAllergy(PATIENT, ALLERGY)).isTrue();
        assertThat(allergies.reactivateAllergy(user, patient, allergy)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldChangeNothing_whenTheAllergyIsAnotherPatients(boolean inactivate) {
        Allergy allergy = stored(OTHER_PATIENT);

        assertThat(inactivate ? allergies.inactivateAllergy(PATIENT, ALLERGY)
                : allergies.reactivateAllergy(user, patient, allergy)).isFalse();

        verify(allergyDao, never()).archiveIfActive(any(), any());
        verify(allergyDao, never()).activateIfArchived(any(), any());
    }

    @Test
    void shouldStoreANewAllergyWithItsStartDate_inOneTransaction() {
        Allergy allergy = entered();
        allergy.setStartDateFormat(PartialDate.YEARMONTH);
        doAnswer(call -> {
            call.<Allergy>getArgument(0).setId(502);
            return null;
        }).when(allergyDao).persist(allergy);

        assertThat(allergies.addAllergy(user, patient, allergy)).isTrue();

        assertThat(allergy.getDemographicNo()).isEqualTo(PATIENT);
        assertThat(allergy.getEntryDate()).isToday();
        InOrder order = inOrder(transactions, allergyDao, partialDateDao);
        order.verify(transactions).getTransaction(any());
        order.verify(allergyDao).persist(allergy);
        order.verify(partialDateDao).setPartialDate(PartialDate.ALLERGIES, 502, PartialDate.ALLERGIES_STARTDATE,
                PartialDate.YEARMONTH);
        order.verify(transactions).commit(any());
    }

    @Test
    void shouldTakeTheAllergyBack_whenItsStartDateCannotBeStored() {
        doThrow(new DataAccessResourceFailureException("FAKE outage")).when(partialDateDao)
                .setPartialDate(anyInt(), any(Integer.class), anyInt(), any(String.class));
        Allergy allergy = entered();
        allergy.setId(502);
        allergy.setStartDateFormat(PartialDate.YEARONLY);

        assertThatThrownBy(() -> allergies.addAllergy(user, patient, allergy))
                .isInstanceOf(DataAccessResourceFailureException.class);

        verify(transactions).rollback(any());
        verify(transactions, never()).commit(any());
    }

    @Test
    void shouldStoreNothing_whenNkdaIsOnTheList() {
        Allergy nkda = new Allergy();
        nkda.setId(1);
        nkda.setDemographicNo(PATIENT);
        nkda.setTypeCode(0);
        nkda.setDescription("No Known Drug Allergies");
        when(allergyDao.findActiveAllergies(PATIENT)).thenReturn(List.of(nkda));

        assertThat(allergies.addAllergy(user, patient, entered())).isFalse();

        verify(allergyDao, never()).persist(any());
    }

    @Test
    void shouldArchiveTheOriginalBeforeItsNewVersionIsStored_inOneTransaction() {
        when(allergyDao.archiveIfActive(ALLERGY, PATIENT)).thenReturn(1);
        Allergy amended = entered();

        assertThat(allergies.amendAllergy(user, patient, amended, ALLERGY)).isTrue();

        assertThat(amended.getDemographicNo()).isEqualTo(PATIENT);
        InOrder order = inOrder(transactions, allergyDao);
        order.verify(transactions).getTransaction(any());
        order.verify(allergyDao).archiveIfActive(ALLERGY, PATIENT);
        order.verify(allergyDao).persist(amended);
        order.verify(transactions).commit(any());
    }

    @Test
    void shouldStoreNoNewVersion_whenTheOriginalIsNoLongerActive() {
        when(allergyDao.archiveIfActive(ALLERGY, PATIENT)).thenReturn(0);

        assertThat(allergies.amendAllergy(user, patient, entered(), ALLERGY)).isFalse();

        verify(allergyDao, never()).persist(any());
        verifyNoInteractions(partialDateDao);
    }
}
