/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.dxresearch;

import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.model.Dxresearch;
import io.github.carlos_emr.carlos.dxresearch.gate.ViewDxResearch2Action;
import io.github.carlos_emr.carlos.dxresearch.pageUtil.dxResearchUpdate2Action;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.struts2.ActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("unit")
class DxResearchPatientUnitTest extends CarlosUnitTestBase {
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final LoggedInInfo actor = mock(LoggedInInfo.class);
    private SecurityInfoManager security;

    @BeforeEach
    void prepare() {
        security = createAndRegisterMock(SecurityInfoManager.class);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor);
        ActionContext.of().withServletRequest(request).withServletResponse(response)
                .withActionName("ViewCurrentCodeList").bind();
        request.setMethod("POST");
        request.setParameter("did", "11");
        request.setParameter("demographicNo", "42");
        request.setParameter("providerNo", "900");
    }

    @AfterEach
    void cleanup() {
        ActionContext.clear();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"0", "042", "2147483648"})
    void shouldRejectInvalidPatientBeforeRecordLookup(String patient) throws Exception {
        createAndRegisterMock(PartialDateDao.class);
        var dao = createAndRegisterMock(DxresearchDAO.class);
        when(security.hasPrivilege(actor, "_dxresearch", "u", null)).thenReturn(true);
        request.setParameter("demographicNo", patient);
        assertEquals("none", new dxResearchUpdate2Action().execute());
        assertEquals(400, response.getStatus());
        verifyNoInteractions(dao);
    }

    @Test
    void shouldCheckCodeListPatientBeforeRendering() throws Exception {
        when(security.hasPrivilege(actor, "_dxresearch", "r", null)).thenReturn(true);
        when(security.hasPrivilege(actor, "_dxresearch", "r", "42")).thenReturn(true);
        var action = new ViewDxResearch2Action();
        assertThrows(SecurityException.class, action::execute);
        when(security.isAllowedAccessToPatientRecord(actor, 42)).thenReturn(true);
        assertEquals("success", action.execute());
        request.removeParameter("demographicNo");
        assertEquals("none", action.execute());
        request.setParameter("demographicNo", "");
        assertEquals("none", action.execute());
    }

    @Test
    void shouldRejectMismatchedAndLockedRecordsBeforeSavingPartialDates() throws Exception {
        var dates = createAndRegisterMock(PartialDateDao.class);
        var dao = createAndRegisterMock(DxresearchDAO.class);
        var row = mock(Dxresearch.class);
        when(row.getDemographicNo()).thenReturn(43);
        when(dao.find(Integer.valueOf(11))).thenReturn(row);
        when(security.hasPrivilege(actor, "_dxresearch", "u", null)).thenReturn(true);
        var action = new dxResearchUpdate2Action();
        when(security.hasPrivilege(actor, "_dxresearch", "u", "42")).thenReturn(true);
        assertThrows(SecurityException.class, action::execute);
        verifyNoInteractions(dao);
        when(security.isAllowedAccessToPatientRecord(actor, 42)).thenReturn(true);
        assertEquals("none", action.execute());
        assertEquals(404, response.getStatus());
        verifyNoInteractions(dates);
        verify(dao, never()).merge(any());
    }
}
