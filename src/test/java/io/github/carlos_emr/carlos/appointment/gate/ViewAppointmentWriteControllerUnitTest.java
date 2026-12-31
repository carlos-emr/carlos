/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.appointment.gate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;

@Tag("unit")
@Tag("appointment")
@Tag("security")
@DisplayName("The forms for a new appointment")
class ViewAppointmentWriteControllerUnitTest {

    @ParameterizedTest
    @ValueSource(strings = {"showForm", "addWithCard", "copy"})
    void shouldNeedTheRightToWriteAppointments_forEveryPage(String handler) {
        DeclaredRights.assertNeeds(new ViewAppointmentWriteController(), handler, "w", "_appointment");
    }
}
