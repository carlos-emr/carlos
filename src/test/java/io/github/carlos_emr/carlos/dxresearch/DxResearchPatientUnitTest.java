/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.dxresearch;

import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.model.Dxresearch;
import io.github.carlos_emr.carlos.dxresearch.gate.ViewDxResearch2Action;
import io.github.carlos_emr.carlos.dxresearch.pageUtil.dxResearchUpdate2Action;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.struts2.ActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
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

    @ParameterizedTest
    @ValueSource(strings = {"0", "042", "2147483648"})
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

    @ParameterizedTest
    @CsvSource({"false, false", "false, true", "true, false"})
    void shouldRefuseDelete_whenEitherDeleteGrantIsMissing(boolean general, boolean patient) {
        var dates = createAndRegisterMock(PartialDateDao.class);
        var dao = createAndRegisterMock(DxresearchDAO.class);
        request.setParameter("status", "D");
        when(security.hasPrivilege(actor, "_dxresearch", "u", null)).thenReturn(true);
        when(security.hasPrivilege(actor, "_dxresearch", "u", "42")).thenReturn(true);
        when(security.hasPrivilege(actor, "_dxresearch", "d", null)).thenReturn(general);
        when(security.hasPrivilege(actor, "_dxresearch", "d", "42")).thenReturn(patient);
        when(security.isAllowedAccessToPatientRecord(actor, 42)).thenReturn(true);

        assertThrows(SecurityException.class, new dxResearchUpdate2Action()::execute);

        verifyNoInteractions(dao, dates);
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldRejectDelete_whenRequestedByGet() throws Exception {
        var dates = createAndRegisterMock(PartialDateDao.class);
        var dao = createAndRegisterMock(DxresearchDAO.class);
        request.setMethod("GET");
        request.setParameter("status", "D");

        assertEquals("none", new dxResearchUpdate2Action().execute());

        assertEquals(405, response.getStatus());
        verifyNoInteractions(security, dao, dates);
        logActionMock.verifyNoInteractions();
    }

    @ParameterizedTest
    @CsvSource({"did,", "did, invalid", "providerNo,", "providerNo, invalid"})
    void shouldRejectDelete_whenIdentifierIsMissingOrInvalid(String parameter, String value) throws Exception {
        var dates = createAndRegisterMock(PartialDateDao.class);
        var dao = createAndRegisterMock(DxresearchDAO.class);
        request.setParameter("status", "D");
        when(security.hasPrivilege(actor, "_dxresearch", "d", null)).thenReturn(true);
        if (value == null) {
            request.removeParameter(parameter);
        } else {
            request.setParameter(parameter, value);
        }

        assertEquals("none", new dxResearchUpdate2Action().execute());

        assertEquals(400, response.getStatus());
        verifyNoInteractions(dao, dates);
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldReturnNotFound_whenDiagnosisToDeleteIsMissing() throws Exception {
        var dates = createAndRegisterMock(PartialDateDao.class);
        var dao = createAndRegisterMock(DxresearchDAO.class);
        request.setParameter("status", "D");
        when(security.hasPrivilege(actor, "_dxresearch", "d", null)).thenReturn(true);
        when(security.hasPrivilege(actor, "_dxresearch", "d", "42")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(actor, 42)).thenReturn(true);

        assertEquals("none", new dxResearchUpdate2Action().execute());

        assertEquals(404, response.getStatus());
        verify(dao).find(Integer.valueOf(11));
        verifyNoMoreInteractions(dao);
        verifyNoInteractions(dates);
        logActionMock.verifyNoInteractions();
    }

    @ParameterizedTest
    @CsvSource({"'', u", "D, d"})
    void shouldRejectLockedOrMismatchedRecords_beforeSaving(String status, String right) throws Exception {
        request.setParameter("status", status);
        var dates = createAndRegisterMock(PartialDateDao.class);
        var dao = createAndRegisterMock(DxresearchDAO.class);
        var row = mock(Dxresearch.class);
        when(row.getDemographicNo()).thenReturn(43);
        when(dao.find(Integer.valueOf(11))).thenReturn(row);
        when(security.hasPrivilege(actor, "_dxresearch", right, null)).thenReturn(true);
        var action = new dxResearchUpdate2Action();
        when(security.hasPrivilege(actor, "_dxresearch", right, "42")).thenReturn(true);
        assertThrows(SecurityException.class, action::execute);
        verifyNoInteractions(dao);
        when(security.isAllowedAccessToPatientRecord(actor, 42)).thenReturn(true);
        assertEquals("none", action.execute());
        assertEquals(404, response.getStatus());
        verifyNoInteractions(dates);
        verify(dao, never()).merge(any());
    }

    /** The patient's Audit Information page selects log rows by patient number. */
    @ParameterizedTest
    @CsvSource({"A, u", "C, u", "D, d"})
    void shouldLogThePatient_whenADiagnosisIsChanged(String status, String right) throws Exception {
        createAndRegisterMock(PartialDateDao.class);
        var dao = createAndRegisterMock(DxresearchDAO.class);
        var row = new Dxresearch();
        row.setDxresearchNo(11);
        row.setDemographicNo(42);
        row.setStatus('A');
        when(dao.find(Integer.valueOf(11))).thenReturn(row);
        when(security.hasPrivilege(actor, "_dxresearch", right, null)).thenReturn(true);
        when(security.hasPrivilege(actor, "_dxresearch", right, "42")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(actor, 42)).thenReturn(true);
        when(actor.getLoggedInProviderNo()).thenReturn("900");
        request.setParameter("status", status);
        request.setParameter("startdate", "");

        assertEquals("none", new dxResearchUpdate2Action().execute());

        assertEquals(status.charAt(0), row.getStatus());
        verify(dao).merge(row);
        logActionMock.verify(() -> LogAction.addLog("900", LogConst.UPDATE, "DX", "11", request.getRemoteAddr(), "42"));
        logActionMock.verifyNoMoreInteractions();
    }
}
