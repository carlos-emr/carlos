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

import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionAccessService;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionRecordService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionRecordService.UnbillOutcome;
import io.github.carlos_emr.carlos.commn.dao.AppointmentArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the Ontario schedule unbill ("-B") action, {@link BillingDeleteWithoutNo2Action}.
 *
 * <p>The appointment may be reopened for billing only when none of its claims was billed or
 * settled; every claim counts, not only the last one returned. The locked status check itself is
 * covered against real persistence in {@code BillingCorrectionRecordServiceUnbillIntegrationTest}.</p>
 */
@DisplayName("BillingDeleteWithoutNo2Action (Ontario schedule unbill)")
@Tag("unit")
@Tag("billing")
class BillingDeleteWithoutNo2ActionUnitTest extends CarlosUnitTestBase {

    private static final String PROVIDER_NO = "999998";
    private static final int APPOINTMENT_NO = 456;

    private MockedStatic<ServletActionContext> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mockitoCloseable;
    private String previousNewOnBilling;

    @Mock private SecurityInfoManager mockSecurityInfoManager;
    @Mock private BillingDao mockBillingDao;
    @Mock private AppointmentArchiveDao mockAppointmentArchiveDao;
    @Mock private OscarAppointmentDao mockAppointmentDao;
    @Mock private BillingCorrectionRecordService mockCorrectionRecordService;
    @Mock private LoggedInInfo mockLoggedInInfo;

    private MockHttpServletRequest mockRequest;

    @BeforeEach
    void setUp() {
        createAndRegisterMock(BillingONCHeader1Dao.class);
        createAndRegisterMock(BillingCorrectionAccessService.class);
        mockitoCloseable = MockitoAnnotations.openMocks(this);
        mockRequest = new MockHttpServletRequest();
        mockRequest.setMethod("POST");
        mockRequest.setParameter("appointment_no", String.valueOf(APPOINTMENT_NO));
        mockRequest.setParameter("status", "B");

        servletActionContextMock = mockStatic(ServletActionContext.class);
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(mockRequest);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(new MockHttpServletResponse());

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);

        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn(PROVIDER_NO);

        previousNewOnBilling = CarlosProperties.getInstance().getProperty("isNewONbilling");
        CarlosProperties.getInstance().setProperty("isNewONbilling", "true");
    }

    @AfterEach
    void tearDown() throws Exception {
        if (previousNewOnBilling == null) {
            CarlosProperties.getInstance().remove("isNewONbilling");
        } else {
            CarlosProperties.getInstance().setProperty("isNewONbilling", previousNewOnBilling);
        }
        if (loggedInInfoMock != null) loggedInInfoMock.close();
        if (servletActionContextMock != null) servletActionContextMock.close();
        if (mockitoCloseable != null) mockitoCloseable.close();
    }

    @Test
    void shouldRefuseAndLeaveTheAppointmentBilled_whenAClaimIsBilledOrSettled() {
        when(mockCorrectionRecordService.unbillAppointmentClaims(APPOINTMENT_NO, PROVIDER_NO))
                .thenReturn(UnbillOutcome.REFUSED_BILLED_OR_SETTLED);

        String result = newAction().execute();

        assertThat(result).isEqualTo("cannotDelete");
        assertThat(mockRequest.getAttribute("cannotDelete")).isEqualTo(Boolean.TRUE);
        assertAppointmentLeftAsItWas();
    }

    @Test
    void shouldReopenTheAppointment_whenItsClaimsWereUnbilled() {
        Appointment appointment = new Appointment();
        when(mockCorrectionRecordService.unbillAppointmentClaims(APPOINTMENT_NO, PROVIDER_NO))
                .thenReturn(UnbillOutcome.DELETED);
        when(mockAppointmentDao.findForUpdate(APPOINTMENT_NO)).thenReturn(appointment);

        String result = newAction().execute();

        assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        verify(mockAppointmentArchiveDao).archiveAppointment(appointment);
        verify(mockAppointmentDao).merge(appointment);
        assertThat(appointment.getLastUpdateUser()).isEqualTo(PROVIDER_NO);
        // The stored status is empty here, so the one the schedule posted ("B") is reopened.
        assertThat(appointment.getStatus()).isEqualTo("P");
        assertThat(transactions.commits).isEqualTo(1);
    }

    @Test
    void shouldLockTheAppointmentBeforeReadingItsClaims_whenUnbilling() {
        when(mockCorrectionRecordService.unbillAppointmentClaims(APPOINTMENT_NO, PROVIDER_NO))
                .thenReturn(UnbillOutcome.DELETED);
        when(mockAppointmentDao.findForUpdate(APPOINTMENT_NO)).thenReturn(new Appointment());

        newAction().execute();

        // The bill save takes this lock before it inserts a claim, so this unbill cannot miss a
        // claim being saved and reopen the appointment that save bills.
        InOrder order = inOrder(mockAppointmentDao, mockBillingDao, mockCorrectionRecordService);
        order.verify(mockAppointmentDao).findForUpdate(APPOINTMENT_NO);
        order.verify(mockBillingDao).findByAppointmentNo(APPOINTMENT_NO);
        order.verify(mockCorrectionRecordService).unbillAppointmentClaims(APPOINTMENT_NO, PROVIDER_NO);
        order.verify(mockAppointmentDao).merge(any(Appointment.class));
        verify(mockAppointmentDao, never()).find(anyInt());
    }

    @Test
    void shouldReopenFromTheStoredStatus_whenTheSchedulePostedAnOlderOne() {
        Appointment appointment = new Appointment();
        appointment.setStatus("BS");
        when(mockCorrectionRecordService.unbillAppointmentClaims(APPOINTMENT_NO, PROVIDER_NO))
                .thenReturn(UnbillOutcome.DELETED);
        when(mockAppointmentDao.findForUpdate(APPOINTMENT_NO)).thenReturn(appointment);

        newAction().execute();

        // The schedule posted "B" when it was drawn; the appointment read under the lock says "BS".
        assertThat(appointment.getStatus()).isEqualTo("PS");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " "})
    void shouldLeaveNoStatus_whenTheStoredOneIsBlank(String stored) {
        Appointment appointment = new Appointment();
        appointment.setStatus(stored);
        mockRequest.setParameter("status", "BS");
        when(mockCorrectionRecordService.unbillAppointmentClaims(APPOINTMENT_NO, PROVIDER_NO))
                .thenReturn(UnbillOutcome.DELETED);
        when(mockAppointmentDao.findForUpdate(APPOINTMENT_NO)).thenReturn(appointment);

        assertThat(newAction().execute()).isEqualTo(ActionSupport.SUCCESS);

        // The posted status is what a page showed earlier: it may not mark the visit signed or verified.
        assertThat(appointment.getStatus()).isEmpty();
        assertThat(transactions.commits).isEqualTo(1);
    }

    @Test
    void shouldRollTheUnbilledClaimsBack_whenTheAppointmentCannotBeReopened() {
        Appointment appointment = new Appointment();
        when(mockCorrectionRecordService.unbillAppointmentClaims(APPOINTMENT_NO, PROVIDER_NO))
                .thenReturn(UnbillOutcome.DELETED);
        when(mockAppointmentDao.findForUpdate(APPOINTMENT_NO)).thenReturn(appointment);
        doThrow(new IllegalStateException("Synthetic appointment write failure")).when(mockAppointmentDao).merge(appointment);
        BillingDeleteWithoutNo2Action action = newAction();

        assertThatThrownBy(action::execute).isInstanceOf(IllegalStateException.class);

        // The claims and the appointment commit together: a claim is never left unbilled while
        // its appointment still shows as billed.
        assertThat(transactions.rollbacks).isEqualTo(1);
        assertThat(transactions.commits).isZero();
    }

    @Test
    void shouldReturnErrorAndLeaveTheAppointment_whenItHasNoLiveClaim() {
        when(mockCorrectionRecordService.unbillAppointmentClaims(APPOINTMENT_NO, PROVIDER_NO))
                .thenReturn(UnbillOutcome.NOT_FOUND);

        String result = newAction().execute();

        assertThat(result).isEqualTo(ActionSupport.ERROR);
        assertAppointmentLeftAsItWas();
    }

    /** Only the lock touched the appointment, and the transaction rolled back. */
    private void assertAppointmentLeftAsItWas() {
        verifyNoInteractions(mockAppointmentArchiveDao);
        verify(mockAppointmentDao, never()).merge(any(Appointment.class));
        assertThat(transactions.rollbacks).isEqualTo(1);
        assertThat(transactions.commits).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"B", "S"})
    void shouldRefuseBeforeUnbillingAnyClaim_whenAnEarlierLegacyBillingRowIsBilledOrSettled(String lockedStatus) {
        // The billed or settled row comes first; the last row is still open.
        // Built before stubbing the DAO: Mockito refuses a stub made while another is unfinished.
        List<Billing> rows = List.of(legacyBilling(11, lockedStatus), legacyBilling(12, "O"));
        when(mockBillingDao.findByAppointmentNo(APPOINTMENT_NO)).thenReturn(rows);

        String result = newAction().execute();

        assertThat(result).isEqualTo("cannotDelete");
        verify(mockCorrectionRecordService, never()).unbillAppointmentClaims(APPOINTMENT_NO, PROVIDER_NO);
        assertAppointmentLeftAsItWas();
    }

    private final BillingOnSave2ActionUnitTest.RecordingTransactionManager transactions =
            new BillingOnSave2ActionUnitTest.RecordingTransactionManager();

    private BillingDeleteWithoutNo2Action newAction() {
        return new BillingDeleteWithoutNo2Action(
                mockSecurityInfoManager,
                mockBillingDao,
                mockAppointmentArchiveDao,
                mockAppointmentDao,
                mockCorrectionRecordService,
                transactions);
    }

    private static Billing legacyBilling(int id, String status) {
        Billing billing = mock(Billing.class);
        when(billing.getId()).thenReturn(id);
        when(billing.getStatus()).thenReturn(status);
        return billing;
    }
}
