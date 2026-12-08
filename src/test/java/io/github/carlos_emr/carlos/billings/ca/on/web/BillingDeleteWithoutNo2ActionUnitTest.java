/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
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
        verifyNoInteractions(mockAppointmentArchiveDao, mockAppointmentDao);
    }

    @Test
    void shouldReopenTheAppointment_whenItsClaimsWereUnbilled() {
        Appointment appointment = new Appointment();
        when(mockCorrectionRecordService.unbillAppointmentClaims(APPOINTMENT_NO, PROVIDER_NO))
                .thenReturn(UnbillOutcome.DELETED);
        when(mockAppointmentDao.find(APPOINTMENT_NO)).thenReturn(appointment);

        String result = newAction().execute();

        assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        verify(mockAppointmentArchiveDao).archiveAppointment(appointment);
        verify(mockAppointmentDao).merge(appointment);
        assertThat(appointment.getLastUpdateUser()).isEqualTo(PROVIDER_NO);
    }

    @Test
    void shouldReturnErrorAndLeaveTheAppointment_whenItHasNoLiveClaim() {
        when(mockCorrectionRecordService.unbillAppointmentClaims(APPOINTMENT_NO, PROVIDER_NO))
                .thenReturn(UnbillOutcome.NOT_FOUND);

        String result = newAction().execute();

        assertThat(result).isEqualTo(ActionSupport.ERROR);
        verifyNoInteractions(mockAppointmentArchiveDao, mockAppointmentDao);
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
        verifyNoInteractions(mockAppointmentArchiveDao, mockAppointmentDao);
    }

    private BillingDeleteWithoutNo2Action newAction() {
        return new BillingDeleteWithoutNo2Action(
                mockSecurityInfoManager,
                mockBillingDao,
                mockAppointmentArchiveDao,
                mockAppointmentDao,
                mockCorrectionRecordService);
    }

    private static Billing legacyBilling(int id, String status) {
        Billing billing = mock(Billing.class);
        when(billing.getId()).thenReturn(id);
        when(billing.getStatus()).thenReturn(status);
        return billing;
    }
}
