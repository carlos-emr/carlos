/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 */
package io.github.carlos_emr.carlos.email.action;

import io.github.carlos_emr.carlos.commn.model.EmailAttachment;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.PdfPreviewCapabilityService;
import io.github.carlos_emr.carlos.email.core.EmailAttachmentSettings;
import io.github.carlos_emr.carlos.email.core.EmailAttachmentStaging;
import io.github.carlos_emr.carlos.email.core.EmailComposeStaging;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.EmailComposeManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.EformTextOverflowException;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;

import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("security")
@DisplayName("EmailCompose2Action")
class EmailCompose2ActionUnitTest extends CarlosUnitTestBase {

    private EmailComposeManager emailComposeManager;
    private MockedStatic<ServletActionContext> servletActionContext;
    private final MockHttpSession session = new MockHttpSession();
    /** The response of the last {@link #prepare(String)}. */
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() throws Exception {
        DemographicManager demographicManager = mock(DemographicManager.class);
        emailComposeManager = mock(EmailComposeManager.class);
        registerMock(DemographicManager.class, demographicManager);
        registerMock(EmailComposeManager.class, emailComposeManager);
        registerMock(SecurityInfoManager.class, mock(SecurityInfoManager.class));
        registerMock(PdfPreviewCapabilityService.class, mock(PdfPreviewCapabilityService.class));
        when(emailComposeManager.getEmailConsentStatus(any(), anyInt())).thenReturn(new String[]{"Consent", "Yes"});
        when(demographicManager.getDemographicFormattedName(any(), anyInt())).thenReturn("FAKE Patient");
        when(emailComposeManager.getRecipients(any(), anyInt())).thenReturn(new List<?>[]{List.of(), List.of()});
        when(emailComposeManager.getAllSenderAccounts()).thenReturn(List.of());
        when(emailComposeManager.prepareEFormAttachments(any(), any(), any(), any())).thenReturn(List.of());
        when(emailComposeManager.prepareEDocAttachments(any(), any(), any())).thenReturn(List.of());
        when(emailComposeManager.prepareLabAttachments(any(), any(), any())).thenReturn(List.of());
        when(emailComposeManager.prepareHRMAttachments(any(), any(), any())).thenReturn(List.of());
        when(emailComposeManager.prepareFormAttachments(any(), any(), any(), anyInt())).thenReturn(List.of());
        servletActionContext = mockStatic(ServletActionContext.class);
    }

    @AfterEach
    void tearDown() {
        servletActionContext.close();
    }

    /**
     * A draft for one patient. Window "A" leaves every option off, window "B" turns every option
     * on, so a value that came from the wrong save shows up in any assertion on it.
     */
    private static EmailAttachmentSettings draft(String patient, String fdid, boolean options, String name) {
        return new EmailAttachmentSettings(fdid, patient, new String[]{"5" + patient}, new String[]{"3" + patient},
                null, null, null, true, options, options, options, options, options, "FAKE password " + name, null,
                "fake@example.com", "FAKE subject " + name, "FAKE message " + name, null, "FULL");
    }

    private static List<EmailAttachment> file(String name) {
        return List.of(new EmailAttachment("FAKE-" + name + ".pdf", "/tmp/FAKE-" + name + ".pdf", DocumentType.EFORM, 1));
    }

    /** Prepares the compose the eForm save's redirect opens, with the given draft key. */
    private MockHttpServletRequest prepare(String draftKey) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/email/emailComposeAction");
        request.setSession(session);
        if (draftKey != null) {
            request.addParameter(EmailComposeStaging.DRAFT_PARAMETER, draftKey);
        }
        servletActionContext.when(ServletActionContext::getRequest).thenReturn(request);
        response = new MockHttpServletResponse();
        servletActionContext.when(ServletActionContext::getResponse).thenReturn(response);
        String result = new EmailCompose2Action().prepareComposeEFormMailer();
        request.setAttribute("FAKE-result", result);
        return request;
    }

    private static void assertShowsWindow(MockHttpServletRequest request, String patient, String fdid,
            boolean options, String name) {
        assertThat(request.getAttribute("FAKE-result")).isEqualTo("compose");
        assertThat(request.getAttribute("demographicId")).isEqualTo(patient);
        assertThat(request.getAttribute("fdid")).isEqualTo(fdid);
        assertThat(request.getAttribute("subjectEmail")).isEqualTo("FAKE subject " + name);
        assertThat(request.getAttribute("bodyEmail")).isEqualTo("FAKE message " + name);
        assertThat(request.getAttribute("openEFormAfterEmail")).isEqualTo(options);
        assertThat(request.getAttribute("deleteEFormAfterEmail")).isEqualTo(options);
        assertThat(request.getAttribute("isEmailAutoSend")).isEqualTo(options);
        assertThat(request.getAttribute("isEmailEncrypted")).isEqualTo(options);
        assertThat(request.getAttribute("isEmailAttachmentEncrypted")).isEqualTo(options);
    }

    @Test
    @DisplayName("should open each window's own email when both saves happen before either compose")
    void shouldOpenEachWindowsOwnDraft_whenBothSavesPrecedeBothComposes() throws Exception {
        String keyA = EmailComposeStaging.stage(session, "40001", draft("10001", "20001", false, "A"));
        String keyB = EmailComposeStaging.stage(session, "40002", draft("10002", "20002", true, "B"));

        MockHttpServletRequest windowA = prepare(keyA);
        MockHttpServletRequest windowB = prepare(keyB);

        assertShowsWindow(windowA, "10001", "20001", false, "A");
        assertShowsWindow(windowB, "10002", "20002", true, "B");
        verify(emailComposeManager).prepareEFormAttachments(any(), eq("20001"), eq(new String[]{"510001"}), eq(10001));
        verify(emailComposeManager).prepareEFormAttachments(any(), eq("20002"), eq(new String[]{"510002"}), eq(10002));
    }

    @Test
    @DisplayName("should keep every value of the window's own save when another save lands while its PDFs render")
    void shouldKeepWholeDraft_whenAnotherSaveLandsDuringAttachmentRendering() throws Exception {
        String keyA = EmailComposeStaging.stage(session, "40001", draft("10001", "20001", false, "A"));
        String[] keyB = new String[1];
        when(emailComposeManager.prepareEFormAttachments(any(), eq("20001"), any(), any())).thenAnswer(invocation -> {
            // Window B saves its eForm while window A's PDFs are being rendered.
            keyB[0] = EmailComposeStaging.stage(session, "40002", draft("10002", "20002", true, "B"));
            return file("A");
        });

        MockHttpServletRequest windowA = prepare(keyA);

        // fdid, delete-after, open-after, auto-send and both encryption options: all window A's.
        assertShowsWindow(windowA, "10001", "20001", false, "A");
        assertThat(windowA.getAttribute("fid")).isEqualTo("40001");
        // Window B's draft is untouched and opens B's own compose.
        assertShowsWindow(prepare(keyB[0]), "10002", "20002", true, "B");
    }

    @Test
    @DisplayName("should stage each window's attachments under its own key, bound to its own patient")
    void shouldStageEachWindowsAttachments_underItsOwnPatientBoundKey() throws Exception {
        when(emailComposeManager.prepareEFormAttachments(any(), eq("20001"), any(), any())).thenReturn(file("A"));
        when(emailComposeManager.prepareEFormAttachments(any(), eq("20002"), any(), any())).thenReturn(file("B"));
        String keyA = EmailComposeStaging.stage(session, "40001", draft("10001", "20001", false, "A"));
        String keyB = EmailComposeStaging.stage(session, "40002", draft("10002", "20002", true, "B"));

        // Window A composes, then window B composes while A is still open (#4425).
        MockHttpServletRequest windowA = prepare(keyA);
        MockHttpServletRequest windowB = prepare(keyB);

        String attachmentsA = (String) windowA.getAttribute(EmailAttachmentStaging.KEY_ATTRIBUTE);
        String attachmentsB = (String) windowB.getAttribute(EmailAttachmentStaging.KEY_ATTRIBUTE);
        assertThat(EmailAttachmentStaging.isKey(attachmentsA)).isTrue();
        assertThat(attachmentsA).isNotEqualTo(attachmentsB);
        assertThat(session.getAttribute("emailAttachmentList")).as("no session-wide list").isNull();
        assertThat((List<?>) windowA.getAttribute("emailAttachmentList"))
                .extracting(attachment -> ((EmailAttachment) attachment).getFileName()).containsExactly("FAKE-A.pdf");

        EmailAttachmentStaging.Prepared stagedA = EmailAttachmentStaging.take(session, attachmentsA);
        assertThat(stagedA.demographicNo()).isEqualTo(10001);
        assertThat(stagedA.attachments()).extracting(EmailAttachment::getFileName).containsExactly("FAKE-A.pdf");
        EmailAttachmentStaging.Prepared stagedB = EmailAttachmentStaging.take(session, attachmentsB);
        assertThat(stagedB.demographicNo()).isEqualTo(10002);
        assertThat(stagedB.attachments()).extracting(EmailAttachment::getFileName).containsExactly("FAKE-B.pdf");
    }

    @Test
    @DisplayName("should clear the session-wide attachment list an older version left behind")
    void shouldClearLegacyAttachmentList_whenComposing() throws Exception {
        session.setAttribute("emailAttachmentList", file("OLD"));
        String keyA = EmailComposeStaging.stage(session, "40001", draft("10001", "20001", false, "A"));

        MockHttpServletRequest request = prepare(keyA);

        assertThat(session.getAttribute("emailAttachmentList")).isNull();
        assertThat((List<?>) request.getAttribute("emailAttachmentList")).isEmpty();
    }

    @Test
    @DisplayName("should show the draft-expired page with 410, never another window's email, for a missing, unknown or reused key")
    void shouldShowDraftExpired_whenKeyMissingUnknownOrReused() throws Exception {
        String keyA = EmailComposeStaging.stage(session, "40001", draft("10001", "20001", false, "A"));
        EmailComposeStaging.stage(session, "40002", draft("10002", "20002", true, "B"));
        assertThat(prepare(keyA).getAttribute("FAKE-result")).isEqualTo("compose");

        // Missing, malformed, unknown (well-formed but never staged), and reused (window A's key again).
        for (String key : new String[]{null, "not-a-key", "AAAAAAAAAAAAAAAAAAAAAA", keyA}) {
            assertShowsDraftExpired(prepare(key), String.valueOf(key));
        }
        verify(emailComposeManager, never()).prepareEFormAttachments(any(), eq("20002"), any(), any());
    }

    @Test
    @DisplayName("should show the draft-expired page with 410 when newer saves dropped the window's draft")
    void shouldShowDraftExpired_whenDraftWasDroppedForNewerSaves() throws Exception {
        String oldest = EmailComposeStaging.stage(session, "40001", draft("10001", "20001", false, "A"));
        for (int i = 0; i < EmailComposeStaging.MAX_DRAFTS; i++) {
            EmailComposeStaging.stage(session, "40002", draft("10002", "2100" + i, true, "B" + i));
        }

        assertShowsDraftExpired(prepare(oldest), "dropped");
        verify(emailComposeManager, never()).prepareEFormAttachments(any(), eq("20001"), any(), any());
    }

    /** The draft-expired page: its own result, 410, and nothing about any patient, eForm or draft. */
    private void assertShowsDraftExpired(MockHttpServletRequest request, String description) {
        assertThat(request.getAttribute("FAKE-result")).as(description).isEqualTo(EmailCompose2Action.DRAFT_EXPIRED_RESULT);
        assertThat(response.getStatus()).as(description).isEqualTo(410);
        assertThat(request.getAttribute("errorMessage")).as("no eForm error text").isNull();
        assertThat(request.getAttribute("demographicId")).as("no patient shown").isNull();
        assertThat(request.getAttribute("fdid")).as("no eForm shown").isNull();
        assertThat(request.getAttribute("bodyEmail")).as("no message shown").isNull();
    }

    @Test
    @DisplayName("should give the window its draft back when preparing its attachments fails, so a refresh retries")
    void shouldRestoreDraft_whenAttachmentPreparationFails() throws Exception {
        String keyA = EmailComposeStaging.stage(session, "40001", draft("10001", "20001", false, "A"));
        when(emailComposeManager.prepareEFormAttachments(any(), eq("20001"), any(), any()))
                .thenThrow(new PDFGenerationException("FAKE render failure"))
                .thenReturn(file("A"));

        assertThat(prepare(keyA).getAttribute("FAKE-result")).isEqualTo("eFormError");
        assertThat(response.getStatus()).as("a failed preparation is not an expired draft").isEqualTo(200);
        assertShowsWindow(prepare(keyA), "10001", "20001", false, "A");
    }

    @Test
    @DisplayName("should give the window its draft back when a patient lookup fails, so a refresh retries")
    void shouldRestoreDraft_whenRecipientLookupFails() throws Exception {
        String keyA = EmailComposeStaging.stage(session, "40001", draft("10001", "20001", false, "A"));
        when(emailComposeManager.getRecipients(any(), eq(10001)))
                .thenThrow(new IllegalStateException("FAKE transient lookup failure"))
                .thenReturn(new List<?>[]{List.of(), List.of()});

        MockHttpServletRequest failed = prepare(keyA);
        assertThat(failed.getAttribute("FAKE-result")).isEqualTo("eFormError");
        assertThat(response.getStatus()).as("a failed lookup is not an expired draft").isEqualTo(200);
        assertThat((String) failed.getAttribute("errorMessage")).as("the lookup error's own text stays off the page")
                .startsWith("This eForm could not be emailed").doesNotContain("FAKE");
        assertShowsWindow(prepare(keyA), "10001", "20001", false, "A");
    }

    @Test
    @DisplayName("should refuse to the access-denied page, not the retry message, when an attachment privilege is missing")
    void shouldRethrowRefusal_whenAttachmentPrivilegeMissing() throws Exception {
        String keyA = EmailComposeStaging.stage(session, "40001", draft("10001", "20001", false, "A"));
        when(emailComposeManager.prepareEFormAttachments(any(), eq("20001"), any(), any())).thenReturn(file("A"));
        when(emailComposeManager.prepareEDocAttachments(any(), any(), any()))
                .thenThrow(new SecurityException("missing required sec object (_edoc)"))
                .thenReturn(List.of());

        assertThatThrownBy(() -> prepare(keyA)).isInstanceOf(SecurityException.class);
        // Like any failure after take(), the window keeps its draft.
        assertShowsWindow(prepare(keyA), "10001", "20001", false, "A");
    }

    @Test
    @DisplayName("should delete the eForm's prepared file when a later attachment is refused, and still give the draft back")
    void shouldDiscardPreparedAttachments_whenLaterAttachmentIsRefused() throws Exception {
        String keyA = EmailComposeStaging.stage(session, "40001", draft("10001", "20001", false, "A"));
        List<EmailAttachment> eForm = file("A");
        when(emailComposeManager.prepareEFormAttachments(any(), eq("20001"), any(), any())).thenReturn(eForm);
        // A document of another patient is refused like one that cannot be found.
        when(emailComposeManager.prepareEDocAttachments(any(), any(), any()))
                .thenThrow(new PDFGenerationException("FAKE attachment refused"))
                .thenReturn(List.of());

        assertThat(prepare(keyA).getAttribute("FAKE-result")).isEqualTo("eFormError");

        verify(emailComposeManager).discardPreparedAttachments(eForm);
        assertShowsWindow(prepare(keyA), "10001", "20001", false, "A");
    }

    @Test
    @DisplayName("should delete the files prepared before a missing attachment privilege refuses the window")
    void shouldDiscardPreparedAttachments_whenAttachmentPrivilegeMissing() throws Exception {
        String keyA = EmailComposeStaging.stage(session, "40001", draft("10001", "20001", false, "A"));
        List<EmailAttachment> eForm = file("A");
        when(emailComposeManager.prepareEFormAttachments(any(), eq("20001"), any(), any())).thenReturn(eForm);
        when(emailComposeManager.prepareEDocAttachments(any(), any(), any()))
                .thenThrow(new SecurityException("missing required sec object (_edoc)"));

        assertThatThrownBy(() -> prepare(keyA)).isInstanceOf(SecurityException.class);

        verify(emailComposeManager).discardPreparedAttachments(eForm);
    }

    @Test
    @DisplayName("should delete the prepared files when they cannot be staged because the session ended")
    void shouldDiscardPreparedAttachments_whenStagingFails() throws Exception {
        String keyA = EmailComposeStaging.stage(session, "40001", draft("10001", "20001", false, "A"));
        List<EmailAttachment> eForm = file("A");
        // The session ends while the attachments are being prepared, so staging them throws.
        when(emailComposeManager.prepareEFormAttachments(any(), eq("20001"), any(), any())).thenAnswer(invocation -> {
            session.invalidate();
            return eForm;
        });

        assertThatThrownBy(() -> prepare(keyA)).isInstanceOf(IllegalStateException.class);

        verify(emailComposeManager).discardPreparedAttachments(eForm);
    }

    @Test
    void shouldRestoreDraft_whenAttachmentStagingFailsInALiveSession() throws Exception {
        String keyA = EmailComposeStaging.stage(session, "40001", draft("10001", "20001", false, "A"));
        List<EmailAttachment> eForm = file("A");
        when(emailComposeManager.prepareEFormAttachments(any(), eq("20001"), any(), any())).thenReturn(eForm);
        var failure = new IllegalStateException("Synthetic attachment staging failure");

        try (var staging = org.mockito.Mockito.mockStatic(EmailAttachmentStaging.class)) {
            staging.when(() -> EmailAttachmentStaging.stage(session, 10001, eForm, 20001, false)).thenThrow(failure);
            assertThatThrownBy(() -> prepare(keyA)).isSameAs(failure);
        }

        verify(emailComposeManager).discardPreparedAttachments(eForm);
        assertShowsWindow(prepare(keyA), "10001", "20001", false, "A");
    }

    /** An eForm that sends its encrypted email by itself, with or without a password of its own. */
    private static EmailAttachmentSettings autoSendDraft(String password, String clue, boolean encrypted) {
        return autoSendDraft(password, clue, encrypted, encrypted, "FAKE-private text");
    }

    private static EmailAttachmentSettings autoSendDraft(String password, String clue, boolean encrypted,
            boolean attachmentsEncrypted, String privateMessage) {
        return new EmailAttachmentSettings("20001", "10001", null, null, null, null, null, true, false,
                encrypted, attachmentsEncrypted, true, false, password, clue, "fake@example.com", "FAKE subject",
                "FAKE message", privateMessage, "FULL");
    }

    @Test
    @DisplayName("should not say how to work out the password, and leave the sending to staff, when CARLOS proposes it")
    void shouldLeaveSendingToStaff_whenCarlosProposesThePassword() throws Exception {
        String keyA = EmailComposeStaging.stage(session, "40001", autoSendDraft(null, null, true));

        MockHttpServletRequest window = prepare(keyA);

        assertThat(window.getAttribute("FAKE-result")).isEqualTo("compose");
        assertThat((String) window.getAttribute("emailPDFPasswordClue")).isNotBlank()
                .doesNotContainIgnoringCase("birth").doesNotContainIgnoringCase("health").doesNotContain("18");
        assertThat(window.getAttribute("isEmailAutoSend")).isEqualTo(false);
    }

    @Test
    @DisplayName("should send by itself when the eForm brings its own password or needs none")
    void shouldKeepAutoSend_whenNoPasswordIsProposed() throws Exception {
        MockHttpServletRequest ownPassword = prepare(EmailComposeStaging.stage(session, "40001",
                autoSendDraft("FAKE-own password", "FAKE-own clue", true)));
        assertThat(ownPassword.getAttribute("emailPDFPassword")).isEqualTo("FAKE-own password");
        assertThat(ownPassword.getAttribute("emailPDFPasswordClue")).isEqualTo("FAKE-own clue");
        assertThat(ownPassword.getAttribute("isEmailAutoSend")).isEqualTo(true);

        MockHttpServletRequest notEncrypted = prepare(EmailComposeStaging.stage(session, "40001",
                autoSendDraft(null, null, false)));
        assertThat(notEncrypted.getAttribute("isEmailAutoSend")).isEqualTo(true);
    }

    @ParameterizedTest(name = "encrypt files: {0}, files: {1}, private message: [{2}], sent by itself: {3}")
    @DisplayName("should wait for staff only when the proposed password will lock something in the email")
    @CsvSource({
            // The switches are on by default, also for an email that has nothing to lock.
            "true,  false, ,                  true",
            "true,  false, '',                true",
            "true,  false, '  ',              true",
            "false, true,  '',                true",
            "true,  true,  '',                false",
            "false, true,  FAKE-private text, false",
            "false, false, FAKE-private text, false"})
    void shouldWaitForStaff_onlyWhenTheProposedPasswordIsUsed(boolean encryptFiles, boolean files,
            String privateMessage, boolean sentByItself) throws Exception {
        when(emailComposeManager.prepareEFormAttachments(any(), any(), any(), any()))
                .thenReturn(files ? file("A") : List.of());

        MockHttpServletRequest window = prepare(EmailComposeStaging.stage(session, "40001",
                autoSendDraft(null, null, true, encryptFiles, privateMessage)));

        assertThat(window.getAttribute("FAKE-result")).isEqualTo("compose");
        assertThat(window.getAttribute("isEmailAutoSend")).isEqualTo(sentByItself);
    }

    @Test
    @DisplayName("should keep the prepared files when the window opens")
    void shouldKeepPreparedAttachments_whenComposeSucceeds() throws Exception {
        String keyA = EmailComposeStaging.stage(session, "40001", draft("10001", "20001", false, "A"));
        when(emailComposeManager.prepareEFormAttachments(any(), eq("20001"), any(), any())).thenReturn(file("A"));

        assertShowsWindow(prepare(keyA), "10001", "20001", false, "A");

        verify(emailComposeManager, never()).discardPreparedAttachments(any());
    }

    @Test
    @DisplayName("should show the generic message, not the error's text, when attachment preparation throws unexpectedly")
    void shouldShowGenericMessage_whenAttachmentPreparationThrowsUnexpectedly() throws Exception {
        String keyA = EmailComposeStaging.stage(session, "40001", draft("10001", "20001", false, "A"));
        when(emailComposeManager.prepareEDocAttachments(any(), any(), any()))
                .thenThrow(new IllegalStateException("FAKE-Smith /var/FAKE-path/scan.pdf"));

        MockHttpServletRequest request = prepare(keyA);

        assertThat(request.getAttribute("FAKE-result")).isEqualTo("eFormError");
        assertThat((String) request.getAttribute("errorMessage"))
                .startsWith("This eForm could not be emailed because an attachment could not be prepared.")
                .doesNotContain("FAKE");
    }

    @Test
    @DisplayName("should show a generic message and log only the failure's class and reference when attachments fail")
    void shouldShowGenericMessageAndLogNoDetail_whenAttachmentPreparationFails() throws Exception {
        String keyA = EmailComposeStaging.stage(session, "40001", draft("10001", "20001", false, "A"));
        // Stands for an exception whose text names a file and repeats document content.
        when(emailComposeManager.prepareEFormAttachments(any(), eq("20001"), any(), any()))
                .thenThrow(new PDFGenerationException("FAKE-Smith /var/FAKE-path/report.pdf"));

        MockHttpServletRequest request;
        List<String> log;
        boolean anyThrowableLogged;
        try (LogCapture capture = LogCapture.forLogger(EmailCompose2Action.class)) {
            request = prepare(keyA);
            log = capture.messages();
            // A logged exception would print its text with the stack trace.
            anyThrowableLogged = capture.events().stream().anyMatch(event -> event.getThrown() != null);
        }

        String message = (String) request.getAttribute("errorMessage");
        assertThat(request.getAttribute("FAKE-result")).isEqualTo("eFormError");
        assertThat(message).startsWith("This eForm could not be emailed because an attachment could not be prepared.")
                .doesNotContain("FAKE");
        String reference = message.substring(message.lastIndexOf(' ') + 1);
        assertThat(reference).matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
        assertThat(log).noneSatisfy(line -> assertThat(line).contains("FAKE"));
        assertThat(anyThrowableLogged).as("no exception attached to the log line").isFalse();
        assertThat(log).anySatisfy(line -> assertThat(line)
                .contains("causeType=" + PDFGenerationException.class.getName())
                .contains("reference=" + reference));
    }

    @Test
    @DisplayName("should ignore and clear compose fields an older version left in the session")
    void shouldIgnoreAndClearOldSessionFields_whenDraftIsTaken() throws Exception {
        String keyA = EmailComposeStaging.stage(session, "40001", draft("10001", "20001", false, "A"));
        // Another patient's values under the names versions before #4101 used.
        session.setAttribute("demographicId", "10009");
        session.setAttribute("fdid", "20009");
        session.setAttribute("bodyEmail", "FAKE message OLD");
        session.setAttribute("isEmailAutoSend", true);
        session.setAttribute("deleteEFormAfterEmail", true);

        assertShowsWindow(prepare(keyA), "10001", "20001", false, "A");
        for (String name : new String[]{"demographicId", "fdid", "bodyEmail", "isEmailAutoSend", "deleteEFormAfterEmail"}) {
            assertThat(session.getAttribute(name)).as(name).isNull();
        }
    }

    @Test
    @DisplayName("should show the draft-expired page for a draft without a usable patient number")
    void shouldShowDraftExpired_whenDraftHasNoUsablePatientNumber() throws Exception {
        for (String patient : new String[]{null, "", "FAKE", " 10001"}) {
            String key = EmailComposeStaging.stage(session, "40001", draft(patient, "20001", false, "A"));
            assertShowsDraftExpired(prepare(key), String.valueOf(patient));
        }
        verify(emailComposeManager, never()).getRecipients(any(), anyInt());
    }

    @Test
    @DisplayName("should sanitize fid before logging invalid value")
    void shouldSanitizeFid_whenInvalidValueIsLogged() throws Exception {
        EmailAttachmentSettings settings = new EmailAttachmentSettings("20001", "123", null, null, null, null, null,
                false, false, true, true, false, false, "existing-password", "existing-clue",
                null, null, null, null, null);
        String key = EmailComposeStaging.stage(session, "abc\r\nforged-fid", settings);

        try (LogCapture capture = LogCapture.forLogger(EmailCompose2Action.class)) {
            MockHttpServletRequest request = prepare(key);

            assertThat(request.getAttribute("FAKE-result")).isEqualTo("compose");
            assertThat(request.getAttribute("fid")).isNull();
            String logged = capture.messages().stream()
                    .filter(message -> message.startsWith("Invalid (non-numeric) draft fid received"))
                    .findFirst()
                    .orElseThrow();
            assertThat(logged).doesNotContain("\r").doesNotContain("\n");
            assertThat(logged).doesNotContain("forged-fid");
        }
    }

    @Test
    @DisplayName("explain clipped eForm text and restore the draft without attaching an incomplete PDF")
    void shouldRestoreDraft_whenAnEformFieldOverflows() throws Exception {
        String key = EmailComposeStaging.stage(session, "40001", draft("10001", "20001", false, "A"));
        when(emailComposeManager.prepareEFormAttachments(any(), eq("20001"), any(), any()))
                .thenThrow(new EformTextOverflowException())
                .thenReturn(file("A"));

        MockHttpServletRequest failed = prepare(key);
        assertThat(failed.getAttribute("FAKE-result")).isEqualTo("eFormError");
        assertThat(failed.getAttribute("errorMessage")).asString().contains("multiline field", "enlarge");
        assertShowsWindow(prepare(key), "10001", "20001", false, "A");
    }
}
