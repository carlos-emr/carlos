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

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import io.github.carlos_emr.BillingBean;
import io.github.carlos_emr.BillingDataBean;
import io.github.carlos_emr.BillingPatientDataBean;
import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * The BC correction's entry, validation and review gates carry the per-window correction and the
 * state of the invoice it started from (issue #7114).
 *
 * @since 2026-12-09
 */
@DisplayName("BC billing correction gates")
@Tag("unit")
@Tag("billing")
class BcCorrectionGatesUnitTest extends CarlosUnitTestBase {

    private static final String STATE = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";

    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mockitoCloseable;

    @Mock private SecurityInfoManager securityInfoManager;
    @Mock private BillingCorrectionSubmitService submitService;
    @Mock private LoggedInInfo loggedInInfo;

    private final MockHttpSession session = new MockHttpSession();
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @BeforeEach
    void setUp() {
        mockitoCloseable = MockitoAnnotations.openMocks(this);
        request.setSession(session);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(BillingCorrectionSubmitService.class, submitService);
        when(submitService.invoicePatient(4242)).thenReturn(101);
        when(submitService.invoicePatient(Integer.MAX_VALUE)).thenReturn(101);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", "101")).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 101)).thenReturn(true);
        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
    }

    @AfterEach
    void tearDown() throws Exception {
        loggedInInfoMock.close();
        mockitoCloseable.close();
    }

    private ViewBillingCorrectionValidController validation() {
        return new ViewBillingCorrectionValidController(securityInfoManager, submitService);
    }

    private ViewBillingCorrectionController entryPage() {
        return new ViewBillingCorrectionController(securityInfoManager, submitService);
    }

    @Test
    void shouldHandTheEntryPageTheInvoiceState_whenItShowsAnInvoice() throws Exception {
        request.setParameter("billing_no", "4242");
        when(submitService.rowState(4242)).thenReturn(STATE);

        assertThat(entryPage().execute(request)).isEqualTo(PageSupport.SUCCESS);
        assertThat(request.getAttribute(BcCorrectionStaging.ROW_STATE_ATTRIBUTE)).isEqualTo(STATE);
        assertThat(request.getAttribute(BcCorrectionStaging.INVOICE_NUMBER_ATTRIBUTE)).isEqualTo(4242);
    }

    @Test
    void shouldHandTheEntryPageTheInvoiceState_whenTheInvoiceNumberHasTenDigits() throws Exception {
        request.setParameter("billing_no", " 2147483647 ");
        when(submitService.rowState(Integer.MAX_VALUE)).thenReturn(STATE);

        assertThat(entryPage().execute(request))
                .isEqualTo(PageSupport.SUCCESS);
        assertThat(request.getAttribute(BcCorrectionStaging.ROW_STATE_ATTRIBUTE)).isEqualTo(STATE);
        // The page uses this number, not the posted text, which it could not parse with the spaces.
        assertThat(request.getAttribute(BcCorrectionStaging.INVOICE_NUMBER_ATTRIBUTE))
                .isEqualTo(Integer.MAX_VALUE);
    }

    @Test
    void shouldShowTheEmptyPage_whenNoInvoiceHasTheTypedNumber() throws Exception {
        request.setParameter("billing_no", "999");

        assertThat(entryPage().execute(request)).isEqualTo(PageSupport.SUCCESS);
        assertThat(request.getAttribute(BcCorrectionStaging.ROW_STATE_ATTRIBUTE)).isNull();
        assertThat(request.getAttribute(BcCorrectionStaging.INVOICE_NUMBER_ATTRIBUTE)).isEqualTo(999);
    }

    @Test
    void shouldRefuseTheInvoice_whenItNamesNoPatient() {
        request.setParameter("billing_no", "77");
        when(submitService.rowState(77)).thenReturn(STATE);

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> entryPage().execute(request))
                .isInstanceOf(SecurityException.class);
        assertThat(request.getAttribute(BcCorrectionStaging.ROW_STATE_ATTRIBUTE)).isNull();
    }

    @Test
    void shouldReadNoInvoice_whenTheNumberIsPastTheLargestInvoiceNumber() throws Exception {
        request.setParameter("billing_no", "2147483648");

        assertThat(entryPage().execute(request))
                .isEqualTo(PageSupport.SUCCESS);
        verify(submitService, never()).rowState(anyInt());
        assertThat(request.getAttribute(BcCorrectionStaging.INVOICE_NUMBER_ATTRIBUTE)).isNull();
    }

    @Test
    void shouldReadNoInvoice_whenTheEntryPageOnlySearches() throws Exception {
        request.setParameter("billing_no", "");

        assertThat(entryPage().execute(request)).isEqualTo(PageSupport.SUCCESS);
        verify(submitService, never()).rowState(anyInt());
        assertThat(request.getAttribute(BcCorrectionStaging.INVOICE_NUMBER_ATTRIBUTE)).isNull();
    }

    @ParameterizedTest(name = "billing_no=[{0}]")
    @NullSource
    @ValueSource(strings = {" ", "abc", "12a", "-5", "1.5", "+7"})
    void shouldReadNoInvoice_whenTheNumberIsAbsentOrNotDigits(String billingNo) throws Exception {
        if (billingNo != null) {
            request.setParameter("billing_no", billingNo);
        }

        // The page then only asks for an invoice. When it parsed the text itself, most of these failed
        // with HTTP 500; "-5" showed the empty page and "+7" opened invoice 7.
        assertThat(entryPage().execute(request))
                .isEqualTo(PageSupport.SUCCESS);
        verify(submitService, never()).rowState(anyInt());
        assertThat(request.getAttribute(BcCorrectionStaging.INVOICE_NUMBER_ATTRIBUTE)).isNull();
        assertThat(request.getAttribute(BcCorrectionStaging.ROW_STATE_ATTRIBUTE)).isNull();
    }

    @Test
    void shouldRefuseTheValidation_whenNotPosted() throws Exception {
        request.setMethod("GET");

        DeclaredMethods.refuse(validation(), "execute", request, response);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        verifyNoInteractions(submitService);
    }

    @Test
    void shouldKeepTheStateTheEntryPageRead_whenTheValidationIsPosted() {
        request.setMethod("POST");
        request.setParameter("xml_billing_no", "4242");
        request.setParameter(BcCorrectionStaging.ROW_STATE_ATTRIBUTE, STATE);

        assertThat(validation().execute(request, response)).isEqualTo(PageSupport.SUCCESS);
        assertThat(request.getAttribute(BcCorrectionStaging.ROW_STATE_ATTRIBUTE)).isEqualTo(STATE);
        verify(submitService, never()).rowState(anyInt());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "<not a state>"})
    void shouldRejectValidation_whenRowStateIsMissingOrMalformed(String state) {
        request.setMethod("POST");
        request.setParameter("xml_billing_no", "4242");
        if (state != null) request.setParameter(BcCorrectionStaging.ROW_STATE_ATTRIBUTE, state);

        assertThat(validation().execute(request, response)).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(submitService);
    }

    @Test
    void shouldRejectValidation_whenThePostedInvoiceNumberIsNotANumber() {
        request.setMethod("POST");
        request.setParameter("xml_billing_no", "FAKE-NUMBER");
        request.setParameter(BcCorrectionStaging.ROW_STATE_ATTRIBUTE, STATE);

        assertThat(validation().execute(request, response)).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(submitService);
    }

    @Test
    void shouldRejectValidation_whenTheInvoiceNamesNoPatient() {
        request.setMethod("POST");
        request.setParameter("xml_billing_no", "4242");
        request.setParameter(BcCorrectionStaging.ROW_STATE_ATTRIBUTE, STATE);
        when(submitService.invoicePatient(4242)).thenReturn(null);

        assertThatThrownBy(() -> validation().execute(request, response)).isInstanceOf(SecurityException.class);
    }

    @Test
    void shouldNotOpenTheInvoice_whenItsPatientIsLocked() {
        request.setParameter("billing_no", "4242");
        when(submitService.rowState(4242)).thenReturn(STATE);
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 101)).thenReturn(false);

        assertThatThrownBy(() -> entryPage().execute(request)).isInstanceOf(SecurityException.class);
        assertThat(request.getAttribute(BcCorrectionStaging.ROW_STATE_ATTRIBUTE)).isNull();
        assertThat(request.getAttribute(BcCorrectionStaging.INVOICE_NUMBER_ATTRIBUTE)).isNull();
    }

    @Test
    void shouldRejectValidation_whenInvoicePatientIsLocked() {
        request.setMethod("POST");
        request.setParameter("xml_billing_no", "4242");
        request.setParameter(BcCorrectionStaging.ROW_STATE_ATTRIBUTE, STATE);
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 101)).thenReturn(false);
        assertThatThrownBy(() -> validation().execute(request, response)).isInstanceOf(SecurityException.class);
    }

    @Test
    void shouldShowTheStagedCorrection_whenTheReviewNamesItsKey() throws Exception {
        BillingDataBean data = new BillingDataBean();
        data.setBilling_no("4242");
        BillingBean lines = new BillingBean();
        BillingPatientDataBean patient = new BillingPatientDataBean();
        String key = BcCorrectionStaging.stage(request,
                new BcCorrectionStaging.StagedCorrection(lines, data, patient, STATE));
        request.setParameter(BcCorrectionStaging.KEY_PARAMETER, key);

        assertThat(newController(ViewBillingCorrectionReviewController.class).execute(request)).isEqualTo(PageSupport.SUCCESS);
        assertThat(request.getAttribute("billingDataBean")).isSameAs(data);
        assertThat(request.getAttribute("billing")).isSameAs(lines);
        assertThat(request.getAttribute("billingPatientDataBean")).isSameAs(patient);
        assertThat(request.getAttribute(BcCorrectionStaging.KEY_PARAMETER)).isEqualTo(key);
        assertThat(session.getAttribute("billingDataBean")).isNull();
        // The page's token claims for exactly this correction.
        String token = (String) request.getAttribute("formSubmissionToken");
        assertThat(FormSubmissionGuard.attempt(session, token, FormSubmissionGuard.Scope.BILLING_BC_CORRECTION, key, 0)
                .verdict()).isEqualTo(FormSubmissionGuard.Verdict.PROCEED);
    }

    @Test
    void shouldReportAnExpiredCorrection_whenTheReviewKeyNamesNothingStaged() throws Exception {
        request.setParameter(BcCorrectionStaging.KEY_PARAMETER, "AAAAAAAAAAAAAAAAAAAAAA");

        assertThat(newController(ViewBillingCorrectionReviewController.class).execute(request)).isEqualTo(PageSupport.ERROR);
        assertThat(request.getAttribute(BcCorrectionStaging.EXPIRED_ATTRIBUTE)).isEqualTo(Boolean.TRUE);
        assertThat(request.getAttribute("correctionError")).isEqualTo(Boolean.TRUE);
        assertThat(request.getAttribute("billingDataBean")).isNull();
    }
}
