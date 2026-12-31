/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 */
package io.github.carlos_emr.carlos.email.admin;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.apache.logging.log4j.CloseableThreadContext;
import org.apache.logging.log4j.core.LogEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.util.ReflectionTestUtils;

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.app.tracing.RequestNumber;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.EmailAttachment;
import io.github.carlos_emr.carlos.commn.model.EmailLog;
import io.github.carlos_emr.carlos.commn.model.EmailLog.ChartDisplayOption;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.documentManager.PdfPreviewCapabilityService;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.DemographicManagerImpl;
import io.github.carlos_emr.carlos.managers.EmailComposeManager;
import io.github.carlos_emr.carlos.managers.EmailManager;
import io.github.carlos_emr.carlos.managers.FormsManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * The Manage Emails resend when a sent email's attachments cannot be prepared again: staff get a
 * generic message in their language with a reference, and the log the failure's type and the same
 * reference, never the error's own text. A missing email privilege is still a refusal.
 *
 * @since 2026-10-08
 */
@Tag("unit")
@Tag("email")
@DisplayName("ManageEmailsController resend")
class ManageEmailsControllerResendUnitTest extends CarlosUnitTestBase {

    private static final String COMPOSE = "/WEB-INF/jsp/email/emailCompose.jsp";

    /** The number of the request. */
    private static final String REFERENCE = UUID.randomUUID().toString();

    private EmailComposeManager emailComposeManager;
    private DocumentAttachmentManager documentAttachmentManager;
    private SecurityInfoManager securityInfoManager;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private EmailLog emailLog;
    private List<String> sessionBefore;

    /** A resend of email log 5, for FAKE patient 10001, whose one eForm attachment is 7. */
    private void prepareResend(boolean allowed) {
        emailComposeManager = mock(EmailComposeManager.class);
        documentAttachmentManager = mock(DocumentAttachmentManager.class);
        securityInfoManager = mock(SecurityInfoManager.class);
        registerMock(DemographicManager.class, mock(DemographicManager.class));
        registerMock(EmailComposeManager.class, emailComposeManager);
        registerMock(EmailManager.class, mock(EmailManager.class));
        registerMock(DocumentAttachmentManager.class, documentAttachmentManager);
        registerMock(FormsManager.class, mock(FormsManager.class));
        registerMock(SecurityInfoManager.class, securityInfoManager);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(10001))).thenReturn(true);
        registerMock(PdfPreviewCapabilityService.class, mock(PdfPreviewCapabilityService.class));
        when(securityInfoManager.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(allowed);

        Demographic patient = new Demographic();
        patient.setDemographicNo(10001);
        emailLog = mock(EmailLog.class);
        when(emailLog.getEmailAttachments())
                .thenReturn(List.of(new EmailAttachment("FAKE-letter.pdf", null, DocumentType.EFORM, 7)));
        when(emailLog.getDemographic()).thenReturn(patient);
        when(emailLog.getChartDisplayOption()).thenReturn(ChartDisplayOption.WITH_FULL_NOTE);
        when(emailComposeManager.prepareEmailForResend(any(), eq(5))).thenReturn(emailLog);
        when(emailComposeManager.currentAttachments(any()))
                .thenAnswer(call -> new ArrayList<>(call.<EmailLog>getArgument(0).getEmailAttachments()));
        when(emailComposeManager.getEmailConsentStatus(any(), anyInt())).thenReturn(new String[]{"Consent", "Yes"});
        when(emailComposeManager.getRecipients(any(), anyInt())).thenReturn(new List<?>[]{List.of(), List.of()});
        when(emailComposeManager.getAllSenderAccounts()).thenReturn(List.of());

        response = new MockHttpServletResponse();
        request = new MockHttpServletRequest("POST", "/admin/ManageEmails");
        request.setSession(new MockHttpSession());
        request.addParameter("logId", "5");
        request.addHeader("Accept-Language", "fr-CA,fr;q=0.9");
    }

    /** Runs the resend, returning its result and the action's log lines (and whether any had an exception). */
    private String resend(List<String> log, boolean[] anyThrowableLogged) {
        try (LogCapture capture = LogCapture.forLogger(ManageEmailsController.class);
             var _ = CloseableThreadContext.put(RequestNumber.KEY, REFERENCE)) {
            try {
                return newController(ManageEmailsController.class).resendEmail(request, response);
            } finally {
                log.addAll(capture.messages());
                anyThrowableLogged[0] = capture.events().stream().map(LogEvent::getThrown).anyMatch(thrown -> thrown != null);
            }
        }
    }

    @Test
    @DisplayName("should resend a PDF document from its application temp copy, not from the stored file")
    void shouldAttachApplicationTempCopy_whenResendingPdfDocument() throws Exception {
        prepareResend(true);
        EmailAttachment document = new EmailAttachment("FAKE-scan.pdf", null, DocumentType.DOC, 9);
        when(emailLog.getEmailAttachments()).thenReturn(List.of(document));
        Path stored = Path.of("/FAKE-documents/FAKE-scan.pdf");
        Path copy = Path.of("/FAKE-temp/carlos-temp/FAKE-scan.pdf");
        when(documentAttachmentManager.renderDocument(any(), eq(DocumentType.DOC), eq(9))).thenReturn(stored);
        when(emailComposeManager.applicationTempFile(stored)).thenReturn(copy);

        String result = resend(new ArrayList<>(), new boolean[1]);

        assertThat(result).isEqualTo("compose");
        assertThat(request.getAttribute("isEmailError")).isNull();
        assertThat(document.getFilePath()).as("the preview and the send read the temp copy").isEqualTo(copy.toString());
    }

    @Test
    @DisplayName("should propose a new password when the logged email told how to work out the old one")
    void shouldProposeANewPassword_whenTheOldClueGivesItAway() throws Exception {
        prepareResend(true);
        when(emailLog.getEmailAttachments()).thenReturn(List.of());
        when(emailLog.getIsEncrypted()).thenReturn(true);
        when(emailLog.getPassword()).thenReturn("198003041234567890");
        when(emailLog.getPasswordClue()).thenReturn("To protect your privacy, the PDF attachments in this email have "
                + "been encrypted with a 18 digit password - your date of birth in the format YYYYMMDD followed by "
                + "the 10 digits of your health insurance number.");

        assertThat(resend(new ArrayList<>(), new boolean[1])).isEqualTo("compose");

        assertThat(request.getAttribute("emailPDFPassword")).isNotEqualTo("198003041234567890");
        assertThat((String) request.getAttribute("emailPDFPasswordClue")).isNotBlank().doesNotContain("birth", "18", "YYYYMMDD");
    }

    @Test
    @DisplayName("should keep the password and clue staff chose when a sent email is opened again")
    void shouldKeepThePassword_whenStaffChoseIt() throws Exception {
        prepareResend(true);
        when(emailLog.getEmailAttachments()).thenReturn(List.of());
        when(emailLog.getPassword()).thenReturn("FAKE-own password");
        when(emailLog.getPasswordClue()).thenReturn("FAKE-own clue");

        assertThat(resend(new ArrayList<>(), new boolean[1])).isEqualTo("compose");

        assertThat(request.getAttribute("emailPDFPassword")).isEqualTo("FAKE-own password");
        assertThat(request.getAttribute("emailPDFPasswordClue")).isEqualTo("FAKE-own clue");
    }

    private void assertGenericMessageAndQuietLog(String result, List<String> log, boolean anyThrowableLogged,
            Class<?> causeType) {
        String message = (String) request.getAttribute("emailErrorMessage");
        assertThat(result).isEqualTo("compose");
        assertThat(request.getAttribute("isEmailError")).isEqualTo(true);
        // In the reader's language (French here), ending with the reference.
        assertThat(message).startsWith("Ce courriel d\u00e9j\u00e0 envoy\u00e9 ne peut pas \u00eatre rouvert")
                .doesNotContain("FAKE").endsWith(": " + REFERENCE);
        assertThat(log).noneSatisfy(line -> assertThat(line).contains("FAKE"));
        assertThat(log).anySatisfy(line -> assertThat(line)
                .contains("causeType=" + causeType.getName())
                .contains("reference=" + REFERENCE));
        assertThat(anyThrowableLogged).as("no exception attached to the log line").isFalse();
    }

    @Test
    @DisplayName("should show a generic message and log only the failure's type and reference when attachments fail")
    void shouldShowGenericMessageAndLogNoDetail_whenResendAttachmentsCannotBePrepared() throws Exception {
        prepareResend(true);
        // Stands for an error whose text names a file and repeats document content.
        when(documentAttachmentManager.renderDocument(any(), eq(DocumentType.EFORM), eq(7)))
                .thenThrow(new PDFGenerationException("FAKE-Smith /var/FAKE-path/report.pdf"));
        List<String> log = new ArrayList<>();
        boolean[] anyThrowableLogged = new boolean[1];

        String result = resend(log, anyThrowableLogged);

        assertGenericMessageAndQuietLog(result, log, anyThrowableLogged[0], PDFGenerationException.class);
    }

    @Test
    @DisplayName("should show the same generic message when preparing the attachments fails unexpectedly")
    void shouldShowGenericMessageAndLogNoDetail_whenResendFailsUnexpectedly() throws Exception {
        prepareResend(true);
        when(documentAttachmentManager.renderDocument(any(), eq(DocumentType.EFORM), eq(7)))
                .thenThrow(new IllegalStateException("FAKE-Smith /var/FAKE-path/report.pdf"));
        List<String> log = new ArrayList<>();
        boolean[] anyThrowableLogged = new boolean[1];

        String result = resend(log, anyThrowableLogged);

        assertGenericMessageAndQuietLog(result, log, anyThrowableLogged[0], IllegalStateException.class);
    }

    @Test
    @DisplayName("should answer not found without opening a compose when no email has that id")
    void shouldAnswerNotFound_whenNoEmailHasThatId() throws Exception {
        prepareResend(true);
        when(emailComposeManager.prepareEmailForResend(any(), eq(5))).thenReturn(null);

        String result = resend(new ArrayList<>(), new boolean[1]);

        assertThat(result).isNull();
        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getContentAsString()).contains("Email log not found").doesNotContain("Invalid email log id");
        assertThat(request.getAttribute("emailErrorMessage")).isNull();
        assertThat(request.getAttribute("demographicId")).isNull();
    }

    @Test
    @DisplayName("should report an invalid resend ID without looking up an email log")
    void shouldAnswerInvalidId_whenResendIdIsMalformed() throws Exception {
        prepareResend(true);
        request.setParameter("logId", "invalid");

        String result = resend(new ArrayList<>(), new boolean[1]);

        assertThat(result).isNull();
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).contains("Invalid email log id");
        verify(emailComposeManager, never()).prepareEmailForResend(any(), anyInt());
    }

    @Test
    @DisplayName("should refuse, not show the attachment message, when the user may not read emails")
    void shouldRefuse_whenEmailReadPrivilegeMissing() {
        prepareResend(false);
        request.setParameter("method", "resendEmail");
        ManageEmailsController controller = newController(ManageEmailsController.class);
        assertThatThrownBy(() -> PageRequests.answer(controller, "execute", securityInfoManager, request, response))
                .isInstanceOf(SecurityException.class);
        assertThat(request.getAttribute("emailErrorMessage")).isNull();
    }

    @Test
    void shouldRefuseResend_whenRequestIsGet() {
        prepareResend(true);
        request.setMethod("GET");
        resend(new ArrayList<>(), new boolean[1]);
        assertThat(response.getStatus()).isEqualTo(405);
        verify(emailComposeManager, never()).prepareEmailForResend(any(), anyInt());
    }

    @Test
    void shouldDenyResend_whenPatientIsLocked() {
        prepareResend(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(10001))).thenReturn(false);
        assertThatThrownBy(() -> resend(new ArrayList<>(), new boolean[1])).isInstanceOf(SecurityException.class);
        org.mockito.Mockito.verifyNoInteractions(documentAttachmentManager);
    }

    @Test
    void shouldDenyResend_whenOnlyEmailPrivilegesGranted() {
        prepareResend(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_admin.email"), anyString(), nullable(String.class))).thenReturn(false);
        assertThatThrownBy(() -> resend(new ArrayList<>(), new boolean[1])).isInstanceOf(SecurityException.class);
        verify(emailComposeManager, never()).prepareEmailForResend(any(), anyInt());
    }

    /** Follows the link "View" of an email note in the chart, as a user without the administration of emails. */
    private String openFromTheChart(boolean mayWriteEmail) throws Exception {
        java.util.regex.Matcher link = java.util.regex.Pattern.compile("(/email/\\w+)\\?logId=")
                .matcher(java.nio.file.Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/casemgmt/ChartNotesAjax.jsp")));
        assertThat(link.find()).as("the chart links to the sent email").isTrue();
        when(securityInfoManager.hasPrivilege(any(), eq("_admin.email"), anyString(), nullable(String.class))).thenReturn(false);
        when(securityInfoManager.hasPrivilege(any(), eq("_email"), eq("w"), nullable(String.class))).thenReturn(mayWriteEmail);
        try (PageServletFixture pages = PageServletFixture.withRegisteredMocks(ManageEmailsController.class)) {
            request = pages.signedIn("GET", link.group(1));
            request.setParameter("logId", "5");
            sessionBefore = java.util.Collections.list(request.getSession().getAttributeNames());
            response = pages.send(request);
            return response.getForwardedUrl();
        }
    }

    @Test
    @DisplayName("should open a sent email from the chart to send it again with the right to write email")
    void shouldOfferToSendAgain_fromTheChart() throws Exception {
        prepareResend(true);
        when(documentAttachmentManager.renderDocument(any(), eq(DocumentType.EFORM), eq(7)))
                .thenReturn(Path.of("/FAKE-temp/carlos-temp/FAKE-letter.pdf"));
        when(emailLog.getEncryptedMessage()).thenReturn("FAKE-encrypted message");
        when(emailLog.getPassword()).thenReturn("FAKE-own password");

        assertThat(openFromTheChart(true)).isEqualTo(COMPOSE);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(request.getAttribute("emailViewOnly")).isEqualTo(false);
        assertThat(request.getAttribute("emailAttachmentsLeftOut")).isEqualTo(false);
        assertThat((List<?>) request.getAttribute("emailAttachmentList")).hasSize(1);
        assertThat(request.getAttribute("emailAttachmentKey")).isNotNull();
        assertThat(request.getAttribute("encryptedMessageEmail")).isEqualTo("FAKE-encrypted message");
        assertThat(request.getAttribute("emailPDFPassword")).isEqualTo("FAKE-own password");
    }

    @Test
    @DisplayName("should only show a sent email from the chart, without a key to send it, with the right to read email")
    void shouldOnlyShowTheSentEmail_withoutTheRightToWriteEmail() throws Exception {
        prepareResend(true);
        Path pdf = Path.of("/FAKE-temp/carlos-temp/FAKE-letter.pdf");
        when(documentAttachmentManager.renderDocument(any(), eq(DocumentType.EFORM), eq(7))).thenReturn(pdf);
        when(emailLog.getSubject()).thenReturn("FAKE-subject");
        when(emailLog.getEncryptedMessage()).thenReturn("FAKE-encrypted message");
        when(emailLog.getPassword()).thenReturn("FAKE-own password");
        when(emailLog.getPasswordClue()).thenReturn("FAKE-own clue");

        assertThat(openFromTheChart(false)).isEqualTo(COMPOSE);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(request.getAttribute("emailViewOnly")).isEqualTo(true);
        assertThat(request.getAttribute("subjectEmail")).isEqualTo("FAKE-subject");
        assertThat(java.util.Collections.list(request.getAttributeNames())).as("the encrypted message and the password")
                .noneMatch(name -> List.of("FAKE-encrypted message", "FAKE-own password").contains(request.getAttribute(name)));
        assertThat(request.getAttribute("emailPDFPasswordClue")).isEqualTo("FAKE-own clue");
        assertThat((List<?>) request.getAttribute("emailAttachmentList")).hasSize(1);
        assertThat(request.getAttribute("emailAttachmentKey")).isNull();
        assertThat(java.util.Collections.list(request.getSession().getAttributeNames()))
                .containsExactlyInAnyOrderElementsOf(sessionBefore);
    }

    @Test
    void shouldNotShowTheClue_whenItGivesAwayThePasswordOfAViewedEmail() throws Exception {
        prepareResend(true);
        when(emailLog.getEmailAttachments()).thenReturn(List.of());
        when(emailLog.getPassword()).thenReturn("198003041234567890");
        when(emailLog.getPasswordClue())
                .thenReturn("FAKE clue: your date of birth in the format YYYYMMDD followed by your health number");

        assertThat(openFromTheChart(false)).isEqualTo(COMPOSE);

        assertThat(request.getAttribute("emailPDFPassword")).isNull();
        assertThat(request.getAttribute("emailPDFPasswordClue")).isNull();
        assertThat(request.getAttribute("emailPasswordProposed")).isEqualTo(false);
    }

    @Test
    @DisplayName("should open the sent email with the attachments that the patient still has, and say that one is missing")
    void shouldLeaveOutTheAttachment_whenItIsNoLongerThePatients() throws Exception {
        prepareResend(true);
        EmailAttachment kept = new EmailAttachment("FAKE-kept.pdf", null, DocumentType.EFORM, 7);
        when(emailLog.getEmailAttachments())
                .thenReturn(List.of(new EmailAttachment("FAKE-gone.pdf", null, DocumentType.DOC, 8), kept));
        when(emailComposeManager.currentAttachments(emailLog)).thenReturn(List.of(kept));
        when(documentAttachmentManager.renderDocument(any(), eq(DocumentType.EFORM), eq(7)))
                .thenReturn(Path.of("/FAKE-temp/carlos-temp/FAKE-kept.pdf"));

        assertThat(openFromTheChart(true)).isEqualTo(COMPOSE);

        assertThat(request.getAttribute("emailAttachmentsLeftOut")).isEqualTo(true);
        assertThat((List<?>) request.getAttribute("emailAttachmentList")).singleElement()
                .extracting("fileName").isEqualTo("FAKE-kept.pdf");
        verify(documentAttachmentManager, never()).renderDocument(any(), eq(DocumentType.DOC), anyInt());
    }

    @Test
    void shouldRefuseTheChartLink_withoutTheRightToReadEmail() throws Exception {
        prepareResend(false);

        openFromTheChart(true);

        assertThat(response.getStatus()).isEqualTo(403);
        verify(emailComposeManager, never()).prepareEmailForResend(any(), anyInt());
    }

    /** The shipped role admin may read and write email, but has no {@code _demographic}: the page names the patient. */
    @Test
    void shouldRefuseTheChartLink_withoutTheRightToReadDemographics() throws Exception {
        prepareResend(true);
        when(emailLog.getEmailAttachments()).thenReturn(List.of());
        when(securityInfoManager.hasPrivilege(any(), eq("_demographic"), anyString(), nullable(String.class))).thenReturn(false);
        DemographicManagerImpl patients = new DemographicManagerImpl();
        ReflectionTestUtils.setField(patients, "securityInfoManager", securityInfoManager);
        registerMock(DemographicManager.class, patients);

        openFromTheChart(true);

        assertThat(response.getStatus()).isEqualTo(403);
        verify(securityInfoManager, atLeastOnce()).hasPrivilege(any(), eq("_demographic"), eq("r"), eq(10001));
    }

    @Test
    void shouldRefuseTheChartLink_whenThePatientIsLocked() throws Exception {
        prepareResend(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(10001))).thenReturn(false);

        openFromTheChart(true);

        assertThat(response.getStatus()).isEqualTo(403);
        org.mockito.Mockito.verifyNoInteractions(documentAttachmentManager);
    }
}
