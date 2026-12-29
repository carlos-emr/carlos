/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.gate;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.RxSourceVersionValidator;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxPreviewSnapshot;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * {@link ViewPreview2Controller}: the read-only print preview gate, bound to the explicitly requested saved prescription.
 */
@Tag("unit")
@Tag("prescription")
@Tag("security")
@DisplayName("ViewPreview2Controller patient authorisation")
class ViewPreview2ControllerUnitTest extends CarlosUnitTestBase {

    private static final int DEMOGRAPHIC_NO = 42;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private SecurityInfoManager securityInfoManager;
    private LoggedInInfo loggedInInfo;
    private MockedStatic<CurrentRequest> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest("GET", "/rx/ViewPreview2");
        request.addParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        response = new MockHttpServletResponse();
        RxSessionBeanResolver.activate(request, DEMOGRAPHIC_NO, "doctor");
        securityInfoManager = mock(SecurityInfoManager.class);
        loggedInInfo = mock(LoggedInInfo.class);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_rx"), eq("r"), isNull())).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_rx", "r", DEMOGRAPHIC_NO)).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, DEMOGRAPHIC_NO)).thenReturn(true);

        servletActionContextMock = mockStatic(CurrentRequest.class);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);
    }

    @AfterEach
    void tearDown() {
        loggedInInfoMock.close();
        servletActionContextMock.close();
    }

    @Test
    @DisplayName("should forward to the page when the caller is authorised for the named patient")
    void shouldForward_whenNamedPatientIsAuthorised() throws Exception {
        assertThat(newController(ViewPreview2Controller.class).execute()).isEqualTo(PageSupport.SUCCESS);
    }

    @Test
    @DisplayName("should refuse the page without global _rx read")
    void shouldThrow_whenGlobalPrivilegeIsDenied() {
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_rx"), eq("r"), isNull())).thenReturn(false);

        ViewPreview2Controller action = newController(ViewPreview2Controller.class);
        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_rx)");
    }

    @Test
    @DisplayName("should refuse a patient the caller lacks _rx r for, despite the global privilege")
    void shouldThrow_whenPatientLevelPrivilegeIsDenied() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_rx", "r", DEMOGRAPHIC_NO)).thenReturn(false);

        ViewPreview2Controller action = newController(ViewPreview2Controller.class);
        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_rx)");
    }

    @Test
    @DisplayName("should refuse a patient whose chart the caller may not open")
    void shouldThrow_whenPatientRecordAccessIsDenied() {
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, DEMOGRAPHIC_NO)).thenReturn(false);

        ViewPreview2Controller action = newController(ViewPreview2Controller.class);
        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_rx)");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"unchanged", "unsigned", "voided", "row updated",
            "signature changed", "notes changed", "line removed", "no lines", "reprinted", "original date changed"})
    void shouldCheckTheSavedPrescriptionBeforeBrowserPrint(String scenario) throws Exception {
        request.addParameter("scriptId", "7");
        var bean = new RxSessionBean();
        bean.setDemographicNo(DEMOGRAPHIC_NO);
        bean.setProviderNo("doctor");
        var first = new RxPrescriptionData.Prescription(4, "doctor", DEMOGRAPHIC_NO);
        first.setSourceRowVersion(2L);
        if (!"unsigned".equals(scenario)) first.setDigitalSignatureId(8);
        var second = mock(RxPrescriptionData.Prescription.class);
        when(second.getDrugId()).thenReturn(9);
        bean.getStashList().add(first);
        bean.getStashList().add(second);
        var reviewed = new RxPreviewSnapshot(bean, "7", "notes");
        request.addHeader("X-Carlos-Rx-Print-Review", reviewed.printReview());
        request.addHeader("X-Carlos-Rx-Signature", "unsigned".equals(scenario) ? "unsigned" : "8");
        request.addHeader("X-Carlos-Rx-Comment-Hash", RxSourceVersionValidator.commentDigest("notes"));
        if ("voided".equals(scenario)) when(second.isVoidedOrSuperseded()).thenReturn(true);
        if ("row updated".equals(scenario)) first.setSourceRowVersion(3L);
        if ("reprinted".equals(scenario)) first.setNumPrints(first.getNumPrints() + 1);
        if ("original date changed".equals(scenario)) first.setPrintDate(java.sql.Date.valueOf("2026-02-14"));
        if ("signature changed".equals(scenario)) first.setDigitalSignatureId(11);
        if ("line removed".equals(scenario)) bean.getStashList().remove(second);
        if ("no lines".equals(scenario)) bean.getStashList().clear();
        var current = new RxPreviewSnapshot(bean, "7", "notes changed".equals(scenario) ? "edited" : "notes");
        try (var snapshots = mockStatic(RxPreviewSnapshot.class)) {
            snapshots.when(() -> RxPreviewSnapshot.load(DEMOGRAPHIC_NO, "7")).thenReturn(current);
            assertThat(newController(ViewPreview2Controller.class).execute()).isEqualTo(PageSupport.NONE);
            boolean allowed = "unchanged".equals(scenario) || "unsigned".equals(scenario);
            assertThat(response.getStatus()).isEqualTo(allowed ? 204 : 409);
            assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
            assertThat(response.getContentAsByteArray()).isEmpty();
        }
    }

    @Test
    void shouldPinExplicitSavedScript_despiteDifferentSessionStaging() throws Exception {
        request.addParameter("scriptId", "7");
        RxPreviewSnapshot expected = new RxPreviewSnapshot(new RxSessionBean(), "7", "notes");
        try (var snapshots = mockStatic(RxPreviewSnapshot.class)) {
            snapshots.when(() -> RxPreviewSnapshot.load(DEMOGRAPHIC_NO, "7")).thenReturn(expected);
            assertThat(newController(ViewPreview2Controller.class).execute()).isEqualTo(PageSupport.SUCCESS);
            assertThat(request.getAttribute(RxPreviewSnapshot.REQUEST_ATTRIBUTE)).isSameAs(expected);
        }
    }

    @Test
    void shouldRefuseWithoutSessionFallback_whenScriptIsMissingOrForeign() throws Exception {
        request.addParameter("scriptId", "7");
        try (var snapshots = mockStatic(RxPreviewSnapshot.class)) {
            assertThat(newController(ViewPreview2Controller.class).execute()).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(404);
            assertThat(request.getAttribute(RxPreviewSnapshot.REQUEST_ATTRIBUTE)).isNull();
        }
    }

    @Test
    void shouldRefuseWithoutSessionFallback_whenScriptIsMalformed() throws Exception {
        request.addParameter("scriptId", "bad");
        try (var snapshots = mockStatic(RxPreviewSnapshot.class)) {
            snapshots.when(() -> RxPreviewSnapshot.load(DEMOGRAPHIC_NO, "bad"))
                    .thenThrow(new IllegalArgumentException());
            assertThat(newController(ViewPreview2Controller.class).execute()).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(400);
        }
    }
}
