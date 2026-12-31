/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.appointment.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Date;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/** The stale-form comparison the group page runs under its own transaction, and the refusal it answers with. */
@Tag("unit")
@Tag("appointment")
@DisplayName("AppointmentEditConflict")
class AppointmentEditConflictUnitTest extends CarlosUnitTestBase {

    private MockHttpServletRequest request;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest();
        request.setMethod("POST");
    }

    @Test
    void shouldNameNoVersion_whenTheFormCarriesABlankOne() {
        request.setParameter(AppointmentEditConflict.PARAMETER, " ");

        assertThat(AppointmentEditConflict.submittedVersion(request)).isNull();
    }

    @Test
    void shouldAnswerConflictWithoutEchoingTheForm_whenRefusing() {
        request.setParameter("appointment_no", "61");
        request.setParameter("provider_no", "999998");
        request.setParameter("reason", "<script>stale</script>");
        MockHttpServletResponse response = new MockHttpServletResponse();

        String result = AppointmentEditConflict.refuse(request, response);

        assertThat(result).isEqualTo(AppointmentEditConflict.RESULT);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(request.getAttribute("appointmentConflictNo")).isEqualTo("61");
        assertThat(request.getAttribute("appointmentConflictProviderNo")).isEqualTo("999998");
    }

    @Test
    void shouldDropMalformedIdentifiers_whenRefusing() {
        request.setParameter("appointment_no", "61 OR 1=1");
        request.setParameter("provider_no", "\"><script>");

        AppointmentEditConflict.refuse(request, new MockHttpServletResponse());

        assertThat(request.getAttribute("appointmentConflictNo")).isNull();
        assertThat(request.getAttribute("appointmentConflictProviderNo")).isNull();
    }
}
