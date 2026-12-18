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
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import jakarta.servlet.http.HttpServletResponse;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.FaxConfigDao;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.FaxManager;
import io.github.carlos_emr.carlos.managers.NioFileManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Clean-room unit tests for {@link ConsultationFax2Action} and
 * {@link ConsultationFaxSubmissionService}.
 *
 * @since 2026-12-18
 */
@Tag("unit")
class ConsultationFax2ActionUnitTest {

    private SecurityInfoManager securityInfoManager;
    private ConsultationRequestDao consultationRequestDao;
    private FaxConfigDao faxConfigDao;
    private FaxManager faxManager;
    private ClinicDAO clinicDao;
    private DocumentAttachmentManager documentAttachmentManager;
    private NioFileManager nioFileManager;
    private ConsultationManager consultationManager;
    private ConsultationFaxSubmissionService service;
    private ConsultationFax2Action action;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        consultationRequestDao = mock(ConsultationRequestDao.class);
        faxConfigDao = mock(FaxConfigDao.class);
        faxManager = mock(FaxManager.class);
        clinicDao = mock(ClinicDAO.class);
        documentAttachmentManager = mock(DocumentAttachmentManager.class);
        nioFileManager = mock(NioFileManager.class);
        consultationManager = mock(ConsultationManager.class);
        service = new ConsultationFaxSubmissionService(
                faxConfigDao, faxManager, clinicDao, documentAttachmentManager, nioFileManager, consultationManager);
        action = new ConsultationFax2Action(securityInfoManager, consultationRequestDao, service);
    }

    @Test
    void shouldShortCircuitCancelWithoutFaxPrivilegeOrPost_whenMethodIsCancel() throws Exception {
        MockHttpServletRequest req = authenticatedRequest("GET");
        req.setParameter("method", "cancel");
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_con"), eq("r"), isNull()))
                .thenReturn(true);

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(req);
            struts.when(ServletActionContext::getResponse).thenReturn(new MockHttpServletResponse());

            assertThat(action.execute()).isEqualTo("cancel");
            verifyNoInteractions(consultationRequestDao, faxConfigDao, faxManager);
        }
    }

    @Test
    void shouldRejectConflictingReqIdAlias_whenParameterDiffersFromRequestId() {
        MockHttpServletRequest req = authenticatedRequest("POST");
        req.setParameter("requestId", "10");
        req.setParameter("reqId", "99");
        req.setParameter("demographicNo", "42");
        grantAllPrivileges(42);

        ConsultationRequest consult = new ConsultationRequest();
        consult.setDemographicId(42);
        when(consultationRequestDao.find(Integer.valueOf(10))).thenReturn(consult);

        String prevFaxEnabled = CarlosProperties.getInstance().getProperty("consultation_fax_enabled");
        CarlosProperties.getInstance().setProperty("consultation_fax_enabled", "true");
        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(req);
            struts.when(ServletActionContext::getResponse).thenReturn(new MockHttpServletResponse());

            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("conflicting consultation request");
            verify(consultationRequestDao, times(1)).find(Integer.valueOf(10));
        } finally {
            restoreProperty("consultation_fax_enabled", prevFaxEnabled);
        }
    }

    @Test
    void shouldReturnMissingSenderError_whenNoActiveFaxConfigMatches() throws Exception {
        MockHttpServletRequest req = authenticatedRequest("POST");
        req.setParameter("requestId", "10");
        req.setParameter("demographicNo", "42");
        req.setParameter("senderFaxNumber", "555-0199");
        req.setParameter("recipient", "Dr. Specialist");
        req.setParameter("recipientFaxNumber", "416-555-0188");
        grantAllPrivileges(42);

        ConsultationRequest consult = new ConsultationRequest();
        consult.setDemographicId(42);
        when(consultationRequestDao.find(Integer.valueOf(10))).thenReturn(consult);
        when(faxConfigDao.findAll(null, null)).thenReturn(List.of());

        String prevFaxEnabled = CarlosProperties.getInstance().getProperty("consultation_fax_enabled");
        CarlosProperties.getInstance().setProperty("consultation_fax_enabled", "true");
        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(req);
            struts.when(ServletActionContext::getResponse).thenReturn(new MockHttpServletResponse());

            assertThat(action.execute()).isEqualTo("error");
            String error = (String) req.getAttribute("errorMessage");
            assertThat(error).containsIgnoringCase("could not be sent").containsIgnoringCase("not configured");
            verifyNoInteractions(documentAttachmentManager, faxManager);
        } finally {
            restoreProperty("consultation_fax_enabled", prevFaxEnabled);
        }
    }

    @Test
    void shouldReturn503FaxUncertainAndRetainFiles_whenCommitThrowsRuntimeException(@TempDir Path docDir)
            throws Exception {
        Path promoted = docDir.resolve("consult_10.pdf");
        Files.writeString(promoted, "%PDF-1.4");

        MockHttpServletRequest req = authenticatedRequest("POST");
        req.setParameter("requestId", "10");
        req.setParameter("demographicNo", "42");
        req.setParameter("senderFaxNumber", "416-555-0100");
        req.setParameter("recipient", "Dr. Specialist");
        req.setParameter("recipientFaxNumber", "416-555-0188");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        grantAllPrivileges(42);

        ConsultationRequest consult = new ConsultationRequest();
        consult.setDemographicId(42);
        when(consultationRequestDao.find(Integer.valueOf(10))).thenReturn(consult);

        FaxConfig activeCfg = new FaxConfig();
        activeCfg.setActive(true);
        activeCfg.setFaxNumber("416-555-0100");
        activeCfg.setFaxUser("faxuser");
        activeCfg.setProviderType(FaxConfig.ProviderType.SRFAX);
        when(faxConfigDao.findAll(null, null)).thenReturn(List.of(activeCfg));

        Clinic clinic = new Clinic();
        clinic.setClinicName("FAKE Clinic");
        clinic.setClinicAddress("123 Main St");
        when(clinicDao.getClinic()).thenReturn(clinic);

        when(documentAttachmentManager.renderConsultationFormWithAttachments(req, resp))
                .thenReturn(docDir.resolve("temp_source.pdf"));
        when(nioFileManager.promoteApplicationTempFile(any(Path.class))).thenReturn(promoted);
        doThrow(new RuntimeException("connection lost"))
                .when(faxManager).persistAndLogConsultationFaxJobs(any(LoggedInInfo.class), any(), eq(10));

        String prevFaxEnabled = CarlosProperties.getInstance().getProperty("consultation_fax_enabled");
        String prevDocDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("consultation_fax_enabled", "true");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", docDir.toString());
        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class);
             MockedStatic<EDocUtil> edocUtil = mockStatic(EDocUtil.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(req);
            struts.when(ServletActionContext::getResponse).thenReturn(resp);
            edocUtil.when(() -> EDocUtil.getPDFPageCount(promoted.toString())).thenReturn(2);

            String result = action.execute();
            assertThat(result).isEqualTo(ConsultationFaxSubmissionService.RESULT_FAX_UNCERTAIN);
            assertThat(resp.getStatus()).isEqualTo(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            // Critical invariant: file MUST NOT be deleted on uncertain commit.
            assertThat(Files.exists(promoted)).isTrue();
        } finally {
            restoreProperty("consultation_fax_enabled", prevFaxEnabled);
            restoreProperty("DOCUMENT_DIR", prevDocDir);
        }
    }

    private void grantAllPrivileges(int demoId) {
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_con"), eq("r"), isNull())).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_fax"), eq("r"), isNull())).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_fax"), eq("w"), isNull())).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(demoId))).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_con"), eq("w"), eq(String.valueOf(demoId))))
                .thenReturn(true);
    }

    private static MockHttpServletRequest authenticatedRequest(String method) {
        MockHttpServletRequest req = new MockHttpServletRequest(method, "/encounter/oscarConsultationRequest/ConsultationFormFax");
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

    private static void restoreProperty(String key, String previousValue) {
        if (previousValue == null) {
            CarlosProperties.getInstance().remove(key);
        } else {
            CarlosProperties.getInstance().setProperty(key, previousValue);
        }
    }
}
