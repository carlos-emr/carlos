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

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.BillingPaymentTypeDao;
import io.github.carlos_emr.carlos.commn.model.BillingPaymentType;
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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link UpdatePaymentTypeController}.
 *
 * @since 2026-04-27
 */
@DisplayName("UpdatePaymentTypeController")
@Tag("unit")
@Tag("billing")
class UpdatePaymentTypeControllerUnitTest extends CarlosUnitTestBase {

    private MockedStatic<CurrentRequest> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mockitoCloseable;

    @Mock private SecurityInfoManager mockSecurityInfoManager;
    @Mock private LoggedInInfo mockLoggedInInfo;
    @Mock private BillingPaymentTypeDao mockDao;

    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;

    @BeforeEach
    void setUp() {
        mockitoCloseable = MockitoAnnotations.openMocks(this);
        mockRequest = new MockHttpServletRequest();
        mockResponse = new MockHttpServletResponse();
        mockRequest.setMethod("POST");

        servletActionContextMock = mockStatic(CurrentRequest.class);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(mockRequest);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(mockResponse);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);

        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (loggedInInfoMock != null) loggedInInfoMock.close();
        if (servletActionContextMock != null) servletActionContextMock.close();
        if (mockitoCloseable != null) mockitoCloseable.close();
    }

    @Test
    void shouldRenameAndReturnRet0_whenOldExistsAndNewDoesNotCollide() throws Exception {
        mockRequest.setParameter("oldPaymentType", "CHEQUE");
        mockRequest.setParameter("paymentType", "BANK_TRANSFER");

        BillingPaymentType existing = new BillingPaymentType();
        existing.setPaymentType("CHEQUE");
        when(mockDao.getPaymentTypeByName("CHEQUE")).thenReturn(existing);
        when(mockDao.getPaymentTypeByName("BANK_TRANSFER")).thenReturn(null);

        UpdatePaymentTypeController action = new UpdatePaymentTypeController(mockSecurityInfoManager, mockDao);
        assertThat(action.execute()).isNull();

        verify(mockDao, times(1)).merge(any(BillingPaymentType.class));
        assertThat(existing.getPaymentType()).isEqualTo("BANK_TRANSFER");
        assertThat(mockResponse.getContentAsString()).contains("\"ret\":\"0\"");
    }

    @Test
    void shouldReturnRet1_whenOldDoesNotExist() throws Exception {
        mockRequest.setParameter("oldPaymentType", "GHOST");
        mockRequest.setParameter("paymentType", "NEW");
        when(mockDao.getPaymentTypeByName("GHOST")).thenReturn(null);

        UpdatePaymentTypeController action = new UpdatePaymentTypeController(mockSecurityInfoManager, mockDao);
        action.execute();

        verify(mockDao, never()).merge(any(BillingPaymentType.class));
        assertThat(mockResponse.getContentAsString()).contains("\"ret\":\"1\"");
        assertThat(mockResponse.getContentAsString()).contains("doesn't exist");
    }

    @Test
    void shouldReturnRet1_whenNewNameCollides() throws Exception {
        mockRequest.setParameter("oldPaymentType", "CHEQUE");
        mockRequest.setParameter("paymentType", "CASH");

        BillingPaymentType cheque = new BillingPaymentType();
        cheque.setPaymentType("CHEQUE");
        BillingPaymentType cash = new BillingPaymentType();
        cash.setPaymentType("CASH");
        when(mockDao.getPaymentTypeByName("CHEQUE")).thenReturn(cheque);
        when(mockDao.getPaymentTypeByName("CASH")).thenReturn(cash);

        UpdatePaymentTypeController action = new UpdatePaymentTypeController(mockSecurityInfoManager, mockDao);
        action.execute();

        verify(mockDao, never()).merge(any(BillingPaymentType.class));
        assertThat(mockResponse.getContentAsString()).contains("\"ret\":\"1\"");
        assertThat(mockResponse.getContentAsString()).contains("already exists");
    }

    @Test
    void shouldNoOp_whenEitherParamMissing() throws Exception {
        // Only one of the two required params -> no-op (returns null without writing JSON).
        mockRequest.setParameter("oldPaymentType", "CHEQUE");
        // paymentType missing
        UpdatePaymentTypeController action = new UpdatePaymentTypeController(mockSecurityInfoManager, mockDao);
        action.execute();
        verify(mockDao, never()).merge(any(BillingPaymentType.class));
    }

    @Test
    void shouldThrowSecurityException_whenLackingBillingWritePrivilege() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(false);

        UpdatePaymentTypeController action = new UpdatePaymentTypeController(mockSecurityInfoManager, mockDao);
        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_billing");
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldRejectNonPostMethods_beforeMutating(String method) {
        mockRequest.setMethod(method);
        mockRequest.setParameter("oldPaymentType", "CHEQUE");
        mockRequest.setParameter("paymentType", "BANK_TRANSFER");

        UpdatePaymentTypeController action = new UpdatePaymentTypeController(mockSecurityInfoManager, mockDao);
        String result = action.execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(mockResponse.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(mockDao);
    }
}
