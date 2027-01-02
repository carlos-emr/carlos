/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic.gate;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

@Tag("unit")
class DemographicReportGateUnitTest extends CarlosUnitTestBase {
    @Test
    void shouldRequireBothReadPrivileges_whenOpeningSearchResults() throws Exception {
        var security = createAndRegisterMock(SecurityInfoManager.class);
        var login = new LoggedInInfo();
        var request = new MockHttpServletRequest();
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
        try (var servlet = mockStatic(ServletActionContext.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            var action = new ViewDemographicSearch2ReportResults2Action();
            assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
            when(security.hasPrivilege(login, "_search", "r", null)).thenReturn(true);
            assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
            when(security.hasPrivilege(login, "_demographic", "r", null)).thenReturn(true);
            assertThat(action.execute()).isEqualTo("success");
        }
    }

    @Test
    void shouldRequirePostAndAnOpenChart_whenEditingCohortMembership() throws Exception {
        var security = createAndRegisterMock(SecurityInfoManager.class);
        var login = new LoggedInInfo();
        var request = new MockHttpServletRequest("GET", "/demographic/cohort");
        var response = new MockHttpServletResponse();
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
        request.setParameter("setName", "follow-up");
        request.setParameter("demographic_no", "42");
        try (var servlet = mockStatic(ServletActionContext.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(response);
            var action = new ViewDemographicCohort2Action();
            assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
            when(security.hasPrivilege(login, "_demographic", "w", null)).thenReturn(true);
            assertThat(action.execute()).isEqualTo("none");
            assertThat(response.getStatus()).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
            request.setMethod("POST");
            when(security.hasPrivilege(login, "_demographic", "w", "42")).thenReturn(true);
            assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
            when(security.isAllowedAccessToPatientRecord(login, 42)).thenReturn(true);
            assertThat(action.execute()).isEqualTo("success");
        }
    }
}
