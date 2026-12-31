/* SPDX-License-Identifier: AGPL-3.0-or-later */
/* Copyright (c) 2026 CARLOS Contributors */
package io.github.carlos_emr.carlos.lab.pageUtil;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.*;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.service.LabFilingService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@Tag("unit")
class FileLabsControllerUnitTest extends CarlosUnitTestBase {
    final MockHttpServletRequest request = new MockHttpServletRequest();
    final MockHttpServletResponse response = new MockHttpServletResponse();
    final LoggedInInfo info = mock(LoggedInInfo.class);
    MockedStatic<CommonLabResultData> filing;
    final FileLabsController action = new FileLabsController(mock(LabFilingService.class));

    @BeforeEach void fixture() {
        registerMock(SecurityInfoManager.class, mock(SecurityInfoManager.class));
        registerMock(PatientLabRoutingDao.class, mock(PatientLabRoutingDao.class));
        registerMock(ProviderLabRoutingDao.class, mock(ProviderLabRoutingDao.class));
        registerMock(QueueDocumentLinkDao.class, mock(QueueDocumentLinkDao.class));
        filing = mockStatic(CommonLabResultData.class);
        request.setMethod("POST"); request.setParameter("flaggedLabId", "42"); request.setParameter("labType", "DOC");
    }
    @AfterEach void release() {
        if (filing != null) filing.close();
    }
    JsonNode result() throws Exception { return new ObjectMapper().readTree(response.getContentAsString()); }

    @Test void docAjaxReportsExactConfirmedIdentityAndUsesAuthenticatedOverload() throws Exception {
        filing.when(() -> CommonLabResultData.fileLabs(any(), eq(info))).thenAnswer(call -> {
            ArrayList<String[]> selected = call.getArgument(0);
            assertThat(selected).hasSize(1); assertThat(selected.get(0)).containsExactly("42", "DOC"); return true;
        });
        action.fileReport(info, request, response);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(result().path("success").asBoolean()).isTrue(); assertThat(result().path("accepted").asBoolean()).isTrue();
        assertThat(result().path("document").asInt()).isEqualTo(42); assertThat(result().path("retryable").asBoolean()).isFalse();
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        filing.verify(() -> CommonLabResultData.fileLabs(any(), anyString()), never());
    }

    @ParameterizedTest @ValueSource(booleans = {false, true})
    void rejectedOrUnknownDocOutcomeNeverReportsSuccessOrPermitsReplay(boolean accepted) throws Exception {
        filing.when(() -> CommonLabResultData.fileLabs(any(), eq(info))).thenThrow(
                new CommonLabResultData.FilingFailure(new SecurityException("PRIVATE denial detail"), accepted));
        action.fileReport(info, request, response);
        assertThat(response.getStatus()).isEqualTo(accepted ? 500 : 403);
        assertThat(result().path("success").asBoolean()).isFalse(); assertThat(result().path("accepted").asBoolean()).isEqualTo(accepted);
        assertThat(result().path("document").asInt()).isEqualTo(42); assertThat(result().path("retryable").asBoolean()).isFalse();
        assertThat(response.getContentAsString()).doesNotContain("PRIVATE");
    }

    /** The text of an exception can name a patient. The answer cannot be written either, so both lines are there. */
    @Test void shouldLogTheTraceWithoutTheText_whenAFilingFails() throws Exception {
        filing.when(() -> CommonLabResultData.fileLabs(any(), eq(info))).thenThrow(
                new CommonLabResultData.FilingFailure(new SecurityException("PRIVATE denial detail"), false));
        var broken = mock(jakarta.servlet.http.HttpServletResponse.class);
        when(broken.getOutputStream()).thenThrow(new IOException("PRIVATE stream detail"));
        try (LogCapture logs = LogCapture.forLogger(FileLabsController.class)) {
            action.fileReport(info, request, broken);
            assertThat(logs.messages()).noneMatch(line -> line.contains("PRIVATE")).satisfiesExactly(
                    line -> assertThat(line).startsWith("Inbox filing was not confirmed: ").contains("Caused by: java.lang.SecurityException"),
                    line -> assertThat(line).startsWith("Could not report inbox filing outcome: ").contains("java.io.IOException"));
            assertThat(logs.events()).allSatisfy(event -> assertThat(event.getThrown()).isNull());
        }
    }

    @Test void successfulBatchUsesJsonMediaTypeAndSerializedCanonicalReferences() throws Exception {
        request.setParameter("flaggedLabs", "{\"files\":[\"42:DOC\",\"43:DOC\"]}");
        filing.when(() -> CommonLabResultData.fileLabs(any(), eq(info))).thenReturn(true);
        action.fileSelection(info, request, response);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).isEqualTo("application/json;charset=UTF-8");
        assertThat(response.getCharacterEncoding()).isEqualTo("UTF-8");
        assertThat(result().path("files").get(0).asText()).isEqualTo("42:DOC");
        assertThat(result().path("files").get(1).asText()).isEqualTo("43:DOC");
        assertThat(result().path("success").asBoolean()).isTrue();
    }

    @Test void rejectedFilingNeverReflectsHtmlExceptionDetailsIntoTheJsonResponse() throws Exception {
        filing.when(() -> CommonLabResultData.fileLabs(any(), eq(info))).thenThrow(
                new IllegalArgumentException("</script><img src=x onerror=alert(1)>"));
        action.fileReport(info, request, response);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentType()).isEqualTo("application/json;charset=UTF-8");
        assertThat(result().path("error").asText()).isEqualTo("Filing was refused");
        assertThat(result().path("accepted").asBoolean()).isFalse();
        assertThat(response.getContentAsString()).doesNotContain("<", "onerror", "script");
    }

    @Test void falseServiceResultIsVisibleAndConservativelyAccepted() throws Exception {
        filing.when(() -> CommonLabResultData.fileLabs(any(), eq(info))).thenReturn(false);
        action.fileReport(info, request, response);
        assertThat(response.getStatus()).isEqualTo(500); assertThat(result().path("success").asBoolean()).isFalse();
        assertThat(result().path("accepted").asBoolean()).isTrue();
    }

    @ParameterizedTest @ValueSource(strings = {"/oscarMDS/FileLabs", "/oscarMDS/FileReport"})
    void bothAddressesTakeOnlyAPost(String address) throws Exception {
        try (PageServletFixture pages = PageServletFixture.with(FileLabsController.class, () -> action)) {
            for (String method : List.of("GET", "PUT", "DELETE")) {
                MockHttpServletResponse refused = pages.send(pages.signedIn(method, address));
                assertThat(refused.getStatus()).isEqualTo(405); assertThat(refused.getHeader("Allow")).isEqualTo("POST");
            }
        }
        filing.verifyNoInteractions();
    }

    @Test void theAddressForManyReportsRefusesTheOldParameterForOneReport() throws Exception {
        try (PageServletFixture pages = PageServletFixture.with(FileLabsController.class, () -> action)) {
            var old = pages.signedIn("POST", "/oscarMDS/FileLabs");
            old.setParameter("method", "fileLabAjax"); old.setParameter("flaggedLabId", "42"); old.setParameter("labType", "DOC");
            assertThat(pages.send(old).getStatus()).isEqualTo(400);
        }
        filing.verifyNoInteractions();
    }

    @Test void duplicateAjaxSelectionRejectsWithoutCallingService() throws Exception {
        request.setParameter("flaggedLabId", new String[]{"42", "43"}); action.fileReport(info, request, response);
        assertThat(response.getStatus()).isEqualTo(400); assertThat(result().path("accepted").asBoolean()).isFalse();
        filing.verifyNoInteractions();
    }

    @Test void malformedBatchIsNotAnEmptySuccessfulFiling() throws Exception {
        request.setParameter("flaggedLabs", "{not-json"); action.fileSelection(info, request, response);
        assertThat(response.getStatus()).isEqualTo(400); assertThat(result().path("success").asBoolean()).isFalse();
        filing.verifyNoInteractions();
    }

    @Test void batchPartialCommitDoesNotReturnSuccessfulFiles() throws Exception {
        request.setParameter("flaggedLabs", "{\"files\":[\"42:DOC\",\"43:DOC\"]}");
        filing.when(() -> CommonLabResultData.fileLabs(any(), eq(info))).thenThrow(
                new CommonLabResultData.FilingFailure(new IllegalStateException("later item failed"), true));
        action.fileSelection(info, request, response);
        assertThat(response.getStatus()).isEqualTo(500); assertThat(result().path("accepted").asBoolean()).isTrue();
        assertThat(result().path("success").asBoolean()).isFalse(); assertThat(result().has("files")).isFalse();
    }

    @ParameterizedTest @ValueSource(booleans = {false, true})
    void responseFailureAfterCommitCannotBeReclassifiedAsUnaccepted(boolean batch) throws Exception {
        var broken = mock(jakarta.servlet.http.HttpServletResponse.class);
        when(broken.getOutputStream()).thenThrow(new IllegalStateException("Response channel already selected"));
        request.setParameter("flaggedLabs", "{\"files\":[\"42:DOC\"]}");
        filing.when(() -> CommonLabResultData.fileLabs(any(), eq(info))).thenReturn(true);
        assertThatThrownBy(() -> {if (batch) action.fileSelection(info, request, broken); else action.fileReport(info, request, broken);}).isInstanceOf(IllegalStateException.class);
        filing.verify(() -> CommonLabResultData.fileLabs(any(), eq(info)), times(1));
        verify(broken).setStatus(200); verify(broken, never()).setStatus(500);
        verify(broken, times(1)).getOutputStream();
    }
}
