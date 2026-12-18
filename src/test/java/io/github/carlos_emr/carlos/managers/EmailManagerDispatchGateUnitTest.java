/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.managers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.EmailConfigDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.EmailLogDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.EmailConfig;
import io.github.carlos_emr.carlos.commn.model.EmailLog;
import io.github.carlos_emr.carlos.commn.model.EmailLog.ChartDisplayOption;
import io.github.carlos_emr.carlos.commn.model.EmailLog.EmailConsentStatus;
import io.github.carlos_emr.carlos.commn.model.EmailLog.EmailStatus;
import io.github.carlos_emr.carlos.commn.model.EmailLog.TransactionType;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.email.core.EmailConsentResolver;
import io.github.carlos_emr.carlos.email.core.EmailConsentResult;
import io.github.carlos_emr.carlos.email.core.EmailData;
import io.github.carlos_emr.carlos.email.core.EmailSendResult;
import io.github.carlos_emr.carlos.email.core.EmailSender;
import io.github.carlos_emr.carlos.email.core.EmailSenderFactory;
import io.github.carlos_emr.carlos.email.core.PdfAttachmentSigningService;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.EmailSendingException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.email.archive.OutboundEmailArchiveDto;
import java.nio.charset.StandardCharsets;
import org.mockito.ArgumentCaptor;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;

/**
 * The dispatch gate lets a caller act once the outbox row is durable and the message is built and archived,
 * immediately before the transport sends it.
 *
 * <p>The patient portal invite workflow commits the invitation on the portal inside this gate: the
 * email must already be durable when the portal activates the token, and nothing may be sent if
 * that commit fails.
 */
@Tag("unit")
@Tag("fast")
@Tag("email")
class EmailManagerDispatchGateUnitTest extends CarlosUnitTestBase {

    private EmailManager emailManager;
    private EmailConfigDaoImpl emailConfigDao;
    private EmailLogDaoImpl emailLogDao;
    private EmailConsentResolver consentResolver;
    private SecurityInfoManager securityInfoManager;
    private LoggedInInfo loggedInInfo;
    private final List<String> events = new ArrayList<>();
    private OutboundEmailArchiveService archiveService;
    /** What the sender's prepared message holds; the archive is asked to keep these bytes. */
    private String preparedMessage = "Subject: Subject\r\n\r\nBody";

    @BeforeEach
    void setUp() {
        emailConfigDao = mock(EmailConfigDaoImpl.class);
        emailLogDao = mock(EmailLogDaoImpl.class);
        DemographicManager demographicManager = mock(DemographicManager.class);
        ProviderManager2 providerManager = mock(ProviderManager2.class);
        securityInfoManager = mock(SecurityInfoManager.class);
        loggedInInfo = mock(LoggedInInfo.class);
        Demographic demographic = new Demographic();
        demographic.setDemographicNo(123);
        Provider provider = new Provider("999998");

        consentResolver = mock(EmailConsentResolver.class);
        archiveService = mock(OutboundEmailArchiveService.class);
        try {
            when(archiveService.archive(any(), any())).thenAnswer(invocation -> {
                events.add("archive");
                return null;
            });
        } catch (java.io.IOException impossible) {
            throw new AssertionError(impossible);
        }
        consentIs(EmailConsentStatus.OPT_IN);
        emailManager = new EmailManager(consentResolver, new EmailSenderFactory(), securityInfoManager,
                archiveService, mock(PdfAttachmentSigningService.class));
        injectDependency(emailManager, "clinicFooterService", io.github.carlos_emr.carlos.email.core.ConfiguredClinicFooterFixture.service());
        injectDependency(emailManager, "emailConfigDao", emailConfigDao);
        injectDependency(emailManager, "emailLogDao", emailLogDao);
        injectDependency(emailManager, "oscarLogDao", mock(OscarLogDao.class));
        injectDependency(emailManager, "caseManagementManager", mock(CaseManagementManager.class));
        injectDependency(emailManager, "demographicManager", demographicManager);
        injectDependency(emailManager, "documentAttachmentManager", mock(DocumentAttachmentManager.class));
        injectDependency(emailManager, "programManager", mock(ProgramManager.class));
        injectDependency(emailManager, "providerManager", providerManager);

        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_email"), anyString(),
                nullable(String.class))).thenReturn(true);
        when(demographicManager.getDemographic(loggedInInfo, 123)).thenReturn(demographic);
        when(providerManager.getProvider(loggedInInfo, "999998")).thenReturn(provider);
        when(emailConfigDao.findActiveEmailConfigById(123)).thenReturn(activeSenderConfig());
        when(emailLogDao.transitionEmailStatus(nullable(Integer.class), any(EmailStatus.class),
                any(EmailStatus.class), nullable(String.class), any(Date.class))).thenReturn(1);
    }

    @Test
    @DisplayName("should run the gate on the pending outbox row before the transport sends")
    void shouldRunGate_beforeTransportSends() throws Exception {
        EmailSendResult result;
        try (MockedConstruction<EmailSender> senders = recordingSenders()) {
            result = emailManager.sendEmailWithResult(loggedInInfo, emailData(), emailLog -> {
                events.add("gate:" + emailLog.getStatus());
            });
        }

        // Last before the transport: every local step that could fail (building and archiving the
        // message) has already succeeded, so a commit in the gate is followed only by the send.
        assertThat(events).containsExactly("archive", "gate:PENDING", "send");
        assertThat(result.isTransportAccepted()).isTrue();
    }

    @Test
    @DisplayName("should archive the message without a value the sender asked it not to keep")
    void shouldRedactTheArchivedCopy_beforeSending() throws Exception {
        preparedMessage = "Subject: Subject\r\n\r\nEnter this invitation code: Xy7kQ2mN9pR4tV8w\r\n";
        EmailData email = emailData();
        email.setArchiveRedactions(List.of("Xy7kQ2mN9pR4tV8w"));
        EmailSendResult result;
        try (MockedConstruction<EmailSender> senders = recordingSenders()) {
            result = emailManager.sendEmailWithResult(loggedInInfo, email, emailLog -> events.add("gate"));
        }

        ArgumentCaptor<OutboundEmailArchiveDto> archived = ArgumentCaptor.forClass(OutboundEmailArchiveDto.class);
        verify(archiveService).archive(any(), archived.capture());
        String kept = new String(archived.getValue().getArtifactBytes(), StandardCharsets.ISO_8859_1);
        assertThat(kept).doesNotContain("Xy7kQ2mN9pR4tV8w").contains("invitation code: [redacted]");
        assertThat(archived.getValue().getArtifactType()).isEqualTo("SMTP_RFC822_REDACTED");
        assertThat(result.isTransportAccepted()).isTrue();
    }

    @Test
    @DisplayName("should refuse the send, before the gate, when a value to redact is not in the message")
    void shouldRefuseTheSend_whenTheRedactionCannotBeApplied() throws Exception {
        EmailData email = emailData();
        email.setArchiveRedactions(List.of("not-in-the-message"));
        EmailSendResult result;
        try (MockedConstruction<EmailSender> senders = recordingSenders()) {
            result = emailManager.sendEmailWithResult(loggedInInfo, email, emailLog -> events.add("gate"));
        }

        assertThat(events).doesNotContain("archive", "gate", "send");
        assertThat(result.isTransportAccepted()).isFalse();
        assertThat(result.isDeliveryUnconfirmed()).isFalse();
    }

    @Test
    @DisplayName("should record a definite failure and never send when the gate refuses")
    void shouldNotSend_whenGateRefuses() throws Exception {
        EmailSendResult result;
        try (MockedConstruction<EmailSender> senders = recordingSenders()) {
            result = emailManager.sendEmailWithResult(loggedInInfo, emailData(), emailLog -> {
                throw new EmailSendingException("portal did not commit the invitation");
            });
        }

        assertThat(events).doesNotContain("send");
        assertThat(result.isTransportAccepted()).isFalse();
        assertThat(result.isDeliveryUnconfirmed()).isFalse();
        verify(emailLogDao).transitionEmailStatus(nullable(Integer.class), eq(EmailStatus.PENDING),
                eq(EmailStatus.FAILED), anyString(), any(Date.class));
    }

    @Test
    @DisplayName("should not run the gate when consent blocks the email")
    void shouldNotRunGate_whenConsentBlocks() throws Exception {
        consentIs(EmailConsentStatus.OPT_OUT);

        try (MockedConstruction<EmailSender> senders = recordingSenders()) {
            emailManager.sendEmailWithResult(loggedInInfo, emailData(), emailLog -> events.add("gate"));
        }

        assertThat(events).isEmpty();
    }

    @Test
    @DisplayName("should report the consent block message a send would record")
    void shouldReportConsentBlock_withoutSending() {
        assertThat(emailManager.consentBlockMessage(loggedInInfo, emailData())).isNull();

        consentIs(EmailConsentStatus.OPT_OUT);
        assertThat(emailManager.consentBlockMessage(loggedInInfo, emailData()))
                .isEqualTo("Email blocked: patient has explicitly opted out of email communication.");

        consentIs(EmailConsentStatus.NOT_CONFIGURED);
        assertThat(emailManager.consentBlockMessage(loggedInInfo, emailData()))
                .isEqualTo("Email blocked: patient email consent is not configured.");
    }

    @Test
    @DisplayName("should refuse to report a patient's consent to a caller without email read rights")
    void shouldRefuseConsentBlock_withoutEmailReadPrivilege() {
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_email"), eq(SecurityInfoManager.READ),
                nullable(String.class))).thenReturn(false);

        assertThatThrownBy(() -> emailManager.consentBlockMessage(loggedInInfo, emailData()))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_email)");
        verify(consentResolver, never()).resolve(any(), any());
    }

    @Test
    @DisplayName("should honour a documented override for unknown consent, as a send does")
    void shouldAllowUnknownConsent_withDocumentedOverride() {
        consentIs(EmailConsentStatus.UNKNOWN);
        EmailData data = emailData();
        assertThat(emailManager.consentBlockMessage(loggedInInfo, data)).isNotNull();

        data.setConsentOverride(true);
        data.setConsentOverrideReason("Verbal consent confirmed at the front desk");
        assertThat(emailManager.consentBlockMessage(loggedInInfo, data)).isNull();
    }

    @Test
    void shouldKeepDeliveryUnconfirmed_whenTheGateThrowsUnchecked() throws Exception {
        EmailSendResult result;
        try (MockedConstruction<EmailSender> senders = recordingSenders()) {
            result = emailManager.sendEmailWithResult(loggedInInfo, emailData(), emailLog -> {
                throw new IllegalStateException("gate interrupted");
            });
        }
        assertThat(result.isDeliveryUnconfirmed()).isTrue();
        assertThat(result.isTransportAccepted()).isFalse();
        assertThat(events).doesNotContain("send");
        verify(emailLogDao, never()).transitionEmailStatus(nullable(Integer.class), any(),
                eq(EmailStatus.FAILED), anyString(), any());
    }

    @Test
    void shouldClearInvitationBody_whenConsentSnapshotThrowsBeforeTheGate() throws Exception {
        EmailData email = invitationEmail();
        IllegalStateException failure = new IllegalStateException("snapshot failed");
        doThrow(failure).when(emailLogDao).merge(any(EmailLog.class));
        try (MockedConstruction<EmailSender> senders = recordingSenders()) {
            assertThatThrownBy(() -> emailManager.sendEmailWithResult(loggedInInfo, email,
                    emailLog -> events.add("gate"))).isSameAs(failure);
        }
        verify(emailLogDao).replaceBody(42, EmailLog.PORTAL_INVITE_BODY_FORGOTTEN);
        assertThat(events).doesNotContain("gate", "send");
    }

    @Test
    void shouldPreserveOriginalFailure_whenInvitationCleanupAlsoFails() throws Exception {
        EmailData email = invitationEmail();
        SecurityException failure = new SecurityException("archive refused");
        doThrow(failure).when(archiveService).archive(any(), any());
        doThrow(new IllegalStateException("cleanup failed")).when(emailLogDao).replaceBody(any(Integer.class), anyString());
        try (MockedConstruction<EmailSender> senders = recordingSenders()) {
            assertThatThrownBy(() -> emailManager.sendEmailWithResult(loggedInInfo, email,
                    emailLog -> events.add("gate"))).isSameAs(failure);
        }
        verify(emailLogDao).replaceBody(42, EmailLog.PORTAL_INVITE_BODY_FORGOTTEN);
        assertThat(events).doesNotContain("gate", "send");
    }

    @Test
    void shouldPreserveAcceptedOutcome_whenInvitationCleanupFails() throws Exception {
        EmailData email = invitationEmail();
        doThrow(new IllegalStateException("cleanup failed")).when(emailLogDao).replaceBody(any(Integer.class), anyString());
        EmailSendResult result;
        try (MockedConstruction<EmailSender> senders = recordingSenders()) {
            result = emailManager.sendEmailWithResult(loggedInInfo, email);
        }
        assertThat(result.isTransportAccepted()).isTrue();
        assertThat(result.getEmailLog().getStatus()).isEqualTo(EmailStatus.SUCCESS);
        verify(emailLogDao).transitionEmailStatus(eq(42), eq(EmailStatus.PENDING), eq(EmailStatus.SUCCESS),
                anyString(), any(Date.class));
        verify(emailLogDao, never()).transitionEmailStatus(eq(42), any(), eq(EmailStatus.FAILED), any(), any());
        assertThat(events).contains("send");
    }

    @Test
    void shouldForgetDeviceCodeBody_whenTheSendCompletes() throws Exception {
        // Clinic code v1 (mycarlos#141): a sent myCarlos device code keeps no body, like an invitation.
        EmailData email = invitationEmail();
        email.setTransactionType(TransactionType.MYCARLOS_CODE);
        email.setBody("Your FAKE Clinic myCarlos code is 482 193 644.");
        EmailSendResult result;
        try (MockedConstruction<EmailSender> senders = recordingSenders()) {
            result = emailManager.sendEmailWithResult(loggedInInfo, email);
        }
        assertThat(result.isTransportAccepted()).isTrue();
        verify(emailLogDao).replaceBody(42, EmailLog.MYCARLOS_CODE_BODY_FORGOTTEN);
        assertThat(EmailLog.MYCARLOS_CODE_BODY_FORGOTTEN).doesNotContain("482");
    }

    @Test
    void shouldKeepOrdinaryBody_whenTheSendCompletes() throws Exception {
        try (MockedConstruction<EmailSender> senders = recordingSenders()) {
            emailManager.sendEmailWithResult(loggedInInfo, emailData());
        }
        verify(emailLogDao, never()).replaceBody(any(), any());
    }

    private EmailData invitationEmail() {
        doAnswer(invocation -> {
            injectDependency(invocation.getArgument(0), "id", 42);
            return null;
        }).when(emailLogDao).persistForCurrentRecipients(any(EmailLog.class));
        EmailData email = emailData();
        email.setTransactionType(TransactionType.PORTAL_INVITE);
        email.setBody("Invitation code: live-code");
        return email;
    }

    private MockedConstruction<EmailSender> recordingSenders() {
        return mockConstruction(EmailSender.class, (sender, context) -> {
            when(sender.prepareOutboundArchive(any())).thenAnswer(invocation -> {
                OutboundEmailArchiveDto request = new OutboundEmailArchiveDto();
                request.setEmailLog(invocation.getArgument(0));
                request.setArtifactBytes(preparedMessage.getBytes(StandardCharsets.ISO_8859_1));
                return request;
            });
            org.mockito.Mockito.doAnswer(invocation -> {
                events.add("send");
                return null;
            }).when(sender).sendPrepared();
        });
    }

    private void consentIs(EmailConsentStatus status) {
        when(consentResolver.resolve(any(), any())).thenReturn(new EmailConsentResult("Email", status, null, null));
    }

    private static EmailConfig activeSenderConfig() {
        EmailConfig emailConfig = new EmailConfig(EmailConfig.EmailType.SMTP, EmailConfig.EmailProvider.LOCAL,
                "sender@example.invalid");
        emailConfig.setActive(true);
        return emailConfig;
    }

    private static EmailData emailData() {
        EmailData emailData = new EmailData();
        emailData.setSenderConfigId(123);
        emailData.setRecipients(new String[] {"recipient@example.invalid"});
        emailData.setSubject("Subject");
        emailData.setBody("Body");
        emailData.setEncryptedMessage("");
        emailData.setPassword("");
        emailData.setPasswordClue("");
        emailData.setChartDisplayOption(ChartDisplayOption.WITHOUT_NOTE);
        emailData.setInternalComment("");
        emailData.setTransactionType(TransactionType.DIRECT);
        emailData.setDemographicNo(123);
        emailData.setProviderNo("999998");
        emailData.setAdditionalParams("");
        emailData.setAttachments(Collections.emptyList());
        return emailData;
    }
}
