/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.ResourceBundle;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.DrugReasonDao;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.dao.Icd9Dao;
import io.github.carlos_emr.carlos.commn.model.DrugReason;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.CodingSystemManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.service.DrugReasonService;
import io.github.carlos_emr.carlos.prescript.service.RxSavedDrugService;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/**
 * The window with the reasons for a drug. That a refused write touches nothing is tested for all writes together, in
 * {@code RxPatientWriteAuthorizationUnitTest}, and what the audit log gets in {@code RxAuditRowContentUnitTest}.
 */
@Tag("unit")
@Tag("prescript")
@DisplayName("Reasons for a drug")
class DrugReasonControllerUnitTest extends CarlosUnitTestBase {

    private static final int PATIENT = 1001;
    private static final Map<String, String> REASON = Map.of("demographicNo", "1001", "drugId", "5",
            "codingSystem", "icd9", "jsonDxSearch", " 250 ", "comments", "", "primaryReasonFlag", "true");

    private SecurityInfoManager rights;
    private RxSavedDrugService savedDrugs;
    private DrugReasonService reasons;
    private PageServletFixture pages;

    @BeforeEach
    void setUp() {
        rights = createAndRegisterMock(SecurityInfoManager.class);
        savedDrugs = createAndRegisterMock(RxSavedDrugService.class);
        reasons = createAndRegisterMock(DrugReasonService.class);
        for (String level : new String[] {"r", "w"}) {
            when(rights.hasPrivilege(any(), eq("_rx"), eq(level), isNull())).thenReturn(true);
            when(rights.hasPrivilege(any(), eq("_rx"), eq(level), eq(PATIENT))).thenReturn(true);
        }
        when(rights.isAllowedAccessToPatientRecord(any(), eq(PATIENT))).thenReturn(true);
        when(savedDrugs.patientOf(5)).thenReturn(Optional.of(PATIENT));
        when(savedDrugs.patientOf(6)).thenReturn(Optional.of(2002));
        when(reasons.knowsCode("250")).thenReturn(true);
        when(reasons.add(any())).thenReturn(Optional.of(3));
        DxresearchDAO dxResearchDao = createAndRegisterMock(DxresearchDAO.class);
        createAndRegisterMock(Icd9Dao.class);
        DrugReasonDao drugReasonDao = createAndRegisterMock(DrugReasonDao.class);
        createAndRegisterMock(CodingSystemManager.class);
        when(dxResearchDao.getByDemographicNo(PATIENT)).thenReturn(List.of());
        when(drugReasonDao.getReasonsForDrugID(5, true)).thenReturn(List.of());
        pages = PageServletFixture.withRegisteredMocks(DrugReasonController.class);
    }

    @AfterEach
    void close() {
        pages.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"rx", "carlosrx"})
    void shouldShowTheWindow_withTheRightToRead(String directory) throws Exception {
        when(rights.hasPrivilege(any(), eq("_rx"), eq("w"), isNull())).thenReturn(false);
        when(rights.hasPrivilege(any(), eq("_rx"), eq("w"), anyInt())).thenReturn(false);
        MockHttpServletRequest request = request("GET", "/" + directory + "/RxReason", Map.of("demographicNo", "1001", "drugId", "5"));

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(window(directory));

        assertThat(request.getAttribute("drugId")).isEqualTo(5);
        assertThat(request.getAttribute("demoNo")).isEqualTo(PATIENT);
        assertThat(request.getAttribute("message")).isNull();
    }

    @ParameterizedTest
    @CsvSource({"/rx/RxReason, GET, 403", "/carlosrx/RxReason, GET, 403", "/rx/addDrugReason, POST, 403",
            "/carlosrx/addDrugReason, POST, 403"})
    void shouldRefuseTheRequest_whenTheDrugIsNotOfThePatient(String address, String method, int status) throws Exception {
        for (String drug : new String[] {"6", "7"}) {
            MockHttpServletRequest request = request(method, address, REASON);
            request.setParameter("drugId", drug);

            MockHttpServletResponse response = pages.send(request);

            assertThat(response.getStatus()).isEqualTo(status);
            assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/error/securityError.jsp");
        }
        verifyNoInteractions(reasons);
    }

    @ParameterizedTest
    @CsvSource({"/rx/RxReason, GET", "/carlosrx/RxReason, GET", "/rx/addDrugReason, POST", "/carlosrx/addDrugReason, POST"})
    void shouldRefuseTheRequest_whenItNamesNoDrugOrNoPatient(String address, String method) throws Exception {
        for (String drug : new String[] {"", "5a", "99999999999"}) {
            MockHttpServletRequest request = request(method, address, REASON);
            request.setParameter("drugId", drug);
            assertThat(pages.send(request).getStatus()).isEqualTo(400);
        }
        MockHttpServletRequest request = request(method, address, REASON);
        request.removeParameter("demographicNo");
        assertThat(pages.send(request).getStatus()).isEqualTo(403);
        verifyNoInteractions(savedDrugs, reasons);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/rx/addDrugReason", "/carlosrx/addDrugReason", "/rx/archiveDrugReason", "/carlosrx/archiveDrugReason"})
    void shouldRefuseAWrite_whichIsNotAPost(String address) throws Exception {
        for (String method : new String[] {"GET", "HEAD"}) {
            MockHttpServletRequest request = request(method, address, REASON);
            request.setParameter("reasonId", "3");

            MockHttpServletResponse response = pages.send(request);

            assertThat(response.getStatus()).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
        }
        verifyNoInteractions(savedDrugs, reasons);
    }

    /** What a window sends that was open during the update. */
    @ParameterizedTest
    @ValueSource(strings = {"/rx/RxReason", "/carlosrx/RxReason"})
    void shouldStoreNothing_atTheAddressOfTheWindow(String address) throws Exception {
        for (String operation : new String[] {"addDrugReason", "archiveReason", ""}) {
            MockHttpServletRequest post = request("POST", address, REASON);
            post.setParameter("method", operation);
            assertThat(pages.send(post).getStatus()).isBetween(400, 405);
            MockHttpServletRequest get = request("GET", address, REASON);
            get.setParameter("method", operation);
            assertThat(pages.send(get).getStatus()).isEqualTo(400);
        }
        verifyNoInteractions(savedDrugs, reasons);
    }

    @ParameterizedTest
    @ValueSource(strings = {"rx", "carlosrx"})
    void shouldStoreTheReason_andCloseTheWindow(String directory) throws Exception {
        MockHttpServletResponse response = pages.send(request("POST", "/" + directory + "/addDrugReason", REASON));

        assertThat(response.getForwardedUrl()).isEqualTo("/" + directory + "/close.html");
        ArgumentCaptor<DrugReason> stored = ArgumentCaptor.forClass(DrugReason.class);
        verify(reasons).add(stored.capture());
        DrugReason reason = stored.getValue();
        assertThat(reason.getDrugId()).isEqualTo(5);
        assertThat(reason.getDemographicNo()).isEqualTo(PATIENT);
        assertThat(reason.getProviderNo()).isEqualTo("999998");
        assertThat(reason.getCodingSystem()).isEqualTo("icd9");
        assertThat(reason.getCode()).isEqualTo("250");
        assertThat(reason.getComments()).isEmpty();
        assertThat(reason.getPrimaryReasonFlag()).isTrue();
        assertThat(reason.getArchivedFlag()).isFalse();
        assertThat(reason.getDateCoded()).isToday();
        logActionMock.verify(() -> LogAction.addLog(eq("999998"), eq(LogConst.ADD), eq(LogConst.CON_DRUGREASON), eq("3"), any(),
                eq("1001"), eq("drugId=5")));
    }

    @Test
    void shouldStoreASecondReason_whenTheBoxIsNotTicked() throws Exception {
        MockHttpServletRequest request = request("POST", "/rx/addDrugReason", REASON);
        request.removeParameter("primaryReasonFlag");

        pages.send(request);

        ArgumentCaptor<DrugReason> stored = ArgumentCaptor.forClass(DrugReason.class);
        verify(reasons).add(stored.capture());
        assertThat(stored.getValue().getPrimaryReasonFlag()).isFalse();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "  ")
    void shouldAskForACode_whenNoneIsSent(String code) throws Exception {
        MockHttpServletRequest request = request("POST", "/rx/addDrugReason", REASON);
        if (code == null) {
            request.removeParameter("jsonDxSearch");
        } else {
            request.setParameter("jsonDxSearch", code);
        }

        assertShownAgain(request, "rx", "SelectReason.error.codeEmpty");
        verifyNoInteractions(reasons);
    }

    @Test
    void shouldSaySo_whenTheCodeIsUnknown() throws Exception {
        MockHttpServletRequest request = request("POST", "/carlosrx/addDrugReason", REASON);
        request.setParameter("jsonDxSearch", "FAKE");

        assertShownAgain(request, "carlosrx", "SelectReason.error.codeValid");
        verify(reasons, never()).add(any());
    }

    @Test
    void shouldSaySo_whenTheDrugHasTheCodeAlready() throws Exception {
        when(reasons.add(any())).thenReturn(Optional.empty());

        assertShownAgain(request("POST", "/rx/addDrugReason", REASON), "rx", "SelectReason.error.duplicateCode");
    }

    /** The form names only the reason. */
    @ParameterizedTest
    @ValueSource(strings = {"rx", "carlosrx"})
    void shouldArchiveTheReason_andShowTheWindowOfItsDrug(String directory) throws Exception {
        when(reasons.find(3)).thenReturn(Optional.of(storedReason(PATIENT)));
        when(reasons.archive(3, "entered in error")).thenReturn(true);
        MockHttpServletRequest request = archive(directory);

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(window(directory));

        assertThat(request.getAttribute("message")).isEqualTo(text(request, "SelectReason.msg.archived"));
        assertThat(request.getAttribute("drugId")).isEqualTo(5);
        assertThat(request.getAttribute("demoNo")).isEqualTo(PATIENT);
        logActionMock.verify(() -> LogAction.addLog(eq("999998"), eq(LogConst.ARCHIVE), eq(LogConst.CON_DRUGREASON), eq("3"), any(),
                eq("1001"), eq("drugId=5")));
    }

    @Test
    void shouldLogNothing_whenTheReasonIsArchivedAlready() throws Exception {
        when(reasons.find(3)).thenReturn(Optional.of(storedReason(PATIENT)));

        assertThat(pages.send(archive("rx")).getForwardedUrl()).isEqualTo(window("rx"));

        verify(reasons).archive(3, "entered in error");
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldArchiveNothing_whenTheReasonIsMissingOrOfARefusedPatient() throws Exception {
        assertThat(pages.send(archive("rx")).getStatus()).isEqualTo(403);
        when(reasons.find(3)).thenReturn(Optional.of(storedReason(2002)));
        assertThat(pages.send(archive("rx")).getStatus()).isEqualTo(403);
        when(reasons.find(3)).thenReturn(Optional.of(storedReason(null)));
        assertThat(pages.send(archive("rx")).getStatus()).isEqualTo(403);

        verify(reasons, never()).archive(anyInt(), any());
        logActionMock.verifyNoInteractions();
    }

    private void assertShownAgain(MockHttpServletRequest request, String directory, String key) throws Exception {
        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(window(directory));
        assertThat(request.getAttribute("message")).isEqualTo(text(request, key));
        assertThat(request.getAttribute("drugId")).isEqualTo(5);
        assertThat(request.getAttribute("demoNo")).isEqualTo(PATIENT);
        logActionMock.verifyNoInteractions();
    }

    private static String text(MockHttpServletRequest request, String key) {
        return ResourceBundle.getBundle("oscarResources", request.getLocale()).getString(key);
    }

    private static DrugReason storedReason(Integer demographicNo) {
        DrugReason reason = new DrugReason();
        reason.setId(3);
        reason.setDrugId(5);
        reason.setDemographicNo(demographicNo);
        return reason;
    }

    private static String window(String directory) {
        return "/WEB-INF/jsp/" + directory + "/SelectReason.jsp";
    }

    private MockHttpServletRequest archive(String directory) {
        return request("POST", "/" + directory + "/archiveDrugReason", Map.of("reasonId", "3", "archiveReason", "entered in error"));
    }

    private MockHttpServletRequest request(String method, String address, Map<String, String> parameters) {
        MockHttpServletRequest request = pages.signedIn(method, address);
        parameters.forEach(request::setParameter);
        return request;
    }
}
