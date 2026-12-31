/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.dxresearch;

import io.github.carlos_emr.carlos.dxresearch.gate.ViewDxResearchController;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@Tag("unit")
class DxResearchPatientUnitTest extends CarlosUnitTestBase {
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final LoggedInInfo actor = mock(LoggedInInfo.class);
    private SecurityInfoManager security;

    @BeforeEach
    void prepare() {
        security = createAndRegisterMock(SecurityInfoManager.class);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor);
        request.setServletPath("/oscarResearch/oscarDxResearch/ViewCurrentCodeList");
        request.setParameter("demographicNo", "42");
    }

    @Test
    void shouldCheckCodeListPatientBeforeRendering() throws Exception {
        when(security.hasPrivilege(actor, "_dxresearch", "r", null)).thenReturn(true);
        when(security.hasPrivilege(actor, "_dxresearch", "r", "42")).thenReturn(true);
        var action = newController(ViewDxResearchController.class);
        assertThrows(SecurityException.class, () -> action.execute(request));
        when(security.isAllowedAccessToPatientRecord(actor, 42)).thenReturn(true);
        assertEquals("success", action.execute(request));
        request.removeParameter("demographicNo");
        assertEquals("none", action.execute(request));
        request.setParameter("demographicNo", "");
        assertEquals("none", action.execute(request));
    }
}
