/* SPDX-License-Identifier: AGPL-3.0-or-later */
/* Copyright (c) 2026 CARLOS Contributors */
package io.github.carlos_emr.carlos.mds.pageUtil;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.dao.TicklerDao;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.TicklerAttachmentService;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.CtlDocumentPK;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/** Pins committed macro outcomes and tickler links when the separate audit writer fails. */
@Tag("unit")
@DisplayName("Lab macro post-commit audit outcomes")
class ReportMacroAuditOutcomeUnitTest extends CarlosUnitTestBase {
    @org.junit.jupiter.api.Test
    @DisplayName("should reject a malformed macro report identifier without logging its value")
    void shouldKeepMacroDiagnosticsPrivate_whenIdentifierIsInvalid() {
        var request = new MockHttpServletRequest("POST", "/oscarMDS/RunMacro");
        request.setParameter("segmentID", "PRIVATE_SEGMENT_VALUE");
        request.setParameter("labType", "HL7");
        createAndRegisterMock(SecurityInfoManager.class);
        var ticklers = createAndRegisterMock(TicklerDao.class);
        var links = createAndRegisterMock(TicklerAttachmentService.class);
        var info = mock(LoggedInInfo.class);
        when(info.getLoggedInProviderNo()).thenReturn("999998");
        var macro = new ObjectMapper().createObjectNode().put("name", "fixture");
        macro.putObject("acknowledge").put("comment", "PRIVATE_CLINICAL_COMMENT");
        try (var servlet = mockStatic(CurrentRequest.class);
             var session = mockStatic(LoggedInInfo.class);
             var logs = LogCapture.forLogger(ReportMacroController.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            session.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(info);
            var outcome = newController(ReportMacroController.class).runMacroOutcome(macro, request);
            assertThat(outcome.success()).isFalse();
            assertThat(outcome.acknowledged()).isFalse();
            org.mockito.Mockito.verifyNoInteractions(ticklers, links);
            assertThat(logs.messages()).anyMatch(message -> message.contains("NumberFormatException"));
            assertThat(logs.messages().toString()).doesNotContain("PRIVATE_");
            assertThat(logs.events()).allMatch(event -> event.getThrown() == null);
        }
    }

    @ParameterizedTest
    @CsvSource({"true,false,present", "false,true,present", "true,true,present",
            "true,false,missing", "true,true,missing", "true,false,nullComment", "true,true,nullComment",
            "true,false,nullAcknowledgement", "true,true,nullAcknowledgement",
            "false,true,invalidQuantity", "false,true,invalidUnits"})
    @DisplayName("should preserve completed macro effects and JSON counters when audit logging fails")
    void shouldReturnCommittedOutcome_whenAuditFails(boolean acknowledge, boolean tickler, String commentShape) throws Exception {
        var request = new MockHttpServletRequest("POST", "/oscarMDS/RunMacro");
        var response = new MockHttpServletResponse();
        request.setParameter("name", "fixture");
        request.setParameter("segmentID", "123");
        request.setParameter("labType", "HL7");
        request.setParameter("demographicNo", "1");
        var security = createAndRegisterMock(SecurityInfoManager.class);
        createAndRegisterMock(PatientLabRoutingDao.class);
        createAndRegisterMock(ProviderLabRoutingDao.class);
        createAndRegisterMock(QueueDocumentLinkDao.class);
        var ticklers = createAndRegisterMock(TicklerDao.class);
        var links = createAndRegisterMock(TicklerAttachmentService.class);
        var preferences = createAndRegisterMock(UserPropertyDAO.class);
        createAndRegisterMock(PatientLabRoutingDao.class);
        var info = mock(LoggedInInfo.class);
        when(info.getLoggedInProviderNo()).thenReturn("999998");
        when(info.getIp()).thenReturn("127.0.0.1");
        when(security.hasPrivilege(info, "_lab", "w", null)).thenReturn(true);
        var mapper = new ObjectMapper();
        var macro = mapper.createObjectNode().put("name", "fixture");
        String expectedComment = "present".equals(commentShape) ? "fixture comment" : "";
        if (acknowledge) {
            var ack = macro.putObject("acknowledge");
            switch (commentShape) {
                case "present" -> ack.put("comment", expectedComment);
                case "missing" -> { /* Optional comment omitted by saved preferences. */ }
                case "nullComment" -> ack.putNull("comment");
                case "nullAcknowledgement" -> macro.putNull("acknowledge");
                default -> throw new IllegalArgumentException("Unknown fixture comment shape");
            }
        }
        if (tickler) {
            var ticklerMacro = macro.putObject("tickler").put("taskAssignedTo", "999998").put("message", "fixture tickler");
            if (commentShape.startsWith("invalid")) {
                ticklerMacro.put("quantity", "invalidQuantity".equals(commentShape) ? "PRIVATE_QUANTITY" : "1");
                ticklerMacro.put("timeUnits", "invalidUnits".equals(commentShape) ? "PRIVATE_UNITS" : "1");
            }
        }
        var property = new UserProperty();
        property.setValue(mapper.createArrayNode().add(macro).toString());
        when(preferences.getProp("999998", UserProperty.LAB_MACRO_JSON)).thenReturn(property);
        if (tickler) doAnswer(invocation -> {
            Tickler saved = invocation.getArgument(0);
            saved.setId(77);
            return null;
        }).when(ticklers).persist(any(Tickler.class));
        try (var servlet = mockStatic(CurrentRequest.class);
             var session = mockStatic(LoggedInInfo.class);
             var routing = mockStatic(CommonLabResultData.class);
             var logs = LogCapture.forLogger(ReportMacroController.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);
            session.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(info);
            routing.when(() -> CommonLabResultData.updateReviewedReportStatus(123, info, 'A', expectedComment, "HL7", false, null))
                    .thenReturn(new CommonLabResultData.ReportChainUpdate(3, java.util.List.of(121,122,123)));
            logActionMock.when(() -> LogAction.addLogSynchronous(any(LoggedInInfo.class), anyString(), anyString(), anyString(), any(), any()))
                    .thenThrow(new IllegalStateException("PRIVATE_AUDIT_MESSAGE", new IllegalArgumentException("PRIVATE_AUDIT_CAUSE")));
            assertThat(newController(ReportMacroController.class).execute()).isEqualTo(ReportMacroController.NONE);
            var json = mapper.readTree(response.getContentAsString());
            assertThat(json.path("success").asBoolean()).isTrue();
            assertThat(json.path("acknowledged").asBoolean()).isEqualTo(acknowledge);
            assertThat(json.path("clearedCount").asInt()).isEqualTo(acknowledge ? 3 : 0);
            assertThat(json.path("affectedVersionIds").toString()).isEqualTo(acknowledge ? "[121,122,123]" : "[]");
            assertThat(json.path("retainedVersionIds").toString()).isEqualTo("[]");
            if (tickler) {
                // Ownership and rights are proven through the attachment service before the
                // tickler is persisted, and the lab is attached under its named source.
                verify(links).requireAttachable(eq(info), eq(1), argThat(map -> map.get(DocumentType.LAB).contains("HL7:123")));
                verify(ticklers).persist(any(Tickler.class));
                verify(links).syncAttachments(eq(info), any(Tickler.class), argThat(map -> map.get(DocumentType.LAB).contains("HL7:123")));
            } else {
                verify(links, never()).syncAttachments(any(), any(), any());
            }
            assertThat(logs.messages()).anyMatch(message -> message.contains("audit logging failed"));
            if (commentShape.startsWith("invalid")) assertThat(logs.messages()).anyMatch(message -> message.contains("NumberFormatException"));
            assertThat(logs.messages().toString()).doesNotContain("PRIVATE_");
            assertThat(logs.events()).isNotEmpty().allMatch(event -> event.getThrown() == null);
        }
    }

    @org.junit.jupiter.api.Test
    @DisplayName("should fail the macro before any side effect when the lab id is not usable, without logging it")
    void shouldFailMacro_whenSegmentIdInvalid() throws Exception {
        var request = new MockHttpServletRequest("POST", "/oscarMDS/RunMacro");
        request.setParameter("segmentID", "PRIVATE_SEGMENT_VALUE");
        request.setParameter("labType", "HL7");
        request.setParameter("demographicNo", "1");
        createAndRegisterMock(SecurityInfoManager.class);
        var ticklers = createAndRegisterMock(TicklerDao.class);
        var links = createAndRegisterMock(TicklerAttachmentService.class);
        var info = mock(LoggedInInfo.class);
        when(info.getLoggedInProviderNo()).thenReturn("999998");
        // The service's parser rejects a non-numeric id the same way for every caller.
        doThrow(new IllegalArgumentException("attachment id is not numeric"))
                .when(links).requireAttachable(eq(info), eq(1), argThat(map -> map.get(DocumentType.LAB).contains("HL7:PRIVATE_SEGMENT_VALUE")));
        var macro = new ObjectMapper().createObjectNode().put("name", "fixture");
        macro.putObject("tickler").put("taskAssignedTo", "999998").put("message", "fixture tickler");
        try (var servlet = mockStatic(CurrentRequest.class);
             var session = mockStatic(LoggedInInfo.class);
             var logs = LogCapture.forLogger(ReportMacroController.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            session.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(info);
            var outcome = newController(ReportMacroController.class).runMacroOutcome(macro, request);
            assertThat(outcome.success()).isFalse();
            verify(ticklers, never()).persist(any(Tickler.class));
            verify(links, never()).syncAttachments(any(), any(), any());
            assertThat(logs.messages()).anyMatch(message -> message.contains("IllegalArgumentException"));
            assertThat(logs.messages().toString()).doesNotContain("PRIVATE_");
        }
    }

    @org.junit.jupiter.api.Test
    @DisplayName("should refuse the whole macro, acknowledgement included, when the lab may not be attached to that patient")
    void shouldFailMacroWithoutAcknowledging_whenAttachmentRefused() throws Exception {
        var request = new MockHttpServletRequest("POST", "/oscarMDS/RunMacro");
        request.setParameter("segmentID", "123");
        request.setParameter("labType", "HL7");
        request.setParameter("demographicNo", "1");
        createAndRegisterMock(SecurityInfoManager.class);
        createAndRegisterMock(PatientLabRoutingDao.class);
        createAndRegisterMock(ProviderLabRoutingDao.class);
        createAndRegisterMock(QueueDocumentLinkDao.class);
        var ticklers = createAndRegisterMock(TicklerDao.class);
        var links = createAndRegisterMock(TicklerAttachmentService.class);
        var info = mock(LoggedInInfo.class);
        when(info.getLoggedInProviderNo()).thenReturn("999998");
        doThrow(new SecurityException("lab attachment does not belong to the patient PRIVATE_DETAIL"))
                .when(links).requireAttachable(eq(info), eq(1), any());
        var macro = new ObjectMapper().createObjectNode().put("name", "fixture");
        macro.putObject("acknowledge").put("comment", "reviewed");
        macro.putObject("tickler").put("taskAssignedTo", "999998").put("message", "fixture tickler");
        try (var servlet = mockStatic(CurrentRequest.class);
             var session = mockStatic(LoggedInInfo.class);
             var routing = mockStatic(CommonLabResultData.class);
             var logs = LogCapture.forLogger(ReportMacroController.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            session.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(info);
            var outcome = newController(ReportMacroController.class).runMacroOutcome(macro, request);
            assertThat(outcome.success()).isFalse();
            assertThat(outcome.acknowledged()).isFalse();
            // The attachment is validated before the acknowledgement touches the routing rows.
            routing.verify(() -> CommonLabResultData.acknowledgeReport(anyInt(), anyString(), any(), any(), anyBoolean(), any()), never());
            routing.verify(() -> CommonLabResultData.updateReviewedReportStatus(anyInt(), any(), org.mockito.ArgumentMatchers.anyChar(), any(), any(), anyBoolean(), any()), never());
            verify(ticklers, never()).persist(any(Tickler.class));
            verify(links, never()).syncAttachments(any(), any(), any());
            assertThat(logs.messages()).anyMatch(message -> message.contains("lab attachment refused"));
            assertThat(logs.messages().toString()).doesNotContain("PRIVATE_");
        }
    }

    @org.junit.jupiter.api.Test
    @DisplayName("should attach the reviewed item as a document, and acknowledge it, when the document viewer runs a tickler macro")
    void shouldAttachDocumentAsDocument_whenLabTypeIsDoc() throws Exception {
        var request = new MockHttpServletRequest("POST", "/oscarMDS/RunMacro");
        request.setParameter("segmentID", "456");
        request.setParameter("labType", "DOC");
        request.setParameter("demographicNo", "1");
        var security = createAndRegisterMock(SecurityInfoManager.class);
        createAndRegisterMock(PatientLabRoutingDao.class);
        createAndRegisterMock(ProviderLabRoutingDao.class);
        createAndRegisterMock(QueueDocumentLinkDao.class);
        createAndRegisterMock(CtlDocumentDao.class);
        var ticklers = createAndRegisterMock(TicklerDao.class);
        var links = createAndRegisterMock(TicklerAttachmentService.class);
        createAndRegisterMock(UserPropertyDAO.class);
        var info = mock(LoggedInInfo.class);
        when(info.getLoggedInProviderNo()).thenReturn("999998");
        when(info.getIp()).thenReturn("127.0.0.1");
        var macro = new ObjectMapper().createObjectNode().put("name", "fixture");
        macro.putObject("acknowledge").put("comment", "reviewed");
        macro.putObject("tickler").put("taskAssignedTo", "999998").put("message", "fixture tickler");
        doAnswer(invocation -> {
            Tickler saved = invocation.getArgument(0);
            saved.setId(78);
            return null;
        }).when(ticklers).persist(any(Tickler.class));
        try (var servlet = mockStatic(CurrentRequest.class);
             var session = mockStatic(LoggedInInfo.class);
             var routing = mockStatic(CommonLabResultData.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            session.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(info);
            routing.when(() -> CommonLabResultData.updateReviewedReportStatus(456, info, 'A', "reviewed", "DOC", false, null))
                    .thenReturn(new CommonLabResultData.ReportChainUpdate(1, java.util.List.of(456)));
            var outcome = newController(ReportMacroController.class).runMacroOutcome(macro, request);
            assertThat(outcome.success()).isTrue();
            assertThat(outcome.acknowledged()).isTrue();
            assertThat(outcome.clearedCount()).isEqualTo(1);
            // A document submitted as a lab source is refused by the service, so it must
            // travel under the document type and never as a lab.
            verify(links).requireAttachable(eq(info), eq(1),
                    argThat(map -> map.size() == 1 && map.get(DocumentType.DOC).contains("456")));
            verify(ticklers).persist(any(Tickler.class));
            verify(links).syncAttachments(eq(info), any(Tickler.class),
                    argThat(map -> map.size() == 1 && map.get(DocumentType.DOC).contains("456")));
        }
    }

    @org.junit.jupiter.api.Test
    @DisplayName("should refuse the whole macro, acknowledgement included, when the document may not be attached to that patient")
    void shouldFailMacroWithoutAcknowledging_whenDocumentAttachmentRefused() throws Exception {
        var request = new MockHttpServletRequest("POST", "/oscarMDS/RunMacro");
        request.setParameter("segmentID", "456");
        request.setParameter("labType", "DOC");
        request.setParameter("demographicNo", "1");
        createAndRegisterMock(SecurityInfoManager.class);
        createAndRegisterMock(PatientLabRoutingDao.class);
        createAndRegisterMock(ProviderLabRoutingDao.class);
        createAndRegisterMock(QueueDocumentLinkDao.class);
        var ticklers = createAndRegisterMock(TicklerDao.class);
        var links = createAndRegisterMock(TicklerAttachmentService.class);
        var info = mock(LoggedInInfo.class);
        when(info.getLoggedInProviderNo()).thenReturn("999998");
        doThrow(new SecurityException("doc attachment does not belong to the patient"))
                .when(links).requireAttachable(eq(info), eq(1), argThat(map -> map.containsKey(DocumentType.DOC)));
        var macro = new ObjectMapper().createObjectNode().put("name", "fixture");
        macro.putObject("acknowledge").put("comment", "reviewed");
        macro.putObject("tickler").put("taskAssignedTo", "999998").put("message", "fixture tickler");
        try (var servlet = mockStatic(CurrentRequest.class);
             var session = mockStatic(LoggedInInfo.class);
             var routing = mockStatic(CommonLabResultData.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            session.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(info);
            var outcome = newController(ReportMacroController.class).runMacroOutcome(macro, request);
            assertThat(outcome.success()).isFalse();
            assertThat(outcome.acknowledged()).isFalse();
            routing.verify(() -> CommonLabResultData.acknowledgeReport(anyInt(), anyString(), any(), any(), anyBoolean(), any()), never());
            routing.verify(() -> CommonLabResultData.updateReviewedReportStatus(anyInt(), any(), org.mockito.ArgumentMatchers.anyChar(), any(), any(), anyBoolean(), any()), never());
            verify(ticklers, never()).persist(any(Tickler.class));
            verify(links, never()).syncAttachments(any(), any(), any());
        }
    }

    @org.junit.jupiter.api.Test
    @DisplayName("should fail a document tickler macro before any side effect when the document id is missing")
    void shouldFailMacro_whenDocumentIdMissing() throws Exception {
        var request = new MockHttpServletRequest("POST", "/oscarMDS/RunMacro");
        request.setParameter("labType", "DOC");
        request.setParameter("demographicNo", "1");
        createAndRegisterMock(SecurityInfoManager.class);
        var ticklers = createAndRegisterMock(TicklerDao.class);
        var links = createAndRegisterMock(TicklerAttachmentService.class);
        var info = mock(LoggedInInfo.class);
        when(info.getLoggedInProviderNo()).thenReturn("999998");
        var macro = new ObjectMapper().createObjectNode().put("name", "fixture");
        macro.putObject("tickler").put("taskAssignedTo", "999998").put("message", "fixture tickler");
        try (var servlet = mockStatic(CurrentRequest.class);
             var session = mockStatic(LoggedInInfo.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            session.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(info);
            var outcome = newController(ReportMacroController.class).runMacroOutcome(macro, request);
            assertThat(outcome.success()).isFalse();
            verify(ticklers, never()).persist(any(Tickler.class));
            verify(links, never()).requireAttachable(any(), any(), any());
            verify(links, never()).syncAttachments(any(), any(), any());
        }
    }

    /**
     * The patient's Audit Information page selects log rows by patient number. The acknowledged
     * lab's patient is the one it is filed under; the request only repeats what the page was
     * opened with. An unmatched lab has no patient.
     */
    @ParameterizedTest
    @CsvSource(value = {"42, 42", "0, NULL", "NULL, NULL"}, nullValues = "NULL")
    @DisplayName("should log a macro acknowledgement with the lab's own patient")
    void shouldLogTheRoutedPatient_whenAMacroAcknowledgesALab(Integer routed, String logged) throws Exception {
        var macro = new ObjectMapper().createObjectNode().put("name", "fixture");
        macro.putObject("acknowledge").put("comment", "");

        var info = runLoggedMacro(macro, "HL7", routed == null ? java.util.List.of()
                : java.util.List.of(new PatientLabRouting(123, "HL7", routed)));

        logActionMock.verify(() -> LogAction.addLogSynchronous(info, LogConst.ACK, LogConst.CON_MDS_LAB, "123", logged, "labType=HL7"));
        logActionMock.verifyNoMoreInteractions();
    }

    /** The document viewer runs macros too; a document is filed through its own link table. */
    @ParameterizedTest
    @CsvSource(value = {"42, 42", "-1, NULL"}, nullValues = "NULL")
    @DisplayName("should log a macro acknowledgement with the document's own patient")
    void shouldLogTheLinkedPatient_whenAMacroAcknowledgesADocument(Integer linked, String logged) throws Exception {
        var link = new CtlDocument();
        link.setId(new CtlDocumentPK("demographic", linked, 123));
        when(createAndRegisterMock(CtlDocumentDao.class).getCtrlDocument(123)).thenReturn(link);
        var macro = new ObjectMapper().createObjectNode().put("name", "fixture");
        macro.putObject("acknowledge").put("comment", "");

        var info = runLoggedMacro(macro, "DOC", java.util.List.of());

        logActionMock.verify(() -> LogAction.addLogSynchronous(info, LogConst.ACK, LogConst.CON_DOCUMENT, "123", logged, "labType=DOC"));
        logActionMock.verifyNoMoreInteractions();
    }

    @org.junit.jupiter.api.Test
    @DisplayName("should log the macro's tickler as a tickler of its patient")
    void shouldLogTheTicklerAndItsPatient_whenAMacroFilesATickler() throws Exception {
        var macro = new ObjectMapper().createObjectNode().put("name", "fixture");
        macro.putObject("tickler").put("taskAssignedTo", "999998").put("message", "fixture tickler");

        var info = runLoggedMacro(macro, "HL7", java.util.List.of(new PatientLabRouting(123, "HL7", 1)));

        logActionMock.verify(() -> LogAction.addLogSynchronous(info, LogConst.ADD, LogConst.CON_TICKLER, "77", "1", null));
        logActionMock.verifyNoMoreInteractions();
    }

    /** Runs one macro on lab or document 123 for a request that names patient 1; a filed tickler gets id 77. */
    private LoggedInInfo runLoggedMacro(com.fasterxml.jackson.databind.node.ObjectNode macro, String labType,
            java.util.List<PatientLabRouting> routings) {
        var request = new MockHttpServletRequest("POST", "/oscarMDS/RunMacro");
        request.setParameter("segmentID", "123");
        request.setParameter("labType", labType);
        request.setParameter("demographicNo", "1");
        createAndRegisterMock(SecurityInfoManager.class);
        createAndRegisterMock(TicklerAttachmentService.class);
        createAndRegisterMock(UserPropertyDAO.class);
        when(createAndRegisterMock(PatientLabRoutingDao.class).findByLabNoAndLabType(123, "HL7")).thenReturn(routings);
        doAnswer(invocation -> {
            invocation.<Tickler>getArgument(0).setId(77);
            return null;
        }).when(createAndRegisterMock(TicklerDao.class)).persist(any(Tickler.class));
        var info = mock(LoggedInInfo.class);
        when(info.getLoggedInProviderNo()).thenReturn("999998");
        when(info.getIp()).thenReturn("127.0.0.1");
        try (var servlet = mockStatic(CurrentRequest.class);
             var session = mockStatic(LoggedInInfo.class);
             var routing = mockStatic(CommonLabResultData.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            session.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(info);
            routing.when(() -> CommonLabResultData.updateReviewedReportStatus(eq(123), eq(info), eq('A'), any(), eq(labType), anyBoolean(), any()))
                    .thenReturn(new CommonLabResultData.ReportChainUpdate(1, java.util.List.of(123)));
            assertThat(newController(ReportMacroController.class).runMacroOutcome(macro, request).success()).isTrue();
        }
        return info;
    }
}
