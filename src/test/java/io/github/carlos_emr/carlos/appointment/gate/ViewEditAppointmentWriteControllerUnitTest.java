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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.appointment.gate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.appointment.web.EditAppointmentViewModelAssembler;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("appointment")
@Tag("security")
@DisplayName("The form that changes an appointment")
class ViewEditAppointmentWriteControllerUnitTest {

    private final OscarAppointmentDao appointments = mock(OscarAppointmentDao.class);
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final EditAppointmentViewModelAssembler editAssembler = mock(EditAppointmentViewModelAssembler.class);
    private final ViewEditAppointmentWriteController controller =
            new ViewEditAppointmentWriteController(appointments, rights, editAssembler);
    private final LoggedInInfo user = new LoggedInInfo();
    private final Appointment appointment = new Appointment();
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final ExtendedModelMap model = new ExtendedModelMap();

    @BeforeEach
    void setUp() {
        appointment.setDemographicNo(42);
        when(appointments.find(11)).thenReturn(appointment);
        when(rights.hasPrivilege(user, "_appointment", "w", "42")).thenReturn(true);
    }

    private String open(String appointmentNo) throws Exception {
        return open(appointmentNo, null);
    }

    private String open(String appointmentNo, String patientNo) throws Exception {
        return controller.show(appointmentNo, patientNo, user, request, response, model);
    }

    @Test
    void shouldNeedTheRightToWriteAppointments_forTheForm() {
        DeclaredRights.assertNeeds(controller, "show", "w", "_appointment");
    }

    @Test
    void shouldOpenTheForm_forAnAppointmentWithoutAPatient() throws Exception {
        appointment.setDemographicNo(0);

        assertThat(open("11")).isEqualTo("appointment/editappointment");
    }

    @Test
    void shouldOpenTheForm_whenTheUserMayWriteForThePatient() throws Exception {
        when(rights.isAllowedAccessToPatientRecord(user, 42)).thenReturn(true);

        assertThat(open("11")).isEqualTo("appointment/editappointment");
    }

    /** A right can be taken away for one patient; the declared right does not show that. */
    @Test
    void shouldRefuse_whenTheUserMayNotWriteForThisPatient() throws Exception {
        when(rights.hasPrivilege(user, "_appointment", "w", "42")).thenReturn(false);
        when(rights.isAllowedAccessToPatientRecord(user, 42)).thenReturn(true);

        assertThat(open("11")).isNull();

        assertThat(response.getStatus()).isEqualTo(403);
    }

    @Test
    void shouldRefuse_whenTheRecordOfThePatientIsLocked() throws Exception {
        when(rights.isAllowedAccessToPatientRecord(user, 42)).thenReturn(false);

        assertThat(open("11")).isNull();

        assertThat(response.getStatus()).isEqualTo(403);
    }

    /** The page parses the same text again: a number with spaces around it would fail there. */
    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "abc", " 11 ", "+11", "0", "-11", "99999999999"})
    void shouldAnswerBadRequest_whenThePageCouldNotReadTheNumber(String appointmentNo) throws Exception {
        assertThat(open(appointmentNo)).isNull();

        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(appointments);
    }

    @Test
    void shouldAnswerNotFoundWithoutTheNumber_whenNoAppointmentHasIt() throws Exception {
        assertThat(open("999999")).isNull();

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getErrorMessage()).doesNotContain("999999");
    }

    /** The pages that find a patient open the form with that patient, for whom the right of the role holds as well. */
    @ParameterizedTest
    @ValueSource(strings = {"", "0", "42", "042", "43"})
    void shouldOpenTheForm_withThePatientOfTheRequest(String patientNo) throws Exception {
        when(rights.isAllowedAccessToPatientRecord(user, 42)).thenReturn(true);

        assertThat(open("11", patientNo)).isEqualTo("appointment/editappointment");
    }

    @ParameterizedTest
    @ValueSource(strings = {" ", " 43", "+43", "-43", "43a", "99999999999"})
    void shouldAnswerBadRequest_whenThePatientIsNoPlainNumber(String patientNo) {
        assertThatExceptionOfType(ResponseStatusException.class).isThrownBy(() -> open("11", patientNo))
                .satisfies(refused -> assertThat(refused.getStatusCode().value()).isEqualTo(400));
    }
}
