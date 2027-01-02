/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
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

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxDrugData;
import io.github.carlos_emr.carlos.prescript.service.RxAllergyWarningService.AllergyCheck;
import io.github.carlos_emr.carlos.prescript.service.RxAllergyWarningService.AllergyWarning;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("The comparison of a drug with the allergies of the patient")
@Tag("unit")
@Tag("rx")
class RxAllergyWarningServiceUnitTest extends CarlosUnitTestBase {

    private static final int PATIENT = 2;
    private static final String MILD = "1";
    private static final String SEVERE = "3";
    private static final String NO_REACTION = "5";

    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final AllergyDao allergyDao = mock(AllergyDao.class);
    private final SystemPreferencesDao preferences = mock(SystemPreferencesDao.class);
    private final DemographicMergeResolver merges = mock(DemographicMergeResolver.class);
    private final RxAllergyWarningService warnings = new RxAllergyWarningService(preferences);

    @BeforeEach
    void setUp() {
        when(rights.hasPrivilege(any(), anyString(), anyString(), anyInt())).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);
        registerMock(SecurityInfoManager.class, rights);
        registerMock(AllergyDao.class, allergyDao);
        when(merges.findHead(PATIENT)).thenReturn(PATIENT);
        when(merges.getTail(PATIENT)).thenReturn(new ArrayList<>());
        registerMock(DemographicMergeResolver.class, merges);
        Demographic demographic = new Demographic();
        demographic.setDemographicNo(PATIENT);
        DemographicManager patients = mock(DemographicManager.class);
        when(patients.getDemographic(user, Integer.valueOf(PATIENT))).thenReturn(demographic);
        registerMock(DemographicManager.class, patients);
    }

    private static Allergy allergy(int chart, String name, String severity) {
        Allergy allergy = new Allergy();
        allergy.setId(name.hashCode());
        allergy.setDemographicNo(chart);
        allergy.setDescription(name);
        allergy.setReaction("Hives");
        allergy.setSeverityOfReaction(severity);
        return allergy;
    }

    private void onChart(Allergy... allergies) {
        when(allergyDao.findActiveAllergies(PATIENT)).thenReturn(List.of(allergies));
    }

    /** DrugRef finds these matches and cannot compare the drug with the unresolved allergies. */
    private AllergyCheck check(List<Allergy> matches, Allergy... unresolved) {
        try (var _ = mockConstruction(RxDrugData.class, (drugRef, _) ->
                when(drugRef.getAllergyWarnings(eq("J01FA09"), any(), anyList(), eq("00012345"))).thenAnswer(call -> {
                    call.<List<Allergy>>getArgument(2).addAll(List.of(unresolved));
                    return matches.toArray(Allergy[]::new);
                }))) {
            return warnings.check(user, PATIENT, "J01FA09", "00012345");
        }
    }

    private AllergyCheck checkWhileDrugRefFails() {
        try (var _ = mockConstruction(RxDrugData.class, (drugRef, _) ->
                when(drugRef.getAllergyWarnings(any(), any(), anyList(), any()))
                        .thenThrow(new IllegalStateException("reference unavailable")))) {
            return warnings.check(user, PATIENT, "J01FA09", "00012345");
        }
    }

    @Test
    void shouldNameTheMatches_besideTheAllergiesThatCouldNotBeCompared() {
        Allergy penicillins = allergy(PATIENT, "PENICILLINS", SEVERE);
        Allergy macrolides = allergy(PATIENT, "MACROLIDES", MILD);
        onChart(penicillins, macrolides);

        AllergyCheck check = check(List.of(penicillins), macrolides);

        assertThat(check.results()).containsExactly(new AllergyWarning("PENICILLINS", "Hives", "Severe"));
        assertThat(check.unchecked()).containsExactly(new AllergyWarning("MACROLIDES", "Hives", "Mild"));
        assertThat(check.checkComplete()).isFalse();
        assertThat(check.checkFailed()).isFalse();
    }

    @Test
    void shouldShowTheMostSevereMatchAndCountTheOthers_whenTheClinicWantsOnlyOne() {
        when(preferences.isReadBooleanPreference(SystemPreferences.RX_PREFERENCE_KEYS.rx_show_highest_allergy_warning))
                .thenReturn(true);
        List<Allergy> matches = List.of(allergy(PATIENT, "mild", MILD), allergy(PATIENT, "severe", SEVERE),
                allergy(PATIENT, "none", NO_REACTION));
        onChart(matches.toArray(Allergy[]::new));

        AllergyCheck check = check(matches, allergy(PATIENT, "unresolved", null));

        assertThat(check.results()).extracting(AllergyWarning::description).containsExactly("severe");
        assertThat(check.additionalMatches()).isEqualTo(2);
        assertThat(check.unchecked()).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldReportACompleteCheckWithoutAMatch_whenEveryAllergyWasCompared(boolean onlyOne) {
        when(preferences.isReadBooleanPreference(any())).thenReturn(onlyOne);
        onChart(allergy(PATIENT, "unrelated", MILD));

        assertThat(check(List.of())).isEqualTo(new AllergyCheck(List.of(), 0, List.of(), true, false, false));
    }

    /** Only this word switches it off: a slip in the settings must not silence the warnings. */
    @ParameterizedTest
    @ValueSource(strings = {"true", "false", "no", "TRUE", "typo"})
    void shouldCompareNothing_onlyWhenTheClinicSwitchedTheWarningsOff(String setting) {
        Allergy penicillins = allergy(PATIENT, "PENICILLINS", SEVERE);
        onChart(penicillins);
        CarlosProperties settings = mock(CarlosProperties.class);
        when(settings.getProperty("rx.disable_allergy_warnings", "false")).thenReturn(setting);
        AllergyCheck check;
        try (MockedStatic<CarlosProperties> properties = mockStatic(CarlosProperties.class)) {
            properties.when(CarlosProperties::getInstance).thenReturn(settings);
            check = check(List.of(penicillins));
        }

        boolean off = "true".equals(setting);
        assertThat(check.disabled()).isEqualTo(off);
        assertThat(check.results()).hasSize(off ? 0 : 1);
        assertThat(check.checkComplete()).isEqualTo(!off);
    }

    @Test
    void shouldLeaveTheKnownDrugAllergiesToThePrescriber_whenTheComparisonFails() {
        Allergy nkda = allergy(PATIENT, "No Known Drug Allergies", null);
        nkda.setTypeCode(0);
        Allergy pollen = allergy(PATIENT, "POLLEN", MILD);
        pollen.setNonDrug(true);
        pollen.setTypeCode(0);
        onChart(nkda, pollen, allergy(PATIENT, "CUSTOM", SEVERE));

        AllergyCheck check = checkWhileDrugRefFails();

        assertThat(check.checkFailed()).isTrue();
        assertThat(check.checkComplete()).isFalse();
        assertThat(check.results()).isEmpty();
        assertThat(check.unchecked()).extracting(AllergyWarning::description).containsExactly("CUSTOM");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldLeaveTheKnownAllergiesToThePrescriber_whenALinkedChartIsDeniedOrMoved(boolean denied) {
        onChart(allergy(PATIENT, "PENICILLINS", SEVERE));
        if (denied) {
            when(merges.getTail(PATIENT)).thenReturn(new ArrayList<>(List.of("3")));
            when(merges.findHead(3)).thenReturn(PATIENT);
            when(rights.hasPrivilege(user, "_allergy", "r", 3)).thenReturn(false);
        } else {
            when(merges.findHead(PATIENT)).thenReturn(PATIENT, 3);
        }

        assertThat(check(List.of())).isEqualTo(new AllergyCheck(List.of(), 0,
                List.of(new AllergyWarning("PENICILLINS", "Hives", "Severe")), false, true, false));

        verify(allergyDao, never()).findActiveAllergies(3);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldNameTheAllergiesOfOneLinkedChart_whenAnotherIsDenied(boolean deniedFirst) {
        when(merges.getTail(PATIENT)).thenReturn(new ArrayList<>(deniedFirst ? List.of("4", "3") : List.of("3", "4")));
        when(merges.findHead(3)).thenReturn(PATIENT);
        when(merges.findHead(4)).thenReturn(PATIENT);
        when(rights.hasPrivilege(user, "_allergy", "r", 4)).thenReturn(false);
        when(allergyDao.findActiveAllergies(3)).thenReturn(List.of(allergy(3, "PENICILLINS", SEVERE)));

        AllergyCheck check = check(List.of());

        assertThat(check.checkFailed()).isTrue();
        assertThat(check.unchecked()).containsExactly(new AllergyWarning("PENICILLINS", "Hives", "Severe"));
        verify(allergyDao, never()).findActiveAllergies(4);
    }
}
