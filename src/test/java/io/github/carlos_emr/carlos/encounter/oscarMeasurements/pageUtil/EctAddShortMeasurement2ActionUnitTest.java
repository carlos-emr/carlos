/*
 * Copyright (c) 2026 CARLOS EMR Contributors.
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prevention.reports.FollowupManagement;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@Tag("unit")
@Tag("security")
class EctAddShortMeasurement2ActionUnitTest extends CarlosUnitTestBase {
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldAuthorizeAllPatientsBeforeWriting_forBothFollowupForms(boolean bulk) throws Exception {
        var request = new MockHttpServletRequest("POST", "/oscarMeasurement/AddShortMeasurement");
        var response = new MockHttpServletResponse();
        var security = createAndRegisterMock(SecurityInfoManager.class);
        var actor = mock(LoggedInInfo.class);
        when(actor.getLoggedInProviderNo()).thenReturn("999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor);
        when(security.hasPrivilege(actor, "_measurement", "w", (String) null)).thenReturn(true);
        when(security.hasPrivilege(actor, "_measurement", "w", "101")).thenReturn(true);
        when(security.hasPrivilege(actor, "_measurement", "w", "102")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(actor, 101)).thenReturn(true);
        if (bulk) {
            request.setParameter("method", "addMeasurements");
            request.setParameter("nsp", "101,L1", "102,P1");
            request.setParameter("followUpType", "FLUF");
        } else {
            request.setParameter("demos", "101", "102");
            request.setParameter("followupType", "FLUF");
            request.setParameter("followupValue", "L1");
        }
        try (var servlet = mockStatic(ServletActionContext.class);
             var writer = mockConstruction(FollowupManagement.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(response);
            var action = new EctAddShortMeasurement2Action();
            assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
            assertThat(writer.constructed()).isEmpty();
            when(security.isAllowedAccessToPatientRecord(actor, 102)).thenReturn(true);
            action.execute();
            assertThat(writer.constructed()).hasSize(1);
            verify(writer.constructed().getFirst(), times(bulk ? 2 : 1)).markFollowupProcedure(
                    eq("FLUF"), anyString(), any(String[].class), eq("999998"), any(), isNull());
        }
    }
}
