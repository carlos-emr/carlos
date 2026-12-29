/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.dxresearch;

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.model.Dxresearch;
import io.github.carlos_emr.carlos.dxresearch.gate.ViewDxResearchController;
import io.github.carlos_emr.carlos.dxresearch.pageUtil.DxResearchController;
import io.github.carlos_emr.carlos.dxresearch.pageUtil.DxResearchUpdateForm;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.server.ResponseStatusException;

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

    /** What the registry page of this patient sends to change diagnosis 11. */
    private static DxResearchUpdateForm change(String patient, String status) {
        return new DxResearchUpdateForm("11", patient, "900", status, "");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"0", "042", "2147483648"})
    void shouldRejectInvalidPatientBeforeRecordLookup(String patient) throws Exception {
        createAndRegisterMock(PartialDateDao.class);
        var dao = createAndRegisterMock(DxresearchDAO.class);
        var controller = newController(DxResearchController.class);
        var refused = assertThrows(ResponseStatusException.class,
                () -> controller.update(request, actor, change(patient, ""), PageRequests.messages()));
        assertEquals(HttpStatus.BAD_REQUEST, refused.getStatusCode());
        verifyNoInteractions(dao);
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

    @Test
    void shouldRejectMismatchedAndLockedRecordsBeforeSavingPartialDates() throws Exception {
        var dates = createAndRegisterMock(PartialDateDao.class);
        var dao = createAndRegisterMock(DxresearchDAO.class);
        var row = mock(Dxresearch.class);
        when(row.getDemographicNo()).thenReturn(43);
        when(dao.find(Integer.valueOf(11))).thenReturn(row);
        var action = newController(DxResearchController.class);
        when(security.hasPrivilege(actor, "_dxresearch", "u", "42")).thenReturn(true);
        assertThrows(SecurityException.class, () -> action.update(request, actor, change("42", "D"), PageRequests.messages()));
        verifyNoInteractions(dao);
        when(security.isAllowedAccessToPatientRecord(actor, 42)).thenReturn(true);
        var refused = assertThrows(ResponseStatusException.class,
                () -> action.update(request, actor, change("42", "D"), PageRequests.messages()));
        assertEquals(HttpStatus.NOT_FOUND, refused.getStatusCode());
        verifyNoInteractions(dates);
        verify(dao, never()).merge(any());
    }

    /** The patient's Audit Information page selects log rows by patient number. */
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"A", "C", "D"})
    void shouldLogThePatient_whenADiagnosisIsChanged(String status) throws Exception {
        createAndRegisterMock(PartialDateDao.class);
        var dao = createAndRegisterMock(DxresearchDAO.class);
        var row = new Dxresearch();
        row.setDxresearchNo(11);
        row.setDemographicNo(42);
        row.setStatus('A');
        when(dao.find(Integer.valueOf(11))).thenReturn(row);
        when(security.hasPrivilege(actor, "_dxresearch", "u", "42")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(actor, 42)).thenReturn(true);
        when(actor.getLoggedInProviderNo()).thenReturn("900");

        assertEquals("redirect:/oscarResearch/dxresearch/setupDxResearch?demographicNo=42&providerNo=900",
                newController(DxResearchController.class).update(request, actor, change("42", status), PageRequests.messages()));

        verify(dao).merge(row);
        logActionMock.verify(() -> LogAction.addLog("900", LogConst.UPDATE, "DX", "11", request.getRemoteAddr(), "42"));
        logActionMock.verifyNoMoreInteractions();
    }
}
