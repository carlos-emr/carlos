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
package io.github.carlos_emr.carlos.integration.patientportal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.integration.patientportal.booking.PortalSelfBookingAvailabilityService;
import io.github.carlos_emr.carlos.integration.patientportal.booking.PortalSelfBookingAvailabilityService.AvailableTime;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

@Tag("unit")
@Tag("patient-portal")
class PortalSelfBookingAvailability2ActionUnitTest {
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final PortalSelfBookingAvailabilityService availability = mock(PortalSelfBookingAvailabilityService.class);
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final ObjectMapper json = new ObjectMapper();

    @BeforeEach
    void setUp() {
        request.setMethod("POST");
        request.setParameter("providerNo", "101");
        request.setParameter("appointmentType", "follow_up");
    }

    @Test
    void shouldExposeOnlyTimesAndDurations_withoutCaching() throws Exception {
        grant(true, true);
        when(availability.preview("101", "follow_up")).thenReturn(Optional.of(List.of(
                new AvailableTime(OffsetDateTime.parse("2026-10-19T13:45:00-04:00"), 15))));

        execute(user);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getHeader("Cache-Control")).contains("no-store");
        assertThat(json.readTree(response.getContentAsString())).isEqualTo(json.readTree("""
                {"ok":true,"times":[{"startsAt":"2026-10-19T13:45-04:00","durationMinutes":15}]}
                """));
    }

    @Test
    void shouldReportUnavailable_withoutDisclosingWhy() throws Exception {
        grant(true, true);
        when(availability.preview("101", "follow_up")).thenReturn(Optional.empty());

        execute(user);

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(json.readTree(response.getContentAsString()).path("reason").asText())
                .isEqualTo("self_booking_unavailable");
    }

    @ParameterizedTest
    @CsvSource({"false,true", "true,false"})
    void shouldRejectTheRequest_whenAnyRequiredPrivilegeIsMissing(boolean admin, boolean schedule) throws Exception {
        grant(admin, schedule);
        execute(user);
        assertThat(response.getStatus()).isEqualTo(403);
        verifyNoInteractions(availability);
    }

    @Test
    void shouldSkipPrivilegeChecks_whenTheSessionIsMissing() throws Exception {
        execute(null);
        assertThat(response.getStatus()).isEqualTo(403);
        verifyNoInteractions(security, availability);
    }

    @Test
    void shouldSkipPrivilegeChecks_forOtherMethods() throws Exception {
        request.setMethod("GET");
        execute(user);
        assertThat(response.getStatus()).isEqualTo(405);
        verifyNoInteractions(security, availability);
    }

    @Test
    void shouldRejectInvalidInput_whenTheAppointmentTypeIsMalformed() throws Exception {
        grant(true, true);
        request.setParameter("appointmentType", "not a code");
        execute(user);
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(availability);
    }

    private void grant(boolean admin, boolean schedule) {
        when(security.hasPrivilege(user, "_admin", SecurityInfoManager.WRITE, null)).thenReturn(admin);
        when(security.hasPrivilege(user, "_appointment", SecurityInfoManager.READ, null)).thenReturn(schedule);
    }

    private void execute(LoggedInInfo session) throws Exception {
        try (var servlet = mockStatic(ServletActionContext.class); var login = mockStatic(LoggedInInfo.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(response);
            login.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(session);
            new PortalSelfBookingAvailability2Action(security, availability).execute();
        }
    }
}
