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
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.nio.file.Files;
import java.nio.file.Path;

import io.github.carlos_emr.BillingBean;
import io.github.carlos_emr.BillingDataBean;
import io.github.carlos_emr.BillingPatientDataBean;
import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * The BC correction submit applies exactly the correction its review page shows, once, and only
 * by POST (issue #7114).
 *
 * <p>Two invoices corrected in two windows of one login used to share one set of session beans,
 * so Submit in the first window applied the second window's correction. Each correction is now
 * staged under its own key ({@link BcCorrectionStaging}) and the review page posts that key with a
 * once-only token.</p>
 *
 * @since 2026-04-30
 */
@DisplayName("BillingCorrectionSubmitController (BC)")
@Tag("unit")
@Tag("billing")
class BillingCorrectionSubmitControllerUnitTest extends CarlosUnitTestBase {

    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mockitoCloseable;

    @Mock private SecurityInfoManager mockSecurityInfoManager;
    @Mock private BillingCorrectionSubmitService mockSubmitService;
    @Mock private LoggedInInfo mockLoggedInInfo;

    private final MockHttpSession session = new MockHttpSession();
    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;

    @BeforeEach
    void setUp() {
        mockitoCloseable = MockitoAnnotations.openMocks(this);
        newRequest("POST");

        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        registerMock(BillingCorrectionSubmitService.class, mockSubmitService);
        when(mockSubmitService.invoicePatient(101)).thenReturn(42);
        when(mockSubmitService.invoicePatient(202)).thenReturn(42);
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_billing", "w", "42")).thenReturn(true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 42)).thenReturn(true);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (loggedInInfoMock != null) loggedInInfoMock.close();
        if (mockitoCloseable != null) mockitoCloseable.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldApplyNothing_whenNotPosted(String method) throws Exception {
        String key = stage("101");
        newRequest(method);
        post(key, review(key));

        DeclaredMethods.refuse(newController(BillingCorrectionSubmitController.class), "execute", mockRequest, mockResponse);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(mockResponse.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(mockSubmitService);
    }

    @Test
    void shouldThrowSecurityException_whenPrivilegeMissing() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(false);
        String key = stage("101");
        post(key, review(key));

        assertThatThrownBy(() -> DeclaredRights.check(newController(BillingCorrectionSubmitController.class), "execute", mockSecurityInfoManager, mockRequest))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_billing");
        verifyNoInteractions(mockSubmitService);
    }

    @Test
    void shouldApplyTheCorrectionItsReviewShows_whenAnotherWindowValidatedOneSince() throws Exception {
        String first = stage("101");
        String firstToken = review(first);
        // The second window validates and reviews another invoice before the first submits.
        String second = stage("202");
        review(second);

        post(first, firstToken);
        assertThat(newController(BillingCorrectionSubmitController.class).execute(mockRequest, mockResponse)).isEqualTo(PageSupport.SUCCESS);

        ArgumentCaptor<BillingDataBean> applied = ArgumentCaptor.forClass(BillingDataBean.class);
        verify(mockSubmitService).submit(eq("999998"), applied.capture(), any(BillingBean.class),
                eq("state-101"), any(FormSubmissionGuard.Claim.class));
        assertThat(applied.getValue().getBilling_no()).isEqualTo("101");
        // Submitted: gone; the other window's correction is still waiting.
        assertThat(BcCorrectionStaging.find(mockRequest)).isNull();
        newRequest("POST");
        mockRequest.setParameter(BcCorrectionStaging.KEY_PARAMETER, second);
        assertThat(BcCorrectionStaging.find(mockRequest).data().getBilling_no()).isEqualTo("202");
    }

    @Test
    void shouldWriteNothingAndEndOnSuccess_whenASubmittedReviewIsPostedAgain() throws Exception {
        String key = stage("101");
        String token = review(key);
        post(key, token);
        assertThat(newController(BillingCorrectionSubmitController.class).execute(mockRequest, mockResponse)).isEqualTo(PageSupport.SUCCESS);

        newRequest("POST");
        post(key, token);
        assertThat(newController(BillingCorrectionSubmitController.class).execute(mockRequest, mockResponse)).isEqualTo(PageSupport.SUCCESS);

        verify(mockSubmitService, times(1)).submit(anyString(), any(), any(), any(), any());
    }

    @Test
    void shouldRefuseWithConflict_whenThePostCarriesNoToken() throws Exception {
        String key = stage("101");
        post(key, null);

        assertThat(newController(BillingCorrectionSubmitController.class).execute(mockRequest, mockResponse)).isEqualTo(FormSubmissionGuard.REFUSED_RESULT);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        verifyNoInteractions(mockSubmitService);
    }

    @Test
    void shouldRefuseWithConflict_whenTheTokenWasIssuedForAnotherCorrection() throws Exception {
        String first = stage("101");
        String second = stage("202");
        post(first, review(second));

        assertThat(newController(BillingCorrectionSubmitController.class).execute(mockRequest, mockResponse)).isEqualTo(FormSubmissionGuard.REFUSED_RESULT);
        verifyNoInteractions(mockSubmitService);
    }

    @Test
    void shouldReportAnExpiredCorrection_whenTheKeyNamesNothingStaged() throws Exception {
        String key = "AAAAAAAAAAAAAAAAAAAAAA";
        post(key, review(key));

        assertThat(newController(BillingCorrectionSubmitController.class).execute(mockRequest, mockResponse)).isEqualTo(PageSupport.ERROR);
        assertThat(mockRequest.getAttribute(BillingCorrectionSubmitController.EXPIRED_ATTRIBUTE)).isEqualTo(Boolean.TRUE);
        assertThat(mockRequest.getAttribute("correctionError")).isEqualTo(Boolean.TRUE);
        verifyNoInteractions(mockSubmitService);
    }

    @Test
    void shouldDropTheCorrection_whenTheInvoiceChangedSinceItStarted() throws Exception {
        String key = stage("101");
        post(key, review(key));
        doThrow(new BillingCorrectionSubmitService.StaleCorrectionException())
                .when(mockSubmitService).submit(anyString(), any(), any(), any(), any());

        assertThat(newController(BillingCorrectionSubmitController.class).execute(mockRequest, mockResponse)).isEqualTo(PageSupport.ERROR);
        assertThat(mockRequest.getAttribute(BillingCorrectionSubmitController.STALE_ATTRIBUTE)).isEqualTo(Boolean.TRUE);
        assertThat(BcCorrectionStaging.find(mockRequest)).isNull();
    }

    static Stream<RuntimeException> malformedCorrections() {
        return Stream.of(new NumberFormatException("synthetic billing number"),
                new ArrayIndexOutOfBoundsException("synthetic service line"));
    }

    @ParameterizedTest
    @MethodSource("malformedCorrections")
    void shouldReportTheCorrectionError_whenTheCorrectionCannotBeApplied(RuntimeException malformed) throws Exception {
        String key = stage("101");
        post(key, review(key));
        doThrow(malformed).when(mockSubmitService).submit(anyString(), any(), any(), any(), any());

        assertThat(newController(BillingCorrectionSubmitController.class).execute(mockRequest, mockResponse)).isEqualTo(PageSupport.ERROR);

        assertThat(mockRequest.getAttribute("correctionError")).isEqualTo(Boolean.TRUE);
        assertThat(mockRequest.getAttribute(BillingCorrectionSubmitController.STALE_ATTRIBUTE)).isNull();
        assertThat(mockRequest.getAttribute(BillingCorrectionSubmitController.EXPIRED_ATTRIBUTE)).isNull();
    }

    @Test
    void shouldKeepCorrectionSubmitMutationsTransactional_forArchitectureContract() {
        assertThat(BillingCorrectionSubmitService.class.getAnnotation(Transactional.class))
                .isNotNull();
    }

    @Test
    void shouldCarryTheCorrectionKeyAndTokenThroughTheReviewPage_forPerWindowState() throws Exception {
        String bcJsp = "src/main/webapp/WEB-INF/jsp/billing/CA/BC/";
        String review = Files.readString(Path.of(bcJsp + "billingCorrectionReview.jsp"));
        assertThat(review)
                .doesNotContain("scope=\"session\"")
                .contains("name=\"correctionKey\"")
                .contains("name=\"carlosFormSubmission\"");
        String valid = Files.readString(Path.of(bcJsp + "billingCorrectionValid.jsp"));
        assertThat(valid)
                .doesNotContain("session.setAttribute(")
                .contains("BcCorrectionStaging.stage(");
        assertThat(Files.readString(Path.of(bcJsp + "billingCorrection.jsp")))
                .contains("name=\"correctionRowState\"");
    }

    /** Stages a validated correction of {@code billingNo} in this login's session. */
    private String stage(String billingNo) {
        BillingDataBean data = new BillingDataBean();
        data.setBilling_no(billingNo);
        MockHttpServletRequest validation = new MockHttpServletRequest();
        validation.setSession(session);
        return BcCorrectionStaging.stage(validation, new BcCorrectionStaging.StagedCorrection(
                new BillingBean(), data, new BillingPatientDataBean(), "state-" + billingNo));
    }

    /** The token the review page of {@code key} renders, as {@link ViewBillingCorrectionReviewController} issues it. */
    private String review(String key) {
        return FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.BILLING_BC_CORRECTION, key);
    }

    private void post(String key, String token) {
        mockRequest.setParameter(BcCorrectionStaging.KEY_PARAMETER, key);
        if (token != null) {
            mockRequest.setParameter(FormSubmissionGuard.PARAMETER, token);
        }
    }

    private void newRequest(String method) {
        mockRequest = new MockHttpServletRequest();
        mockRequest.setMethod(method);
        mockRequest.setSession(session);
        mockResponse = new MockHttpServletResponse();
    }
}
