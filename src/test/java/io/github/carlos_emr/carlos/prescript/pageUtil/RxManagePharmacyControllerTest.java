/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.Forms;
import io.github.carlos_emr.carlos.commn.dao.DemographicPharmacyDao;
import io.github.carlos_emr.carlos.commn.dao.PharmacyInfoDao;
import io.github.carlos_emr.carlos.commn.model.PharmacyInfo;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

import java.util.HashMap;
import java.util.Map;

/**
 * Unit tests for {@link RxManagePharmacyController}.
 * Patient-link scenarios cover Simran Panda's PR #3304 (issue #2463), using the authorised
 * named patient rather than its obsolete session-wide active-patient assumption.
 *
 * @since 2026-05-03
 */
@DisplayName("RxManagePharmacyController Unit Tests")
@Tag("unit")
@Tag("rx")
class RxManagePharmacyControllerTest extends CarlosUnitTestBase {

    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mocks;

    @Mock
    private SecurityInfoManager mockSecurityInfoManager;

    @Mock
    private LoggedInInfo mockLoggedInInfo;

    @Mock
    private PharmacyInfoDao mockPharmacyInfoDao;

    @Mock
    private DemographicPharmacyDao mockDemographicPharmacyDao;

    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;
    private RxManagePharmacyController action;
    private final Map<String, Object> form = new HashMap<>();

    @BeforeEach
    void setUp() {
        mocks = MockitoAnnotations.openMocks(this);
        mockRequest = new MockHttpServletRequest();
        // The pharmacy writes are POST-only (#3908); the read methods accept any verb.
        mockRequest.setMethod("POST");
        mockResponse = new MockHttpServletResponse();

        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        registerMock(PharmacyInfoDao.class, mockPharmacyInfoDao);
        registerMock(DemographicPharmacyDao.class, mockDemographicPharmacyDao);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("w"), isNull()))
                .thenReturn(true);

        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("r"), isNull()))
                .thenReturn(true);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);

        action = newController(RxManagePharmacyController.class);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"6045550100,+16045550100", "(604) 555-0100,+16045550100", "1-604-555-0100 x22,+16045550100;ext=22"})
    void shouldSaveTheStoredForm_forEachUsualStyle(String posted, String stored) throws Exception {
        mockRequest.setParameter("method", "add");
        mockRequest.setParameter("pharmacyPhone1", posted);
        mockRequest.setParameter("pharmacyFax", "");
        assertThat(action.execute(mockRequest, mockResponse, Forms.of(RxManagePharmacyForm.class, form))).isEqualTo(PageSupport.NONE);
        var written = org.mockito.ArgumentCaptor.forClass(PharmacyInfo.class);
        verify(mockPharmacyInfoDao).persist(written.capture());
        assertThat(written.getValue().phone1AsNumber().stored()).isEqualTo(stored);
        assertThat(mockResponse.getContentAsString()).contains("\"success\":true");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void shouldRefuseAndSaveNothing_whenAChangedValueIsNotANumber(boolean ajax) throws Exception {
        if (ajax) {
            mockRequest.setParameter("method", "add");
            mockRequest.setParameter("pharmacyPhone1", "604-555-0100");
            mockRequest.setParameter("pharmacyFax", "604-555-0101 (mom)");
            mockRequest.setParameter("pharmacyName", "FAKE Posted");
        } else {
            form.put("pharmacyAction", "Add");
            mockRequest.setParameter("fax", "604-555-0101 (mom)");
            mockRequest.setParameter("name", "FAKE Posted");
        }
        assertThat(action.execute(mockRequest, mockResponse, Forms.of(RxManagePharmacyForm.class, form))).isEqualTo(ajax ? PageSupport.NONE : "phoneError");
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        assertThat(mockRequest.getAttribute("phoneFormErrors").toString()).contains("phone.error.noteBesideNumber");
        if (ajax) {
            assertThat(mockResponse.getContentType()).startsWith("application/json");
            var reply = new com.fasterxml.jackson.databind.ObjectMapper().readTree(mockResponse.getContentAsString());
            assertThat(reply.required("success").booleanValue()).isFalse();
            assertThat(reply.required("errors").size()).isEqualTo(1);
            assertThat(reply.required("errors").required("pharmacyFax").textValue()).contains("Fax", "Notes");
        }
        verifyNoInteractions(mockPharmacyInfoDao, mockDemographicPharmacyDao);
    }

    @Test
    void shouldWriteNoContactField_whenNoneWasChanged() throws Exception {
        mockRequest.setParameter("method", "save");
        mockRequest.setParameter("pharmacyId", "7");
        mockRequest.setParameter("pharmacyPhone1", "stored legacy");
        mockRequest.setParameter("pharmacyFax", "");
        var stored = org.mockito.Mockito.spy(new PharmacyInfo());
        stored.setId(7);
        org.springframework.test.util.ReflectionTestUtils.setField(stored, "phone1", "stored legacy");
        when(mockPharmacyInfoDao.getPharmacy(7)).thenReturn(stored);
        assertThat(action.execute(mockRequest, mockResponse, Forms.of(RxManagePharmacyForm.class, form))).isEqualTo(PageSupport.NONE);
        assertThat(stored.getFax()).isNull();
        verify(stored, never()).setPhone1(any());
        verify(stored, never()).setPhone2(any());
        verify(stored, never()).setFax(any());
        verify(mockPharmacyInfoDao).merge(stored);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
        if (mocks != null) {
            mocks.close();
        }
    }

    @Test
    @DisplayName("should unlink a pharmacy for an authorised patient even when no Rx bean is open")
    void shouldUnlinkPharmacy_whenPatientAuthorisedWithoutOpenRxBean() throws Exception {
        // The pharmacy selector can outlive the patient's Rx bean (per-session cap eviction).
        mockRequest.setParameter("method", "unlink");
        mockRequest.setParameter("pharmacyId", "7");
        mockRequest.setParameter("demographicNo", "42");
        authorisePatient(42, true, true);

        action.execute(mockRequest, mockResponse, Forms.of(RxManagePharmacyForm.class, form));

        verify(mockDemographicPharmacyDao).unlinkPharmacy(7, 42);
        assertThat(mockResponse.getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("should refuse a pharmacy link change without patient-level Rx write")
    void shouldRefusePharmacyChange_whenPatientLevelWriteDenied() throws Exception {
        mockRequest.setParameter("method", "setPreferred");
        mockRequest.setParameter("pharmId", "7");
        mockRequest.setParameter("preferredOrder", "1");
        mockRequest.setParameter("demographicNo", "42");
        authorisePatient(42, true, false, true);

        action.execute(mockRequest, mockResponse, Forms.of(RxManagePharmacyForm.class, form));

        assertThat(mockResponse.getStatus()).isEqualTo(403);
        verifyNoInteractions(mockPharmacyInfoDao, mockDemographicPharmacyDao);
    }

    @Test
    @DisplayName("should refuse a pharmacy link change for a patient whose record the caller may not open")
    void shouldRefusePharmacyChange_whenPatientRecordAccessDenied() throws Exception {
        mockRequest.setParameter("method", "unlink");
        mockRequest.setParameter("pharmacyId", "7");
        mockRequest.setParameter("demographicNo", "42");
        authorisePatient(42, true, false);

        action.execute(mockRequest, mockResponse, Forms.of(RxManagePharmacyForm.class, form));

        assertThat(mockResponse.getStatus()).isEqualTo(403);
        verifyNoInteractions(mockPharmacyInfoDao, mockDemographicPharmacyDao);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "unlink,missing", "unlink,conflicting", "setPreferred,missing", "setPreferred,conflicting"})
    @DisplayName("should refuse a pharmacy link change that names no patient or conflicting patients")
    void shouldRefusePharmacyChange_whenPatientMissingOrConflicting(String method, String context) throws Exception {
        mockRequest.setParameter("method", method);
        mockRequest.setParameter("pharmacyId", "7");
        mockRequest.setParameter("pharmId", "7");
        mockRequest.setParameter("preferredOrder", "1");
        if ("conflicting".equals(context)) {
            mockRequest.setParameter("demographicNo", "42");
            mockRequest.setParameter("demographic_no", "43");
        }
        authorisePatient(42, true, true);

        action.execute(mockRequest, mockResponse, Forms.of(RxManagePharmacyForm.class, form));

        assertThat(mockResponse.getStatus()).isEqualTo(403);
        verifyNoInteractions(mockPharmacyInfoDao, mockDemographicPharmacyDao);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"unlink", "setPreferred"})
    @DisplayName("should change only the authorised named patient's pharmacy while another chart is active")
    void shouldUseNamedPatient_whenPharmacyChangeComesFromAnOlderWindow(String method) throws Exception {
        mockRequest.setParameter("method", method);
        mockRequest.setParameter("pharmacyId", "7");
        mockRequest.setParameter("pharmId", "7");
        mockRequest.setParameter("preferredOrder", "1");
        mockRequest.setParameter("demographicNo", "42");
        authorisePatient(42, true, true);
        RxSessionBean otherPatient = new RxSessionBean();
        otherPatient.setDemographicNo(43);
        otherPatient.setProviderNo("999998");
        RxSessionBeanResolver.register(mockRequest.getSession(), otherPatient);
        var pharmacy = new io.github.carlos_emr.carlos.commn.model.PharmacyInfo();
        pharmacy.setId(7);
        when(mockPharmacyInfoDao.find(7)).thenReturn(pharmacy);

        assertThat(action.execute(mockRequest, mockResponse, Forms.of(RxManagePharmacyForm.class, form))).isEqualTo(PageSupport.NONE);

        assertThat(mockResponse.getStatus()).isEqualTo(200);
        if ("unlink".equals(method)) {
            verify(mockDemographicPharmacyDao).unlinkPharmacy(7, 42);
            verify(mockDemographicPharmacyDao, never()).unlinkPharmacy(7, 43);
        } else {
            verify(mockDemographicPharmacyDao).addPharmacyToDemographic(7, 42, 1);
            verify(mockDemographicPharmacyDao, never()).addPharmacyToDemographic(7, 43, 1);
        }
        assertThat(RxSessionBeanResolver.find(mockRequest.getSession(), 43)).isSameAs(otherPatient);
    }

    @org.junit.jupiter.params.ParameterizedTest(name = "{0}")
    @org.junit.jupiter.params.provider.ValueSource(strings = {"99999999999", "abc", "0", "-4"})
    @DisplayName("should refuse a pharmacy lookup for a malformed or out-of-range patient instead of failing")
    void shouldRefusePharmacyLookup_whenPatientMalformed(String demographicNo) throws Exception {
        mockRequest.setParameter("method", "getPharmacyFromDemographic");
        mockRequest.setParameter("demographicNo", demographicNo);

        action.execute(mockRequest, mockResponse, Forms.of(RxManagePharmacyForm.class, form));

        assertThat(mockResponse.getStatus()).isEqualTo(403);
        verifyNoInteractions(mockPharmacyInfoDao, mockDemographicPharmacyDao);
    }

    @Test
    @DisplayName("should list the pharmacies of an authorised patient")
    void shouldListPharmacies_whenPatientAuthorised() throws Exception {
        mockRequest.setParameter("method", "getPharmacyFromDemographic");
        mockRequest.setParameter("demographicNo", "42");
        authorisePatient(42, true, true);

        action.execute(mockRequest, mockResponse, Forms.of(RxManagePharmacyForm.class, form));

        assertThat(mockResponse.getStatus()).isEqualTo(200);
        assertThat(mockResponse.getContentType()).startsWith("application/json");
    }


    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"getPharmacyFromDemographic", "search", "searchCity", "getPharmacyInfo", "getTotalDemographicsPreferedToPharmacy"})
    void shouldReturnLookup_whenOnlyReadPrivilegeGranted(String method) throws Exception {
        mockRequest.setMethod("GET");
        mockRequest.setParameter("method", method);
        mockRequest.setParameter("demographicNo", "42");
        mockRequest.setParameter("pharmacyId", "7");
        mockRequest.setParameter("term", "Test");
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_rx", "w", null)).thenReturn(false);
        authorisePatient(42, false, true);
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_rx", "r", 42)).thenReturn(true);

        assertThat(action.execute(mockRequest, mockResponse, Forms.of(RxManagePharmacyForm.class, form))).isEqualTo(PageSupport.NONE);

        assertThat(mockResponse.getStatus()).isEqualTo(200);
        verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_rx", "r", null);
        verify(mockSecurityInfoManager, never()).hasPrivilege(mockLoggedInInfo, "_rx", "w", null);
        if ("getPharmacyFromDemographic".equals(method)) {
            verify(mockDemographicPharmacyDao).findByDemographicId(42);
            verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_rx", "r", 42);
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"delete", "unlink", "setPreferred", "add", "save"})
    void shouldRefuseMutation_whenOnlyReadPrivilegeGranted(String method) {
        mockRequest.setParameter("method", method);
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_rx", "w", null)).thenReturn(false);

        assertThatThrownBy(() -> action.execute(mockRequest, mockResponse, Forms.of(RxManagePharmacyForm.class, form))).isInstanceOf(SecurityException.class);

        verifyNoInteractions(mockPharmacyInfoDao, mockDemographicPharmacyDao);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"false,true", "true,false"})
    void shouldRefusePatientLookup_whenPatientReadOrRecordAccessDenied(boolean rxRead, boolean recordAccess) throws Exception {
        mockRequest.setParameter("method", "getPharmacyFromDemographic");
        mockRequest.setParameter("demographicNo", "42");
        authorisePatient(42, rxRead, false, recordAccess);

        action.execute(mockRequest, mockResponse, Forms.of(RxManagePharmacyForm.class, form));

        assertThat(mockResponse.getStatus()).isEqualTo(403);
        verifyNoInteractions(mockPharmacyInfoDao, mockDemographicPharmacyDao);
    }

    @Test
    void shouldRefuseLegacyMutation_whenLookupMethodAlsoSuppliedWithoutWritePrivilege() {
        mockRequest.setParameter("method", "search");
        form.put("pharmacyAction", "Add");
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_rx", "w", null)).thenReturn(false);

        assertThatThrownBy(() -> action.execute(mockRequest, mockResponse, Forms.of(RxManagePharmacyForm.class, form))).isInstanceOf(SecurityException.class);

        verifyNoInteractions(mockPharmacyInfoDao, mockDemographicPharmacyDao);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "delete,deletePharmacy", "unlink,unlinkPharmacy", "setPreferred,addPharmacyToDemographic",
            "add,savePharmacy", "save,savePharmacy"})
    @DisplayName("should report pharmacy write failures with an explicit incomplete-change response")
    void shouldReportIncompleteChange_whenPharmacyPersistenceFails(String method, String writeMethod) throws Exception {
        mockRequest.setParameter("method", method);
        mockRequest.setParameter("pharmacyId", "7");
        mockRequest.setParameter("pharmId", "7");
        mockRequest.setParameter("preferredOrder", "1");
        mockRequest.setParameter("demographicNo", "42");
        authorisePatient(42, true, true);
        try (var data = org.mockito.Mockito.mockConstruction(
                io.github.carlos_emr.carlos.prescript.data.RxPharmacyData.class,
                org.mockito.Mockito.withSettings().defaultAnswer(invocation -> {
                    if ("getPharmacy".equals(invocation.getMethod().getName())) {
                        var stored = new PharmacyInfo();
                        stored.setId(7);
                        return stored;
                    }
                    if (writeMethod.equals(invocation.getMethod().getName())) {
                        throw new org.springframework.dao.DataAccessResourceFailureException("Unavailable");
                    }
                    return org.mockito.Answers.RETURNS_DEFAULTS.answer(invocation);
                }))) {
            assertThat(action.execute(mockRequest, mockResponse, Forms.of(RxManagePharmacyForm.class, form))).isEqualTo(PageSupport.NONE);
            assertThat(data.constructed()).hasSize(1);
        }

        assertThat(mockResponse.getStatus()).isEqualTo(500);
        assertThat(mockResponse.getContentType()).startsWith("application/json");
        assertThat(mockResponse.getContentAsString()).contains("INCOMPLETE_PHARMACY_UPDATE", "\"success\":false");
    }

    @Test
    @DisplayName("should disclose a failed pharmacy lookup after its preference change was persisted")
    void shouldReportIncompleteChange_whenPreferenceLookupFailsAfterWrite() throws Exception {
        mockRequest.setParameter("method", "setPreferred");
        mockRequest.setParameter("pharmId", "7");
        mockRequest.setParameter("preferredOrder", "1");
        mockRequest.setParameter("demographicNo", "42");
        authorisePatient(42, true, true);
        when(mockPharmacyInfoDao.find(7)).thenThrow(new IllegalStateException("Lookup unavailable"));

        assertThat(action.execute(mockRequest, mockResponse, Forms.of(RxManagePharmacyForm.class, form))).isEqualTo(PageSupport.NONE);

        verify(mockDemographicPharmacyDao).addPharmacyToDemographic(7, 42, 1);
        assertThat(mockResponse.getStatus()).isEqualTo(500);
        assertThat(mockResponse.getContentAsString()).contains("INCOMPLETE_PHARMACY_UPDATE");
    }

    private void authorisePatient(int demographicNo, boolean rxWrite, boolean recordAccess) {
        authorisePatient(demographicNo, rxWrite, rxWrite, recordAccess);
    }

    private void authorisePatient(int demographicNo, boolean rxRead, boolean rxWrite, boolean recordAccess) {
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_rx", "w", demographicNo)).thenReturn(rxWrite);
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_rx", "r", demographicNo)).thenReturn(rxRead);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, demographicNo))
                .thenReturn(recordAccess);
    }

    @Test
    @DisplayName("should return success when pharmacyAction is missing")
    void shouldReturnSuccess_whenPharmacyActionIsMissing() throws Exception {
        assertThat(action.execute(mockRequest, mockResponse, Forms.of(RxManagePharmacyForm.class, form))).isEqualTo(PageSupport.SUCCESS);
        verify(mockSecurityInfoManager).hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("w"), isNull());
        verifyNoInteractions(mockPharmacyInfoDao, mockDemographicPharmacyDao);
    }

    @Test
    @DisplayName("should throw security exception when pharmacyAction is missing and write privilege denied")
    void shouldThrowSecurityException_whenPharmacyActionIsMissingAndWritePrivilegeDenied() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("w"), isNull()))
                .thenReturn(false);

        assertThatThrownBy(() -> action.execute(mockRequest, mockResponse, Forms.of(RxManagePharmacyForm.class, form)))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_rx");
    }

    @Test
    @DisplayName("should throw security exception when pharmacyAction is missing and only read privilege granted")
    void shouldThrowSecurityException_whenPharmacyActionIsMissingAndOnlyReadPrivilegeGranted() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("w"), isNull()))
                .thenReturn(false);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("r"), isNull()))
                .thenReturn(true);

        assertThatThrownBy(() -> action.execute(mockRequest, mockResponse, Forms.of(RxManagePharmacyForm.class, form)))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_rx");
        verify(mockSecurityInfoManager).hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("w"), isNull());
        verify(mockSecurityInfoManager, never()).hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("r"), isNull());
    }
}
