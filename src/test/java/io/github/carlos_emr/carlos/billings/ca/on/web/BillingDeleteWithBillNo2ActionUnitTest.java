/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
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
package io.github.carlos_emr.carlos.billings.ca.on.web;

import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionAccessService;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionRecordService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionRecordService.UnbillOutcome;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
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
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Pins {@code _billing/w} privilege + POST-only contract on the ON
 * delete-by-bill-number action and verifies no DAO writes happen on
 * privilege deny or GET.
 *
 * @since 2026-04-30
 */
@DisplayName("BillingDeleteWithBillNo2Action")
@Tag("unit")
@Tag("billing")
class BillingDeleteWithBillNo2ActionUnitTest extends CarlosUnitTestBase {

    private MockedStatic<ServletActionContext> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mockitoCloseable;

    @Mock private SecurityInfoManager mockSecurityInfoManager;
    @Mock private BillingDao mockBillingDao;
    @Mock private BillingCorrectionRecordService mockCorrectionPrep;
    @Mock private LoggedInInfo mockLoggedInInfo;

    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;

    @BeforeEach
    void setUp() {
        createAndRegisterMock(BillingCorrectionAccessService.class);
        var headers = createAndRegisterMock(BillingONCHeader1Dao.class);
        when(headers.findForUpdate(org.mockito.ArgumentMatchers.anyInt())).thenReturn(new BillingONCHeader1());
        mockitoCloseable = MockitoAnnotations.openMocks(this);
        mockRequest = new MockHttpServletRequest();
        mockResponse = new MockHttpServletResponse();
        mockRequest.setMethod("POST");
        mockRequest.setParameter("demographic_no", "700052");

        servletActionContextMock = mockStatic(ServletActionContext.class);
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(mockRequest);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(mockResponse);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);

        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_billing", "w", "700052")).thenReturn(true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 700052)).thenReturn(true);
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999");
    }

    @AfterEach
    void tearDown() throws Exception {
        if (loggedInInfoMock != null) loggedInInfoMock.close();
        if (servletActionContextMock != null) servletActionContextMock.close();
        if (mockitoCloseable != null) mockitoCloseable.close();
    }

    @Test
    void shouldThrowSecurityException_whenPrivilegeMissing() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(false);
        mockRequest.setParameter("billNo_old", "42");

        BillingDeleteWithBillNo2Action action = new BillingDeleteWithBillNo2Action(
                mockSecurityInfoManager, mockBillingDao, mockCorrectionPrep,
                new BillingOnSave2ActionUnitTest.RecordingTransactionManager());

        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_billing");
        verify(mockBillingDao, never()).merge(any());
        verify(mockCorrectionPrep, never()).deleteBilling(any(), any(), any());
    }

    @Test
    void shouldReturn405_whenGet() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        mockRequest.setMethod("GET");
        mockRequest.setParameter("billNo_old", "42");

        BillingDeleteWithBillNo2Action action = new BillingDeleteWithBillNo2Action(
                mockSecurityInfoManager, mockBillingDao, mockCorrectionPrep,
                new BillingOnSave2ActionUnitTest.RecordingTransactionManager());

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        verify(mockBillingDao, never()).merge(any());
        verify(mockCorrectionPrep, never()).deleteBilling(any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("a stale posted billed status does not decide; the stored status does")
    void shouldUnbillTheNamedClaim_whenOnlyThePostedStatusIsBilled(boolean newBilling) {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        when(mockCorrectionPrep.unbillClaimOfPatient(42, 700052, "999")).thenReturn(UnbillOutcome.DELETED);
        mockRequest.setParameter("billNo_old", "42");
        mockRequest.setParameter("billStatus_old", "B");

        assertThat(executeWithNewOnBilling(newBilling)).isEqualTo(ActionSupport.SUCCESS);
        verify(mockCorrectionPrep).unbillClaimOfPatient(42, 700052, "999");
        verifyNoInteractions(mockBillingDao);
    }

    @Test
    @DisplayName("a new bill's empty old-bill fields leave nothing to replace, not a refusal")
    void shouldReturnSuccess_whenNoBillIsIdentifiedAndStatusIsEmpty() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        // What billingON.jsp posts for a bill with no predecessor: both hidden fields present and empty.
        mockRequest.setParameter("billNo_old", "");
        mockRequest.setParameter("billStatus_old", "");

        BillingDeleteWithBillNo2Action action = new BillingDeleteWithBillNo2Action(
                mockSecurityInfoManager, mockBillingDao, mockCorrectionPrep,
                new BillingOnSave2ActionUnitTest.RecordingTransactionManager());

        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
        verify(mockBillingDao, never()).merge(any());
        verify(mockCorrectionPrep, never()).deleteBilling(any(), any(), any());
    }

    @Test
    @DisplayName("legacy mode: an appointment with no earlier bill and an empty status also has nothing to replace")
    void shouldReturnSuccess_whenAppointmentHasNoBillAndStatusIsEmpty() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        when(mockBillingDao.findForUpdateByAppointmentNo(880)).thenReturn(java.util.Collections.emptyList());
        mockRequest.setParameter("appointment_no", "880");
        mockRequest.setParameter("billNo_old", "");
        mockRequest.setParameter("billStatus_old", "");

        assertThat(executeWithNewOnBilling(false)).isEqualTo(ActionSupport.SUCCESS);
        verify(mockBillingDao, never()).merge(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"B", "B001", "S", ""})
    void shouldReturnCannotDelete_whenAppointmentBillIsProtectedOrHasEmptyStatus(String status) {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        Billing billed = legacyBill(42, status);
        when(mockBillingDao.findForUpdateByAppointmentNo(880)).thenReturn(java.util.List.of(billed));
        mockRequest.setParameter("appointment_no", "880");
        mockRequest.setParameter("billNo_old", "");
        mockRequest.setParameter("billStatus_old", "");

        assertThat(executeWithNewOnBilling(false)).isEqualTo("cannotDelete");
        verify(mockBillingDao, never()).merge(any());
    }

    @Test
    @DisplayName("legacy mode: a bill made without an appointment does not replace the last such bill")
    void shouldLeaveLegacyBillsAlone_whenTheBillHasNoAppointment() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        Billing earlier = legacyBill(42, "O");
        when(mockBillingDao.findForUpdateByAppointmentNo(0)).thenReturn(java.util.List.of(earlier));
        when(mockBillingDao.find(42)).thenReturn(earlier);
        mockRequest.setParameter("appointment_no", "0");
        mockRequest.setParameter("billNo_old", "");
        mockRequest.setParameter("billStatus_old", "");

        assertThat(executeWithNewOnBilling(false)).isEqualTo(ActionSupport.SUCCESS);
        verify(mockBillingDao, never()).findForUpdateByAppointmentNo(anyInt());
        verify(mockBillingDao, never()).merge(any());
    }

    @Test
    @DisplayName("new billing: a bill made without an appointment replaces no claim, whatever legacy bills exist")
    void shouldReplaceNoClaim_whenANewBillHasNoAppointment() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        // A migrated legacy bill made without an appointment, whose id is also a claim's id.
        Billing legacy = legacyBill(42, "O");
        when(mockBillingDao.findForUpdateByAppointmentNo(0)).thenReturn(java.util.List.of(legacy));
        when(mockCorrectionPrep.deleteBilling(anyString(), anyString(), anyString())).thenReturn(true);
        when(mockCorrectionPrep.unbillClaimOfPatient(anyInt(), anyInt(), anyString())).thenReturn(UnbillOutcome.DELETED);
        mockRequest.setParameter("appointment_no", "0");
        mockRequest.setParameter("billNo_old", "");
        mockRequest.setParameter("billStatus_old", "");

        assertThat(executeWithNewOnBilling(true)).isEqualTo(ActionSupport.SUCCESS);
        verify(mockBillingDao, never()).findForUpdateByAppointmentNo(anyInt());
        verify(mockCorrectionPrep, never()).deleteBilling(any(), any(), any());
        verify(mockCorrectionPrep, never()).unbillClaimOfPatient(anyInt(), anyInt(), any());
    }

    @Test
    @DisplayName("new billing: an appointment's legacy bill is not taken for a claim to replace")
    void shouldReplaceNoClaim_whenOnlyALegacyBillHasTheAppointment() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        Billing legacy = legacyBill(42, "O");
        when(mockBillingDao.findForUpdateByAppointmentNo(880)).thenReturn(java.util.List.of(legacy));
        when(mockCorrectionPrep.deleteBilling(anyString(), anyString(), anyString())).thenReturn(true);
        when(mockCorrectionPrep.unbillClaimOfPatient(anyInt(), anyInt(), anyString())).thenReturn(UnbillOutcome.DELETED);
        mockRequest.setParameter("appointment_no", "880");
        mockRequest.setParameter("billNo_old", "");
        mockRequest.setParameter("billStatus_old", "");

        assertThat(executeWithNewOnBilling(true)).isEqualTo(ActionSupport.SUCCESS);
        verify(mockCorrectionPrep, never()).deleteBilling(any(), any(), any());
        verify(mockCorrectionPrep, never()).unbillClaimOfPatient(anyInt(), anyInt(), any());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("the claim the form names is deleted through the locked unbill")
    void shouldUnbillTheNamedClaim_whenItIsOpen(boolean newBilling) {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        when(mockCorrectionPrep.unbillClaimOfPatient(42, 700052, "999")).thenReturn(UnbillOutcome.DELETED);
        mockRequest.setParameter("billNo_old", "42");
        mockRequest.setParameter("billStatus_old", "O");

        assertThat(executeWithNewOnBilling(newBilling)).isEqualTo(ActionSupport.SUCCESS);
        verify(mockCorrectionPrep).unbillClaimOfPatient(42, 700052, "999");
        verifyNoInteractions(mockBillingDao);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("a claim settled since the form was opened is not replaced")
    void shouldRefuseToReplace_whenTheNamedClaimIsSettled(boolean newBilling) {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        when(mockCorrectionPrep.deleteBilling(anyString(), anyString(), anyString())).thenReturn(true);
        when(mockCorrectionPrep.unbillClaimOfPatient(42, 700052, "999")).thenReturn(UnbillOutcome.REFUSED_BILLED_OR_SETTLED);
        mockRequest.setParameter("billNo_old", "42");
        mockRequest.setParameter("billStatus_old", "O");

        assertThat(executeWithNewOnBilling(newBilling)).isEqualTo("cannotDelete");
        verify(mockCorrectionPrep, never()).deleteBilling(any(), any(), any());
        verifyNoInteractions(mockBillingDao);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("a claim already deleted, as read under the lock, leaves nothing to replace")
    void shouldReturnSuccess_whenTheNamedClaimIsAlreadyDeleted(boolean newBilling) {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        when(mockCorrectionPrep.unbillClaimOfPatient(42, 700052, "999")).thenReturn(UnbillOutcome.ALREADY_DELETED);
        mockRequest.setParameter("billNo_old", "42");
        mockRequest.setParameter("billStatus_old", "O");

        assertThat(executeWithNewOnBilling(newBilling)).isEqualTo(ActionSupport.SUCCESS);
        verify(mockCorrectionPrep).unbillClaimOfPatient(42, 700052, "999");
        verify(mockCorrectionPrep, never()).getBillingNoStatusByBillNo(any());
        verify(mockCorrectionPrep, never()).deleteBilling(any(), any(), any());
        verifyNoInteractions(mockBillingDao);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("a form naming no stored claim is an error, not a crash")
    void shouldReturnError_whenTheNamedClaimDoesNotExist(boolean newBilling) {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        when(mockCorrectionPrep.unbillClaimOfPatient(42, 700052, "999")).thenReturn(UnbillOutcome.NOT_FOUND);
        mockRequest.setParameter("billNo_old", "42");
        mockRequest.setParameter("billStatus_old", "O");

        assertThat(executeWithNewOnBilling(newBilling)).isEqualTo(ActionSupport.ERROR);
        verify(mockCorrectionPrep, never()).deleteBilling(any(), any(), any());
        verifyNoInteractions(mockBillingDao);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("a non-numeric claim number is an error and unbills nothing")
    void shouldReturnError_whenTheNamedClaimNumberIsNotANumber(boolean newBilling) {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        mockRequest.setParameter("billNo_old", "4x2");
        mockRequest.setParameter("billStatus_old", "O");

        assertThat(executeWithNewOnBilling(newBilling)).isEqualTo(ActionSupport.ERROR);
        verify(mockCorrectionPrep, never()).unbillClaimOfPatient(anyInt(), anyInt(), any());
        verifyNoInteractions(mockBillingDao);
    }

    @Test
    @DisplayName("legacy mode: an appointment's earlier bill with no stored status is not replaced")
    void shouldReturnCannotDelete_whenTheAppointmentBillHasNoStatus() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        Billing unknown = legacyBill(42, null);
        when(mockBillingDao.findForUpdateByAppointmentNo(880)).thenReturn(java.util.List.of(unknown));
        mockRequest.setParameter("appointment_no", "880");
        mockRequest.setParameter("billNo_old", "");
        mockRequest.setParameter("billStatus_old", "");

        assertThat(executeWithNewOnBilling(false)).isEqualTo("cannotDelete");
        verify(mockBillingDao, never()).merge(any());
    }

    @Test
    void shouldLeaveOtherPatientsLegacyBillAlone_whenItSharesTheNamedClaimNumber() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        Billing other = new Billing();
        other.setDemographicNo(700053);
        other.setStatus("O");
        when(mockBillingDao.find(42)).thenReturn(other);
        when(mockCorrectionPrep.unbillClaimOfPatient(42, 700052, "999")).thenReturn(UnbillOutcome.DELETED);
        mockRequest.setParameter("appointment_no", "880");
        mockRequest.setParameter("billNo_old", "42");
        mockRequest.setParameter("billStatus_old", "");

        assertThat(executeWithNewOnBilling(false)).isEqualTo(ActionSupport.SUCCESS);
        verify(mockCorrectionPrep).unbillClaimOfPatient(42, 700052, "999");
        assertThat(other.getStatus()).isEqualTo("O");
        verifyNoInteractions(mockBillingDao);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "null"})
    void shouldReplaceOnlyTheAppointmentBill_whenLegacyFormNamesNoClaim(String noClaim) {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        Billing existing = legacyBill(42, "O");
        when(mockBillingDao.findForUpdateByAppointmentNo(880)).thenReturn(java.util.List.of(existing));
        mockRequest.setParameter("appointment_no", "880");
        mockRequest.setParameter("billNo_old", noClaim);

        assertThat(executeWithNewOnBilling(false)).isEqualTo(ActionSupport.SUCCESS);
        verify(existing).setStatus("D");
        verify(mockBillingDao).merge(existing);
        verify(mockBillingDao, never()).find(anyInt());
        verifyNoInteractions(mockCorrectionPrep);
    }

    @Test
    void shouldLeaveLegacyBillUntouched_whenAppointmentNowBelongsToAnotherPatient() {
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_billing", "w", null)).thenReturn(true);
        Billing earlier = legacyBill(42, "O");
        when(earlier.getDemographicNo()).thenReturn(700053);
        when(mockBillingDao.findForUpdateByAppointmentNo(880)).thenReturn(java.util.List.of(earlier));
        mockRequest.setParameter("appointment_no", "880");

        assertThat(executeWithNewOnBilling(false)).isEqualTo(ActionSupport.ERROR);
        verify(earlier, never()).setStatus(anyString());
        verify(mockBillingDao, never()).merge(any());
        verifyNoInteractions(mockCorrectionPrep);
    }

    @ParameterizedTest
    @NullAndEmptySource
    void shouldLeaveBillsAlone_whenLegacyFormHasNeitherClaimNorAppointment(String appointment) {
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_billing", "w", null)).thenReturn(true);
        if (appointment != null) {
            mockRequest.setParameter("appointment_no", appointment);
        }

        assertThat(executeWithNewOnBilling(false)).isEqualTo(ActionSupport.SUCCESS);
        verifyNoInteractions(mockBillingDao, mockCorrectionPrep);
    }

    @Test
    void shouldRejectLegacyReplacement_whenAppointmentIsMalformed() {
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_billing", "w", null)).thenReturn(true);
        mockRequest.setParameter("appointment_no", "invalid");

        assertThat(executeWithNewOnBilling(false)).isEqualTo(ActionSupport.ERROR);
        verifyNoInteractions(mockBillingDao, mockCorrectionPrep);
    }

    @Test
    void shouldLeaveLegacyBillUntouched_whenPatientIsMissing() {
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_billing", "w", null)).thenReturn(true);
        Billing earlier = legacyBill(42, "O");
        when(mockBillingDao.findForUpdateByAppointmentNo(880)).thenReturn(java.util.List.of(earlier));
        mockRequest.setParameter("appointment_no", "880");
        mockRequest.removeParameter("demographic_no");

        assertThat(executeWithNewOnBilling(false)).isEqualTo(ActionSupport.ERROR);
        verify(earlier, never()).setStatus(anyString());
        verify(mockBillingDao, never()).merge(any());
    }

    private String executeWithNewOnBilling(boolean newOnBilling) {
        CarlosProperties props = mock(CarlosProperties.class);
        when(props.getProperty("isNewONbilling", "")).thenReturn(newOnBilling ? "true" : "false");
        try (MockedStatic<CarlosProperties> singleton = mockStatic(CarlosProperties.class)) {
            singleton.when(CarlosProperties::getInstance).thenReturn(props);
            return new BillingDeleteWithBillNo2Action(
                    mockSecurityInfoManager, mockBillingDao, mockCorrectionPrep,
                    new BillingOnSave2ActionUnitTest.RecordingTransactionManager()).execute();
        }
    }

    private static Billing legacyBill(int id, String status) {
        Billing bill = mock(Billing.class);
        when(bill.getId()).thenReturn(id);
        when(bill.getDemographicNo()).thenReturn(700052);
        when(bill.getStatus()).thenReturn(status);
        return bill;
    }
}
