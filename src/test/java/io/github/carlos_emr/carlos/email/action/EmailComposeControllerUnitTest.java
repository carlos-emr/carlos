/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.email.action;

import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import org.apache.logging.log4j.core.LogEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.ui.ExtendedModelMap;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.EmailAttachment;
import io.github.carlos_emr.carlos.commn.model.EmailLog;
import io.github.carlos_emr.carlos.commn.model.EmailLog.ChartDisplayOption;
import io.github.carlos_emr.carlos.commn.model.EmailLog.EmailStatus;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.email.core.EmailAttachmentSettings;
import io.github.carlos_emr.carlos.email.core.EmailAttachmentStaging;
import io.github.carlos_emr.carlos.email.core.EmailComposeStaging;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.EformDataManager;
import io.github.carlos_emr.carlos.managers.EmailComposeManager;
import io.github.carlos_emr.carlos.managers.EmailManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.EformTextOverflowException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** How the window opens. {@link EmailComposeControllerSendUnitTest} has what happens to the email then. */
@Tag("unit")
@Tag("email")
@DisplayName("Opening the window in which an email is written")
class EmailComposeControllerUnitTest {

    private static final String WINDOW = "email/emailCompose";
    private static final Integer PATIENT = 10001;
    private static final Integer EFORM = 501;

    private final EmailComposeManager service = mock(EmailComposeManager.class);
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final EmailComposeController controller = new EmailComposeController(service, mock(EmailManager.class),
            mock(DemographicManager.class), mock(EformDataManager.class), rights);
    private final LoggedInInfo user = new LoggedInInfo();
    private final MockHttpSession session = new MockHttpSession();
    private MockHttpServletResponse response;
    private ExtendedModelMap window;

    @BeforeEach
    void setUp() {
        when(service.getEmailConsentStatus(any(), any())).thenReturn(new String[]{"FAKE consent", "Explicit Opt-In"});
        when(service.getRecipients(any(), any())).thenReturn(
                new List<?>[]{List.of("fake@example.com"), List.of("fake@invalid")});
        when(service.createEmailPDFPassword()).thenReturn("proposed-password");
    }

    /** An exception whose text names a patient and a file. */
    private static Exception failure(Class<? extends Exception> type) throws ReflectiveOperationException {
        return type.getConstructor(String.class).newInstance("FAKE-Smith /var/FAKE-path/letter.pdf");
    }

    private static List<EmailAttachment> file(String name) {
        return List.of(new EmailAttachment(name, "/tmp/" + name, DocumentType.EFORM, EFORM, 10L));
    }

    private void assertShowsNothing() {
        assertThat(window).doesNotContainKeys("demographicId", "fdid", "bodyEmail", "emailAttachmentKey");
    }

    /** The message names the failure by a reference alone, and the log has the same reference and no text of it. */
    private void assertNamesOnlyAReference(String message, LogCapture log, Exception failure) {
        assertThat(message).doesNotContain("FAKE").matches("(?s).* [0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}");
        String reference = message.substring(message.lastIndexOf(' ') + 1);
        assertThat(log.messages()).noneMatch(line -> line.contains("FAKE")).anyMatch(line -> line.contains(
                "causeType=" + failure.getClass().getName() + ", reference=" + reference));
        assertThat(log.events()).extracting(LogEvent::getThrown).containsOnlyNulls();
    }

    @Nested
    @DisplayName("for an eForm that was just saved")
    class ForAnEForm {

        private String open(String key) {
            response = new MockHttpServletResponse();
            window = new ExtendedModelMap();
            var request = new MockHttpServletRequest();
            request.setSession(session);
            return controller.composeForEForm(key, user, Locale.CANADA, request, response, window);
        }

        /** What an eForm asked for; every text has the name, and every switch the given position. */
        private EmailAttachmentSettings draft(Integer patient, Integer eForm, boolean on, String name) {
            return new EmailAttachmentSettings(eForm.toString(), patient.toString(), null, null, null, null, null,
                    true, on, on, on, on, on, "FAKE password " + name, "FAKE clue " + name, "fake@example.com",
                    "FAKE subject " + name, "FAKE text " + name, "FAKE secret " + name, "doNotAddAsNote");
        }

        private String saved(String name) {
            return EmailComposeStaging.stage(session, draft(PATIENT, EFORM, false, name));
        }

        @Test
        void shouldOpenItsOwnEmail_whenAnotherWindowSavedAfterIt() throws Exception {
            when(service.prepareAttachments(any(), any(), any(), eq(10001))).thenReturn(file("A.pdf"));
            when(service.prepareAttachments(any(), any(), any(), eq(10002))).thenReturn(file("B.pdf"));
            String keyA = EmailComposeStaging.stage(session, draft(10001, 501, false, "A"));
            String keyB = EmailComposeStaging.stage(session, draft(10002, 502, true, "B"));

            assertThat(open(keyA)).isEqualTo(WINDOW);
            ExtendedModelMap windowA = window;
            assertThat(open(keyB)).isEqualTo(WINDOW);

            assertThat(windowA).containsEntry("demographicId", 10001).containsEntry("fdid", 501)
                    .containsEntry("subjectEmail", "FAKE subject A").containsEntry("bodyEmail", "FAKE text A")
                    .containsEntry("encryptedMessageEmail", "FAKE secret A")
                    .containsEntry("emailPDFPassword", "FAKE password A")
                    .containsEntry("emailPDFPasswordClue", "FAKE clue A")
                    .containsEntry("isEmailEncrypted", false).containsEntry("isEmailAttachmentEncrypted", false)
                    .containsEntry("isEmailAutoSend", false).containsEntry("openEFormAfterEmail", false);
            assertThat(window).containsEntry("demographicId", 10002).containsEntry("fdid", 502)
                    .containsEntry("subjectEmail", "FAKE subject B").containsEntry("bodyEmail", "FAKE text B")
                    .containsEntry("isEmailEncrypted", true).containsEntry("isEmailAttachmentEncrypted", true)
                    .containsEntry("isEmailAutoSend", true).containsEntry("openEFormAfterEmail", true);
            var filesA = EmailAttachmentStaging.take(session, (String) windowA.get("emailAttachmentKey"));
            assertThat(filesA.demographicNo()).isEqualTo(10001);
            assertThat(filesA.formDataId()).isEqualTo(501);
            assertThat(filesA.deleteAfterSend()).isFalse();
            assertThat(filesA.attachments()).extracting(EmailAttachment::getFileName).containsExactly("A.pdf");
            var filesB = EmailAttachmentStaging.take(session, (String) window.get("emailAttachmentKey"));
            assertThat(filesB.demographicNo()).isEqualTo(10002);
            assertThat(filesB.deleteAfterSend()).isTrue();
            assertThat(filesB.attachments()).extracting(EmailAttachment::getFileName).containsExactly("B.pdf");
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = {"not-a-key", "AAAAAAAAAAAAAAAAAAAAAA"})
        void shouldSayThatItExpired_whenNoDraftHasTheKey(String key) throws Exception {
            saved("another window");

            assertThat(open(key)).isEqualTo("email/emailComposeDraftExpired");

            assertThat(response.getStatus()).isEqualTo(410);
            assertShowsNothing();
            verify(service, never()).prepareAttachments(any(), any(), any(), any());
        }

        @Test
        void shouldSayThatItExpired_whenItIsLoadedAgain() {
            String key = saved("A");
            open(key);

            assertThat(open(key)).isEqualTo("email/emailComposeDraftExpired");

            assertThat(response.getStatus()).isEqualTo(410);
            assertShowsNothing();
        }

        @ParameterizedTest
        @ValueSource(classes = {PDFGenerationException.class, IllegalStateException.class})
        void shouldTryAgainWithTheSameDraft_whenItsFilesCouldNotBeMade(Class<? extends Exception> type) throws Exception {
            Exception failure = failure(type);
            when(service.prepareAttachments(any(), any(), any(), any())).thenThrow(failure).thenReturn(file("A.pdf"));
            String key = saved("A");

            try (LogCapture log = LogCapture.forLogger(EmailComposeController.class)) {
                assertThat(open(key)).isEqualTo("email/emailComposeError");

                assertNamesOnlyAReference((String) window.get("errorMessage"), log, failure);
            }

            assertThat(open(key)).isEqualTo(WINDOW);
            assertThat(window).containsEntry("bodyEmail", "FAKE text A");
        }

        @Test
        void shouldSayHowToRepairTheForm_whenTextDoesNotFitItsField() throws Exception {
            when(service.prepareAttachments(any(), any(), any(), any()))
                    .thenThrow(new EformTextOverflowException()).thenReturn(file("A.pdf"));
            String key = saved("A");

            assertThat(open(key)).isEqualTo("email/emailComposeError");
            assertThat((String) window.get("errorMessage")).contains("multiline field", "enlarge");

            assertThat(open(key)).isEqualTo(WINDOW);
            assertThat(window).containsEntry("bodyEmail", "FAKE text A");
        }

        @Test
        void shouldRefuseAndKeepTheDraft_whenARightForAFileIsMissing() throws Exception {
            when(service.prepareAttachments(any(), any(), any(), any()))
                    .thenThrow(new SecurityException("missing required sec object (_edoc)")).thenReturn(file("A.pdf"));
            String key = saved("A");

            assertThatThrownBy(() -> open(key)).isInstanceOf(SecurityException.class);

            assertThat(open(key)).isEqualTo(WINDOW);
        }

        @Test
        void shouldDeleteTheFiles_whenTheSessionEndedWhileTheyWereMade() throws Exception {
            List<EmailAttachment> files = file("A.pdf");
            when(service.prepareAttachments(any(), any(), any(), any())).thenAnswer(_ -> {
                session.invalidate();
                return files;
            });

            assertThat(open(saved("A"))).isEqualTo("email/emailComposeError");

            verify(service).discardPreparedAttachments(files);
        }

        @ParameterizedTest(name = "encrypted: {0}, with its files: {1}, files: {2}, secret text: [{3}]")
        @DisplayName("should wait for staff only when the proposed password locks something in the email")
        @CsvSource({
                // The switches are on by default, also for an email that has nothing to lock.
                "true,  true,  false, ,       true",
                "true,  true,  false, '',     true",
                "true,  true,  true,  '',     false",
                "true,  false, true,  '',     true",
                "true,  false, false, secret, false",
                "false, false, true,  '',     true"})
        void shouldWaitForStaff_whenTheProposedPasswordIsUsed(boolean encrypted, boolean withFiles, boolean files,
                String secret, boolean sentByItself) throws Exception {
            when(service.prepareAttachments(any(), any(), any(), any())).thenReturn(files ? file("A.pdf") : List.of());

            open(EmailComposeStaging.stage(session, new EmailAttachmentSettings(EFORM.toString(), PATIENT.toString(),
                    null, null, null, null, null, true, false, encrypted, withFiles, true, false, null, null,
                    "fake@example.com", "FAKE subject", "FAKE text", secret, null)));

            assertThat(window).containsEntry("emailPDFPassword", "proposed-password")
                    .containsEntry("emailPasswordProposed", true).containsEntry("isEmailAutoSend", sentByItself);
        }

        @Test
        void shouldNotGiveTheProposedPasswordAway_inItsClue() {
            open(EmailComposeStaging.stage(session, new EmailAttachmentSettings(EFORM.toString(), PATIENT.toString(),
                    null, null, null, null, null, true, false, true, true, false, false, null, null, null, null, null,
                    null, null)));

            assertThat(EmailComposeManager.clueGivesPasswordAway((String) window.get("emailPDFPasswordClue"))).isFalse();
            assertThat((String) window.get("emailPDFPasswordClue")).isNotBlank()
                    .doesNotContain("proposed-password").doesNotContainIgnoringCase("birth");
        }
    }

    @Nested
    @DisplayName("with an earlier email")
    class WithAnEarlierOne {

        private final EmailLog earlier = new EmailLog();
        private final List<EmailAttachment> sent = file("FAKE-letter.pdf");

        @BeforeEach
        void setUp() {
            Demographic patient = new Demographic();
            patient.setDemographicNo(PATIENT);
            earlier.setDemographic(patient);
            earlier.setStatus(EmailStatus.FAILED);
            earlier.setSubject("FAKE subject");
            earlier.setBody("FAKE text");
            earlier.setEncryptedMessage("FAKE secret");
            earlier.setChartDisplayOption(ChartDisplayOption.WITHOUT_NOTE);
            earlier.setIsEncrypted(true);
            earlier.setPassword("FAKE password");
            earlier.setPasswordClue("FAKE clue");
            earlier.setEmailAttachments(sent);
            when(service.prepareEmailForResend(user, 7001)).thenReturn(earlier);
            when(service.currentAttachments(earlier)).thenReturn(sent);
            mayWriteEmail(true);
        }

        private void mayWriteEmail(boolean allowed) {
            when(rights.hasPrivilege(user, "_email", SecurityInfoManager.WRITE, null)).thenReturn(allowed);
        }

        private String open(Locale locale) {
            response = new MockHttpServletResponse();
            window = new ExtendedModelMap();
            var request = new MockHttpServletRequest();
            request.setSession(session);
            return controller.composeCopy(7001, user, locale, request, response, window);
        }

        private String openFromTheChart() {
            response = new MockHttpServletResponse();
            window = new ExtendedModelMap();
            var request = new MockHttpServletRequest();
            request.setSession(session);
            return controller.showSent(7001, user, Locale.CANADA, request, response, window);
        }

        @Test
        void shouldShowTheEarlierText_withFilesMadeForTheSamePatient() throws Exception {
            when(service.prepareAttachmentsAgain(any(), any(), eq(earlier), eq(sent))).thenReturn(file("new.pdf"));

            assertThat(open(Locale.CANADA)).isEqualTo(WINDOW);

            assertThat(window).containsEntry("demographicId", PATIENT).containsEntry("subjectEmail", "FAKE subject")
                    .containsEntry("bodyEmail", "FAKE text").containsEntry("encryptedMessageEmail", "FAKE secret")
                    .containsEntry("isEmailEncrypted", true).containsEntry("emailPDFPassword", "FAKE password")
                    .containsEntry("emailPDFPasswordClue", "FAKE clue").containsEntry("emailPasswordProposed", false)
                    .containsEntry("emailPatientChartOption", "doNotAddAsNote")
                    .containsEntry("receiverEmailList", List.of("fake@example.com"))
                    .containsEntry("invalidReceiverEmailList", List.of("fake@invalid"))
                    .containsEntry("isUnconfirmedEmailCopy", false).containsEntry("emailViewOnly", false)
                    .containsEntry("emailAttachmentsLeftOut", false).doesNotContainKey("isEmailAutoSend");
            var kept = EmailAttachmentStaging.take(session, (String) window.get("emailAttachmentKey"));
            assertThat(kept.demographicNo()).isEqualTo(PATIENT);
            assertThat(kept.attachments()).extracting(EmailAttachment::getFileName).containsExactly("new.pdf");
            assertThat(kept.formDataId()).isNull();
        }

        @Test
        void shouldWarn_whenThePatientMayHaveTheEarlierOne() {
            earlier.setStatus(EmailStatus.UNCONFIRMED);
            earlier.setTimestamp(Date.from(Instant.now().minus(Duration.ofMinutes(16))));

            assertThat(open(Locale.CANADA)).isEqualTo(WINDOW);

            assertThat(window).containsEntry("isUnconfirmedEmailCopy", true);
        }

        @Test
        void shouldMakeNoCopy_whileTheEarlierOneMayStillBeSent() throws Exception {
            earlier.setStatus(EmailStatus.UNCONFIRMED);

            assertThat(open(Locale.CANADA)).isEqualTo(WINDOW);

            assertThat(response.getStatus()).isEqualTo(409);
            assertThat((String) window.get("emailErrorMessage")).contains("may still be sending", "15 minutes");
            assertShowsNothing();
            verify(service, never()).prepareAttachmentsAgain(any(), any(), any(), any());
        }

        @Test
        void shouldSayThatThereIsNone_whenNoEmailHasTheNumber() {
            when(service.prepareEmailForResend(user, 7001)).thenReturn(null);

            assertThat(open(Locale.CANADA)).isEqualTo(WINDOW);

            assertThat(response.getStatus()).isEqualTo(404);
            assertThat(window).containsEntry("isEmailError", true)
                    .containsEntry("emailErrorMessage", "This email was not found.");
            assertShowsNothing();
        }

        @Test
        void shouldProposeANewPassword_whenTheOldClueTellsHowToWorkItOut() {
            earlier.setPassword("198003041234567890");
            earlier.setPasswordClue("The password has 18 digits - your date of birth in the format YYYYMMDD followed by "
                    + "the 10 digits of your health insurance number.");

            open(Locale.CANADA);

            assertThat(window).containsEntry("emailPDFPassword", "proposed-password")
                    .containsEntry("emailPasswordProposed", true);
            assertThat((String) window.get("emailPDFPasswordClue")).isNotBlank().doesNotContain("YYYYMMDD");
        }

        @ParameterizedTest
        @ValueSource(classes = {PDFGenerationException.class, IllegalStateException.class})
        void shouldSayInTheReadersLanguage_whenItsFilesCannotBeMade(Class<? extends Exception> type) throws Exception {
            Exception failure = failure(type);
            when(service.prepareAttachmentsAgain(any(), any(), any(), any())).thenThrow(failure);

            try (LogCapture log = LogCapture.forLogger(EmailComposeController.class)) {
                assertThat(open(Locale.CANADA_FRENCH)).isEqualTo(WINDOW);

                String message = (String) window.get("emailErrorMessage");
                assertThat(message).startsWith("Ce courriel d\u00e9j\u00e0 envoy\u00e9 ne peut pas \u00eatre rouvert");
                assertNamesOnlyAReference(message, log, failure);
            }

            assertThat(window).containsEntry("isEmailError", true).doesNotContainKey("emailAttachmentKey");
        }

        @Test
        void shouldRefuse_whenARightForAFileIsMissing() throws Exception {
            when(service.prepareAttachmentsAgain(any(), any(), any(), any()))
                    .thenThrow(new SecurityException("missing required sec object (_edoc)"));

            assertThatThrownBy(() -> open(Locale.CANADA)).isInstanceOf(SecurityException.class);
        }

        @Test
        void shouldSayHowToRepairTheForm_whenTextDoesNotFitItsField() throws Exception {
            when(service.prepareAttachmentsAgain(any(), any(), any(), any())).thenThrow(new EformTextOverflowException());

            open(Locale.CANADA);

            assertThat((String) window.get("emailErrorMessage")).contains("multiline field", "enlarge");
        }

        @Test
        void shouldLeaveOutAFile_thatIsNoLongerInTheChart() throws Exception {
            when(service.currentAttachments(earlier)).thenReturn(List.of());
            when(service.prepareAttachmentsAgain(any(), any(), eq(earlier), eq(List.of()))).thenReturn(List.of());

            assertThat(open(Locale.CANADA)).isEqualTo(WINDOW);

            assertThat(window).containsEntry("emailAttachmentsLeftOut", true)
                    .containsEntry("emailAttachmentList", List.of());
        }

        @Test
        void shouldMakeNoCopy_whenTheUserMayNotWriteEmail() {
            mayWriteEmail(false);

            assertThatThrownBy(() -> open(Locale.CANADA)).isInstanceOf(SecurityException.class);

            verify(service, never()).prepareEmailForResend(any(), any());
        }

        @Test
        void shouldOpenACopyFromTheChart_whenTheUserMayWriteEmail() throws Exception {
            when(service.prepareAttachmentsAgain(any(), any(), any(), any())).thenReturn(file("new.pdf"));

            assertThat(openFromTheChart()).isEqualTo(WINDOW);

            assertThat(window).containsEntry("emailViewOnly", false)
                    .containsEntry("encryptedMessageEmail", "FAKE secret")
                    .containsEntry("emailPDFPassword", "FAKE password").containsKey("emailAttachmentKey");
        }

        @Test
        void shouldOnlyShowIt_whenTheUserMayOnlyReadEmail() throws Exception {
            mayWriteEmail(false);
            earlier.setStatus(EmailStatus.UNCONFIRMED);
            earlier.setTimestamp(Date.from(Instant.now().minus(Duration.ofMinutes(16))));
            when(service.prepareAttachmentsAgain(any(), any(), any(), any())).thenReturn(file("new.pdf"));

            assertThat(openFromTheChart()).isEqualTo(WINDOW);

            assertThat(window).containsEntry("emailViewOnly", true).containsEntry("bodyEmail", "FAKE text")
                    .containsEntry("isEmailEncrypted", true).containsEntry("emailPDFPasswordClue", "FAKE clue")
                    .containsEntry("isUnconfirmedEmailCopy", false).containsEntry("emailPasswordProposed", false)
                    .doesNotContainKeys("encryptedMessageEmail", "emailAttachmentKey")
                    .doesNotContainValue("FAKE password").doesNotContainValue("FAKE secret");
            assertThat((List<?>) window.get("emailAttachmentList")).hasSize(1);
        }

        @Test
        void shouldNotShowAClue_thatTellsAReaderHowToWorkThePasswordOut() {
            mayWriteEmail(false);
            earlier.setPassword("198003041234567890");
            earlier.setPasswordClue("The password has 18 digits - your date of birth in the format YYYYMMDD followed by "
                    + "the 10 digits of your health insurance number.");

            openFromTheChart();

            assertThat(window).containsEntry("emailPDFPassword", null).containsEntry("emailPDFPasswordClue", null)
                    .containsEntry("emailPasswordProposed", false);
        }
    }
}
