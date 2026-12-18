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

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Clean-room unit tests for {@link ConsultationPrintPacket2Action} and
 * {@link ConsultationPrintPacketService} helpers.
 *
 * @since 2026-12-18
 */
@Tag("unit")
class ConsultationPrintPacket2ActionUnitTest {

    private SecurityInfoManager securityInfoManager;
    private ConsultationRequestDao consultationRequestDao;
    private ConsultationPrintPacketService packetService;
    private ConsultationPrintPacket2Action action;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        consultationRequestDao = mock(ConsultationRequestDao.class);
        packetService = mock(ConsultationPrintPacketService.class);
        action = new ConsultationPrintPacket2Action(securityInfoManager, consultationRequestDao, packetService);
    }

    @Test
    void shouldTreatBlankReqIdParameterAsAbsent_whenAttributeIsPresent() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setAttribute("reqId", "77");
        req.setParameter("reqId", "   ");

        assertThat(ConsultationPrintPacket2Action.resolveRequestId(req)).isEqualTo("77");
    }

    @Test
    void shouldCoerceNumericAndStringHrmIdsAndRejectMalformed_whenAssemblingHrmReports() throws Exception {
        assertThat(ConsultationPrintPacketService.coerceHrmId(42)).isEqualTo(42);
        assertThat(ConsultationPrintPacketService.coerceHrmId(42L)).isEqualTo(42);
        assertThat(ConsultationPrintPacketService.coerceHrmId(" 123 ")).isEqualTo(123);
        assertThatThrownBy(() -> ConsultationPrintPacketService.coerceHrmId(null)).isInstanceOf(IOException.class);
        assertThatThrownBy(() -> ConsultationPrintPacketService.coerceHrmId("abc")).isInstanceOf(IOException.class);
        assertThatThrownBy(() -> ConsultationPrintPacketService.coerceHrmId("99999999999999999"))
                .isInstanceOf(IOException.class);
    }

    @Test
    void shouldStreamInlinePdfAndEmitReadAudit_whenAuthorizedConsultationPrintSucceeds() throws Exception {
        MockHttpServletRequest req = authenticatedRequest("GET");
        req.setAttribute("reqId", "55");
        req.setParameter("reqId", " ");
        MockHttpServletResponse resp = new MockHttpServletResponse();

        ConsultationRequest consult = new ConsultationRequest();
        consult.setDemographicId(101);
        when(consultationRequestDao.find(Integer.valueOf(55))).thenReturn(consult);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_con"), eq("r"), isNull())).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(101))).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_con"), eq("r"), eq("101"))).thenReturn(true);

        byte[] fakePdf = "%PDF-1.4\n%%EOF".getBytes(StandardCharsets.US_ASCII);
        when(packetService.assemblePacket(any(LoggedInInfo.class), eq(req), eq(resp), eq(55), eq(101)))
                .thenReturn(fakePdf);

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class);
             MockedStatic<LogAction> logAction = mockStatic(LogAction.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(req);
            struts.when(ServletActionContext::getResponse).thenReturn(resp);

            String result = action.execute();
            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(resp.getContentType()).isEqualTo("application/pdf");
            assertThat(resp.getHeader("Content-Disposition")).startsWith("inline; filename=\"combinedPDF-");
            assertThat(resp.getContentAsByteArray()).isEqualTo(fakePdf);
            assertThat(req.getAttribute("reqId")).isEqualTo("55");

            verify(consultationRequestDao, times(1)).find(Integer.valueOf(55));
            logAction.verify(() -> LogAction.addLog(
                    any(LoggedInInfo.class), eq(LogConst.READ), eq("consultationPrint"), eq("55"), eq("101"), eq("reqId=55")));
        }
    }

    @Test
    void shouldSetPrintErrorAndReturnError_whenPacketAssemblyFailsBeforeCommit() throws Exception {
        MockHttpServletRequest req = authenticatedRequest("GET");
        req.setParameter("reqId", "55");
        MockHttpServletResponse resp = new MockHttpServletResponse();

        ConsultationRequest consult = new ConsultationRequest();
        consult.setDemographicId(101);
        when(consultationRequestDao.find(Integer.valueOf(55))).thenReturn(consult);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_con"), eq("r"), isNull())).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(101))).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_con"), eq("r"), eq("101"))).thenReturn(true);
        when(packetService.assemblePacket(any(LoggedInInfo.class), eq(req), eq(resp), eq(55), eq(101)))
                .thenThrow(new IOException("corrupt attachment"));

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class);
             MockedStatic<LogAction> logAction = mockStatic(LogAction.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(req);
            struts.when(ServletActionContext::getResponse).thenReturn(resp);

            assertThat(action.execute()).isEqualTo("error");
            assertThat(req.getAttribute("printError")).isEqualTo(Boolean.TRUE);
        }
    }

    private static MockHttpServletRequest authenticatedRequest(String method) {
        MockHttpServletRequest req = new MockHttpServletRequest(method, "/encounter/oscarConsultationRequest/printPdf2");
        MockHttpSession session = new MockHttpSession();
        LoggedInInfo info = new LoggedInInfo();
        Provider provider = mock(Provider.class);
        when(provider.getProviderNo()).thenReturn("999998");
        info.setLoggedInProvider(provider);
        info.setLoggedInSecurity(mock(Security.class));
        session.setAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY", info);
        req.setSession(session);
        return req;
    }
}
