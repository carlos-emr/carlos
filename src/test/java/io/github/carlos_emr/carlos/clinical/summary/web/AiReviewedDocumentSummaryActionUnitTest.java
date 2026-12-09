/* Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later. */
package io.github.carlos_emr.carlos.clinical.summary.web;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import io.github.carlos_emr.carlos.clinical.summary.*;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.Locale;
import java.util.MissingResourceException;
import java.util.ResourceBundle;
import java.util.UUID;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

/** Exercises real review state and exact synthetic bytes behind mocked request/authorization readers. */
@Tag("unit")
class AiReviewedDocumentSummaryActionUnitTest {
    private static final String TEXT = "FAKE document. Repeat blood work was planned.";
    private static final DocumentSummaryReviewBinding.Scope SCOPE = new DocumentSummaryReviewBinding.Scope("FAKE-clinic", 7, 11);
    private static final DocumentSummaryReviewBinding.Metadata META = new DocumentSummaryReviewBinding.Metadata("FAKE.txt", "text/plain", "FAKE document", 1234L);
    private static final String GENERATION_KEY = AiReviewedDocumentSummary2Action.class.getName() + ".generation";
    private static final String AUDIT = AiReviewedDocumentSummary2Action.AUDIT_CONTENT;
    private final DocumentSummaryReviewContext context = mock(DocumentSummaryReviewContext.class);
    private final DocumentSummaryService generator = mock(DocumentSummaryService.class);
    private final HttpServletRequest request = mock(HttpServletRequest.class);
    private final HttpServletResponse response = mock(HttpServletResponse.class);
    private final HttpSession session = mock(HttpSession.class);
    private final LoggedInInfo actor = actor(71);
    private final Map<String, Object> state = new HashMap<>();
    private MockedStatic<ServletActionContext> servlet;
    private MockedStatic<LoggedInInfo> authentication;
    private MockedStatic<DocumentSummaryReviewContext> enabled;
    private MockedStatic<LogAction> audit;
    private AiReviewedDocumentSummary2Action action;

    private static LoggedInInfo actor(int login) {
        var actor = mock(LoggedInInfo.class); var provider = mock(Provider.class); var security = mock(Security.class);
        when(provider.getProviderNo()).thenReturn("FAKE-provider"); when(provider.getFormattedName()).thenReturn("FAKE Clinician");
        when(security.getSecurityNo()).thenReturn(login);
        when(actor.getLoggedInProvider()).thenReturn(provider); when(actor.getLoggedInSecurity()).thenReturn(security);
        return actor;
    }
    @BeforeEach void setUp() throws Exception {
        servlet = mockStatic(ServletActionContext.class);
        servlet.when(ServletActionContext::getRequest).thenReturn(request); servlet.when(ServletActionContext::getResponse).thenReturn(response);
        authentication = mockStatic(LoggedInInfo.class);
        authentication.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(actor);
        enabled = mockStatic(DocumentSummaryReviewContext.class); enabled.when(DocumentSummaryReviewContext::enabled).thenReturn(true);
        audit = mockStatic(LogAction.class);
        when(request.getMethod()).thenReturn("GET"); when(request.getSession(false)).thenReturn(session);
        when(request.getParameterValues("documentId")).thenReturn(new String[]{"11"});
        when(session.getAttribute(anyString())).thenAnswer(invocation -> state.get(invocation.getArgument(0)));
        doAnswer(invocation -> { state.put(invocation.getArgument(0), invocation.getArgument(1)); return null; }).when(session).setAttribute(anyString(), any());
        doAnswer(invocation -> { state.remove(invocation.getArgument(0)); return null; }).when(session).removeAttribute(anyString());
        when(context.load(any(LoggedInInfo.class), eq(11))).thenReturn(new DocumentSummaryReviewContext.Snapshot(SCOPE, META));
        when(context.read(any())).thenAnswer(ignored -> bytes()); when(context.currentSource(any())).thenAnswer(ignored -> source());
        var generatedSummary = summary();
        when(generator.summarize(TEXT)).thenReturn(generatedSummary);
        action = new AiReviewedDocumentSummary2Action(context, generator, "FAKE-model@r1");
    }
    @AfterEach void close() {
        Object current = state.get(DocumentSummaryReviewSession.SESSION_KEY);
        if (current instanceof DocumentSummaryReviewSession review) review.close();
        if (audit != null) audit.close();
        if (enabled != null) enabled.close();
        if (authentication != null) authentication.close();
        if (servlet != null) servlet.close();
    }
    private static DocumentSummary summary() {
        var result = mock(DocumentSummary.class);
        when(result.overview()).thenReturn("FAKE document.");
        when(result.points()).thenReturn(List.of(Map.of("text", "Repeat blood work was planned.",
                "evidence", List.of("Repeat blood work was planned."))));
        return result;
    }
    private static byte[] bytes() { return TEXT.getBytes(StandardCharsets.UTF_8); }
    private static String message(String key) { return ResourceBundle.getBundle("oscarResources", Locale.ENGLISH).getString(key); }
    private static DocumentSummaryReviewBinding.Source source() { return DocumentSummaryReviewBinding.capture(SCOPE, META, bytes()); }
    private DocumentSummaryReviewSession current() { return (DocumentSummaryReviewSession) state.get(DocumentSummaryReviewSession.SESSION_KEY); }
    private DocumentSummaryReviewSession generate() throws Exception {
        when(request.getMethod()).thenReturn("POST"); assertThat(action.generate()).isEqualTo(ActionSupport.SUCCESS); return current();
    }
    private void token(DocumentSummaryReviewSession review) {
        String draftId = review.view(actor, SCOPE, source()).draftId().toString();
        when(request.getParameterValues("draftId")).thenReturn(new String[]{draftId});
    }
    private void approve(DocumentSummaryReviewSession review) throws Exception {
        when(request.getMethod()).thenReturn("POST"); token(review);
        when(request.getParameterValues("affirmReview")).thenReturn(new String[]{"true"});
        assertThat(action.approve()).isEqualTo(ActionSupport.SUCCESS);
    }
    @Test void disabledAnswers404BeforeMethodAuthOrReaders() throws Exception {
        enabled.when(DocumentSummaryReviewContext::enabled).thenReturn(false);
        assertThat(action.approve()).isEqualTo(ActionSupport.NONE); verify(response).sendError(404);
        verifyNoInteractions(context, generator); authentication.verifyNoInteractions();
    }
    @Test void mutationsRejectGetBeforeAnySourceOrModelRead() throws Exception {
        assertThat(action.generate()).isEqualTo(ActionSupport.NONE);
        assertThat(action.approve()).isEqualTo(ActionSupport.NONE);
        assertThat(action.discard()).isEqualTo(ActionSupport.NONE);
        verify(response, times(3)).sendError(405); verifyNoInteractions(context, generator);
    }
    @Test void initialViewShowsUnreviewedNoticeWithoutModelOrApproval() throws Exception {
        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS); verifyNoInteractions(generator);
        verify(request).setAttribute("documentSummaryNotice", DocumentSummaryReviewBinding.unreviewedNotice());
        assertThat(state).doesNotContainKey(DocumentSummaryReviewSession.SESSION_KEY);
    }
    @Test void generationThenPreviewNeverApproveUntilAffirmativePost() throws Exception {
        var review = generate(); assertThat(review).isNotNull();
        when(request.getMethod()).thenReturn("GET"); assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(review.view(actor, SCOPE, source()).approved()).isFalse();
        approve(review); assertThat(review.view(actor, SCOPE, source()).approved()).isTrue();
        verify(request, atLeastOnce()).setAttribute("documentSummaryDeliveryReady", false);
    }
    @Test void missingAffirmationNeverProducesAReviewedLabel() throws Exception {
        var review = generate(); token(review); assertThat(action.approve()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(current()).isNull();
        verify(request, never()).setAttribute("documentSummaryReviewed", true);
    }
    @Test void staleDisplayedTokenCannotApproveOrDiscardNewerDraft() throws Exception {
        var review = generate(); when(request.getParameterValues("draftId")).thenReturn(new String[]{UUID.randomUUID().toString()});
        assertThat(action.approve()).isEqualTo(ActionSupport.NONE); verify(response).sendError(409);
        assertThat(current()).isSameAs(review); assertThat(review.view(actor, SCOPE, source()).approved()).isFalse();
    }
    @Test void changedLoginCannotUseExistingReview() throws Exception {
        var review = generate(); token(review);
        var nextLogin = actor(72);
        authentication.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(nextLogin);
        assertThat(action.approve()).isEqualTo(ActionSupport.NONE);
        verify(response).sendError(409);
        assertThat(current()).isNull();
        assertThatThrownBy(() -> review.view(actor, SCOPE, source())).isInstanceOf(IllegalStateException.class);
    }
    @Test void changedLoginDisposesPriorStateBeforeDeniedDocumentReaders() throws Exception {
        var review = generate(); approve(review);
        var nextLogin = actor(72);
        authentication.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(nextLogin);
        when(context.load(nextLogin, 11)).thenThrow(new SecurityException("FAKE denied document"));
        clearInvocations(context);
        assertThat(action.approve()).isEqualTo(ActionSupport.NONE);
        verify(response).sendError(409); verifyNoInteractions(context);
        assertThat(current()).isNull();
        assertThatThrownBy(() -> review.view(actor, SCOPE, source())).isInstanceOf(IllegalStateException.class);
    }
    @Test void changedSourceInvalidatesAndRemovesApproval() throws Exception {
        var review = generate(); approve(review);
        when(context.currentSource(any())).thenReturn(DocumentSummaryReviewBinding.capture(SCOPE, META, (TEXT + " Changed.").getBytes(StandardCharsets.UTF_8)));
        when(request.getMethod()).thenReturn("GET"); assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(current()).isNull();
        assertThatThrownBy(() -> review.view(actor, SCOPE, source())).isInstanceOf(IllegalStateException.class);
    }
    @Test void failedRegenerationClearsPriorApprovalAndRetainsOriginalWorkflow() throws Exception {
        var review = generate(); approve(review);
        when(generator.summarize(TEXT)).thenThrow(new ClinicalSummaryGenerationException("FAKE outage"));
        assertThat(action.generate()).isEqualTo(ActionSupport.SUCCESS); assertThat(current()).isNull();
        verify(request).setAttribute(eq("documentSummaryError"), contains("Original-only delivery remains available"));
        verify(request).setAttribute("documentSummaryError", message(AiReviewedDocumentSummary2Action.REVIEW_UNAVAILABLE_KEY));
    }
    @Test void shouldShowTheOptOutWording_notUnavailable_whenThePatientOptedOut() throws Exception {
        when(context.load(any(LoggedInInfo.class), eq(11))).thenThrow(new SavedDocumentSummaryService.SummariesRefusedException());
        when(request.getMethod()).thenReturn("POST");
        assertThat(action.generate()).isEqualTo(ActionSupport.SUCCESS);
        verify(request).setAttribute("documentSummaryOptedOut", true);
        verify(request).setAttribute("documentSummaryAllowed", false);
        verify(request, never()).setAttribute(eq("documentSummaryError"), any());
        verifyNoInteractions(generator);
        assertThat(current()).isNull();
    }
    @Test void staleGenerationFailureDoesNotRemoveNewerSessionsDraft() throws Exception {
        final DocumentSummaryReviewSession[] winner = new DocumentSummaryReviewSession[1];
        var winnerGenerator = mock(DocumentSummaryService.class);
        var winnerSummary = summary();
        when(winnerGenerator.summarize(TEXT)).thenReturn(winnerSummary);
        when(generator.summarize(TEXT)).thenAnswer(ignored -> {
            winner[0] = DocumentSummaryReviewSession.generate(SCOPE, META, AiReviewedDocumentSummaryActionUnitTest::bytes, winnerGenerator, "FAKE-winner", actor);
            state.put(GENERATION_KEY, UUID.randomUUID()); state.put(DocumentSummaryReviewSession.SESSION_KEY, winner[0]);
            throw new ClinicalSummaryGenerationException("FAKE superseded result");
        });
        generate(); assertThat(current()).isSameAs(winner[0]);
        assertThat(current().view(actor, SCOPE, source()).approved()).isFalse();
    }
    @Test void staleDocumentARequestCannotDeleteApprovedDocumentBReview() throws Exception {
        var otherScope = new DocumentSummaryReviewBinding.Scope("FAKE-clinic", 8, 12);
        var other = DocumentSummaryReviewSession.generate(otherScope, META, AiReviewedDocumentSummaryActionUnitTest::bytes,
                generator, "FAKE-model", actor);
        var otherSource = DocumentSummaryReviewBinding.capture(otherScope, META, bytes());
        other.approve(actor, otherScope, other.view(actor, otherScope, otherSource).draftId(), otherSource, true);
        state.put(DocumentSummaryReviewSession.SESSION_KEY, other);
        assertThat(action.execute()).isEqualTo(ActionSupport.NONE); verify(response).sendError(409);
        assertThat(current()).isSameAs(other);
        assertThat(other.view(actor, otherScope, otherSource).approved()).isTrue();
    }
    @Test void replacementBetweenGenerationInstallAndViewCannotDeleteApprovedNewerDocument() throws Exception {
        var otherScope = new DocumentSummaryReviewBinding.Scope("FAKE-clinic", 8, 12);
        var other = DocumentSummaryReviewSession.generate(otherScope, META, AiReviewedDocumentSummaryActionUnitTest::bytes,
                generator, "FAKE-model", actor);
        var otherSource = DocumentSummaryReviewBinding.capture(otherScope, META, bytes());
        other.approve(actor, otherScope, other.view(actor, otherScope, otherSource).draftId(), otherSource, true);
        final boolean[] installed = {false};
        doAnswer(invocation -> {
            state.put(invocation.getArgument(0), invocation.getArgument(1));
            if (DocumentSummaryReviewSession.SESSION_KEY.equals(invocation.getArgument(0))) installed[0] = true;
            return null;
        }).when(session).setAttribute(anyString(), any());
        when(session.getAttribute(DocumentSummaryReviewSession.SESSION_KEY)).thenAnswer(ignored -> {
            if (installed[0]) {
                var displaced = state.put(DocumentSummaryReviewSession.SESSION_KEY, other);
                if (displaced instanceof DocumentSummaryReviewSession old) old.close();
                installed[0] = false;
            }
            return state.get(DocumentSummaryReviewSession.SESSION_KEY);
        });
        when(request.getMethod()).thenReturn("POST");
        assertThat(action.generate()).isEqualTo(ActionSupport.NONE); verify(response).sendError(409);
        assertThat(current()).isSameAs(other);
        assertThat(other.view(actor, otherScope, otherSource).approved()).isTrue();
    }
    @Test void duplicateDocumentParametersFailBeforeReaders() throws Exception {
        when(request.getParameterValues("documentId")).thenReturn(new String[]{"11", "12"});
        assertThat(action.execute()).isEqualTo(ActionSupport.NONE); verify(response).sendError(400); verifyNoInteractions(context, generator);
    }
    @Test void browserSuppliedReviewerAndTimeCannotOverrideRecordedIdentity() throws Exception {
        var review = generate(); approve(review);
        try (var bundle = review.forDelivery(actor, SCOPE, review.view(actor, SCOPE, source()).draftId(), source(), true)) {
            assertThat(bundle.approval().reviewerId()).isEqualTo("FAKE-provider");
            verify(request, never()).getParameterValues("reviewerId"); verify(request, never()).getParameterValues("reviewedAt");
        }
    }
    @Test void originalHeadPreservesUnreviewedStatusAndWritesNoBody() throws Exception {
        var review = generate(); token(review); when(request.getMethod()).thenReturn("HEAD");
        assertThat(action.original()).isEqualTo(ActionSupport.NONE); verify(response).setContentLength(bytes().length);
        verify(response, never()).getOutputStream(); assertThat(review.view(actor, SCOPE, source()).approved()).isFalse();
    }
    @Test void originalDownloadUsesCapturedExactBytesWithoutImplicitApproval() throws Exception {
        var review = generate(); token(review); when(request.getMethod()).thenReturn("GET");
        var output = new ByteArrayOutputStream();
        when(response.getOutputStream()).thenReturn(new ServletOutputStream() {
            public void write(int value) { output.write(value); }
            public boolean isReady() { return true; }
            public void setWriteListener(WriteListener listener) { }
        });
        assertThat(action.original()).isEqualTo(ActionSupport.NONE); assertThat(output.toByteArray()).isEqualTo(bytes());
        assertThat(review.view(actor, SCOPE, source()).approved()).isFalse();
    }
    @ParameterizedTest @ValueSource(strings = {"GET", "HEAD"})
    void shouldWriteOneAuditRowNamingTheDocumentAndPatient_whenTheOriginalIsFetched(String method) throws Exception {
        var review = generate(); token(review); when(request.getMethod()).thenReturn(method);
        when(response.getOutputStream()).thenReturn(new ServletOutputStream() {
            public void write(int value) { }
            public boolean isReady() { return true; }
            public void setWriteListener(WriteListener listener) { }
        });
        assertThat(action.original()).isEqualTo(ActionSupport.NONE);
        audit.verify(() -> LogAction.addLogSynchronousOrThrow(actor, "DocumentSummary.reviewOriginal", AUDIT, "11", 7, "documentId=11"));
        // Never through addLogSynchronous: it swallows a failed write (LogAction's addLogSynchronous(OscarLog)), so
        // the original would go out without its row. That OrThrow propagates a failed DAO persist is pinned by
        // LogActionUnitTest.shouldPropagateAuditFailure_whenCallerRequiresAudit.
        audit.verify(() -> LogAction.addLogSynchronous(any(), eq("DocumentSummary.reviewOriginal"), anyString(), anyString(), nullable(Integer.class), anyString()), never());
    }
    @Test void shouldSendNothingAndKeepTheReview_whenTheOriginalDownloadsAuditRowCannotBeWritten() throws Exception {
        var review = generate(); token(review); when(request.getMethod()).thenReturn("GET");
        audit.when(() -> LogAction.addLogSynchronousOrThrow(any(), eq("DocumentSummary.reviewOriginal"), anyString(), anyString(), nullable(Integer.class), anyString()))
                .thenThrow(new RuntimeException("FAKE audit table unavailable"));
        clearInvocations(response);
        assertThatThrownBy(() -> action.original()).hasMessage("FAKE audit table unavailable");
        verify(response, never()).setContentType(anyString());
        verify(response, never()).setHeader(eq("Content-Disposition"), anyString());
        verify(response, never()).getOutputStream();
        assertThat(current()).isSameAs(review);
    }
    @Test void shouldKeepTheReviewAndItsApproval_whenTheOriginalDownloadIsCancelled() throws Exception {
        var review = generate(); approve(review); token(review); when(request.getMethod()).thenReturn("GET");
        when(response.getOutputStream()).thenReturn(new ServletOutputStream() {
            public void write(int value) throws java.io.IOException { throw new java.io.IOException("FAKE client went away"); }
            public void write(byte[] value) throws java.io.IOException { throw new java.io.IOException("FAKE client went away"); }
            public boolean isReady() { return true; }
            public void setWriteListener(WriteListener listener) { }
        });
        assertThat(action.original()).isEqualTo(ActionSupport.NONE);
        verify(response).sendError(409);
        assertThat(current()).isSameAs(review);
        assertThat(review.view(actor, SCOPE, source()).approved()).isTrue();
    }
    @Test void shouldKeepTheReview_whenTheSourceCannotBeReadForTheOriginalDownload() throws Exception {
        var review = generate(); token(review); when(request.getMethod()).thenReturn("GET");
        when(context.currentSource(any())).thenThrow(new IllegalStateException("FAKE source unreadable"));
        assertThat(action.original()).isEqualTo(ActionSupport.NONE);
        verify(response).sendError(409);
        assertThat(current()).isSameAs(review);
    }
    @Test void shouldShowTheDocumentPageAndDropTheReview_whenItsReviewWasSweptByAnotherUser() throws Exception {
        var review = generate();
        review.close(); // what another user's generation does to an expired review in this session
        clearInvocations(response);
        when(request.getMethod()).thenReturn("GET");
        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
        verify(response, never()).sendError(anyInt());
        assertThat(current()).isNull();
        // and a fresh summary can be generated without logging out
        assertThat(generate()).isNotNull().isNotSameAs(review);
    }
    private void correction(DocumentSummaryReviewSession review, String overview, String... texts) {
        token(review);
        when(request.getMethod()).thenReturn("POST");
        when(request.getParameterValues("overview")).thenReturn(new String[]{overview});
        when(request.getParameterValues("pointText")).thenReturn(texts);
    }
    @Test void correctionRendersNewUnreviewedContentIgnoringPostedAffirmationAndEvidence() throws Exception {
        var review = generate(); approve(review);
        var before = review.view(actor, SCOPE, source());
        correction(review, "FAKE blood work document.", "Blood work was planned.");
        when(request.getParameterValues("affirmReview")).thenReturn(new String[]{"true"});
        when(request.getParameterValues("evidence")).thenReturn(new String[]{"Invented evidence."});
        when(request.getParameterValues("modelIdentity")).thenReturn(new String[]{"IMPOSTOR"});
        clearInvocations(request, generator);
        assertThat(action.revise()).isEqualTo(ActionSupport.SUCCESS);
        var revised = review.view(actor, SCOPE, source());
        assertThat(revised.approved()).isFalse();
        assertThat(revised.draftId()).isNotEqualTo(before.draftId());
        assertThat(revised.generatedAt()).isEqualTo(before.generatedAt());
        assertThat(revised.originalSha256()).isEqualTo(before.originalSha256());
        assertThat(revised.summary().points().get(0).get("evidence")).isEqualTo(List.of("Repeat blood work was planned."));
        verify(request).setAttribute("documentSummaryOverview", "FAKE blood work document.");
        verify(request).setAttribute("documentSummaryDraftId", revised.draftId().toString());
        verify(request).setAttribute("documentSummaryReviewed", false);
        verify(request, never()).getParameterValues("affirmReview");
        verify(request, never()).getParameterValues("evidence");
        verify(request, never()).getParameterValues("modelIdentity");
        verifyNoInteractions(generator);
        approve(review);
        assertThat(review.view(actor, SCOPE, source()).approved()).isTrue();
    }
    @Test void correctionRejectsGetAndRemainsDefaultOffBeforeReaders() throws Exception {
        assertThat(action.revise()).isEqualTo(ActionSupport.NONE);
        verify(response).sendError(405); verifyNoInteractions(context, generator);
        when(request.getMethod()).thenReturn("POST");
        enabled.when(DocumentSummaryReviewContext::enabled).thenReturn(false);
        assertThat(action.revise()).isEqualTo(ActionSupport.NONE);
        verify(response).sendError(404); verifyNoInteractions(context, generator);
    }
    @Test void staleCorrectionPreservesCurrentApprovalAndNeverReadsPostedContent() throws Exception {
        var review = generate(); approve(review);
        var before = review.view(actor, SCOPE, source());
        when(request.getParameterValues("draftId")).thenReturn(new String[]{UUID.randomUUID().toString()});
        clearInvocations(request);
        assertThat(action.revise()).isEqualTo(ActionSupport.NONE); verify(response).sendError(409);
        assertThat(current()).isSameAs(review);
        assertThat(review.view(actor, SCOPE, source()).version()).isEqualTo(before.version());
        assertThat(review.view(actor, SCOPE, source()).approved()).isTrue();
        verify(request, never()).getParameterValues("pointText");
    }
    @Test void crossDocumentCorrectionCannotModifyOrDiscardNewerApprovedReview() throws Exception {
        var otherScope = new DocumentSummaryReviewBinding.Scope("FAKE-clinic", 8, 12);
        var other = DocumentSummaryReviewSession.generate(otherScope, META, AiReviewedDocumentSummaryActionUnitTest::bytes,
                generator, "FAKE-model", actor);
        var otherSource = DocumentSummaryReviewBinding.capture(otherScope, META, bytes());
        var before = other.view(actor, otherScope, otherSource);
        other.approve(actor, otherScope, before.draftId(), otherSource, true);
        state.put(DocumentSummaryReviewSession.SESSION_KEY, other);
        when(request.getMethod()).thenReturn("POST");
        when(request.getParameterValues("draftId")).thenReturn(new String[]{before.draftId().toString()});
        when(request.getParameterValues("removePoint")).thenReturn(new String[]{"0"});
        assertThat(action.revise()).isEqualTo(ActionSupport.NONE); verify(response).sendError(409);
        assertThat(current()).isSameAs(other);
        assertThat(other.view(actor, otherScope, otherSource).version()).isEqualTo(before.version());
        assertThat(other.view(actor, otherScope, otherSource).approved()).isTrue();
        verify(request, never()).getParameterValues("pointText");
    }
    @Test void correctionOnChangedLoginClosesPriorReviewBeforeDocumentReaders() throws Exception {
        var review = generate(); approve(review); correction(review, "FAKE document.", "Blood work planned.");
        var nextLogin = actor(72);
        authentication.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(nextLogin);
        clearInvocations(context);
        assertThat(action.revise()).isEqualTo(ActionSupport.NONE); verify(response).sendError(409);
        verifyNoInteractions(context); assertThat(current()).isNull();
        assertThatThrownBy(() -> review.view(actor, SCOPE, source())).isInstanceOf(IllegalStateException.class);
    }
    @Test void correctionCannotBypassRevokedDocumentAuthorization() throws Exception {
        var review = generate(); approve(review); correction(review, "FAKE document.", "Blood work planned.");
        var before = review.view(actor, SCOPE, source());
        when(context.load(actor, 11)).thenThrow(new SecurityException("FAKE access revoked"));
        clearInvocations(request);
        assertThatThrownBy(action::revise).isInstanceOf(SecurityException.class);
        verify(request, never()).getParameterValues("pointText");
        assertThat(review.view(actor, SCOPE, source()).version()).isEqualTo(before.version());
    }
    @Test void changedSourceCorrectionCannotRetainOldReview() throws Exception {
        var review = generate(); approve(review); correction(review, "FAKE document.", "Blood work planned.");
        when(context.currentSource(any())).thenReturn(DocumentSummaryReviewBinding.capture(SCOPE, META,
                (TEXT + " Changed.").getBytes(StandardCharsets.UTF_8)));
        clearInvocations(request);
        assertThat(action.revise()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(current()).isNull();
        verify(request, never()).getParameterValues("pointText");
    }
    @Test void removingEveryPointDiscardsDraftInsteadOfProducingEmptySummary() throws Exception {
        var review = generate(); approve(review); correction(review, "FAKE document.", "Repeat blood work was planned.");
        when(request.getParameterValues("removePoint")).thenReturn(new String[]{"0"});
        assertThat(action.revise()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(current()).isNull();
        assertThatThrownBy(() -> review.view(actor, SCOPE, source())).isInstanceOf(IllegalStateException.class);
        verify(generator, times(1)).summarize(TEXT);
        audit.verify(() -> LogAction.addLogSynchronous(actor, "DocumentSummary.reviewDiscarded", AUDIT, "11", 7, "documentId=11"));
        audit.verify(() -> LogAction.addLogSynchronous(any(), eq("DocumentSummary.reviewRevised"), anyString(), anyString(), nullable(Integer.class), anyString()), never());
    }
    @Test void shouldNameTheClinicMachineOnTheSummarizeRowOnly_whenTheClinicAgentIsUsed() throws Exception {
        String sentTo = "upstream=clinic-ai,model=FAKE-model@0123456789ab,server_key=abcdef012345";
        action = new AiReviewedDocumentSummary2Action(context, generator, "FAKE-model@r1", () -> sentTo);
        var review = generate();
        // The row written when the document goes to the model names where it went; the admitted request does not.
        audit.verify(() -> LogAction.addLogSynchronous(actor, "DocumentSummary.reviewSummarize", AUDIT, "11", 7, "documentId=11," + sentTo));
        audit.verify(() -> LogAction.addLogSynchronous(actor, "DocumentSummary.reviewGenerate", AUDIT, "11", 7, "documentId=11"));
        audit.verify(() -> LogAction.addLogSynchronous(any(), eq("DocumentSummary.reviewGenerate"), anyString(), anyString(),
                nullable(Integer.class), contains("clinic-ai")), never());
        approve(review);
        audit.verify(() -> LogAction.addLogSynchronous(actor, "DocumentSummary.reviewApproved", AUDIT, "11", 7, "documentId=11"));
    }
    @Test void everyAuditRowNamesTheDocumentAndThePatientWithoutSummaryText() throws Exception {
        var review = generate();
        audit.verify(() -> LogAction.addLogSynchronous(actor, "DocumentSummary.reviewGenerate", AUDIT, "11", 7, "documentId=11"));
        audit.verify(() -> LogAction.addLogSynchronous(actor, "DocumentSummary.reviewSummarize", AUDIT, "11", 7, "documentId=11"));
        approve(review);
        audit.verify(() -> LogAction.addLogSynchronous(actor, "DocumentSummary.reviewApproved", AUDIT, "11", 7, "documentId=11"));
        correction(review, "FAKE blood work document.", "Blood work was planned.");
        assertThat(action.revise()).isEqualTo(ActionSupport.SUCCESS);
        audit.verify(() -> LogAction.addLogSynchronous(actor, "DocumentSummary.reviewRevised", AUDIT, "11", 7, "documentId=11"));
        token(review);
        assertThat(action.discard()).isEqualTo(ActionSupport.SUCCESS);
        audit.verify(() -> LogAction.addLogSynchronous(actor, "DocumentSummary.reviewDiscarded", AUDIT, "11", 7, "documentId=11"));
        // No row is left without its document and patient, and the note never carries summary text.
        audit.verify(() -> LogAction.addLogSynchronous(any(), anyString(), anyString()), never());
        audit.verify(() -> LogAction.addLogSynchronous(any(), anyString(), contains("blood"), anyString(), nullable(Integer.class), anyString()), never());
        assertThat(AUDIT).doesNotContain("FAKE").doesNotContain("blood");
    }
    @Test void originalFetchForADisposedDraftAnswers409NotAnUnresolvableSuccess() throws Exception {
        var review = generate(); token(review);
        when(request.getMethod()).thenReturn("POST");
        assertThat(action.discard()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(current()).isNull();
        // The page's download link still carries the disposed draft id; GET it.
        when(request.getMethod()).thenReturn("GET");
        clearInvocations(request, response);
        assertThat(action.original()).isEqualTo(ActionSupport.NONE);
        verify(response).sendError(409);
        verify(response, never()).getOutputStream();
        verify(request, never()).setAttribute(eq("documentSummaryError"), any());
        // The same after removing every point, and with no review ever made.
        review = generate(); correction(review, "FAKE document.", "Repeat blood work was planned.");
        when(request.getParameterValues("removePoint")).thenReturn(new String[]{"0"});
        assertThat(action.revise()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(current()).isNull();
        when(request.getMethod()).thenReturn("GET");
        clearInvocations(request, response);
        assertThat(action.original()).isEqualTo(ActionSupport.NONE);
        verify(response).sendError(409);
        verify(request, never()).setAttribute(eq("documentSummaryError"), any());
    }
    @Test void originalFetchFailingBeforeAnyByteIsWrittenAnswers409() throws Exception {
        var review = generate(); token(review);
        when(request.getMethod()).thenReturn("GET");
        when(context.currentSource(any())).thenThrow(new IllegalStateException("FAKE source unreadable"));
        clearInvocations(request, response);
        assertThat(action.original()).isEqualTo(ActionSupport.NONE);
        verify(response).sendError(409);
        verify(request, never()).setAttribute(eq("documentSummaryError"), any());
    }
    @Test void frenchPatientRecordGivesTheFrenchNoticeOnThePageAndInTheReview() throws Exception {
        when(context.load(any(LoggedInInfo.class), eq(11)))
                .thenReturn(new DocumentSummaryReviewContext.Snapshot(SCOPE, META, "fr"));
        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
        verify(request, atLeastOnce()).setAttribute("documentSummaryNotice", DocumentSummaryReviewBinding.unreviewedNotice("fr"));
        var review = generate();
        var view = review.view(actor, SCOPE, source());
        assertThat(view.notice()).contains("Statut de la révision").doesNotContain("Review status");
        verify(request, atLeastOnce()).setAttribute("documentSummaryNotice", view.notice());
    }

    private void noticeFollowsTheRecord(String language, String statusLabel) throws Exception {
        when(context.load(any(LoggedInInfo.class), eq(11)))
                .thenReturn(new DocumentSummaryReviewContext.Snapshot(SCOPE, META, language));
        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
        verify(request, atLeastOnce()).setAttribute("documentSummaryNotice", DocumentSummaryReviewBinding.unreviewedNotice(language));
        var review = generate();
        var view = review.view(actor, SCOPE, source());
        assertThat(view.notice()).as(language).contains(statusLabel).doesNotContain("Review status", "Statut de la");
        verify(request, atLeastOnce()).setAttribute("documentSummaryNotice", view.notice());
    }
    @Test void aSpanishRecordGivesTheSpanishNoticeOnThePageAndInTheReview() throws Exception {
        noticeFollowsTheRecord("es", "Estado de la revisión");
    }
    @Test void aPolishRecordGivesThePolishNoticeOnThePageAndInTheReview() throws Exception {
        noticeFollowsTheRecord("pl", "Status weryfikacji");
    }
    @Test void aPortugueseRecordGivesTheBrazilianPortugueseNoticeOnThePageAndInTheReview() throws Exception {
        noticeFollowsTheRecord("pt-BR", "Situação da revisão");
    }

    @Test void aCapRefusalWritesNoGenerateRowOnlyADistinctRefusedRowWithTheIds() throws Exception {
        int capacity = DocumentSummaryReviewSession.capacity();
        var held = new java.util.ArrayList<DocumentSummaryReviewSession>();
        try {
            for (int i = 0; i < capacity; i++) {
                held.add(DocumentSummaryReviewSession.generate(SCOPE, META, () -> bytes(), generator, "FAKE-model", actor));
            }
            when(request.getMethod()).thenReturn("POST");
            clearInvocations(request);
            assertThat(action.generate()).isEqualTo(ActionSupport.SUCCESS);
            audit.verify(() -> LogAction.addLogSynchronous(any(), eq("DocumentSummary.reviewGenerate"), anyString(), anyString(), nullable(Integer.class), anyString()), never());
            audit.verify(() -> LogAction.addLogSynchronous(actor, "DocumentSummary.reviewGenerateRefused", AUDIT, "11", 7, "documentId=11"));
            assertThat(current()).isNull();
            verify(request).setAttribute(eq("documentSummaryError"), anyString());
            // The refused request never reached the model: only the held generations called it.
            verify(generator, times(capacity)).summarize(TEXT);
        } finally {
            held.forEach(DocumentSummaryReviewSession::close);
        }
        // With room again the same request is admitted and logged as a real generation, once.
        var review = generate();
        assertThat(current()).isSameAs(review);
        audit.verify(() -> LogAction.addLogSynchronous(actor, "DocumentSummary.reviewGenerate", AUDIT, "11", 7, "documentId=11"), times(1));
    }
    @Test void discardWritesAnAuditEntryForTheDocument() throws Exception {
        var review = generate(); approve(review); token(review);
        when(request.getMethod()).thenReturn("POST");
        audit.verify(() -> LogAction.addLogSynchronous(any(), eq("DocumentSummary.reviewDiscarded"), anyString(), anyString(), nullable(Integer.class), anyString()), never());
        assertThat(action.discard()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(current()).isNull();
        audit.verify(() -> LogAction.addLogSynchronous(actor, "DocumentSummary.reviewDiscarded", AUDIT, "11", 7, "documentId=11"));
    }
    @Test void staleDiscardWritesNoAuditEntry() throws Exception {
        var review = generate();
        when(request.getMethod()).thenReturn("POST");
        when(request.getParameterValues("draftId")).thenReturn(new String[]{UUID.randomUUID().toString()});
        assertThat(action.discard()).isEqualTo(ActionSupport.NONE); verify(response).sendError(409);
        assertThat(current()).isSameAs(review);
        audit.verify(() -> LogAction.addLogSynchronous(any(), eq("DocumentSummary.reviewDiscarded"), anyString(), anyString(), nullable(Integer.class), anyString()), never());
    }
    @Test void invalidHonestCorrectionKeepsTheSavedDraftAndExplainsTheRule() throws Exception {
        var review = generate(); approve(review);
        var before = review.view(actor, SCOPE, source());
        for (String[] attempt : List.of(
                new String[]{"FAKE document.", "Totally unrelated zebra."},
                new String[]{"Unrelated zebra overview.", "Blood work was planned."},
                new String[]{"FAKE document.", "   "},
                new String[]{"FAKE document.", "Blood\rwork was planned."})) {
            correction(review, attempt[0], attempt[1]);
            clearInvocations(request, generator);
            assertThat(action.revise()).as(attempt[1]).isEqualTo(ActionSupport.SUCCESS);
            assertThat(current()).as(attempt[1]).isSameAs(review);
            var after = review.view(actor, SCOPE, source());
            assertThat(after.version()).isEqualTo(before.version());
            assertThat(after.draftId()).isEqualTo(before.draftId());
            assertThat(after.approved()).isTrue();
            assertThat(after.revisedAt()).isNull();
            verify(request).setAttribute("documentSummaryCorrectionError", message(AiReviewedDocumentSummary2Action.CORRECTION_NOT_SAVED_KEY));
            verify(request).setAttribute("documentSummaryCorrectionPending", true);
            verify(request).setAttribute("documentSummaryCorrectionOverview", attempt[0].strip());
            verify(request).setAttribute("documentSummaryCorrectionPoints", List.of(attempt[1].strip()));
            verify(request).setAttribute("documentSummaryCorrectionRemoved", List.of(false));
            verify(request, never()).setAttribute(eq("documentSummaryError"), any());
            verify(request).setAttribute("documentSummaryGenerated", true);
            verify(request).setAttribute("documentSummaryDraftId", before.draftId().toString());
            verify(request).setAttribute("documentSummaryOverview", before.summary().overview());
            verify(request).setAttribute("documentSummaryReviewed", true);
            verifyNoInteractions(generator);
        }
        audit.verify(() -> LogAction.addLogSynchronous(any(), eq("DocumentSummary.reviewRevised"), anyString(), anyString(), nullable(Integer.class), anyString()), never());
        audit.verify(() -> LogAction.addLogSynchronous(any(), eq("DocumentSummary.reviewDiscarded"), anyString(), anyString(), nullable(Integer.class), anyString()), never());
        var duplicate = generateTwoPoints();
        correction(duplicate, "FAKE document.", "Blood work was planned.", "Blood work was planned.");
        clearInvocations(request);
        assertThat(action.revise()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(current()).isSameAs(duplicate);
        verify(request).setAttribute("documentSummaryCorrectionError", message(AiReviewedDocumentSummary2Action.CORRECTION_NOT_SAVED_KEY));
        verify(request).setAttribute("documentSummaryCorrectionRemoved", List.of(false, false));
    }
    @Test void rejectedCorrectionReturnsPostedEditsAndRemovalTicksWhileTheSessionDraftStays() throws Exception {
        var review = generateTwoPoints();
        var before = review.view(actor, SCOPE, source());
        String typed = "Totally unrelated zebra paragraph\r\nthat took a long time to type. ";
        correction(review, "  FAKE document.", typed, "Blood work planned.");
        when(request.getParameterValues("removePoint")).thenReturn(new String[]{"1"});
        clearInvocations(request);
        assertThat(action.revise()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(current()).isSameAs(review);
        var after = review.view(actor, SCOPE, source());
        assertThat(after.version()).isEqualTo(before.version());
        assertThat(after.summary().points()).isEqualTo(before.summary().points());
        verify(request).setAttribute("documentSummaryCorrectionPending", true);
        verify(request).setAttribute("documentSummaryCorrectionOverview", "FAKE document.");
        verify(request).setAttribute("documentSummaryCorrectionPoints",
                List.of("Totally unrelated zebra paragraph\nthat took a long time to type.", "Blood work planned."));
        verify(request).setAttribute("documentSummaryCorrectionRemoved", List.of(false, true));
        verify(request).setAttribute("documentSummaryOverview", before.summary().overview());
        verify(request).setAttribute("documentSummaryPoints", before.summary().points());
        verify(request).setAttribute("documentSummaryDraftId", before.draftId().toString());
        // Keeping the removal tick and fixing the text then saves normally.
        correction(review, "FAKE document.", "Blood work was planned.", "Blood work planned.");
        clearInvocations(request);
        assertThat(action.revise()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(review.view(actor, SCOPE, source()).summary().points()).hasSize(1);
        verify(request, never()).setAttribute(eq("documentSummaryCorrectionPending"), any());
        verify(request, never()).setAttribute(eq("documentSummaryCorrectionError"), any());
    }
    @Test void clinicianMessagesFollowTheRequestLocale() throws Exception {
        when(request.getHeaders("accept-language")).thenAnswer(ignored ->
                java.util.Collections.enumeration(List.of("fr-CA")));
        var review = generate(); approve(review);
        when(request.getLocale()).thenReturn(Locale.CANADA_FRENCH);
        correction(review, "FAKE document.", "Totally unrelated zebra.");
        clearInvocations(request);
        assertThat(action.revise()).isEqualTo(ActionSupport.SUCCESS);
        String french = ResourceBundle.getBundle("oscarResources", Locale.CANADA_FRENCH)
                .getString(AiReviewedDocumentSummary2Action.CORRECTION_NOT_SAVED_KEY);
        assertThat(french).isNotEqualTo(message(AiReviewedDocumentSummary2Action.CORRECTION_NOT_SAVED_KEY)).contains("brouillon");
        verify(request).setAttribute("documentSummaryCorrectionError", french);
        when(context.load(any(LoggedInInfo.class), eq(11))).thenThrow(new IllegalStateException("FAKE unavailable"));
        when(request.getMethod()).thenReturn("GET");
        clearInvocations(request);
        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
        verify(request).setAttribute("documentSummaryError", ResourceBundle.getBundle("oscarResources", Locale.CANADA_FRENCH)
                .getString(AiReviewedDocumentSummary2Action.REVIEW_UNAVAILABLE_KEY));
    }
    @Test void clinicianMessagesReadInEnglishForALocaleWithoutABundleAndStillFailOnAMissingKey() {
        when(request.getHeaders("accept-language")).thenAnswer(ignored ->
                java.util.Collections.enumeration(List.of("de")));
        when(request.getLocale()).thenReturn(Locale.GERMAN);
        assertThat(DocumentSummaryMessages.text(request, AiReviewedDocumentSummary2Action.CORRECTION_NOT_SAVED_KEY))
                .isEqualTo(message(AiReviewedDocumentSummary2Action.CORRECTION_NOT_SAVED_KEY));
        assertThat(DocumentSummaryMessages.text(request, AiReviewedDocumentSummary2Action.REVIEW_UNAVAILABLE_KEY))
                .isEqualTo(message(AiReviewedDocumentSummary2Action.REVIEW_UNAVAILABLE_KEY));
        for (Locale locale : List.of(Locale.GERMAN, Locale.CANADA_FRENCH, Locale.ENGLISH)) {
            when(request.getLocale()).thenReturn(locale);
            assertThatThrownBy(() -> DocumentSummaryMessages.text(request, "documentSummary.review.FAKE-missing-key"))
                    .as("%s", locale).isInstanceOf(MissingResourceException.class);
        }
    }
    @Test void clinicianMessagesWalkTheBrowsersPreferencesLikeFmtMessage() {
        when(request.getHeaders("accept-language")).thenAnswer(ignored ->
                java.util.Collections.enumeration(List.of("de, fr-CA")));
        // "de, fr": no German bundle, so French, as JSTL's fmt:message resolves it for the page.
        when(request.getLocales()).thenReturn(java.util.Collections.enumeration(List.of(Locale.GERMAN, Locale.CANADA_FRENCH)));
        assertThat(DocumentSummaryMessages.bundleLocale(request)).isEqualTo(Locale.CANADA_FRENCH);
        when(request.getLocales()).thenReturn(java.util.Collections.enumeration(List.of(Locale.GERMAN, Locale.CANADA_FRENCH)));
        assertThat(DocumentSummaryMessages.text(request, AiReviewedDocumentSummary2Action.CORRECTION_NOT_SAVED_KEY))
                .isEqualTo(ResourceBundle.getBundle("oscarResources", Locale.CANADA_FRENCH)
                        .getString(AiReviewedDocumentSummary2Action.CORRECTION_NOT_SAVED_KEY));
        // "de, zh": nothing resolves, so English; and an empty preference list is English too.
        when(request.getLocales()).thenReturn(java.util.Collections.enumeration(List.of(Locale.GERMAN, Locale.CHINESE)));
        assertThat(DocumentSummaryMessages.bundleLocale(request)).isEqualTo(Locale.ENGLISH);
        when(request.getLocales()).thenReturn(java.util.Collections.emptyEnumeration());
        assertThat(DocumentSummaryMessages.bundleLocale(request)).isEqualTo(Locale.ENGLISH);
    }
    private DocumentSummaryReviewSession generateTwoPoints() throws Exception {
        var two = mock(DocumentSummary.class);
        when(two.overview()).thenReturn("FAKE document.");
        when(two.points()).thenReturn(List.of(
                Map.of("text", "Repeat blood work was planned.", "evidence", List.of("Repeat blood work was planned.")),
                Map.of("text", "Blood work planned.", "evidence", List.of("Repeat blood work was planned."))));
        when(generator.summarize(TEXT)).thenReturn(two);
        return generate();
    }
    @Test void correctionTrimsSurroundingWhitespaceSoStoredTextAndVersionAreCanonical() throws Exception {
        var review = generate();
        correction(review, "  FAKE document.\r\n", "\r\nBlood work was planned. \t");
        assertThat(action.revise()).isEqualTo(ActionSupport.SUCCESS);
        var first = review.view(actor, SCOPE, source());
        assertThat(first.summary().overview()).isEqualTo("FAKE document.");
        assertThat(first.summary().points().get(0).get("text")).isEqualTo("Blood work was planned.");
        correction(review, "FAKE document.", "Blood work was planned.");
        assertThat(action.revise()).isEqualTo(ActionSupport.SUCCESS);
        var second = review.view(actor, SCOPE, source());
        assertThat(second.summary().overview()).isEqualTo(first.summary().overview());
        assertThat(second.summary().points()).isEqualTo(first.summary().points());
    }
    @Test void correctionRejectsExtraPointOrDuplicateRemovalRatherThanAddingContent() throws Exception {
        var review = generate(); correction(review, "FAKE document.", "Blood work planned.", "Injected extra point.");
        assertThat(action.revise()).isEqualTo(ActionSupport.SUCCESS); assertThat(current()).isNull();
        review = generate(); correction(review, "FAKE document.", "Blood work planned.");
        when(request.getParameterValues("removePoint")).thenReturn(new String[]{"0", "0"});
        assertThat(action.revise()).isEqualTo(ActionSupport.SUCCESS); assertThat(current()).isNull();
        verify(request, never()).setAttribute(eq("documentSummaryCorrectionPending"), any());
        verify(request, never()).setAttribute(eq("documentSummaryCorrectionPoints"), any());
        verify(request, never()).setAttribute(eq("documentSummaryCorrectionOverview"), any());
    }
    @Test void correctionNormalizesBrowserLineEndingsAndKeepsMarkupAsPlainText() throws Exception {
        var review = generate();
        String payload = "FAKE document.\r\n</textarea><script>alert(1)</script>";
        correction(review, payload, "Repeat blood work was planned.");
        assertThat(action.revise()).isEqualTo(ActionSupport.SUCCESS);
        String stored = review.view(actor, SCOPE, source()).summary().overview();
        assertThat(stored).isEqualTo(payload.replace("\r\n", "\n"));
        verify(request).setAttribute("documentSummaryOverview", stored);
        assertThat(review.view(actor, SCOPE, source()).approved()).isFalse();
    }

    // S4: a summary prepared in the background opens here, for exactly the captured bytes, without a model call.
    private static final String PREPARED_ID = "0f8fad5b-d9cb-469f-a165-70867728950e";
    private static final DocumentSummaryKey PREPARED_KEY = new DocumentSummaryKey(11, "a".repeat(64),
            "single-document-summary/1", "b".repeat(64), "ollama/fake@sha256:01", "en");
    private final SavedDocumentSummaryService saved = mock(SavedDocumentSummaryService.class);
    private final ScheduledSummaryStatusResolver preparation = mock(ScheduledSummaryStatusResolver.class);

    private AiReviewedDocumentSummary2Action preparedAction(boolean savedOn) throws Exception {
        when(generator.savedSummaryKey(eq(11), anyString(), eq("en"))).thenReturn(java.util.Optional.of(PREPARED_KEY));
        return new AiReviewedDocumentSummary2Action(context, generator, "FAKE-model@r1", saved, preparation, () -> savedOn);
    }

    private static SavedDocumentSummary preparedRow() {
        return new SavedDocumentSummary(PREPARED_ID, PREPARED_KEY, 7, Origin.SCHEDULED, null,
                new DraftPayload("{\"overview\":\"FAKE prepared overview.\",\"points\":[{\"text\":\"Repeat blood work was planned.\","
                        + "\"evidence\":[\"Repeat blood work was planned.\"]}]}"),
                java.util.Optional.empty(), null, null, TraceCounts.NONE, java.time.Instant.parse("2026-12-03T12:00:00Z"), 0);
    }

    @Test void shouldOpenThePreparedDraftWithoutAModelCall_whenAScheduledSummaryMatchesTheCapturedBytes() throws Exception {
        action = preparedAction(true);
        when(saved.findCurrent(actor, PREPARED_KEY, java.util.EnumSet.of(Origin.SCHEDULED))).thenReturn(java.util.Optional.of(preparedRow()));
        var review = generate();
        assertThat(review.view(actor, SCOPE, source()).summary().overview()).isEqualTo("FAKE prepared overview.");
        assertThat(review.view(actor, SCOPE, source()).approved()).isFalse();
        verify(generator, never()).summarize(anyString());
        // The key is built from the hash of exactly the bytes this review captured.
        verify(generator).savedSummaryKey(11, source().originalSha256(), "en");
        audit.verify(() -> LogAction.addLogSynchronous(eq(actor), eq("DocumentSummary.reviewOpenPrepared"), eq(AUDIT), eq("11"),
                eq(7), eq("documentId=11;savedSummary=" + PREPARED_ID + ";origin=SCHEDULED")));
        // Nothing went to a model, so the trail has the admitted request and the reuse, and no model-call row.
        audit.verify(() -> LogAction.addLogSynchronous(actor, "DocumentSummary.reviewGenerate", AUDIT, "11", 7, "documentId=11"));
        audit.verify(() -> LogAction.addLogSynchronous(any(), eq("DocumentSummary.reviewSummarize"), anyString(), anyString(),
                nullable(Integer.class), anyString()), never());
    }

    @Test void shouldNameNoClinicMachine_whenAPreparedDraftIsUsed() throws Exception {
        // The background preparation sent the document earlier; this request sends nothing, so no row may say it did.
        String sentTo = "upstream=clinic-ai,model=FAKE-model@0123456789ab,server_key=abcdef012345";
        when(generator.savedSummaryKey(eq(11), anyString(), eq("en"))).thenReturn(java.util.Optional.of(PREPARED_KEY));
        action = new AiReviewedDocumentSummary2Action(context, generator, "FAKE-model@r1", () -> sentTo, saved, preparation, () -> true);
        when(saved.findCurrent(actor, PREPARED_KEY, java.util.EnumSet.of(Origin.SCHEDULED))).thenReturn(java.util.Optional.of(preparedRow()));
        generate();
        verify(generator, never()).summarize(anyString());
        audit.verify(() -> LogAction.addLogSynchronous(actor, "DocumentSummary.reviewGenerate", AUDIT, "11", 7, "documentId=11"));
        audit.verify(() -> LogAction.addLogSynchronous(any(), anyString(), anyString(), anyString(), nullable(Integer.class),
                contains("clinic-ai")), never());
    }

    @Test void shouldNameTheScheduledDraftOnTheApprovalRow_whenTheReviewStartedFromAPreparedSummary() throws Exception {
        action = preparedAction(true);
        when(saved.findCurrent(actor, PREPARED_KEY, java.util.EnumSet.of(Origin.SCHEDULED))).thenReturn(java.util.Optional.of(preparedRow()));
        var review = generate();
        assertThat(review.preparedFrom()).contains(PREPARED_ID);
        approve(review);
        audit.verify(() -> LogAction.addLogSynchronous(actor, "DocumentSummary.reviewApproved", AUDIT, "11", 7,
                "documentId=11;savedSummary=" + PREPARED_ID + ";origin=SCHEDULED"));
        audit.verify(() -> LogAction.addLogSynchronous(actor, "DocumentSummary.reviewApproved", AUDIT, "11", 7, "documentId=11"), never());
    }

    @Test void shouldSummariseNow_whenNoPreparedSummaryMatches() throws Exception {
        action = preparedAction(true);
        when(saved.findCurrent(any(), any(), any())).thenReturn(java.util.Optional.empty());
        var review = generate();
        assertThat(review.view(actor, SCOPE, source()).summary().overview()).isEqualTo("FAKE document.");
        verify(generator).summarize(TEXT);
        audit.verify(() -> LogAction.addLogSynchronous(any(), eq("DocumentSummary.reviewOpenPrepared"), any(), any(), anyInt(), any()), never());
        audit.verify(() -> LogAction.addLogSynchronous(actor, "DocumentSummary.reviewSummarize", AUDIT, "11", 7, "documentId=11"), times(1));
        assertThat(review.preparedFrom()).isEmpty();
    }

    @Test void shouldNotLookForAPreparedSummary_whenSavedSummariesAreOff() throws Exception {
        action = preparedAction(false);
        generate();
        verifyNoInteractions(saved);
        verify(generator).summarize(TEXT);
    }

    @Test void shouldSummariseNow_whenThePreparedLookupFails() throws Exception {
        action = preparedAction(true);
        when(saved.findCurrent(any(), any(), any())).thenThrow(new IllegalStateException("FAKE database outage"));
        var review = generate();
        assertThat(review).isNotNull();
        verify(generator).summarize(TEXT);
    }

    @Test void shouldStopWithoutAModelCall_whenThePreparedLookupIsDenied() throws Exception {
        action = preparedAction(true);
        when(saved.findCurrent(any(), any(), any())).thenThrow(new SecurityException("missing required sec object (_edoc)"));
        when(request.getMethod()).thenReturn("POST");
        assertThatThrownBy(() -> action.generate()).isInstanceOf(SecurityException.class);
        verify(generator, never()).summarize(anyString());
        assertThat(current()).isNull();
    }

    @Test void shouldSayAPreparedSummaryIsReady_onlyOnTheGetViewOfAPreparedDocument() throws Exception {
        action = preparedAction(true);
        when(preparation.forDocument(actor, 11, 7)).thenReturn(java.util.Optional.of(ScheduledSummaryStatusResolver.DocumentLabel.PREPARED));
        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
        verify(request).setAttribute("documentSummaryPrepared", true);
        when(preparation.forDocument(actor, 11, 7)).thenReturn(java.util.Optional.of(ScheduledSummaryStatusResolver.DocumentLabel.WAITING));
        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
        verify(request).setAttribute("documentSummaryPrepared", false);
        verifyNoInteractions(saved);
        verify(generator, never()).summarize(anyString());
    }

    @Test void shouldHaveEveryBackgroundLabelMessage_inEnglish() {
        for (String key : List.of("documentSummary.scheduled.prepared", "documentSummary.scheduled.waiting",
                "documentSummary.scheduled.openForReview", "documentSummary.scheduled.scheduleMarker",
                "documentSummary.scheduled.scheduleMarkerTitle", "documentSummary.scheduled.preparedReady")) {
            assertThat(message(key)).isNotBlank();
        }
    }
}
