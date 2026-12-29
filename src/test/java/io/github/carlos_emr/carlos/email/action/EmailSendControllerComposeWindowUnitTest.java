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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.email.action;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import java.util.Collection;
import java.util.List;
import java.util.Map;

import org.mockito.ArgumentCaptor;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.commn.model.EmailAttachment;
import io.github.carlos_emr.carlos.commn.model.EmailLog;
import io.github.carlos_emr.carlos.commn.model.EmailLog.EmailStatus;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.AttachmentOwnershipService;
import io.github.carlos_emr.carlos.email.core.EmailAttachmentStaging;
import io.github.carlos_emr.carlos.email.core.EmailData;
import io.github.carlos_emr.carlos.managers.EformDataManager;
import io.github.carlos_emr.carlos.managers.EmailManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Unit tests for {@link EmailSendController}: redirect safety, and sending only the attachments the
 * window's own compose staged for the email's patient (#4425).
 *
 * @since 2026-05-20
 */
@Tag("unit")
@Tag("fast")
@Tag("email")
@DisplayName("EmailSendController compose windows and staged attachments")
class EmailSendControllerComposeWindowUnitTest extends CarlosUnitTestBase {

    private MockedStatic<CurrentRequest> servletActionContextMock;
    private EmailManager emailManager;
    private io.github.carlos_emr.carlos.managers.EmailComposeManager compose;
    private EformDataManager eformDataManager;
    private AttachmentOwnershipService ownership;
    private final MockHttpSession session = new MockHttpSession();

    @BeforeEach
    void setUp() {
        emailManager = mock(EmailManager.class);
        eformDataManager = mock(EformDataManager.class);
        ownership = mock(AttachmentOwnershipService.class);
        var policy = createAndRegisterMock(SecurityInfoManager.class);
        when(policy.hasPrivilege(any(), eq("_eform"), eq(SecurityInfoManager.DELETE), (String) any())).thenReturn(true);
        when(policy.isAllowedAccessToPatientRecord(any(), eq(10001))).thenReturn(true);
        registerMock(EmailManager.class, emailManager);
        registerMock(EformDataManager.class, eformDataManager);
        registerMock(AttachmentOwnershipService.class, ownership);
        compose = createAndRegisterMock(io.github.carlos_emr.carlos.managers.EmailComposeManager.class);
        when(compose.getRecipients(any(), eq(10001))).thenReturn(new List<?>[]{
                List.of("fake-10001@example.com"), List.of()});
        registerMock(io.github.carlos_emr.carlos.managers.DemographicManager.class,
                mock(io.github.carlos_emr.carlos.managers.DemographicManager.class));
        EmailLog sent = new EmailLog();
        sent.setStatus(EmailStatus.SUCCESS);
        when(emailManager.sendEmail(any(), any())).thenReturn(sent);
        when(ownership.allBelongToDemographic(anyMap(), any())).thenReturn(true);
        // EmailSendController reads request/response from CurrentRequest in field initializers
        // (evaluated at construction), so mock the static to keep `new EmailSendController()` from
        // NPEing before each test assigns action.request/response explicitly.
        servletActionContextMock = mockStatic(CurrentRequest.class);
    }

    @AfterEach
    void tearDown() {
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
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
        action.request = request;
        action.response = response;

        String result = action.cancel();

        assertThat(result).isEqualTo("EFORM");
        assertThat(response.getRedirectedUrl()).isEqualTo(
                "/carlos/eform/efmshowform_data?fdid="
                        + "123%26parentAjaxId%3Devil%23fragment%2525%20%2B%2F&parentAjaxId=eforms");
    }

    private static EmailAttachment attachment(DocumentType type, int id) {
        return new EmailAttachment("FAKE-" + type + "-" + id + ".pdf", "/tmp/FAKE-" + id + ".pdf", type, id, 10L);
    }

    /** The send the compose page posts, from the window holding {@code key}, for {@code patient}. */
    private EmailSendController sendFrom(String key, String patient) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/email/emailSendAction");
        request.setSession(session);
        LoggedInInfo.setLoggedInInfoIntoSession(session, new LoggedInInfo());
        request.setParameter("transactionType", "EFORM");
        request.setParameter("fdid", "20001");
        request.setParameter("deleteEFormAfterEmail", "true");
        request.setParameter("receiverEmailAddress", "fake-" + patient + "@example.com");
        if (patient != null) {
            request.setParameter("demographicId", patient);
        }
        if (key != null) {
            request.setParameter(EmailAttachmentStaging.KEY_PARAMETER, key);
        }
        EmailSendController action = newController(EmailSendController.class, ownership);
        action.request = request;
        action.response = new MockHttpServletResponse();
        return action;
    }

    private EmailData sentEmail() {
        ArgumentCaptor<EmailData> captor = ArgumentCaptor.forClass(EmailData.class);
        verify(emailManager).sendEmail(any(), captor.capture());
        return captor.getValue();
    }

    private void assertRefused(EmailSendController action, String result) {
        assertThat(result).isEqualTo("success");
        assertThat(action.request.getAttribute("isEmailError")).isEqualTo(true);
        assertThat(action.request.getAttribute("emailErrorMessage")).isEqualTo(EmailSendController.ATTACHMENTS_REFUSED_MESSAGE);
        assertThat(action.request.getAttribute("isEmailSuccessful")).isNull();
        verify(emailManager, never()).sendEmail(any(), any());
        verifyNoInteractions(eformDataManager);
    }

    @Test
    void shouldIgnorePostedDeletion_whenThisWindowNeverRequestedIt() {
        var key = EmailAttachmentStaging.stage(session, 10001, List.of(), 501, false).key();
        sendFrom(key, "10001").sendEFormEmail();
        verify(ownership).allBelongToDemographic(Map.of(DocumentType.EFORM, List.of(501)), 10001);
        verify(emailManager).sendEmail(any(), any());
        verifyNoInteractions(eformDataManager);
    }

    @Test
    void shouldKeepSuccessfulStatus_whenRetirementFailsAfterDelivery() {
        org.mockito.Mockito.doThrow(new IllegalStateException()).when(eformDataManager)
                .removeEFormData(any(), eq(501), eq(10001));
        var key = EmailAttachmentStaging.stage(session, 10001, List.of(), 501, true).key();
        var action = sendFrom(key, "10001");
        assertThat(action.sendEFormEmail()).isEqualTo("success");
        assertThat(action.request.getAttribute("isEmailSuccessful")).isEqualTo(true);
        assertThat(action.request.getAttribute("emailErrorMessage").toString()).contains("Do not resend");
        assertThat(EmailAttachmentStaging.take(session, key)).isNull();
        verify(emailManager).sendEmail(any(), any());
    }

    @Test
    void shouldReissueOneUseKey_whenRecipientLookupIsUnavailable() {
        when(compose.getRecipients(any(), eq(10001))).thenThrow(new IllegalStateException());
        when(compose.getEmailConsentStatus(any(), eq(10001))).thenReturn(new String[]{"", ""});
        var key = EmailAttachmentStaging.stage(session, 10001,
                List.of(attachment(DocumentType.EFORM, 501)), 501, true).key();
        var action = sendFrom(key, "10001");
        assertThat(action.sendEFormEmail()).isEqualTo("success");
        assertThat(action.request.getAttribute("recipientCheckUnavailable")).isEqualTo(true);
        String retry = (String) action.request.getAttribute(EmailAttachmentStaging.KEY_ATTRIBUTE);
        assertThat(retry).isNotNull().isNotEqualTo(key);
        assertThat(EmailAttachmentStaging.take(session, key)).isNull();
        assertThat(EmailAttachmentStaging.take(session, retry).formDataId()).isEqualTo(501);
        verify(compose, never()).discardPreparedAttachments(any());
        verify(emailManager, never()).sendEmail(any(), any());
    }

    @Test
    void shouldDiscardFiles_whenFinalPatientAddressCheckFails() {
        when(emailManager.sendEmail(any(), any())).thenThrow(
                new io.github.carlos_emr.carlos.commn.dao.EmailLogDao.RecipientsChangedException());
        for (boolean direct : List.of(false, true)) {
            var key = EmailAttachmentStaging.stage(session, 10001,
                    List.of(attachment(DocumentType.EFORM, 501)), 501, true).key();
            var action = sendFrom(key, "10001");
            assertThat(direct ? action.sendDirectEmail() : action.sendEFormEmail()).isEqualTo("success");
            assertThat(action.request.getAttribute("isEmailError")).isEqualTo(true);
        }
        verify(compose, times(2)).discardPreparedAttachments(any());
        verifyNoInteractions(eformDataManager);
    }

    @ParameterizedTest(name = "direct: {0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("should show the filled form again and keep the eForm when the patient refused email")
    void shouldShowTheFilledFormAgain_whenThePatientRefusedEmail(boolean direct) {
        when(emailManager.sendEmail(any(), any())).thenThrow(
                new io.github.carlos_emr.carlos.email.core.EmailConsentRefusedException());
        when(compose.getEmailConsentStatus(any(), eq(10001))).thenReturn(new String[]{"FAKE consent", "Explicit Opt-Out"});
        var key = EmailAttachmentStaging.stage(session, 10001,
                List.of(attachment(DocumentType.EFORM, 501)), 501, true).key();
        var action = sendFrom(key, "10001");
        var request = (MockHttpServletRequest) action.request;
        request.setParameter("bodyEmail", "FAKE body");

        assertThat(direct ? action.sendDirectEmail() : action.sendEFormEmail()).isEqualTo("success");

        assertThat(request.getAttribute("emailConsentRefused")).isEqualTo(true);
        assertThat(request.getAttribute("emailConsentStatus")).isEqualTo("Explicit Opt-Out");
        assertThat(request.getAttribute("isEmailSuccessful")).as("the form, not the result panel").isNull();
        assertThat(request.getAttribute("bodyEmail")).isEqualTo("FAKE body");
        assertThat(request.getAttribute("isEmailAutoSend")).as("only a person sends again").isEqualTo(false);
        String retry = (String) request.getAttribute(EmailAttachmentStaging.KEY_ATTRIBUTE);
        assertThat(EmailAttachmentStaging.take(session, retry).attachments())
                .extracting(EmailAttachment::getDocumentId).containsExactly(501);
        verify(compose, never()).discardPreparedAttachments(any());
        verifyNoInteractions(eformDataManager);
    }

    @Test
    void shouldRefuseAnyUnlistedRecipient_forBothSendPaths() {
        for (boolean direct : List.of(true, false)) {
            var key = EmailAttachmentStaging.stage(session, 10001, List.of()).key();
            var action = sendFrom(key, "10001");
            var request = (MockHttpServletRequest) action.request;
            request.setParameter("receiverEmailAddress", "fake-10001@example.com", "other@example.com");
            assertRefused(action, direct ? action.sendDirectEmail() : action.sendEFormEmail());
        }
        verify(compose, org.mockito.Mockito.times(2)).discardPreparedAttachments(any());
    }

    @ParameterizedTest(name = "direct: {0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("should show the filled form again, with the same files and encryption, after a failed send")
    void shouldShowTheFilledFormAgain_afterDeliveryFailure(boolean direct) {
        var failed = new EmailLog();
        failed.setStatus(EmailStatus.FAILED);
        when(compose.getEmailConsentStatus(any(), eq(10001))).thenReturn(new String[]{"", ""});
        // An encrypted send points the attachments it was given at their encrypted copies.
        when(emailManager.sendEmail(any(), any())).thenAnswer(call -> {
            call.<EmailData>getArgument(1).getAttachments().forEach(file -> file.setFilePath("/tmp/FAKE-encrypted.pdf"));
            return failed;
        });
        var key = EmailAttachmentStaging.stage(session, 10001,
                List.of(attachment(DocumentType.EFORM, 501)), 501, true).key();
        var action = sendFrom(key, "10001");
        var request = (MockHttpServletRequest) action.request;
        request.setParameter("bodyEmail", "FAKE body");
        request.setParameter("encryptedMessage", "FAKE message");
        request.setParameter("emailPDFPassword", "FAKE-password");
        request.setParameter("isEmailEncrypted", "true");
        request.setParameter("isEmailAttachmentEncrypted", "true");

        assertThat(direct ? action.sendDirectEmail() : action.sendEFormEmail()).isEqualTo("success");

        assertThat(request.getAttribute("isEmailSuccessful")).as("the form, not the result panel").isNull();
        assertThat(request.getAttribute("failedEmailLog")).isSameAs(failed);
        assertThat(request.getAttribute("bodyEmail")).isEqualTo("FAKE body");
        assertThat(request.getAttribute("encryptedMessageEmail")).isEqualTo("FAKE message");
        assertThat(request.getAttribute("emailPDFPassword")).isEqualTo("FAKE-password");
        assertThat(request.getAttribute("isEmailEncrypted")).isEqualTo(true);
        assertThat(request.getAttribute("isEmailAttachmentEncrypted")).isEqualTo(true);
        assertThat(request.getAttribute("isEmailAutoSend")).as("only a person sends again").isEqualTo(false);
        assertThat(EmailAttachmentStaging.take(session, key)).as("the used key").isNull();
        String retry = (String) request.getAttribute(EmailAttachmentStaging.KEY_ATTRIBUTE);
        var staged = EmailAttachmentStaging.take(session, retry);
        assertThat(staged.attachments()).extracting(EmailAttachment::getFilePath).containsExactly("/tmp/FAKE-501.pdf");
        assertThat(staged.formDataId()).isEqualTo(501);
        assertThat(staged.deleteAfterSend()).isTrue();
        verify(compose, never()).discardPreparedAttachments(any());
        verifyNoInteractions(eformDataManager);
    }

    @Test
    @DisplayName("should keep the warning of an unconfirmed email's copy when the form is shown again")
    void shouldKeepTheUnconfirmedWarning_whenTheFormIsShownAgain() {
        var failed = new EmailLog();
        failed.setStatus(EmailStatus.FAILED);
        when(compose.getEmailConsentStatus(any(), eq(10001))).thenReturn(new String[]{"", ""});
        when(emailManager.sendEmail(any(), any())).thenReturn(failed);
        var action = sendFrom(EmailAttachmentStaging.stage(session, 10001, List.of()).key(), "10001");
        ((MockHttpServletRequest) action.request).setParameter("unconfirmedEmailCopy", "true");

        action.sendDirectEmail();

        assertThat(action.request.getAttribute("isUnconfirmedEmailCopy")).isEqualTo(true);
    }

    @ParameterizedTest(name = "direct: {0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("should not offer the form again while the patient may already have the email")
    void shouldNotOfferTheFormAgain_whenDeliveryIsUnconfirmed(boolean direct) {
        var unconfirmed = new EmailLog();
        unconfirmed.setStatus(EmailStatus.UNCONFIRMED);
        when(emailManager.sendEmail(any(), any())).thenReturn(unconfirmed);
        var key = EmailAttachmentStaging.stage(session, 10001,
                List.of(attachment(DocumentType.EFORM, 501)), 501, true).key();
        var action = sendFrom(key, "10001");

        assertThat(direct ? action.sendDirectEmail() : action.sendEFormEmail()).isEqualTo("success");

        assertThat(action.request.getAttribute("isEmailSuccessful")).isEqualTo(false);
        assertThat(action.request.getAttribute("emailLog")).isSameAs(unconfirmed);
        assertThat(action.request.getAttribute(EmailAttachmentStaging.KEY_ATTRIBUTE)).isNull();
        verifyNoInteractions(eformDataManager);
    }

    @Test
    @DisplayName("should send X's own eForm from X's window after Y's window composed")
    void shouldSendOwnWindowsAttachments_whenAnotherPatientsWindowComposedLater() {
        String windowX = EmailAttachmentStaging.stage(session, 10001, List.of(attachment(DocumentType.EFORM, 501)), 501, true).key();
        EmailAttachmentStaging.stage(session, 10002, List.of(attachment(DocumentType.EFORM, 502)));

        String result = sendFrom(windowX, "10001").sendEFormEmail();

        assertThat(result).isEqualTo("success");
        EmailData sent = sentEmail();
        assertThat(sent.getDemographicNo()).isEqualTo(10001);
        assertThat(sent.getAttachments()).extracting(EmailAttachment::getDocumentId).containsExactly(501);
        verify(ownership).allBelongToDemographic(Map.of(DocumentType.EFORM, List.of(501)), 10001);
        verify(eformDataManager).removeEFormData(any(), eq(501), eq(10001));
    }

    @Test
    @DisplayName("should refuse a send without a key, with an unknown key, or with a key already used")
    void shouldRefuseSend_whenKeyMissingUnknownOrReused() {
        String windowX = EmailAttachmentStaging.stage(session, 10001, List.of(attachment(DocumentType.EFORM, 501))).key();
        assertThat(EmailAttachmentStaging.take(session, windowX)).isNotNull();

        for (String key : new String[]{null, "not-a-key", "AAAAAAAAAAAAAAAAAAAAAA", windowX}) {
            EmailSendController action = sendFrom(key, "10001");
            assertRefused(action, action.sendEFormEmail());
        }
    }

    @Test
    @DisplayName("should refuse, and use up, a window's attachments posted for another patient")
    void shouldRefuseSend_whenDemographicIsNotThePreparedPatient() {
        String windowX = EmailAttachmentStaging.stage(session, 10001, List.of(attachment(DocumentType.EFORM, 501))).key();

        for (String patient : new String[]{"10002", null, "", "FAKE"}) {
            String key = patient == null ? windowX
                    : EmailAttachmentStaging.stage(session, 10001, List.of(attachment(DocumentType.EFORM, 501))).key();
            EmailSendController action = sendFrom(key, patient);
            assertRefused(action, action.sendDirectEmail());
            assertThat(EmailAttachmentStaging.take(session, key)).as("a refused entry cannot be retried").isNull();
        }
        verifyNoInteractions(ownership);
    }

    @Test
    @DisplayName("should refuse a send whose attachment record does not belong to the email's patient")
    void shouldRefuseSend_whenAttachmentBelongsToAnotherPatient() {
        when(ownership.allBelongToDemographic(anyMap(), eq(10001))).thenReturn(false);
        String windowX = EmailAttachmentStaging.stage(session, 10001,
                List.of(attachment(DocumentType.EFORM, 501), attachment(DocumentType.DOC, 601))).key();

        EmailSendController action = sendFrom(windowX, "10001");

        assertRefused(action, action.sendEFormEmail());
    }

    @Test
    @DisplayName("should verify eForms, documents, labs and HRM reports by type, leaving forms rendered for the patient")
    void shouldVerifyEveryOwnedType_exceptPatientRenderedForms() {
        String windowX = EmailAttachmentStaging.stage(session, 10001, List.of(
                attachment(DocumentType.EFORM, 501), attachment(DocumentType.DOC, 601), attachment(DocumentType.DOC, 602),
                attachment(DocumentType.LAB, 701), attachment(DocumentType.HRM, 801), attachment(DocumentType.FORM, 901))).key();

        sendFrom(windowX, "10001").sendDirectEmail();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<DocumentType, Collection<Integer>>> checked = ArgumentCaptor.forClass(Map.class);
        verify(ownership).allBelongToDemographic(checked.capture(), eq(10001));
        assertThat(checked.getValue()).containsOnlyKeys(DocumentType.EFORM, DocumentType.DOC, DocumentType.LAB, DocumentType.HRM);
        assertThat(checked.getValue().get(DocumentType.DOC)).containsExactly(601, 602);
        assertThat(sentEmail().getAttachments()).hasSize(6);
    }

    @Test
    @DisplayName("should refuse a staged attachment that has no document type")
    void shouldRefuseSend_whenAttachmentHasNoType() {
        String windowX = EmailAttachmentStaging.stage(session, 10001, List.of(attachment(null, 501))).key();

        EmailSendController action = sendFrom(windowX, "10001");

        assertRefused(action, action.sendEFormEmail());
    }

    @Test
    @DisplayName("should send an email without attachments when its window staged none")
    void shouldSendWithoutAttachments_whenWindowStagedNone() {
        String windowX = EmailAttachmentStaging.stage(session, 10001, List.of()).key();

        sendFrom(windowX, "10001").sendDirectEmail();

        assertThat(sentEmail().getAttachments()).isEmpty();
    }

    @Test
    @DisplayName("should discard only the cancelling window's attachments")
    void shouldDiscardOwnAttachments_whenCancelled() {
        String windowX = EmailAttachmentStaging.stage(session, 10001, List.of(attachment(DocumentType.EFORM, 501))).key();
        String windowY = EmailAttachmentStaging.stage(session, 10002, List.of(attachment(DocumentType.EFORM, 502))).key();

        sendFrom(windowX, "10001").cancel();

        assertThat(EmailAttachmentStaging.take(session, windowX)).isNull();
        assertThat(EmailAttachmentStaging.take(session, windowY).demographicNo()).isEqualTo(10002);
        verify(emailManager, never()).sendEmail(any(), any());
        verify(compose).discardPreparedAttachments(argThat(files -> files.size() == 1 && files.get(0).getDocumentId() == 501));
    }

    @Test
    @DisplayName("should delete the prepared attachments after a send that cannot be repeated from this window")
    void shouldDeletePreparedAttachments_afterTheSend() {
        var unconfirmed = new EmailLog();
        unconfirmed.setStatus(EmailStatus.UNCONFIRMED);
        var delivered = new EmailLog();
        delivered.setStatus(EmailStatus.SUCCESS);
        when(emailManager.sendEmail(any(), any())).thenReturn(delivered, unconfirmed, delivered, unconfirmed);
        for (boolean direct : List.of(false, false, true, true)) {
            var key = EmailAttachmentStaging.stage(session, 10001,
                    List.of(attachment(DocumentType.EFORM, 501)), 501, false).key();
            var action = sendFrom(key, "10001");
            assertThat(direct ? action.sendDirectEmail() : action.sendEFormEmail()).isEqualTo("success");
        }
        verify(compose, times(4)).discardPreparedAttachments(
                argThat(files -> files.size() == 1 && files.get(0).getDocumentId() == 501));
    }
}
