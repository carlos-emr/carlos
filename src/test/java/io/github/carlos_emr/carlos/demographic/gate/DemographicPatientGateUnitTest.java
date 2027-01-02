/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.demographic.gate;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

@Tag("unit")
class DemographicPatientGateUnitTest extends CarlosUnitTestBase {
    @ParameterizedTest
    @CsvSource({"ViewDisplayFirstNationsModule2Action,r", "ViewManageFirstNationsModule2Action,w"})
    void shouldCheckPrivilegeBeforeReportingMissingPatient_whenOpeningFirstNationsModule(
            String type, String operation) throws Exception {
        var request = new MockHttpServletRequest("GET", "/");
        var response = new MockHttpServletResponse();
        var actor = mock(LoggedInInfo.class);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor);
        var security = createAndRegisterMock(SecurityInfoManager.class);
        try (var context = mockStatic(ServletActionContext.class)) {
            context.when(ServletActionContext::getRequest).thenReturn(request);
            context.when(ServletActionContext::getResponse).thenReturn(response);
            ActionSupport gate = Class.forName(getClass().getPackageName() + "." + type)
                    .asSubclass(ActionSupport.class).getConstructor().newInstance();
            request.getSession().invalidate();
            assertThatThrownBy(gate::execute).isInstanceOf(SecurityException.class);
            LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor);
            assertThatThrownBy(gate::execute).isInstanceOf(SecurityException.class);
            assertThat(response.getContentAsString()).isEmpty();

            when(security.hasPrivilege(actor, "_demographic", operation, null)).thenReturn(true);
            assertThat(gate.execute()).isEqualTo(ActionSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(response.getContentAsString()).contains("demo");
        }
    }

    @ParameterizedTest
    @CsvSource({
            "ViewDemographicAudit2Action,demographic_no,r",
            "ViewDisplayHealthCareTeam2Action,demographicNo,r",
            "ViewManageHealthCareTeam2Action,demographicNo,w",
            "ViewDisplayFirstNationsModule2Action,demo,r",
            "ViewManageFirstNationsModule2Action,demo,w",
            "SaveDemographicAccessory2Action,demographic_no,w"
    })
    void shouldAuthorizeOnlyTheSelectedPatient_whenRenderingOrSaving(String type, String key, String operation) throws Exception {
        var request = new MockHttpServletRequest();
        request.setMethod("POST");
        request.getSession().setAttribute("user", "999998");
        var actor = mock(LoggedInInfo.class);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor);
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(actor, "_demographic", operation, null)).thenReturn(true);
        when(security.hasPrivilege(actor, "_demographic", operation, "42")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(actor, 42)).thenReturn(true, false);
        try (var context = mockStatic(ServletActionContext.class)) {
            context.when(ServletActionContext::getRequest).thenReturn(request);
            context.when(ServletActionContext::getResponse).thenReturn(new MockHttpServletResponse());
            String packageName = type.startsWith("Save") ? "io.github.carlos_emr.carlos.providers.gate" : getClass().getPackageName();
            ActionSupport gate = Class.forName(packageName + "." + type).asSubclass(ActionSupport.class).getConstructor().newInstance();
            request.setParameter(key, "42");
            assertThat(gate.execute()).isEqualTo(ActionSupport.SUCCESS);
            assertThatThrownBy(gate::execute).isInstanceOf(SecurityException.class);
            request.setParameter(key, "43");
            assertThatThrownBy(gate::execute).isInstanceOf(SecurityException.class);
        }
    }
}
