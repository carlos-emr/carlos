/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Licensed under the GNU Affero General Public License, version 3 or later.
 */
package io.github.carlos_emr.carlos.mds.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import io.github.carlos_emr.carlos.commn.dao.TicklerDao;
import io.github.carlos_emr.carlos.documentManager.TicklerAttachmentService;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

@Tag("unit")
@DisplayName("Lab mutation HTTP method boundaries")
class LabMutationMethodUnitTest extends CarlosUnitTestBase {
    @ParameterizedTest
    @ValueSource(strings = {"comment-persistence", "comment-response", "ack-response"})
    @DisplayName("should bound lab comment and JSON diagnostics without changing committed outcomes")
    void shouldKeepLabDiagnosticsPrivate_whenOperationFails(String operation) throws Exception {
        var request = new MockHttpServletRequest("POST", "/oscarMDS/UpdateStatus");
        var response = mock(jakarta.servlet.http.HttpServletResponse.class);
        request.setParameter("segmentID", "169");
        request.setParameter("status", "F");
        request.setParameter("labType", "HL7");
        request.setParameter("comment", "PRIVATE_CLINICAL_COMMENT");
        request.setParameter("ajaxcall", "yes");
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_lab"), eq("w"), isNull())).thenReturn(true);
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao.class);
        var info = mock(io.github.carlos_emr.carlos.utility.LoggedInInfo.class);
        when(info.getLoggedInProviderNo()).thenReturn("999998");
        boolean persistenceFails = operation.equals("comment-persistence");
        if (!persistenceFails) when(response.getWriter()).thenThrow(new java.io.IOException("PRIVATE_RESPONSE_MESSAGE",
                new IllegalStateException("PRIVATE_RESPONSE_CAUSE")));
        try (var servlet = mockStatic(ServletActionContext.class);
             var session = mockStatic(io.github.carlos_emr.carlos.utility.LoggedInInfo.class);
             var data = mockStatic(io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData.class);
             var logs = io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(ReportStatusUpdate2Action.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(response);
            session.when(() -> io.github.carlos_emr.carlos.utility.LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(info);
            if (persistenceFails) data.when(() -> io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData.commentOnReviewedReport(
                    169, info, 'F', "PRIVATE_CLINICAL_COMMENT", "HL7"))
                    .thenThrow(new IllegalStateException("PRIVATE_PERSISTENCE_MESSAGE", new IllegalArgumentException("PRIVATE_PERSISTENCE_CAUSE")));
            if (!persistenceFails && !operation.equals("ack-response")) {
                data.when(() -> io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData.commentOnReviewedReport(
                        169, info, 'F', "PRIVATE_CLINICAL_COMMENT", "HL7")).thenReturn(true);
            }
            if (operation.equals("ack-response")) data.when(() -> io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData.updateReviewedReportStatus(
                    169, info, 'F', "PRIVATE_CLINICAL_COMMENT", "HL7", false, null))
                    .thenReturn(new io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData.ReportChainUpdate(
                            0, java.util.List.of(169)));
            var action = new ReportStatusUpdate2Action();
            String result = operation.equals("ack-response") ? action.executemain() : action.addComment();
            assertThat(result).isEqualTo(persistenceFails ? "failure" : ActionSupport.NONE);
            if (operation.equals("ack-response")) {
                data.verify(() -> io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData.updateReviewedReportStatus(
                        169, info, 'F', "PRIVATE_CLINICAL_COMMENT", "HL7", false, null));
            } else {
                data.verify(() -> io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData.commentOnReviewedReport(
                        169, info, 'F', "PRIVATE_CLINICAL_COMMENT", "HL7"));
            }
            assertThat(logs.messages()).anyMatch(message -> message.contains(persistenceFails ? "IllegalStateException" : "IOException"));
            assertThat(logs.messages().toString()).doesNotContain("PRIVATE_");
            assertThat(logs.events()).allMatch(event -> event.getThrown() == null);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2})
    @DisplayName("should audit an acknowledgement only after the routing transaction succeeds")
    void shouldAuditOnlyAfterSuccessfulRouting_whenAcknowledging(int failureStage) throws Exception {
        boolean mutationFails = failureStage == 1;
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/oscarMDS/UpdateStatus");
        MockHttpServletResponse response = new MockHttpServletResponse();
        request.setParameter("segmentID", "169");
        request.setParameter("providerNo", "forged-provider");
        request.setParameter("status", "A");
        request.setParameter("labType", "HL7");
        SecurityInfoManager security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_lab"), eq("w"), isNull())).thenReturn(true);
        var routings = createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao.class);
        var unmatched = new io.github.carlos_emr.carlos.commn.model.PatientLabRouting();
        unmatched.setDemographicNo(0);
        when(routings.findByLabNoAndLabType(169, "HL7")).thenReturn(java.util.List.of(unmatched));
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao.class);
        io.github.carlos_emr.carlos.utility.LoggedInInfo info = mock(io.github.carlos_emr.carlos.utility.LoggedInInfo.class);
        when(info.getLoggedInProviderNo()).thenReturn("999998");
        try (MockedStatic<ServletActionContext> servlet = mockStatic(ServletActionContext.class);
                MockedStatic<io.github.carlos_emr.carlos.utility.LoggedInInfo> session = mockStatic(io.github.carlos_emr.carlos.utility.LoggedInInfo.class);
                MockedStatic<io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData> data = mockStatic(io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData.class);
                var logs = io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(ReportStatusUpdate2Action.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(response);
            session.when(() -> io.github.carlos_emr.carlos.utility.LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(info);
            if (failureStage == 2) {
                logActionMock.when(() -> io.github.carlos_emr.carlos.log.LogAction.addLog("999998",
                        io.github.carlos_emr.carlos.log.LogConst.ACK, io.github.carlos_emr.carlos.log.LogConst.CON_HL7_LAB,
                        "169", request.getRemoteAddr(), (String) null)).thenThrow(new IllegalStateException("injected audit failure"));
            }
            if (failureStage == 0) request.setParameter("ajaxcall", "yes");
            data.when(() -> io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData.updateReviewedReportStatus(
                    169, info, 'A', null, "HL7", false, null)).thenAnswer(invocation -> {
                        logActionMock.verifyNoInteractions();
                        if (mutationFails) throw new IllegalStateException("PRIVATE_ROUTING_MESSAGE", new IllegalArgumentException("PRIVATE_ROUTING_CAUSE"));
                        return new io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData.ReportChainUpdate(
                                2, java.util.List.of(168,169));
                    });
            assertThat(new ReportStatusUpdate2Action().executemain()).isEqualTo(mutationFails ? "failure" : failureStage == 0 ? ActionSupport.NONE : ActionSupport.SUCCESS);
            if (failureStage == 0) {
                var result = new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.getContentAsString());
                assertThat(result.path("clearedCount").asInt()).isEqualTo(2);
                assertThat(result.path("affectedVersionIds").toString()).isEqualTo("[168,169]");
                assertThat(result.path("retainedVersionIds").toString()).isEqualTo("[]");
            }
            if (mutationFails) {
                assertThat(response.getStatus()).isEqualTo(500);
                logActionMock.verifyNoInteractions();
                assertThat(logs.messages()).anyMatch(message -> message.contains("IllegalStateException"));
                assertThat(logs.messages().toString()).doesNotContain("PRIVATE_ROUTING");
                assertThat(logs.events()).allMatch(event -> event.getThrown() == null);
            } else {
                logActionMock.verify(() -> io.github.carlos_emr.carlos.log.LogAction.addLog("999998",
                        io.github.carlos_emr.carlos.log.LogConst.ACK, io.github.carlos_emr.carlos.log.LogConst.CON_HL7_LAB,
                        "169", request.getRemoteAddr(), (String) null));
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE", "PATCH", "OPTIONS", "post"})
    @DisplayName("should reject every non-POST method before lab, macro, or comment side effects")
    void shouldRejectNonPost_beforeDispatch(String method) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest(method, "/oscarMDS/UpdateStatus");
        SecurityInfoManager security = createAndRegisterMock(SecurityInfoManager.class);
        TicklerDao ticklers = createAndRegisterMock(TicklerDao.class);
        TicklerAttachmentService links = createAndRegisterMock(TicklerAttachmentService.class);
        UserPropertyDAO preferences = createAndRegisterMock(UserPropertyDAO.class);
        try (MockedStatic<ServletActionContext> servlet = mockStatic(ServletActionContext.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            for (int entrypoint = 0; entrypoint < 5; entrypoint++) {
                var response = new MockHttpServletResponse();
                servlet.when(ServletActionContext::getResponse).thenReturn(response);
                request.removeParameter("method");
                ReportStatusUpdate2Action status = new ReportStatusUpdate2Action();
                String result = switch (entrypoint) {
                    case 0 -> status.execute();
                    case 1 -> {
                        request.setParameter("method", "addComment");
                        yield status.execute();
                    }
                    case 2 -> status.executemain();
                    case 3 -> status.addComment();
                    default -> new ReportMacro2Action().execute();
                };
                assertThat(result).as("entrypoint %s result", entrypoint).isEqualTo(ActionSupport.NONE);
                assertThat(response.getStatus()).as("entrypoint %s status", entrypoint).isEqualTo(405);
                assertThat(response.getHeader("Allow")).as("entrypoint %s Allow", entrypoint).isEqualTo("POST");
                assertThat(response.getContentAsString()).as("entrypoint %s body", entrypoint).isEmpty();
            }
            verifyNoInteractions(security, ticklers, links, preferences);
        }
    }
}
