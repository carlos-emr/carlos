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

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.billing.CA.dao.BillingInrDao;
import io.github.carlos_emr.carlos.billing.CA.model.BillingInr;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Unit tests for {@link InrBillingRecordUpdateController}. Pins
 * {@code _admin.billing/w} privilege gate, POST-only contract, and key
 * input-validation paths.
 *
 * @since 2026-04-29
 */
@DisplayName("InrBillingRecordUpdateController")
@Tag("unit")
@Tag("billing")
class InrBillingRecordUpdateControllerUnitTest extends CarlosUnitTestBase {

    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mockitoCloseable;

    @Mock private SecurityInfoManager mockSecurityInfoManager;
    @Mock private BillingInrDao mockBillingInrDao;
    @Mock private BillingServiceDao mockBillingServiceDao;
    @Mock private LoggedInInfo mockLoggedInInfo;

    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;

    @BeforeEach
    void setUp() {
        mockitoCloseable = MockitoAnnotations.openMocks(this);
        mockRequest = new MockHttpServletRequest();
        mockResponse = new MockHttpServletResponse();
        mockRequest.setMethod("POST");

        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        registerMock(BillingInrDao.class, mockBillingInrDao);
        registerMock(BillingServiceDao.class, mockBillingServiceDao);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (loggedInInfoMock != null) loggedInInfoMock.close();
        if (mockitoCloseable != null) mockitoCloseable.close();
    }

    @Test
    void shouldThrowSecurityException_whenPrivilegeMissing() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.billing"), eq("w"), isNull()))
                .thenReturn(false);
        mockRequest.setParameter("billinginr_no", "1");

        InrBillingRecordUpdateController action = newController(InrBillingRecordUpdateController.class);

        assertThatThrownBy(() -> DeclaredRights.check(action, "execute", mockSecurityInfoManager, mockRequest))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_admin.billing");
    }

    @Test
    void shouldNotMutate_whenPrivilegeMissing() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.billing"), eq("w"), isNull()))
                .thenReturn(false);
        mockRequest.setParameter("billinginr_no", "1");

        InrBillingRecordUpdateController action = newController(InrBillingRecordUpdateController.class);

        assertThatThrownBy(() -> DeclaredRights.check(action, "execute", mockSecurityInfoManager, mockRequest)).isInstanceOf(SecurityException.class);
        verify(mockBillingInrDao, never()).find(anyInt());
        verify(mockBillingInrDao, never()).merge(any(BillingInr.class));
    }

    @Test
    void shouldReturnError_whenBillingInrNoMissing() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.billing"), eq("w"), isNull()))
                .thenReturn(true);

        InrBillingRecordUpdateController action = newController(InrBillingRecordUpdateController.class);

        assertThat(action.execute(/*response:mockResponse*/ mockRequest, PageRequests.messages())).isEqualTo(PageSupport.ERROR);
        assertThat((String) mockRequest.getAttribute("errorCode")).isEqualTo("Missing billing INR number.");
        verify(mockBillingInrDao, never()).merge(any(BillingInr.class));
    }

    @Test
    void shouldSetErrorCode_whenBillingInrNoIsNotANumber() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.billing"), eq("w"), isNull()))
                .thenReturn(true);
        mockRequest.setParameter("billinginr_no", "abc");

        InrBillingRecordUpdateController action = newController(InrBillingRecordUpdateController.class);

        assertThat(action.execute(/*response:mockResponse*/ mockRequest, PageRequests.messages())).isEqualTo(PageSupport.ERROR);
        assertThat((String) mockRequest.getAttribute("errorCode")).isEqualTo("Invalid billing INR number.");
        verify(mockBillingInrDao, never()).merge(any(BillingInr.class));
    }

    @Test
    void shouldReturn405_whenNotPost() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.billing"), eq("w"), isNull()))
                .thenReturn(true);
        mockRequest.setMethod("GET");

        InrBillingRecordUpdateController action = newController(InrBillingRecordUpdateController.class);

        DeclaredMethods.refuse(action, "execute", mockRequest, mockResponse);
        assertThat(mockResponse.getStatus()).isEqualTo(405);
        verify(mockBillingInrDao, never()).merge(any(BillingInr.class));
    }

    @Test
    void shouldCheckPrivilegeBeforePostMethodGate_whenMethodIsGet() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.billing"), eq("w"), isNull()))
                .thenReturn(false);
        mockRequest.setMethod("GET");

        InrBillingRecordUpdateController action = newController(InrBillingRecordUpdateController.class);

        assertThatThrownBy(() -> DeclaredRights.check(action, "execute", mockSecurityInfoManager, mockRequest))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_admin.billing");
    }

    @Test
    void shouldNotMergeButRenderError_whenServiceCodeUnknown() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.billing"), eq("w"), isNull()))
                .thenReturn(true);
        mockRequest.setParameter("billinginr_no", "1");
        mockRequest.setParameter("service_code", "ZZZZZ");
        mockRequest.setParameter("diag_code", "123");
        mockRequest.setParameter("inraction", "update");
        when(mockBillingServiceDao.findGst(anyString(), any())).thenReturn(Collections.emptyList());

        InrBillingRecordUpdateController action = newController(InrBillingRecordUpdateController.class);

        // Action returns SUCCESS even on validation failures (the JSP renders
        // the errorCode banner) but the merge MUST NOT have been called.
        assertThat(action.execute(/*response:mockResponse*/ mockRequest, PageRequests.messages())).isEqualTo(PageSupport.SUCCESS);
        verify(mockBillingInrDao, never()).merge(any(BillingInr.class));
        assertThat((String) mockRequest.getAttribute("errorCode"))
                .contains("Service code not found");
    }

    private BillingInr stubUpdatePost() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.billing"), eq("w"), isNull()))
                .thenReturn(true);
        mockRequest.setParameter("billinginr_no", "1");
        mockRequest.setParameter("service_code", "A007A");
        mockRequest.setParameter("diag_code", "250");
        mockRequest.setParameter("inraction", "update");
        BillingService service = new BillingService();
        service.setServiceCode("A007A");
        service.setValue("33.70");
        service.setDescription("Office visit");
        when(mockBillingServiceDao.findGst(anyString(), any())).thenReturn(List.of(service));
        BillingInr inr = new BillingInr();
        inr.setStatus("O");
        when(mockBillingInrDao.find(1)).thenReturn(inr);
        return inr;
    }

    @Test
    void shouldStoreHinAndDobWithoutTrailingSpace_whenThePostPadsThem() throws Exception {
        BillingInr inr = stubUpdatePost();
        mockRequest.setParameter("demo_hin", "1234567890 ");
        mockRequest.setParameter("demo_dob", "19800102 ");

        assertThat(newController(InrBillingRecordUpdateController.class).execute(/*response:mockResponse*/ mockRequest, PageRequests.messages())).isEqualTo(PageSupport.SUCCESS);

        verify(mockBillingInrDao).merge(inr);
        assertThat(inr.getHin()).isEqualTo("1234567890");
        assertThat(inr.getDob()).isEqualTo("19800102");
    }

    @Test
    void shouldKeepHinAndDobNull_whenThePostOmitsThem() throws Exception {
        BillingInr inr = stubUpdatePost();

        assertThat(newController(InrBillingRecordUpdateController.class).execute(/*response:mockResponse*/ mockRequest, PageRequests.messages())).isEqualTo(PageSupport.SUCCESS);

        verify(mockBillingInrDao).merge(inr);
        assertThat(inr.getHin()).isNull();
        assertThat(inr.getDob()).isNull();
    }
}
