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

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.billing.CA.dao.BillingDetailDao;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link FluBillingAddController} pinning the gate contract after
 * the conversion from {@code SpringUtils.getBean} field-init to constructor
 * injection.
 *
 * <p>Covered:
 * <ul>
 *   <li>GET request → 405 with {@code Allow: POST}</li>
 *   <li>missing session → {@code SecurityException} before {@code hasPrivilege}</li>
 *   <li>missing privilege → {@code SecurityException}</li>
 *   <li>the bill creator is the session provider, never the posted {@code doccreator} (#7154 F7)</li>
 * </ul>
 *
 * @since 2026-04-29
 */
@DisplayName("FluBillingAddController")
@Tag("unit")
@Tag("billing")
class FluBillingAddControllerUnitTest extends CarlosUnitTestBase {

    private MockedStatic<CurrentRequest> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mockitoCloseable;

    @Mock
    private SecurityInfoManager mockSecurityInfoManager;

    @Mock
    private BillingDao mockBillingDao;

    @Mock
    private BillingDetailDao mockBillingDetailDao;

    @Mock
    private BillingServiceDao mockBillingServiceDao;

    @Mock
    private io.github.carlos_emr.carlos.billings.ca.on.service.FluBillingPersistenceService mockFluBillingPersistenceService;

    @Mock
    private LoggedInInfo mockLoggedInInfo;

    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;

    @BeforeEach
    void setUp() {
        mockitoCloseable = MockitoAnnotations.openMocks(this);

        mockRequest = new MockHttpServletRequest();
        mockResponse = new MockHttpServletResponse();

        servletActionContextMock = mockStatic(CurrentRequest.class);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(mockRequest);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(mockResponse);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);

        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.billing"), eq("w"), isNull()))
                .thenReturn(true);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (loggedInInfoMock != null) loggedInInfoMock.close();
        if (servletActionContextMock != null) servletActionContextMock.close();
        if (mockitoCloseable != null) mockitoCloseable.close();
    }

    private FluBillingAddController newAction() {
        return new FluBillingAddController(
                mockSecurityInfoManager, mockBillingDao, mockBillingDetailDao, mockBillingServiceDao,
                mockFluBillingPersistenceService);
    }

    @Test
    void shouldReturn405WithAllowHeader_whenMethodIsGet() throws Exception {
        mockRequest.setMethod("GET");

        FluBillingAddController action = newAction();

        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(mockResponse.getHeader("Allow")).isEqualTo("POST");
    }

    @Test
    void shouldCheckPrivilegeBeforePostMethodGate_whenMethodIsGet() {
        mockRequest.setMethod("GET");
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.billing"), eq("w"), isNull()))
                .thenReturn(false);

        FluBillingAddController action = newAction();

        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_admin.billing");
    }

    @Test
    void shouldThrowSecurityException_whenSessionMissing() {
        mockRequest.setMethod("POST");
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(null);

        FluBillingAddController action = newAction();

        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("missing session");
    }

    @Test
    void shouldThrowSecurityException_whenLackingPrivilege() {
        mockRequest.setMethod("POST");
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.billing"), eq("w"), isNull()))
                .thenReturn(false);

        FluBillingAddController action = newAction();

        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_admin.billing");
    }

    // --- #7154 F7: the creator is the session provider, not a request parameter ---

    private Billing postFluBill() throws Exception {
        mockRequest.setMethod("POST");
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        mockRequest.setParameter("functionid", "101");
        mockRequest.setParameter("svcCode", "G590A");
        mockRequest.setParameter("providers", "123456##999998");
        mockRequest.setParameter("clinicNo", "1");
        mockRequest.setParameter("appointment_no", "0");
        BillingService fee = new BillingService();
        fee.setValue("12.34");
        when(mockBillingServiceDao.findByServiceCode("G590A")).thenReturn(java.util.List.of(fee));

        assertThat(newAction().execute()).isEqualTo(PageSupport.SUCCESS);

        ArgumentCaptor<Billing> saved = ArgumentCaptor.forClass(Billing.class);
        verify(mockFluBillingPersistenceService).persistFluBilling(saved.capture(), any());
        return saved.getValue();
    }

    @Test
    void shouldRecordTheSessionProviderAsCreator_whenDoccreatorIsPosted() throws Exception {
        mockRequest.setParameter("doccreator", "spoofed");

        assertThat(postFluBill().getCreator()).isEqualTo("999998");
    }

    @Test
    void shouldRecordTheSessionProviderAsCreator_whenDoccreatorIsAbsent() throws Exception {
        assertThat(postFluBill().getCreator()).isEqualTo("999998");
    }
}
