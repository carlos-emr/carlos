/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.PMmodule.service;

import io.github.carlos_emr.carlos.commn.dao.AdmissionDao;
import io.github.carlos_emr.carlos.commn.model.Admission;
import io.github.carlos_emr.carlos.commn.model.JointAdmission;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Tests the admission lookups retained after retirement of the program write workflows. */
class AdmissionManagerImplUnitTest extends CarlosUnitTestBase {

    private static final int PROGRAM_ID = 5;
    private static final int CLIENT_ID = 42;

    private AdmissionDao admissionDao;
    private AdmissionManagerImpl manager;

    @BeforeEach
    void wireTheManager() {
        admissionDao = mock(AdmissionDao.class);
        manager = new AdmissionManagerImpl();
        manager.setAdmissionDao(admissionDao);
    }

    @DisplayName("should look an admission up by program and client numbers given as text, and refuse text that is no number")
    @Test
    void shouldLookTheAdmissionUp_whenTheProgramIsGivenAsText() {
        Admission admission = new Admission();
        when(admissionDao.getCurrentAdmission(PROGRAM_ID, CLIENT_ID)).thenReturn(admission);
        when(admissionDao.getAdmission(PROGRAM_ID, CLIENT_ID)).thenReturn(admission);

        assertThat(manager.getCurrentAdmission("5", CLIENT_ID)).isSameAs(admission);
        assertThat(manager.getAdmission("5", CLIENT_ID)).isSameAs(admission);
        assertThatThrownBy(() -> manager.getCurrentAdmission("five", CLIENT_ID)).isInstanceOf(NumberFormatException.class);
        assertThatThrownBy(() -> manager.getCurrentAdmission(" 5", CLIENT_ID)).isInstanceOf(NumberFormatException.class);
        assertThatThrownBy(() -> manager.getAdmission("five", CLIENT_ID)).isInstanceOf(NumberFormatException.class);
        assertThatThrownBy(() -> manager.getAdmission(" 5", CLIENT_ID)).isInstanceOf(NumberFormatException.class);
    }

    @DisplayName("should look an admission up by its id, as a Long or an Integer")
    @Test
    void shouldLookTheAdmissionUpById_whenTheIdIsALongOrAnInteger() {
        Admission admission = new Admission();
        when(admissionDao.getAdmission(12)).thenReturn(admission);

        assertThat(manager.getAdmission(12L)).isSameAs(admission);
        assertThat(manager.getAdmission(Integer.valueOf(12))).isSameAs(admission);
    }

    @DisplayName("should say a client was in a program only when an admission is found")
    @Test
    void shouldSayWasInProgram_whenAnAdmissionIsFound() {
        when(admissionDao.getAdmission(PROGRAM_ID, CLIENT_ID)).thenReturn(new Admission());

        assertThat(manager.wasInProgram(PROGRAM_ID, CLIENT_ID)).isTrue();
        assertThat(manager.wasInProgram(PROGRAM_ID, 43)).isFalse();
    }

    @DisplayName("should list the one temporary admission as a one-element list, and null when there is none")
    @Test
    void shouldListTheTemporaryAdmission_whenThereIsOne() {
        Admission admission = new Admission();
        // An entity without an id is never equal to anything, itself included, so give it one.
        admission.setId(5L);
        when(admissionDao.getTemporaryAdmission(CLIENT_ID)).thenReturn(admission);

        assertThat(manager.getCurrentTemporaryProgramAdmission(CLIENT_ID)).containsExactly(admission);
        assertThat(manager.getCurrentTemporaryProgramAdmission(43)).isNull();
    }

    @DisplayName("should log each admission read for a program and a day, by its id, and return the list as it is")
    @Test
    void shouldLogEachAdmission_whenAProgramAndDayAreRead() {
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        Admission first = new Admission();
        first.setId(7L);
        Admission second = new Admission();
        second.setId(8L);
        Date day = new Date();
        List<Admission> fromDao = List.of(first, second);
        when(admissionDao.findAdmissionsByProgramAndDate(PROGRAM_ID, day, 10, 20)).thenReturn(fromDao);

        assertThat(manager.findAdmissionsByProgramAndDate(loggedInInfo, PROGRAM_ID, day, 10, 20)).isSameAs(fromDao);

        logActionMock.verify(() -> LogAction.addLogSynchronous(loggedInInfo, "AdmissionManager.findAdmissionsByProgramAndDate", "admission id=7"));
        logActionMock.verify(() -> LogAction.addLogSynchronous(loggedInInfo, "AdmissionManager.findAdmissionsByProgramAndDate", "admission id=8"));
    }

    @DisplayName("should say no dependent is in a different program from the head, whatever the list, because the check is a constant")
    @Test
    void shouldSayNoDependentIsElsewhere_forAnyList() {
        assertThat(manager.isDependentInDifferentProgramFromHead(CLIENT_ID, List.of(new JointAdmission()))).isFalse();
        assertThat(manager.isDependentInDifferentProgramFromHead(CLIENT_ID, List.of())).isFalse();
        assertThat(manager.isDependentInDifferentProgramFromHead(CLIENT_ID, null)).isFalse();
    }
}
