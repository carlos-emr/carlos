/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Licensed under the GNU Affero General Public License, version 3 or later.
 */
package io.github.carlos_emr.carlos.mds.pageUtil;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.mockito.MockedStatic.Verification;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.IncidentLog;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData.ReportChainUpdate;
import io.github.carlos_emr.carlos.lab.service.CommonLabResultWriteService;
import io.github.carlos_emr.carlos.lab.service.LabMacroService;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@DisplayName("The review of a report")
class ReportStatusUpdateControllerUnitTest extends CarlosUnitTestBase {

    private static final String REVIEW = "/oscarMDS/UpdateStatus";
    private static final String COMMENT = "/oscarMDS/AddReportComment";
    private static final String MACRO = "/oscarMDS/RunMacro";

    private final LabMacroService macros = mock(LabMacroService.class);
    private final CommonLabResultWriteService reports = mock(CommonLabResultWriteService.class);
    private PageServletFixture pages;

    @BeforeEach
    void open() {
        authorizeEndpoint("w", "_lab");
        registerMock(LabMacroService.class, macros);
        registerMock(CommonLabResultWriteService.class, reports);
        pages = PageServletFixture.withRegisteredMocks(ReportStatusUpdateController.class);
    }

    @AfterEach
    void close() {
        pages.close();
    }

    private MockHttpServletRequest acknowledgement(String address) {
        MockHttpServletRequest request = pages.signedIn("POST", address);
        request.setParameter("segmentID", "169");
        request.setParameter("labType", "HL7");
        request.setParameter("status", "A");
        request.setParameter("comment", "FAKE comment");
        request.setParameter("providerNo", "101");
        return request;
    }

    /** The review by the provider who is signed in, whatever provider number the page sends. */
    private ReportChainUpdate storedReview(CommonLabResultWriteService target, char status) {
        return target.updateReviewedReportStatus(eq(169), signedIn(), eq(status), eq("FAKE comment"), eq("HL7"),
                eq(false), isNull());
    }

    private boolean storedComment(CommonLabResultWriteService target) {
        return target.commentOnReviewedReport(eq(169), signedIn(), eq('A'), eq("FAKE comment"), eq("HL7"));
    }

    private static LoggedInInfo signedIn() {
        return argThat(user -> user != null && "999998".equals(user.getLoggedInProviderNo()));
    }

    private static Verification auditEntry(String patient) {
        return () -> LogAction.addLog("999998", LogConst.ACK, LogConst.CON_HL7_LAB, "169", "127.0.0.1", patient);
    }

    private static JsonNode json(MockHttpServletResponse answer) throws Exception {
        assertThat(answer.getStatus()).isEqualTo(200);
        assertThat(answer.getContentType()).startsWith("application/json");
        return new ObjectMapper().readTree(answer.getContentAsString());
    }

    @Test
    void shouldTellAScriptWhatLeftTheInbox_afterAReview() throws Exception {
        when(storedReview(reports, 'A')).thenAnswer(call -> {
            logActionMock.verifyNoInteractions();
            return new ReportChainUpdate(2, List.of(168, 169), null);
        });
        MockHttpServletRequest request = acknowledgement(REVIEW);
        request.setParameter("ajaxcall", "yes");

        assertThat(json(pages.send(request))).isEqualTo(new ObjectMapper().readTree(
                "{\"clearedCount\": 2, \"affectedVersionIds\": [168, 169], \"retainedVersionIds\": []}"));
        logActionMock.verify(auditEntry(null));
    }

    @ParameterizedTest
    @ValueSource(strings = {REVIEW, COMMENT})
    void shouldNotAuditOrLogClinicalText_whenStorageFails(String address) throws Exception {
        if (address.equals(REVIEW)) {
            when(storedReview(reports, 'A')).thenThrow(new IllegalStateException("FAKE routing", new IllegalArgumentException("FAKE cause")));
        } else {
            when(storedComment(reports)).thenThrow(new IllegalStateException("FAKE routing", new IllegalArgumentException("FAKE cause")));
        }

        try (LogCapture log = LogCapture.forLogger(IncidentLog.class)) {
            assertThat(pages.send(acknowledgement(address)).getStatus()).isEqualTo(500);
            assertPrivateFailure(log, "IllegalStateException");
        }
        if (address.equals(REVIEW)) {
            storedReview(verify(reports), 'A');
        } else {
            storedComment(verify(reports));
        }
        logActionMock.verifyNoInteractions();
    }

    @ParameterizedTest
    @ValueSource(strings = {REVIEW, COMMENT})
    void shouldStoreOnceAndKeepDiagnosticsPrivate_whenTheReplyFails(String address) throws Exception {
        MockHttpServletRequest request = acknowledgement(address);
        request.setParameter("ajaxcall", "yes");
        if (address.equals(REVIEW)) {
            when(storedReview(reports, 'A')).thenReturn(new ReportChainUpdate(1, List.of(169), null));
        } else {
            when(storedComment(reports)).thenReturn(true);
        }
        try (MockedStatic<JsonResponseWriter> writer = mockStatic(JsonResponseWriter.class);
                LogCapture log = LogCapture.forLogger(IncidentLog.class)) {
            writer.when(() -> JsonResponseWriter.write(any(), any()))
                    .thenThrow(new IOException("FAKE response", new IllegalStateException("FAKE cause")));

            assertThat(pages.send(request).getStatus()).isEqualTo(500);
            assertPrivateFailure(log, "IOException");
        }
        if (address.equals(REVIEW)) {
            storedReview(verify(reports), 'A');
        } else {
            storedComment(verify(reports));
        }
    }

    private static void assertPrivateFailure(LogCapture log, String type) {
        assertThat(log.messages()).anyMatch(message -> message.contains(type));
        assertThat(log.messages()).allSatisfy(message -> assertThat(message).doesNotContain("FAKE"));
        assertThat(log.events()).allMatch(event -> event.getThrown() == null);
    }

    @Test
    void shouldTellTheInboxWhatAMacroDid_whenItAcknowledgesTheReport() throws Exception {
        when(macros.run(signedIn(), eq("東京"), eq(new LabMacroService.Report("169", "HL7", "1", "168,169"))))
                .thenReturn(Optional.of(new LabMacroService.Outcome(true, true, 2, List.of(168, 169))));
        MockHttpServletRequest request = macro("東京");
        request.setParameter("multiID", "168,169");

        assertThat(json(pages.send(request))).isEqualTo(new ObjectMapper().readTree("""
                {"success": true, "acknowledged": true, "clearedCount": 2, "affectedVersionIds": [168, 169],
                 "retainedVersionIds": []}"""));
    }

    @Test
    void shouldTellTheScript_thatNoMacroWasRun() throws Exception {
        when(macros.run(any(), any(), any())).thenReturn(Optional.empty());

        assertThat(json(pages.send(macro("FAKE macro")))).isEqualTo(new ObjectMapper().readTree(
                "{\"success\": false, \"error\": \"No macros defined in provider preferences\"}"));

        MockHttpServletRequest nameless = macro("FAKE macro");
        nameless.removeParameter("name");
        assertThat(json(pages.send(nameless))).isEqualTo(new ObjectMapper().readTree(
                "{\"success\": false, \"error\": \"No macro name provided\"}"));
        verify(macros).run(any(), any(), any());
    }

    private MockHttpServletRequest macro(String name) {
        MockHttpServletRequest request = pages.signedIn("POST", MACRO);
        request.setParameter("name", name);
        request.setParameter("segmentID", "169");
        request.setParameter("labType", "HL7");
        request.setParameter("demographicNo", "1");
        return request;
    }

    @Test
    void shouldCloseTheWindow_afterAReviewFromAForm() throws Exception {
        when(storedReview(reports, 'A')).thenReturn(new ReportChainUpdate(1, List.of(169), null));

        assertThat(pages.send(acknowledgement(REVIEW)).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/oscarMDS/Close.jsp");
    }

    @Test
    void shouldLogAnAcknowledgement_underThePatientTheStoredReportBelongsTo() throws Exception {
        when(storedReview(reports, 'A')).thenAnswer(call -> {
            logActionMock.verifyNoInteractions();
            return new ReportChainUpdate(1, List.of(169), "77");
        });

        pages.send(acknowledgement(REVIEW));

        logActionMock.verify(auditEntry("77"));
    }

    @Test
    void shouldNotLogAnAcknowledgement_forAnotherStatus() throws Exception {
        when(storedReview(reports, 'F')).thenReturn(new ReportChainUpdate(1, List.of(169), null));
        MockHttpServletRequest request = acknowledgement(REVIEW);
        request.setParameter("status", "F");

        assertThat(pages.send(request).getStatus()).isEqualTo(200);

        storedReview(verify(reports), 'F');
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldConfirmTheReview_whenOnlyItsAuditEntryFails() throws Exception {
        when(storedReview(reports, 'A')).thenReturn(new ReportChainUpdate(1, List.of(169), null));
        logActionMock.when(auditEntry(null)).thenThrow(new IllegalStateException("FAKE text of the failure"));

        try (LogCapture log = LogCapture.forLogger(ReportStatusUpdateController.class)) {
            MockHttpServletResponse answer = pages.send(acknowledgement(REVIEW));
            assertThat(answer.getStatus()).isEqualTo(200);
            assertThat(answer.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/oscarMDS/Close.jsp");
            logActionMock.verify(auditEntry(null));
            assertThat(log.messages()).singleElement().asString().contains("IllegalStateException").doesNotContain("FAKE");
        }
    }

    @Test
    void shouldAnswerWithTheTime_whenACommentIsStored() throws Exception {
        when(storedComment(reports)).thenReturn(true);

        assertThat(json(pages.send(acknowledgement(COMMENT))).path("date").asText()).matches("\\d\\d-\\S+-\\d\\d \\d\\d \\d\\d");
    }

    @Test
    void shouldFail_whenACommentIsNotStored() throws Exception {
        when(storedComment(reports)).thenReturn(false);

        assertThat(pages.send(acknowledgement(COMMENT)).getStatus()).isEqualTo(500);
    }

    @ParameterizedTest
    @ValueSource(strings = {REVIEW, COMMENT})
    void shouldRefuseAReview_whenTheUserMayNotChangeTheReport(String address) throws Exception {
        when(storedReview(reports, 'A')).thenThrow(new SecurityException("FAKE refusal"));
        when(storedComment(reports)).thenThrow(new SecurityException("FAKE refusal"));

        assertThat(pages.send(acknowledgement(address)).getStatus()).isEqualTo(403);

        logActionMock.verifyNoInteractions();
    }

    @ParameterizedTest
    @CsvSource(ignoreLeadingAndTrailingWhitespace = false, value = {
            "segmentID,''", "segmentID,0", "segmentID,-1", "segmentID,FAKE", "status,''",
            "labType,''", "labType,doc", "labType,Doc", "labType,DOC ", "labType, DOC", "labType,DÓC", "labType,unknown"})
    void shouldRefuseARequest_withoutTheExactReportAndStatus(String parameter, String value) throws Exception {
        for (String address : List.of(REVIEW, COMMENT)) {
            MockHttpServletRequest request = acknowledgement(address);
            request.setParameter(parameter, value);
            assertThat(pages.send(request).getStatus()).as(address).isEqualTo(400);
        }
        verifyNoInteractions(reports);
    }

    @ParameterizedTest
    @ValueSource(strings = {REVIEW, COMMENT})
    void shouldRefuseARequest_withTwoTypesForOneReport(String address) throws Exception {
        MockHttpServletRequest request = acknowledgement(address);
        request.setParameter("labType", "HL7", "DOC");

        assertThat(pages.send(request).getStatus()).isEqualTo(400);

        verifyNoInteractions(reports);
    }

    @ParameterizedTest
    @ValueSource(strings = {REVIEW, COMMENT})
    void shouldStoreNothing_forALink(String address) throws Exception {
        MockHttpServletRequest link = acknowledgement(address);
        link.setMethod("GET");

        assertThat(pages.send(link).getStatus()).isEqualTo(405);

        verifyNoInteractions(reports);
    }
}
