/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 */
package io.github.carlos_emr.carlos.appt.status.web;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.appt.status.service.AppointmentStatusMgr;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@DisplayName("AppointmentStatusController form binding")
@Tag("integration")
@Tag("appointment")
class AppointmentStatusControllerBindingIntegrationTest extends CarlosWebTestBase {

    private final AppointmentStatusMgr statuses = mock(AppointmentStatusMgr.class);
    private MockHttpServletRequest request;

    @Test
    void shouldBindRawRequestValues_throughThePageServlet() throws Exception {
        MockHttpServletResponse response = post(Map.of(
                "id", "13",
                "active", "0",
                "apptDesc", "d".repeat(30),
                "apptColor", "#ABCDEF",
                "replaceLegacyColor", "true"));

        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/appointment/appointmentstatussetting.jsp");
        verify(statuses).getAllStatus();
        AppointmentStatusForm form = (AppointmentStatusForm) request.getAttribute("appointmentStatusForm");
        assertThat(form.getId()).isEqualTo(13);
        assertThat(form.getActive()).isZero();
        assertThat(form.getApptDesc()).hasSize(30);
        assertThat(form.getApptColor()).isEqualTo("#ABCDEF");
        assertThat(form.isReplaceLegacyColor()).isTrue();
    }

    @Test
    void shouldRefuseRawValues_whenTheyAreNotNumbers() throws Exception {
        MockHttpServletResponse response = post(Map.of("id", "not-a-number", "active", "false"));

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getForwardedUrl()).isNull();
        verifyNoInteractions(statuses);
    }

    /** Asks for the list of statuses, which changes none of the bound fields. */
    private MockHttpServletResponse post(Map<String, String> parameters) throws Exception {
        try (PageServletFixture pages = PageServletFixture.with(AppointmentStatusController.class,
                () -> new AppointmentStatusController(mockSecurityInfoManager, statuses))) {
            request = pages.request("POST", "/appointment/apptStatusSetting");
            request.setSession(mockSession);
            parameters.forEach(request::setParameter);
            return pages.send(request);
        }
    }
}
