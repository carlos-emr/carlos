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
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.documentManager.AttachmentOwnershipService;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.FaxManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.io.IOException;
import java.math.BigInteger;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

/**
 * Unit tests for {@link ConsultationPrintPacket2Action} and {@link ConsultationPacketAssemblerService}.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@DisplayName("ConsultationPrintPacket2Action clean-room unit tests")
class ConsultationPrintPacket2ActionUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager securityInfoManager;
    private ConsultationRequestDao consultationRequestDao;
    private ConsultationManager consultationManager;
    private AttachmentOwnershipService attachmentOwnershipService;
    private FaxManager faxManager;
    private ConsultationPrintPacket2Action action;

    @BeforeEach
    void setUpDependencies() {
        securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        consultationRequestDao = createAndRegisterMock(ConsultationRequestDao.class);
        consultationManager = createAndRegisterMock(ConsultationManager.class);
        attachmentOwnershipService = createAndRegisterMock(AttachmentOwnershipService.class);
        faxManager = createAndRegisterMock(FaxManager.class);

        ConsultationPacketAssemblerService service = new ConsultationPacketAssemblerService(
                securityInfoManager,
                consultationRequestDao,
                consultationManager,
                attachmentOwnershipService,
                faxManager);
        action = new ConsultationPrintPacket2Action(securityInfoManager, service);
    }

    @Test
    void shouldTreatBlankReqIdParameterAsAbsent_soServerAttributeIsPreserved() {
        MockHttpServletRequest req = authenticatedRequest();
        req.setAttribute("reqId", "77");
        req.setParameter("reqId", "   ");

        assertThat(ConsultationPacketAssemblerService.resolveRequestId(req)).isEqualTo("77");
    }

    @Test
    void shouldCoerceHrmIdFromNumbersAndAsciiDigits_andRejectMalformedOrOverflowingValues() throws Exception {
        assertThat(ConsultationPacketAssemblerService.coerceHrmId(Integer.valueOf(42))).isEqualTo(42);
        assertThat(ConsultationPacketAssemblerService.coerceHrmId(Long.valueOf(123L))).isEqualTo(123);
        assertThat(ConsultationPacketAssemblerService.coerceHrmId(BigInteger.valueOf(99))).isEqualTo(99);
        assertThat(ConsultationPacketAssemblerService.coerceHrmId(" 456 ")).isEqualTo(456);

        assertThatThrownBy(() -> ConsultationPacketAssemblerService.coerceHrmId(null))
                .isInstanceOf(IOException.class);
        assertThatThrownBy(() -> ConsultationPacketAssemblerService.coerceHrmId("-5"))
                .isInstanceOf(IOException.class);
        assertThatThrownBy(() -> ConsultationPacketAssemblerService.coerceHrmId("9999999999999"))
                .isInstanceOf(IOException.class);
        assertThatThrownBy(() -> ConsultationPacketAssemblerService.coerceHrmId(12.5d))
                .isInstanceOf(IOException.class);
        assertThatThrownBy(() -> ConsultationPacketAssemblerService.coerceHrmId("abc"))
                .isInstanceOf(IOException.class);
    }

    @Test
    void shouldThrowSecurityException_whenPatientScopedAccessDeniedAfterSingleLookup() {
        MockHttpServletRequest req = authenticatedRequest();
        req.setParameter("reqId", "55");
        MockHttpServletResponse resp = new MockHttpServletResponse();

        ConsultationRequest cr = new ConsultationRequest();
        cr.setDemographicId(800);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_con"), eq("r"), isNull()))
                .thenReturn(true);
        when(consultationRequestDao.find(Integer.valueOf(55))).thenReturn(cr);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(800)))
                .thenReturn(false);

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(req);
            struts.when(ServletActionContext::getResponse).thenReturn(resp);
            assertThatThrownBy(() -> action.execute()).isInstanceOf(SecurityException.class);
            verify(consultationRequestDao, times(1)).find(Integer.valueOf(55));
        }
    }

    @Test
    void shouldReturnErrorWithPrintErrorAttribute_whenConsultationRequestNotFound() {
        MockHttpServletRequest req = authenticatedRequest();
        req.setParameter("reqId", "404");
        MockHttpServletResponse resp = new MockHttpServletResponse();

        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_con"), eq("r"), isNull()))
                .thenReturn(true);
        when(consultationRequestDao.find(Integer.valueOf(404))).thenReturn(null);

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(req);
            struts.when(ServletActionContext::getResponse).thenReturn(resp);
            assertThat(action.execute()).isEqualTo(ActionSupport.ERROR);
            assertThat(req.getAttribute("printError")).isEqualTo(Boolean.TRUE);
        }
    }

    private static MockHttpServletRequest authenticatedRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/encounter/oscarConsultationRequest/printPdf2");
        MockHttpSession session = new MockHttpSession();
        LoggedInInfo loggedInInfo = new LoggedInInfo();
        Provider provider = mock(Provider.class);
        when(provider.getProviderNo()).thenReturn("999998");
        loggedInInfo.setLoggedInProvider(provider);
        loggedInInfo.setLoggedInSecurity(mock(Security.class));
        session.setAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY", loggedInInfo);
        request.setSession(session);
        return request;
    }
}
