/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.email.action;

import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.EmailLogDao.RecipientsChangedException;
import io.github.carlos_emr.carlos.commn.model.EmailAttachment;
import io.github.carlos_emr.carlos.commn.model.EmailLog;
import io.github.carlos_emr.carlos.commn.model.EmailLog.ChartDisplayOption;
import io.github.carlos_emr.carlos.commn.model.EmailLog.EmailStatus;
import io.github.carlos_emr.carlos.commn.model.EmailLog.TransactionType;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.email.core.EmailAttachmentStaging;
import io.github.carlos_emr.carlos.email.core.EmailConsentRefusedException;
import io.github.carlos_emr.carlos.email.core.EmailData;
import io.github.carlos_emr.carlos.email.core.EmailFieldLengthException;
import io.github.carlos_emr.carlos.email.core.EmailFieldLengthValidator;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.EformDataManager;
import io.github.carlos_emr.carlos.managers.EmailComposeManager;
import io.github.carlos_emr.carlos.managers.EmailManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The email of patient 10001 with eForm 501 and one file, sent or given up in the window that shows it. */
@Tag("unit")
@Tag("email")
@DisplayName("Sending and cancelling the email of a window")
class EmailComposeControllerSendUnitTest {

    private static final int PATIENT = 10001;
    private static final int EFORM = 501;

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final EmailComposeManager service = mock(EmailComposeManager.class);
    private final EmailManager emails = mock(EmailManager.class);
    private final EformDataManager eForms = mock(EformDataManager.class);
    private final PageServletFixture pages = PageServletFixture.with(rights, EmailComposeController.class,
            () -> new EmailComposeController(service, emails, mock(DemographicManager.class), eForms, rights));
    private final MockHttpSession session = new MockHttpSession();
    private MockHttpServletRequest request;

    @BeforeEach
    void setUp() {
        PageServletFixture.signIn(session);
        when(rights.hasPrivilege(any(), eq("_email"), eq("w"), isNull())).thenReturn(true);
        when(service.getEmailConsentStatus(any(), any())).thenReturn(new String[]{"FAKE consent", "Explicit Opt-Out"});
        when(service.mayBeSentTo(any(), any(), eq(PATIENT))).thenReturn(true);
        when(service.areAddressesOf(any(), eq(PATIENT), any())).thenReturn(true);
        sendingEndsWith(EmailStatus.SUCCESS);
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    private EmailLog sendingEndsWith(EmailStatus status) {
        EmailLog log = new EmailLog();
        log.setStatus(status);
        when(emails.sendEmail(any(), any())).thenReturn(log);
        return log;
    }

    /** Keeps one file for a window, as opening it does, and gives its key. */
    private String window(boolean deleteEForm) {
        return EmailAttachmentStaging.stage(session, PATIENT, List.of(new EmailAttachment("attachment_001.pdf",
                "/tmp/FAKE-eform.pdf", DocumentType.EFORM, EFORM, 10L)), EFORM, deleteEForm).key();
    }

    /** What the window posts when its Send button is pressed, with these fields changed or added. */
    private void send(String key, String... fields) throws Exception {
        post("/email/SendEmail", key);
        request.setParameter("demographicId", String.valueOf(PATIENT));
        request.setParameter("receiverEmailAddress", "fake@example.com");
        for (int i = 0; i < fields.length; i += 2) {
            request.setParameter(fields[i], fields[i + 1]);
        }
        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/email/emailCompose.jsp");
    }

    private void post(String address, String key) {
        request = pages.signedIn("POST", address);
        request.setSession(session);
        if (key != null) {
            request.setParameter("emailAttachmentKey", key);
        }
    }

    private EmailData sentEmail() {
        var sent = ArgumentCaptor.forClass(EmailData.class);
        verify(emails).sendEmail(any(), sent.capture());
        return sent.getValue();
    }

    private String keyForTheNextAttempt() {
        return (String) request.getAttribute("emailAttachmentKey");
    }

    private void assertRefused() {
        assertThat(request.getAttribute("isEmailError")).isEqualTo(true);
        assertThat((String) request.getAttribute("emailErrorMessage")).startsWith("This email was not sent");
        assertThat(keyForTheNextAttempt()).isNull();
        verifyNoInteractions(eForms);
    }

    private void assertFilesDeleted(int times) {
        verify(service, times(times)).discardPreparedAttachments(
                argThat(files -> files.size() == 1 && files.get(0).getDocumentId() == EFORM));
    }

    @Test
    void shouldSendWhatWasWritten_withTheFilesOfTheWindow() throws Exception {
        send(window(false), "senderConfigId", "5", "subjectEmail", "FAKE subject", "bodyEmail", "FAKE text",
                "isEmailEncrypted", "true", "encryptedMessage", "FAKE secret", "emailPDFPassword", "FAKE password",
                "emailPDFPasswordClue", "FAKE clue", "isEmailAttachmentEncrypted", "true",
                "patientChartOption", "doNotAddAsNote", "internalComment", "FAKE comment",
                "additionalURLParams", "a=b", "openEFormAfterEmail", "true");

        EmailData email = sentEmail();
        assertThat(email.getDemographicNo()).isEqualTo(PATIENT);
        assertThat(email.getProviderNo()).isEqualTo("999998");
        assertThat(email.getSenderConfigId()).isEqualTo(5);
        assertThat(email.getRecipients()).containsExactly("fake@example.com");
        assertThat(email.getSubject()).isEqualTo("FAKE subject");
        assertThat(email.getBody()).isEqualTo("FAKE text");
        assertThat(email.getIsEncrypted()).isTrue();
        assertThat(email.getEncryptedMessage()).isEqualTo("FAKE secret");
        assertThat(email.getPassword()).isEqualTo("FAKE password");
        assertThat(email.getPasswordClue()).isEqualTo("FAKE clue");
        assertThat(email.getIsAttachmentEncrypted()).isTrue();
        assertThat(email.getChartDisplayOption()).isEqualTo(ChartDisplayOption.WITHOUT_NOTE);
        assertThat(email.getInternalComment()).isEqualTo("FAKE comment");
        assertThat(email.getAdditionalParams()).isEqualTo("a=b");
        assertThat(email.getTransactionType()).isEqualTo(TransactionType.EFORM);
        assertThat(email.getAttachments()).extracting(EmailAttachment::getFilePath).containsExactly("/tmp/FAKE-eform.pdf");
        assertThat(request.getAttribute("isEmailSuccessful")).isEqualTo(true);
        assertThat(request.getAttribute("isOpenEForm")).isEqualTo(true);
        assertThat(request.getAttribute("fdid")).isEqualTo(EFORM);
    }

    @Test
    void shouldSendToEveryChosenAddress_whenThereAreSeveral() throws Exception {
        post("/email/SendEmail", window(false));
        request.setParameter("demographicId", String.valueOf(PATIENT));
        request.setParameter("receiverEmailAddress", "one@example.com", "two@example.com");

        pages.send(request);

        verify(service).areAddressesOf(any(), eq(PATIENT), eq(List.of("one@example.com", "two@example.com")));
        assertThat(sentEmail().getRecipients()).containsExactly("one@example.com", "two@example.com");
    }

    @Test
    void shouldAddTheEmailToTheChart_unlessStaffSwitchedThatOff() throws Exception {
        send(window(false), "patientChartOption", "something else");

        assertThat(sentEmail().getChartDisplayOption()).isEqualTo(ChartDisplayOption.WITH_FULL_NOTE);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"not-a-key", "AAAAAAAAAAAAAAAAAAAAAA"})
    void shouldNotSend_whenNoWindowHasTheKey(String key) throws Exception {
        window(false);

        send(key);

        assertRefused();
        verify(emails, never()).sendEmail(any(), any());
    }

    @Test
    void shouldSendOnce_whenTheSameWindowPostsTwice() throws Exception {
        String key = window(false);
        send(key);

        send(key);

        assertRefused();
        verify(emails).sendEmail(any(), any());
    }

    @Test
    void shouldNotSendAndDeleteTheFiles_whenTheyMayNotGoToThisPatient() throws Exception {
        String key = window(true);

        send(key, "demographicId", "10002");

        assertRefused();
        verify(emails, never()).sendEmail(any(), any());
        assertFilesDeleted(1);
        assertThat(EmailAttachmentStaging.take(session, key)).as("the key is used up").isNull();
    }

    @Test
    void shouldNotSendAndDeleteTheFiles_whenAnAddressIsNotInTheChart() throws Exception {
        when(service.areAddressesOf(any(), eq(PATIENT), eq(List.of("other@example.com")))).thenReturn(false);

        send(window(true), "receiverEmailAddress", "other@example.com");

        assertRefused();
        verify(emails, never()).sendEmail(any(), any());
        assertFilesDeleted(1);
    }

    @Test
    void shouldDeleteTheFiles_whenTheAddressesInTheChartChangeAtTheLastMoment() throws Exception {
        when(emails.sendEmail(any(), any())).thenThrow(new RecipientsChangedException());

        send(window(true));

        assertRefused();
        assertFilesDeleted(1);
    }

    /** Each reason why an email stays unsent, and what the window then says. */
    static Stream<Arguments> unsent() {
        EmailData tooLong = new EmailData();
        tooLong.setSubject("s".repeat(EmailFieldLengthValidator.MAX_SUBJECT_CHARS + 1));
        EmailLog failed = new EmailLog();
        failed.setStatus(EmailStatus.FAILED);
        var violations = EmailFieldLengthValidator.validate(tooLong);
        return Stream.of(
                reason("the addresses cannot be read", test -> when(test.service.areAddressesOf(any(), any(), any()))
                        .thenThrow(new IllegalStateException("FAKE")), "recipientCheckUnavailable", true),
                reason("a field is too long", test -> when(test.emails.sendEmail(any(), any()))
                        .thenThrow(new EmailFieldLengthException(violations)), "emailLengthViolations", violations),
                reason("the patient refused email", test -> when(test.emails.sendEmail(any(), any()))
                        .thenThrow(new EmailConsentRefusedException()), "emailConsentRefused", true),
                reason("the mail service failed", test -> when(test.emails.sendEmail(any(), any())).thenAnswer(call -> {
                    // Encryption points the attachments at their encrypted copies.
                    call.<EmailData>getArgument(1).getAttachments().forEach(file -> file.setFilePath("/tmp/encrypted.pdf"));
                    return failed;
                }), "failedEmailLog", failed));
    }

    private static Arguments reason(String name, Consumer<EmailComposeControllerSendUnitTest> cause, String attribute,
            Object value) {
        return Arguments.of(Named.of(name, cause), attribute, value);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("unsent")
    void shouldShowTheFilledForm_whenTheEmailStaysUnsent(Consumer<EmailComposeControllerSendUnitTest> cause,
            String attribute, Object value) throws Exception {
        cause.accept(this);
        String key = window(true);

        send(key, "senderConfigId", "5", "subjectEmail", "FAKE subject", "bodyEmail", "FAKE text",
                "isEmailEncrypted", "true", "encryptedMessage", "FAKE secret", "emailPDFPassword", "FAKE password",
                "emailPDFPasswordClue", "FAKE clue", "emailPasswordProposed", "true",
                "isEmailAttachmentEncrypted", "true", "patientChartOption", "doNotAddAsNote",
                "internalComment", "FAKE comment", "additionalURLParams", "a=b", "openEFormAfterEmail", "true",
                "unconfirmedEmailCopy", "true");

        assertThat(request.getAttribute(attribute)).as("the reason").isEqualTo(value);
        assertThat(request.getAttribute("isEmailSuccessful")).as("the form, not the result").isNull();
        assertThat(request.getAttribute("isEmailAutoSend")).as("only a person sends again").isNull();
        assertThat(request.getAttribute("demographicId")).isEqualTo(PATIENT);
        assertThat(request.getAttribute("emailConsentStatus")).isEqualTo("Explicit Opt-Out");
        assertThat(request.getAttribute("receiverEmailList")).isEqualTo(List.of("fake@example.com"));
        assertThat(request.getAttribute("senderConfigId")).isEqualTo(5);
        assertThat(request.getAttribute("subjectEmail")).isEqualTo("FAKE subject");
        assertThat(request.getAttribute("bodyEmail")).isEqualTo("FAKE text");
        assertThat(request.getAttribute("isEmailEncrypted")).isEqualTo(true);
        assertThat(request.getAttribute("encryptedMessageEmail")).isEqualTo("FAKE secret");
        assertThat(request.getAttribute("emailPDFPassword")).isEqualTo("FAKE password");
        assertThat(request.getAttribute("emailPDFPasswordClue")).isEqualTo("FAKE clue");
        assertThat(request.getAttribute("emailPasswordProposed")).isEqualTo(true);
        assertThat(request.getAttribute("isEmailAttachmentEncrypted")).isEqualTo(true);
        assertThat(request.getAttribute("emailPatientChartOption")).isEqualTo("doNotAddAsNote");
        assertThat(request.getAttribute("internalComment")).isEqualTo("FAKE comment");
        assertThat(request.getAttribute("emailAdditionalParams")).isEqualTo("a=b");
        assertThat(request.getAttribute("openEFormAfterEmail")).isEqualTo(true);
        assertThat(request.getAttribute("isUnconfirmedEmailCopy")).isEqualTo(true);
        assertThat(keyForTheNextAttempt()).isNotEqualTo(key);
        var kept = EmailAttachmentStaging.take(session, keyForTheNextAttempt());
        assertThat(kept.attachments()).extracting(EmailAttachment::getFilePath).containsExactly("/tmp/FAKE-eform.pdf");
        assertThat(kept.formDataId()).isEqualTo(EFORM);
        assertThat(kept.deleteAfterSend()).isTrue();
        verify(service, never()).discardPreparedAttachments(any());
        verifyNoInteractions(eForms);
    }

    @Test
    void shouldSendTheSameFiles_whenTheNextAttemptSucceeds() throws Exception {
        sendingEndsWith(EmailStatus.FAILED);
        send(window(false));
        String otherWindow = window(false);
        EmailLog sent = sendingEndsWith(EmailStatus.SUCCESS);

        send(keyForTheNextAttempt());

        assertThat(request.getAttribute("emailLog")).isSameAs(sent);
        var both = ArgumentCaptor.forClass(EmailData.class);
        verify(emails, times(2)).sendEmail(any(), both.capture());
        assertThat(both.getValue().getAttachments()).extracting(EmailAttachment::getFilePath)
                .containsExactly("/tmp/FAKE-eform.pdf");
        assertThat(EmailAttachmentStaging.take(session, otherWindow)).as("another window keeps its files").isNotNull();
    }

    @Test
    void shouldNotOfferTheFormAgain_whileThePatientMayHaveTheEmail() throws Exception {
        EmailLog unconfirmed = sendingEndsWith(EmailStatus.UNCONFIRMED);

        send(window(true));

        assertThat(request.getAttribute("isEmailSuccessful")).isEqualTo(false);
        assertThat(request.getAttribute("emailLog")).isSameAs(unconfirmed);
        assertThat(keyForTheNextAttempt()).isNull();
        assertFilesDeleted(1);
    }

    @ParameterizedTest
    @CsvSource({"SUCCESS, true, 1", "SUCCESS, false, 0", "UNCONFIRMED, true, 0", "FAILED, true, 0"})
    void shouldDeleteTheEForm_onlyWhenTheWindowWasOpenedForThatAndTheEmailWasSent(EmailStatus status, boolean chosen,
            int times) throws Exception {
        sendingEndsWith(status);

        send(window(chosen), "deleteEFormAfterEmail", "true");

        verify(eForms, times(times)).removeEFormData(any(), eq(EFORM), eq(PATIENT));
    }

    @Test
    void shouldSayThatTheEmailWasSent_whenItsEFormCannotBeDeleted() throws Exception {
        doThrow(new IllegalStateException("FAKE")).when(eForms).removeEFormData(any(), anyInt(), anyInt());

        send(window(true));

        assertThat(request.getAttribute("isEmailSuccessful")).isEqualTo(true);
        assertThat((String) request.getAttribute("emailErrorMessage")).contains("Email sent", "Do not resend");
        assertFilesDeleted(1);
    }

    @Test
    void shouldGoBackToTheEForm_whenItsEmailIsCancelled() throws Exception {
        String otherWindow = window(false);
        post("/email/CancelEmail", window(true));
        request.setParameter("fdid", String.valueOf(EFORM));

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/eform/efmshowform_data?fdid=501&parentAjaxId=eforms");
        assertFilesDeleted(1);
        assertThat(EmailAttachmentStaging.take(session, otherWindow)).as("another window keeps its files").isNotNull();
        verifyNoInteractions(emails, eForms);
    }

    @Test
    void shouldCloseTheWindow_whenAnEmailWithoutAnEFormIsCancelled() throws Exception {
        post("/email/CancelEmail", EmailAttachmentStaging.stage(session, PATIENT, List.of(), null, false).key());
        request.setParameter("fdid", "");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/email/emailCancelled.jsp");
    }
}
