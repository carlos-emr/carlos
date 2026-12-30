/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.email.action;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.model.EmailAttachment;
import io.github.carlos_emr.carlos.commn.model.EmailLog;
import io.github.carlos_emr.carlos.email.core.EmailData;
import io.github.carlos_emr.carlos.email.core.EmailAttachmentStaging;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.AttachmentOwnershipService;
import io.github.carlos_emr.carlos.email.core.EmailFieldLengthException;
import io.github.carlos_emr.carlos.email.core.EmailFieldLengthValidator;
import io.github.carlos_emr.carlos.commn.model.EmailConfig;
import io.github.carlos_emr.carlos.commn.model.EmailLog.TransactionType;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.EformDataManager;
import io.github.carlos_emr.carlos.managers.EmailComposeManager;
import io.github.carlos_emr.carlos.managers.EmailManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import org.mockito.ArgumentMatchers;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static io.github.carlos_emr.carlos.test.support.ControllerFactory.registered;

/**
 * Unit tests for {@link EmailSendController} redirect safety and over-length field rejection.
 *
 * @since 2026-05-20
 */
@Tag("unit")
@Tag("fast")
@Tag("email")
@DisplayName("EmailSendController")
class EmailSendControllerUnitTest extends CarlosUnitTestBase {

    private EmailManager emailManager;
    private EformDataManager eformDataManager;
    private EmailComposeManager emailComposeManager;
    private DemographicManager demographicManager;
    private AttachmentOwnershipService ownership;

    @BeforeEach
    void setUp() {
        emailManager = mock(EmailManager.class);
        eformDataManager = mock(EformDataManager.class);
        emailComposeManager = mock(EmailComposeManager.class);
        demographicManager = mock(DemographicManager.class);
        ownership = mock(AttachmentOwnershipService.class);
        registerMock(AttachmentOwnershipService.class, ownership);
        when(ownership.allBelongToDemographic(any(), any())).thenReturn(true);
        var policy = createAndRegisterMock(SecurityInfoManager.class);
        when(policy.hasPrivilege(any(), eq("_eform"), eq(SecurityInfoManager.DELETE), (String) any())).thenReturn(true);
        when(policy.isAllowedAccessToPatientRecord(any(), eq(7))).thenReturn(true);
        when(emailComposeManager.getRecipients(any(), eq(7))).thenReturn(
                new List<?>[]{List.of("a@example.com", "b@example.com"), List.of()});
        registerMock(EmailManager.class, emailManager);
        registerMock(EformDataManager.class, eformDataManager);
        registerMock(EmailComposeManager.class, emailComposeManager);
        registerMock(DemographicManager.class, demographicManager);
        when(emailComposeManager.getEmailConsentStatus(any(), any())).thenReturn(new String[]{"", "Unknown"});
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"DIRECT", "CONSULTATION", "TICKLER", "FAKE"})
    void shouldShowTheClosePage_whenCancelHasNoEForm(String type) throws Exception {
        MockHttpServletResponse response = cancelThroughServlet(type, "FAKE".equals(type) ? "501" : "");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/email/emailCancelled.jsp");
        assertThat(response.getRedirectedUrl()).isNull();
    }

    @Test
    void shouldOnlyRedirect_whenCancellingAnEFormEmail() throws Exception {
        MockHttpServletResponse response = cancelThroughServlet("EFORM", "501");

        assertThat(response.getStatus()).isEqualTo(302);
        assertThat(response.getRedirectedUrl())
                .isEqualTo("/carlos/eform/efmshowform_data?fdid=501&parentAjaxId=eforms");
        assertThat(response.getForwardedUrl()).isNull();
        assertThat(response.getIncludedUrls()).isEmpty();
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    private MockHttpServletResponse cancelThroughServlet(String type, String fdid) throws Exception {
        var policy = registered(SecurityInfoManager.class);
        when(policy.hasPrivilege(any(), eq("_email"), eq(SecurityInfoManager.WRITE), ArgumentMatchers.<String>isNull()))
                .thenReturn(true);
        try (PageServletFixture pages = PageServletFixture.withRegisteredMocks(EmailSendController.class)) {
            MockHttpServletRequest request = pages.signedIn("POST", "/email/emailSendAction");
            var session = request.getSession();
            var other = EmailAttachmentStaging.stage(session, 8, List.of());
            var file = new EmailAttachment("FAKE.pdf", "/tmp/FAKE.pdf", DocumentType.EFORM, 501, 1L);
            var staged = EmailAttachmentStaging.stage(session, 7, List.of(file),
                    "EFORM".equals(type) ? 501 : null, false);
            request.setParameter("method", "cancel");
            request.setParameter("demographicId", "7");
            if (type != null) request.setParameter("transactionType", type);
            request.setParameter("fdid", fdid);
            request.setParameter(EmailAttachmentStaging.KEY_PARAMETER, staged.key());

            MockHttpServletResponse response = pages.send(request);

            assertThat(EmailAttachmentStaging.take(session, staged.key())).isNull();
            assertThat(EmailAttachmentStaging.take(session, other.key())).isSameAs(other.prepared());
            verify(emailComposeManager).discardPreparedAttachments(staged.prepared().attachments());
            verifyNoInteractions(emailManager, eformDataManager);
            return response;
        }
    }

    @Test
    @DisplayName("should encode fdid when cancel redirects to eForm")
    void shouldEncodeFdid_whenCancelRedirectsToEForm() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setContextPath("/carlos");
        request.setParameter("transactionType", "EFORM");
        request.setParameter("fdid", "123&parentAjaxId=evil#fragment%25 +/");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), new LoggedInInfo());

        MockHttpServletResponse response = new MockHttpServletResponse();
        EmailSendController action = newController(EmailSendController.class);

        String result = action.cancel(request, response);

        assertThat(result).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(302);
        assertThat(response.getForwardedUrl()).isNull();
        assertThat(response.getIncludedUrls()).isEmpty();
        assertThat(response.getContentAsByteArray()).isEmpty();
        verifyNoInteractions(emailManager, eformDataManager);
        assertThat(response.getRedirectedUrl()).isEqualTo(
                "/carlos/eform/efmshowform_data?fdid="
                        + "123%26parentAjaxId%3Devil%23fragment%2525%20%2B%2F&parentAjaxId=eforms");
    }

    private EmailSendController overLengthAction(MockHttpServletRequest request) {
        if (request.getParameter("demographicId") == null) {
            request.setParameter("demographicId", "7");
        }
        if (request.getParameter("receiverEmailAddress") == null) {
            request.setParameter("receiverEmailAddress", "a@example.com");
        }
        if (request.getParameter(EmailAttachmentStaging.KEY_PARAMETER) == null) {
            request.setParameter(EmailAttachmentStaging.KEY_PARAMETER,
                    EmailAttachmentStaging.stage(request.getSession(), 7, List.of(),
                            "42".equals(request.getParameter("fdid")) ? 42 : null,
                            "true".equals(request.getParameter("deleteEFormAfterEmail"))).key());
        }
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), new LoggedInInfo());
        List<EmailFieldLengthValidator.Violation> violations = EmailFieldLengthValidator.validate(overLengthSubject());
        when(emailManager.sendEmail(any(), any())).thenThrow(new EmailFieldLengthException(violations));
        EmailSendController action = newController(EmailSendController.class);
        return action;
    }

    private static EmailData overLengthSubject() {
        EmailData data = new EmailData();
        data.setSubject("s".repeat(EmailFieldLengthValidator.MAX_SUBJECT_CHARS + 1));
        return data;
    }

    @Test
    @DisplayName("should show length errors and keep the eForm when a field is too long")
    void shouldRejectWithoutDeletingEForm_whenFieldTooLong() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("transactionType", "EFORM");
        request.setParameter("fdid", "42");
        request.setParameter("deleteEFormAfterEmail", "true");
        request.setParameter("openEFormAfterEmail", "true");
        EmailSendController action = overLengthAction(request);

        String result = action.sendEFormEmail(request);

        assertThat(result).isEqualTo("success");
        // Unset, so the page renders the editable form rather than the sent/failed result panel.
        assertThat(request.getAttribute("isEmailSuccessful")).isNull();
        assertThat(request.getAttribute("fdid")).isEqualTo("42");
        assertThat(request.getAttribute("deleteEFormAfterEmail")).isEqualTo(true);
        assertThat(request.getAttribute("openEFormAfterEmail")).isEqualTo(true);
        assertThat((List<?>) request.getAttribute("emailLengthViolations"))
                .extracting("messageKey")
                .containsExactly("email.compose.msg.subjectTooLong");
        verifyNoInteractions(eformDataManager);
    }

    @Test
    @DisplayName("should show length errors for a direct email when a field is too long")
    void shouldRejectDirectEmail_whenFieldTooLong() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("transactionType", "DIRECT");
        EmailSendController action = overLengthAction(request);

        String result = action.sendDirectEmail(request);

        assertThat(result).isEqualTo("success");
        assertThat(request.getAttribute("isEmailSuccessful")).isNull();
        assertThat(request.getAttribute("emailLengthViolations")).isNotNull();
        assertThat(request.getAttribute("emailLog")).isNull();
        assertThat(request.getAttribute("transactionType")).isEqualTo(TransactionType.DIRECT);
    }

    @Test
    @DisplayName("should restage this window's PDFs and send them once after correcting an over-length field")
    void shouldSendRetainedAttachments_whenRejectedEmailIsCorrected() {
        assertCorrectedRetry(List.of(new EmailAttachment("FAKE.pdf", "/tmp/FAKE.pdf", DocumentType.EFORM, 42, 10L)));
    }

    @Test
    @DisplayName("should allow a corrected retry even when the email has no attachments")
    void shouldAllowCorrectedRetry_whenEmailHasNoAttachments() {
        assertCorrectedRetry(List.of());
    }

    private void assertCorrectedRetry(List<EmailAttachment> attachments) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("transactionType", "EFORM");
        request.setParameter("fdid", "42");
        request.setParameter("demographicId", "7");
        String originalKey = EmailAttachmentStaging.stage(request.getSession(), 7, attachments).key();
        request.setParameter(EmailAttachmentStaging.KEY_PARAMETER, originalKey);
        String otherWindow = EmailAttachmentStaging.stage(request.getSession(), 8,
                List.of(new EmailAttachment("OTHER.pdf", "/tmp/OTHER.pdf", DocumentType.EFORM, 99, 10L))).key();
        EmailSendController action = overLengthAction(request);

        assertThat(action.sendEFormEmail(request)).isEqualTo("success");

        String retryKey = (String) request.getAttribute(EmailAttachmentStaging.KEY_ATTRIBUTE);
        assertThat(EmailAttachmentStaging.isKey(retryKey)).isTrue();
        assertThat(retryKey).isNotEqualTo(originalKey);
        assertThat(EmailAttachmentStaging.take(request.getSession(), originalKey)).isNull();
        assertThat((List<?>) request.getAttribute("emailAttachmentList")).hasSize(attachments.size());
        verifyNoInteractions(eformDataManager);

        EmailLog sent = new EmailLog();
        sent.setStatus(EmailLog.EmailStatus.SUCCESS);
        org.mockito.Mockito.doReturn(sent).when(emailManager).sendEmail(any(), any());
        MockHttpServletRequest retry = new MockHttpServletRequest("POST", "/email/emailSendAction");
        retry.setSession((org.springframework.mock.web.MockHttpSession) request.getSession());
        retry.setParameter("transactionType", "EFORM");
        retry.setParameter("demographicId", "7");
        retry.setParameter("subjectEmail", "Corrected subject");
        retry.setParameter("receiverEmailAddress", "a@example.com");
        retry.setParameter(EmailAttachmentStaging.KEY_PARAMETER, retryKey);
        assertThat(action.sendEFormEmail(retry)).isEqualTo("success");
        assertThat(retry.getAttribute("isEmailSuccessful")).isEqualTo(true);
        ArgumentCaptor<EmailData> emails = ArgumentCaptor.forClass(EmailData.class);
        verify(emailManager, org.mockito.Mockito.times(2)).sendEmail(any(), emails.capture());
        assertThat(emails.getAllValues().get(1).getAttachments()).extracting(EmailAttachment::getDocumentId)
                .containsExactlyElementsOf(attachments.stream().map(EmailAttachment::getDocumentId).toList());
        assertThat(EmailAttachmentStaging.take(retry.getSession(), retryKey)).isNull();
        assertThat(EmailAttachmentStaging.take(retry.getSession(), otherWindow).attachments())
                .extracting(EmailAttachment::getDocumentId).containsExactly(99);
    }

    @Test
    @DisplayName("should hand every entered field back to the compose page when a field is too long")
    @SuppressWarnings("unchecked")
    void shouldRestoreComposeFields_whenFieldTooLong() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("transactionType", "EFORM");
        request.setParameter("demographicId", "7");
        request.setParameter("fdid", "42");
        request.setParameter("fid", "3");
        request.setParameter("senderConfigId", "5");
        request.setParameter("receiverEmailAddress", "a@example.com", "b@example.com");
        request.setParameter("subjectEmail", "Subject");
        request.setParameter("bodyEmail", "Body");
        request.setParameter("encryptedMessage", "Secret");
        request.setParameter("emailPDFPassword", "pass12345");
        request.setParameter("emailPDFPasswordClue", "Clue");
        request.setParameter("internalComment", "Note");
        request.setParameter("patientChartOption", "doNotAddAsNote");
        request.setParameter("additionalURLParams", "a=b");
        List<EmailConfig> senders = List.of(new EmailConfig());
        when(emailComposeManager.getAllSenderAccounts()).thenReturn(senders);
        when(demographicManager.getDemographicFormattedName(any(), eq(7))).thenReturn("FAKE, Patient");
        when(emailComposeManager.getEmailConsentStatus(any(), eq(7))).thenReturn(new String[]{"Email", "Explicit Opt-In"});
        EmailSendController action = overLengthAction(request);

        action.sendEFormEmail(request);

        assertThat(request.getAttribute("transactionType")).isEqualTo(TransactionType.EFORM);
        assertThat(request.getAttribute("demographicId")).isEqualTo("7");
        assertThat(request.getAttribute("fid")).isEqualTo("3");
        assertThat(request.getAttribute("senderAccounts")).isSameAs(senders);
        assertThat(request.getAttribute("senderConfigId")).isEqualTo("5");
        assertThat((List<Object>) request.getAttribute("receiverEmailList")).containsExactly("a@example.com", "b@example.com");
        assertThat((List<?>) request.getAttribute("invalidReceiverEmailList")).isEmpty();
        assertThat(request.getAttribute("receiverName")).isEqualTo("FAKE, Patient");
        assertThat(request.getAttribute("emailConsentName")).isEqualTo("Email");
        assertThat(request.getAttribute("emailConsentStatus")).isEqualTo("Explicit Opt-In");
        assertThat(request.getAttribute("subjectEmail")).isEqualTo("Subject");
        assertThat(request.getAttribute("bodyEmail")).isEqualTo("Body");
        assertThat(request.getAttribute("encryptedMessageEmail")).isEqualTo("Secret");
        assertThat(request.getAttribute("emailPDFPassword")).isEqualTo("pass12345");
        assertThat(request.getAttribute("emailPDFPasswordClue")).isEqualTo("Clue");
        assertThat(request.getAttribute("internalComment")).isEqualTo("Note");
        assertThat(request.getAttribute("emailPatientChartOption")).isEqualTo("doNotAddAsNote");
        assertThat(request.getAttribute("emailAdditionalParams")).isEqualTo("a=b");
        assertThat(request.getAttribute("isEmailAutoSend")).isEqualTo(false);
    }

    @Test
    @DisplayName("should refuse an overlong or malformed demographicId with 400 before parsing it")
    void shouldRejectWithBadRequest_whenDemographicIdOverflows() throws Exception {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        when(securityInfoManager.hasPrivilege(any(), eq("_email"), eq("w"), ArgumentMatchers.<String>isNull())).thenReturn(true);
        for (String demographicId : new String[]{"9999999999", "2147483648", "12345678901234567890", "7x", "-7"}) {
            MockHttpServletRequest request = new MockHttpServletRequest();
            request.setMethod("POST");
            request.setParameter("transactionType", "DIRECT");
            request.setParameter("method", "sendDirectEmail");
            request.setParameter("demographicId", demographicId);
            LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), new LoggedInInfo());
            MockHttpServletResponse response = new MockHttpServletResponse();
            EmailSendController action = new EmailSendController(securityInfoManager, emailManager, eformDataManager,
                    emailComposeManager, demographicManager, ownership);

            String result = action.execute(request, response);

            assertThat(result).as(demographicId).isEqualTo(EmailSendController.NONE);
            assertThat(response.getStatus()).as(demographicId).isEqualTo(400);
        }
        verifyNoInteractions(emailManager);
        verifyNoInteractions(demographicManager);
    }

    @Test
    @DisplayName("should refuse GET and HEAD with 405 and Allow: POST before any send or lookup")
    void shouldRejectWithMethodNotAllowed_whenRequestIsNotPost() throws Exception {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        when(securityInfoManager.hasPrivilege(any(), eq("_email"), eq("w"), ArgumentMatchers.<String>isNull())).thenReturn(true);
        for (String httpMethod : new String[]{"GET", "HEAD"}) {
            for (String dispatch : new String[]{"sendDirectEmail", "cancel", null}) {
                MockHttpServletRequest request = new MockHttpServletRequest();
                request.setMethod(httpMethod);
                request.setParameter("transactionType", "DIRECT");
                request.setParameter("demographicId", "7");
                if (dispatch != null) {
                    request.setParameter("method", dispatch);
                }
                LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), new LoggedInInfo());
                MockHttpServletResponse response = new MockHttpServletResponse();
                EmailSendController action = new EmailSendController(securityInfoManager, emailManager, eformDataManager,
                        emailComposeManager, demographicManager, ownership);

                DeclaredMethods.refuse(action, "execute", request, response);

                String label = httpMethod + " method=" + dispatch;
                assertThat(response.getStatus()).as(label).isEqualTo(405);
                assertThat(response.getHeader("Allow")).as(label).isEqualTo("POST");
                assertThat(response.getRedirectedUrl()).as(label).isNull();
            }
        }
        verifyNoInteractions(emailManager);
        verifyNoInteractions(eformDataManager);
        verifyNoInteractions(demographicManager);
    }

    @Test
    @DisplayName("should dispatch the send when the request is a POST")
    void shouldDispatchSend_whenRequestIsPost() throws Exception {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        when(securityInfoManager.hasPrivilege(any(), eq("_email"), eq("w"), ArgumentMatchers.<String>isNull())).thenReturn(true);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("POST");
        request.setParameter("transactionType", "DIRECT");
        request.setParameter("method", "sendDirectEmail");
        request.setParameter("receiverEmailAddress", "a@example.com");
        request.setParameter("demographicId", "7");
        request.setParameter(EmailAttachmentStaging.KEY_PARAMETER,
                EmailAttachmentStaging.stage(request.getSession(), 7, List.of()).key());
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), new LoggedInInfo());
        EmailLog log = new EmailLog();
        log.setStatus(EmailLog.EmailStatus.SUCCESS);
        when(emailManager.sendEmail(any(), any())).thenReturn(log);
        MockHttpServletResponse response = new MockHttpServletResponse();
        EmailSendController action = new EmailSendController(securityInfoManager, emailManager, eformDataManager,
                emailComposeManager, demographicManager, ownership);

        String result = action.execute(request, response);

        assertThat(result).isEqualTo(EmailSendController.SUCCESS);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(request.getAttribute("isEmailSuccessful")).isEqualTo(true);
        verify(emailManager).sendEmail(any(), any());
    }

    @Test
    @DisplayName("should treat an overlong or malformed demographicId as no patient when restoring the form")
    void shouldParseDemographicIdOrNull_whenValueOverflowsOrIsMalformed() {
        // The retry form restores the patient from this parse; it must never throw, and a
        // ten-digit value that satisfies the digit pattern still has to fail the int range check.
        assertThat(EmailSendController.parseDemographicId("7")).isEqualTo(7);
        assertThat(EmailSendController.parseDemographicId("2147483647")).isEqualTo(Integer.MAX_VALUE);
        assertThat(EmailSendController.parseDemographicId("2147483648")).isNull();
        assertThat(EmailSendController.parseDemographicId("9999999999")).isNull();
        assertThat(EmailSendController.parseDemographicId("12345678901234567890")).isNull();
        assertThat(EmailSendController.parseDemographicId("7x")).isNull();
        assertThat(EmailSendController.parseDemographicId("-7")).isNull();
        assertThat(EmailSendController.parseDemographicId("")).isNull();
        assertThat(EmailSendController.parseDemographicId(null)).isNull();
        // Absent or blank means a direct email with no patient and is accepted by the routes.
        assertThat(EmailSendController.isValidDemographicId(null)).isTrue();
        assertThat(EmailSendController.isValidDemographicId("")).isTrue();
        assertThat(EmailSendController.isValidDemographicId("9999999999")).isFalse();
    }

    @Test
    @DisplayName("should drop echoed values the page writes unencoded unless they are well formed")
    void shouldNormaliseEchoedValues_whenFieldTooLong() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("transactionType", "EFORM\"><script>");
        request.setParameter("fdid", "42<b>");
        request.setParameter("senderConfigId", "x");
        request.setParameter("openEFormAfterEmail", "true\"><script>");
        request.setParameter("patientChartOption", "bogus");
        EmailSendController action = overLengthAction(request);

        action.sendEFormEmail(request);

        assertThat(request.getAttribute("transactionType")).isNull();
        assertThat(request.getAttribute("fdid")).isNull();
        assertThat(request.getAttribute("senderConfigId")).isNull();
        assertThat(request.getAttribute("openEFormAfterEmail")).isEqualTo(false);
        assertThat(request.getAttribute("emailPatientChartOption")).isNull();
        assertThat(request.getAttribute("receiverName")).isNull();
        verifyNoInteractions(eformDataManager);
    }

    @Test
    @DisplayName("should keep the submitted encryption choices when a field is too long")
    void shouldKeepEncryptionFlags_whenFieldTooLong() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("transactionType", "DIRECT");
        request.setParameter("demographicId", "7");
        request.setParameter("isEmailEncrypted", "true");
        request.setParameter("isEmailAttachmentEncrypted", "true");
        EmailSendController action = overLengthAction(request);

        action.sendDirectEmail(request);

        assertThat(request.getAttribute("isEmailEncrypted")).isEqualTo(true);
        assertThat(request.getAttribute("isEmailAttachmentEncrypted")).isEqualTo(true);
        assertThat(request.getAttribute("emailLengthViolations")).isNotNull();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("should keep telling staff to pass on a proposed password when a field is too long")
    void shouldKeepTheProposedPasswordNote_whenFieldTooLong(boolean proposed) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("transactionType", "DIRECT");
        request.setParameter("demographicId", "7");
        request.setParameter("emailPDFPassword", "FAKE-password");
        if (proposed) {
            request.setParameter("emailPasswordProposed", "true");
        }
        EmailSendController action = overLengthAction(request);

        action.sendDirectEmail(request);

        assertThat(request.getAttribute("emailPDFPassword")).isEqualTo("FAKE-password");
        assertThat(request.getAttribute("emailPasswordProposed")).isEqualTo(proposed);
    }

}
