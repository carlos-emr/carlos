/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.demographic.gate;

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.DemographicAccessoryDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("unit")
class DemographicPatientGateUnitTest extends CarlosUnitTestBase {
    @ParameterizedTest
    @CsvSource({
            "ViewDemographicAuditController,demographic_no,r",
            "ViewDisplayHealthCareTeamController,demographicNo,r",
            "ViewManageHealthCareTeamController,demographicNo,w",
            "ViewDisplayFirstNationsModuleController,demo,r",
            "ViewManageFirstNationsModuleController,demo,w",
            "SaveDemographicAccessoryController,demographic_no,w"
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
        var response = new MockHttpServletResponse();
        boolean accessory = type.equals("SaveDemographicAccessoryController");
        if (accessory) {
            createAndRegisterMock(DemographicAccessoryDao.class);
            request.setParameter("xml_Problem_List", "FAKE");
            request.setParameter("xml_Medication", "");
            request.setParameter("xml_Alert", "");
            request.setParameter("xml_Family_Social_History", "");
        }
        String packageName = accessory ? "io.github.carlos_emr.carlos.providers.gate" : getClass().getPackageName();
        Class<?> gateType = Class.forName(packageName + "." + type);
        Object gate = accessory ? newController(gateType) : newController(gateType.asSubclass(PageSupport.class));
        String handler = accessory ? "saveDemographicAccessory" : "execute";
        String view = accessory ? "provider/providersavedemographicaccessory" : PageSupport.SUCCESS;
        request.setParameter(key, "42");
        assertThat(PageRequests.call(gate, handler, request, response)).isEqualTo(view);
        assertThatThrownBy(() -> PageRequests.call(gate, handler, request, response)).isInstanceOf(SecurityException.class);
        request.setParameter(key, "43");
        assertThatThrownBy(() -> PageRequests.call(gate, handler, request, response)).isInstanceOf(SecurityException.class);
    }
}
