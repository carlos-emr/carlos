/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.appointment.gate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.mockito.Mockito.mock;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.appointment.service.AppointmentCardSaveService;
import io.github.carlos_emr.carlos.appointment.web.AddAppointmentViewModelAssembler;

@Tag("unit")
@Tag("appointment")
@Tag("security")
@DisplayName("The forms for a new appointment")
class ViewAppointmentWriteControllerUnitTest {

    @ParameterizedTest
    @ValueSource(strings = {"showForm", "addWithCard", "copy"})
    void shouldNeedTheRightToWriteAppointments_forEveryPage(String handler) {
        DeclaredRights.assertNeeds(
                new ViewAppointmentWriteController(
                        mock(AddAppointmentViewModelAssembler.class),
                        mock(AppointmentCardSaveService.class)),
                handler, "w", "_appointment");
    }
}
