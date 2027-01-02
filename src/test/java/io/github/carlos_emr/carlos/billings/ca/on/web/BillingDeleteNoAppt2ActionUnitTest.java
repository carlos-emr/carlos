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
package io.github.carlos_emr.carlos.billings.ca.on.web;

import org.springframework.transaction.PlatformTransactionManager;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionAccessService;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionRecordService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionRecordService.UnbillOutcome;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Billing history names a claim for the displayed patient in either mode (#7950).
 * Only the stored status may decide whether it can be unbilled (#4538).
 */
@DisplayName("BillingDeleteNoAppt2Action (Ontario unbill)")
@Tag("unit")
@Tag("billing")
class BillingDeleteNoAppt2ActionUnitTest extends CarlosUnitTestBase {

    private static final String PROVIDER_NO = "999998";

    private MockedStatic<ServletActionContext> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mockitoCloseable;
    private String previousIsNewOnBilling;

    @Mock private SecurityInfoManager mockSecurityInfoManager;
    @Mock private BillingCorrectionRecordService mockCorrectionRecordService;
    @Mock private LoggedInInfo mockLoggedInInfo;

    private BillingCorrectionAccessService access;
    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;

    @BeforeEach
    void setUp() {
        access = createAndRegisterMock(BillingCorrectionAccessService.class);
        createAndRegisterMock(PlatformTransactionManager.class);
        var headers = createAndRegisterMock(BillingONCHeader1Dao.class);
        when(headers.findForUpdate(org.mockito.ArgumentMatchers.anyInt())).thenReturn(new BillingONCHeader1());
        mockitoCloseable = MockitoAnnotations.openMocks(this);
        mockRequest = new MockHttpServletRequest();
        mockRequest.setMethod("POST");
        mockRequest.setParameter("demographic_no", "700052");
        mockResponse = new MockHttpServletResponse();

        servletActionContextMock = mockStatic(ServletActionContext.class);
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(mockRequest);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(mockResponse);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);

        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_billing", "w", "700052")).thenReturn(true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 700052)).thenReturn(true);
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn(PROVIDER_NO);

        previousIsNewOnBilling = CarlosProperties.getInstance().getProperty("isNewONbilling");
    }

    @AfterEach
    void tearDown() throws Exception {
        if (previousIsNewOnBilling == null) {
            CarlosProperties.getInstance().remove("isNewONbilling");
        } else {
            CarlosProperties.getInstance().setProperty("isNewONbilling", previousIsNewOnBilling);
        }
        if (loggedInInfoMock != null) loggedInInfoMock.close();
        if (servletActionContextMock != null) servletActionContextMock.close();
        if (mockitoCloseable != null) mockitoCloseable.close();
    }

    private BillingDeleteNoAppt2Action newAction() {
        return new BillingDeleteNoAppt2Action(
                mockSecurityInfoManager, mockCorrectionRecordService);
    }

    private static void useNewOntarioBilling(boolean enabled) {
        CarlosProperties.getInstance().setProperty("isNewONbilling", String.valueOf(enabled));
    }

    @Test
    void shouldThrowSecurityException_whenBillingWritePrivilegeMissing() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(false);
        mockRequest.setParameter("billing_no", "42");

        BillingDeleteNoAppt2Action action = newAction();

        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_billing)");
        verifyNoInteractions(mockCorrectionRecordService);
    }

    @Test
    void shouldRefuseUnbill_whenLockedHeaderIsOutOfScope() {
        mockRequest.setParameter("billing_no", "42");
        org.mockito.Mockito.doThrow(new SecurityException("Inaccessible claim")).when(access)
                .require(eq(mockLoggedInInfo), any(BillingONCHeader1.class), any(), any());
        assertThatThrownBy(newAction()::execute).isInstanceOf(SecurityException.class);
        verifyNoInteractions(mockCorrectionRecordService);
    }

    @Test
    void shouldRefuseBeforeLoadingTheClaim_whenPatientRecordAccessIsDenied() {
        mockRequest.setParameter("billing_no", "42");
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 700052)).thenReturn(false);

        assertThatThrownBy(newAction()::execute).isInstanceOf(SecurityException.class);
        verifyNoInteractions(mockCorrectionRecordService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"O", "A", "D", "W", "B", "S", " "})
    void shouldRefuseWhateverBillCodeIsPosted_whenServiceReportsBilledOrSettled(String postedCode) {
        when(mockCorrectionRecordService.unbillClaimOfPatient(42, 700052, PROVIDER_NO))
                .thenReturn(UnbillOutcome.REFUSED_BILLED_OR_SETTLED);
        mockRequest.setParameter("billing_no", "42");
        mockRequest.setParameter("billCode", postedCode);

        String result = newAction().execute();

        assertThat(result).isEqualTo("cannotDelete");
        assertThat(mockRequest.getAttribute("cannotDelete")).isEqualTo(Boolean.TRUE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"O", "B", "S", "not-a-status"})
    void shouldDeleteWhateverBillCodeIsPosted_whenServiceAcceptsTheClaim(String postedCode) {
        when(mockCorrectionRecordService.unbillClaimOfPatient(42, 700052, PROVIDER_NO)).thenReturn(UnbillOutcome.DELETED);
        mockRequest.setParameter("billing_no", "42");
        mockRequest.setParameter("billCode", postedCode);

        assertThat(newAction().execute()).isEqualTo(ActionSupport.SUCCESS);
        verify(mockCorrectionRecordService).unbillClaimOfPatient(42, 700052, PROVIDER_NO);
    }

    @Test
    void shouldNotRequireBillCode_whenUnbillingAnUnlockedClaim() {
        when(mockCorrectionRecordService.unbillClaimOfPatient(42, 700052, PROVIDER_NO)).thenReturn(UnbillOutcome.DELETED);
        mockRequest.setParameter("billing_no", "42");

        assertThat(newAction().execute()).isEqualTo(ActionSupport.SUCCESS);
    }

    @Test
    @DisplayName("a repeated Unbill of a claim already unbilled shows success, as the first one did")
    void shouldReturnSuccess_whenTheClaimIsAlreadyUnbilled() {
        when(mockCorrectionRecordService.unbillClaimOfPatient(42, 700052, PROVIDER_NO)).thenReturn(UnbillOutcome.ALREADY_DELETED);
        mockRequest.setParameter("billing_no", "42");

        assertThat(newAction().execute()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(mockRequest.getAttribute("cannotDelete")).isNull();
    }

    @Test
    void shouldReturnError_whenNoClaimHasTheId() {
        when(mockCorrectionRecordService.unbillClaimOfPatient(42, 700052, PROVIDER_NO)).thenReturn(UnbillOutcome.NOT_FOUND);
        mockRequest.setParameter("billing_no", "42");

        assertThat(newAction().execute()).isEqualTo(ActionSupport.ERROR);
        assertThat(mockRequest.getAttribute("cannotDelete")).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "0", "-42", "abc", "4 2", "42; DROP TABLE billing_on_cheader1"})
    void shouldReturnErrorWithoutTouchingAnyClaim_whenBillingNoIsInvalid(String billingNo) {
        mockRequest.setParameter("billing_no", billingNo);
        mockRequest.setParameter("billCode", "O");

        assertThat(newAction().execute()).isEqualTo(ActionSupport.ERROR);
        verifyNoInteractions(mockCorrectionRecordService);
    }

    @Test
    void shouldReturnErrorWithoutTouchingAnyClaim_whenBillingNoIsMissing() {
        mockRequest.setParameter("billCode", "O");

        assertThat(newAction().execute()).isEqualTo(ActionSupport.ERROR);
        verifyNoInteractions(mockCorrectionRecordService);
    }

    @Test
    void shouldLogNoUnsanitizedInput_whenBillingNoCarriesALineBreak() {
        // NumberFormatException's message repeats the raw input; attaching it to the log event
        // would write that input unsanitized (a forged log line).
        mockRequest.setParameter("billing_no", "42\r\nFORGED ENTRY");

        try (LogCapture logCapture = LogCapture.forLogger(BillingDeleteNoAppt2Action.class)) {
            assertThat(newAction().execute()).isEqualTo(ActionSupport.ERROR);

            assertThat(logCapture.events()).isNotEmpty()
                    .allSatisfy(event -> assertThat(event.getThrown()).isNull());
            assertThat(logCapture.messages())
                    .allSatisfy(message -> assertThat(message).doesNotContain("\r").doesNotContain("\n"));
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldUnbillOnlyTheDisplayedPatientsClaim_whenHistoryPostsAnInvoice(boolean newBilling) {
        useNewOntarioBilling(newBilling);
        mockRequest.setParameter("billing_no", "42");
        when(mockCorrectionRecordService.unbillClaimOfPatient(42, 700052, PROVIDER_NO))
                .thenReturn(UnbillOutcome.DELETED);

        assertThat(newAction().execute()).isEqualTo(ActionSupport.SUCCESS);
        verify(mockCorrectionRecordService).unbillClaimOfPatient(42, 700052, PROVIDER_NO);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.NullSource
    @ValueSource(strings = {"", "abc", "-1", "0", "2147483648"})
    void shouldRejectUnbill_whenPatientIsMissingOrInvalid(String patient) {
        mockRequest.setParameter("billing_no", "42");
        mockRequest.removeParameter("demographic_no");
        if (patient != null) {
            mockRequest.setParameter("demographic_no", patient);
        }

        assertThat(newAction().execute()).isEqualTo(ActionSupport.ERROR);
        verifyNoInteractions(mockCorrectionRecordService);
    }

    @Test
    void shouldReturn405WithoutReadingAnything_whenMethodIsGet() {
        mockRequest.setMethod("GET");
        mockRequest.setParameter("billing_no", "42");

        assertThat(newAction().execute()).isEqualTo(ActionSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        verifyNoInteractions(mockCorrectionRecordService);
    }
}
