/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 */
package io.github.carlos_emr.carlos.managers;

import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.EmailConfigDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.EmailLogDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.dao.PatientPortalInviteDeliveryDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.EmailAttachment;
import io.github.carlos_emr.carlos.commn.model.EmailConfig;
import io.github.carlos_emr.carlos.commn.model.EmailLog;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.commn.model.PatientPortalInviteDelivery;
import io.github.carlos_emr.carlos.commn.model.EmailLog.ChartDisplayOption;
import io.github.carlos_emr.carlos.commn.model.EmailLog.EmailStatus;
import io.github.carlos_emr.carlos.commn.model.EmailLog.TransactionType;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.email.core.EmailData;
import io.github.carlos_emr.carlos.email.core.EmailSendResult;
import io.github.carlos_emr.carlos.email.core.EmailSender;
import io.github.carlos_emr.carlos.email.core.EmailStatusResult;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.email.core.PdfAttachmentSigningService;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.EmailSendingException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("fast")
@Tag("email")
@DisplayName("EmailManager")
class EmailManagerPendingStatusUnitTest extends CarlosUnitTestBase {

    private EmailManager emailManager;
    private EmailConfigDaoImpl emailConfigDao;
    private EmailLogDaoImpl emailLogDao;
    private OscarLogDao oscarLogDao;
    private PatientPortalInviteDeliveryDao inviteDeliveries;
    private DemographicManager demographicManager;
    private ProviderManager2 providerManager;
    private SecurityInfoManager securityInfoManager;
    private LoggedInInfo loggedInInfo;
    private Demographic demographic;
    private Provider provider;

    @BeforeEach
    void setUp() {
        emailConfigDao = mock(EmailConfigDaoImpl.class);
        emailLogDao = mock(EmailLogDaoImpl.class);
        oscarLogDao = mock(OscarLogDao.class);
        demographicManager = mock(DemographicManager.class);
        providerManager = mock(ProviderManager2.class);
        securityInfoManager = mock(SecurityInfoManager.class);
        loggedInInfo = mock(LoggedInInfo.class);
        demographic = new Demographic();
        demographic.setDemographicNo(123);
        demographic.setFirstName("Patient");
        demographic.setLastName("Example");
        provider = new Provider("999998");
        provider.setFirstName("Provider");
        provider.setLastName("Example");

        var consentResolver = mock(io.github.carlos_emr.carlos.email.core.EmailConsentResolver.class);
        when(consentResolver.resolve(any(), any())).thenReturn(
                new io.github.carlos_emr.carlos.email.core.EmailConsentResult("Email",
                        EmailLog.EmailConsentStatus.OPT_IN, null, null));
        emailManager = new EmailManager(consentResolver,
                new io.github.carlos_emr.carlos.email.core.EmailSenderFactory(), securityInfoManager, mock(OutboundEmailArchiveService.class),
                mock(PdfAttachmentSigningService.class));
        injectDependency(emailManager, "clinicFooterService", io.github.carlos_emr.carlos.email.core.ConfiguredClinicFooterFixture.service());
        injectDependency(emailManager, "emailConfigDao", emailConfigDao);
        injectDependency(emailManager, "emailLogDao", emailLogDao);
        injectDependency(emailManager, "oscarLogDao", oscarLogDao);
        injectDependency(emailManager, "caseManagementManager", mock(CaseManagementManager.class));
        injectDependency(emailManager, "demographicManager", demographicManager);
        injectDependency(emailManager, "documentAttachmentManager", mock(DocumentAttachmentManager.class));
        injectDependency(emailManager, "programManager", mock(ProgramManager.class));
        injectDependency(emailManager, "providerManager", providerManager);
        inviteDeliveries = mock(PatientPortalInviteDeliveryDao.class);
        injectDependency(emailManager, "inviteDeliveries", inviteDeliveries);

        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_email"), anyString(), nullable(String.class)))
                .thenReturn(true);
        when(demographicManager.getDemographic(loggedInInfo, 123)).thenReturn(demographic);
        when(providerManager.getProvider(loggedInInfo, "999998")).thenReturn(provider);
        when(emailLogDao.transitionEmailStatus(
                nullable(Integer.class), any(EmailStatus.class), any(EmailStatus.class),
                nullable(String.class), any(Date.class))).thenReturn(1);
    }

    @Test
    @DisplayName("should return failed result when sender config id is missing")
    void shouldReturnFailedResult_whenSenderConfigIdIsMissing() {
        EmailData emailData = emailData(null);
        emailData.setAttachments(Collections.singletonList(new EmailAttachment("lab.pdf", "/tmp/lab.pdf", DocumentType.LAB, 99)));

        EmailLog result;
        try (MockedConstruction<EmailSender> emailSenders = mockConstruction(EmailSender.class)) {
            result = emailManager.sendEmail(loggedInInfo, emailData);

            assertMisconfiguredSenderFailure(result);
            assertThat(emailSenders.constructed()).isEmpty();
        }
        verify(emailConfigDao, never()).findActiveEmailConfigById(anyInt());
        verify(emailLogDao, never()).persistForCurrentRecipients(any(EmailLog.class));
        verify(demographicManager, never()).getDemographic(any(LoggedInInfo.class), anyInt());
        verify(providerManager, never()).getProvider(any(LoggedInInfo.class), anyString());
        assertThat(result.getDemographic()).isNull();
        assertThat(result.getProvider()).isNull();
        assertThat(result.getEmailAttachments()).singleElement().satisfies(attachment -> {
            assertThat(attachment.getEmailLog()).isSameAs(result);
            assertThat(attachment.getFileName()).isEqualTo("lab.pdf");
            assertThat(attachment.getFilePath()).isEqualTo("/tmp/lab.pdf");
            assertThat(attachment.getDocumentType()).isEqualTo(DocumentType.LAB);
            assertThat(attachment.getDocumentId()).isEqualTo(99);
        });
    }

    @Test
    @DisplayName("should return failed result when sender config is missing or inactive")
    void shouldReturnFailedResult_whenSenderConfigIsMissingOrInactive() {
        EmailData emailData = emailData(123);
        when(emailConfigDao.findActiveEmailConfigById(123)).thenReturn(null);

        EmailLog result;
        try (MockedConstruction<EmailSender> emailSenders = mockConstruction(EmailSender.class)) {
            result = emailManager.sendEmail(loggedInInfo, emailData);

            assertMisconfiguredSenderFailure(result);
            assertThat(emailSenders.constructed()).isEmpty();
        }
        verify(emailConfigDao).findActiveEmailConfigById(123);
        verify(emailLogDao, never()).persistForCurrentRecipients(any(EmailLog.class));
        verify(demographicManager, never()).getDemographic(any(LoggedInInfo.class), anyInt());
        verify(providerManager, never()).getProvider(any(LoggedInInfo.class), anyString());
        assertThat(result.getDemographic()).isNull();
        assertThat(result.getProvider()).isNull();
    }

    @Test
    @DisplayName("should return failed result when sender config is missing and optional fields are unset")
    void shouldReturnFailedResult_whenSenderConfigIsMissingAndOptionalFieldsAreUnset() {
        EmailData emailData = new EmailData();
        emailData.setRecipients(new String[] {"recipient@example.invalid"});
        emailData.setSubject("Subject");
        emailData.setBody("Body");

        EmailLog result;
        try (MockedConstruction<EmailSender> emailSenders = mockConstruction(EmailSender.class)) {
            result = emailManager.sendEmail(loggedInInfo, emailData);

            assertMisconfiguredSenderFailure(result);
            assertThat(emailSenders.constructed()).isEmpty();
        }
        verify(emailConfigDao, never()).findActiveEmailConfigById(anyInt());
        verify(emailLogDao, never()).persistForCurrentRecipients(any(EmailLog.class));
        verify(demographicManager, never()).getDemographic(any(LoggedInInfo.class), anyInt());
        verify(providerManager, never()).getProvider(any(LoggedInInfo.class), anyString());
        assertThat(result.getEmailAttachments()).isEmpty();
    }

    @Test
    @DisplayName("should not expose raw config or secrets in sender config failure")
    void shouldNotExposeRawConfigOrSecrets_whenSenderConfigFails() {
        EmailData emailData = emailData(456);
        emailData.setRecipients(new String[] {"patient@example.invalid"});
        emailData.setAdditionalParams("sendgridApiKey=SG.raw-secret-token;smtpPassword=raw-password");
        when(emailConfigDao.findActiveEmailConfigById(456)).thenReturn(null);

        EmailLog result;
        try (MockedConstruction<EmailSender> emailSenders = mockConstruction(EmailSender.class)) {
            result = emailManager.sendEmail(loggedInInfo, emailData);

            assertThat(emailSenders.constructed()).isEmpty();
        }

        assertThat(result.getErrorMessage()).isEqualTo(EmailManager.SENDER_CONFIG_MISCONFIGURATION_ERROR);
        assertThat(result.getErrorMessage())
                .doesNotContain("456")
                .doesNotContain("patient@example.invalid")
                .doesNotContain("SG.raw-secret-token")
                .doesNotContain("raw-password")
                .doesNotContain("sendgridApiKey")
                .doesNotContain("smtpPassword");
        verify(oscarLogDao, never()).persist(any(OscarLog.class));
    }

    @Test
    @DisplayName("should persist pending before transport and record success afterward")
    void shouldPersistPendingBeforeTransport_andRecordSuccessAfterward() throws EmailSendingException {
        EmailData emailData = emailData(123);
        when(emailConfigDao.findActiveEmailConfigById(123)).thenReturn(activeSenderConfig());
        doAnswer(invocation -> {
            EmailLog persisted = invocation.getArgument(0);
            assertThat(persisted.getStatus()).isEqualTo(EmailStatus.PENDING);
            assertThat(persisted.getErrorMessage()).isNull();
            return null;
        }).when(emailLogDao).persistForCurrentRecipients(any(EmailLog.class));

        EmailLog result;
        try (MockedConstruction<EmailSender> emailSenders = mockConstruction(EmailSender.class)) {
            result = emailManager.sendEmail(loggedInInfo, emailData);

            assertThat(emailSenders.constructed()).hasSize(1);
            org.mockito.InOrder lifecycle = inOrder(emailLogDao, emailSenders.constructed().get(0));
            lifecycle.verify(emailLogDao).persistForCurrentRecipients(any(EmailLog.class));
            lifecycle.verify(emailSenders.constructed().get(0)).sendPrepared();
            lifecycle.verify(emailLogDao).transitionEmailStatus(
                    nullable(Integer.class), eq(EmailStatus.PENDING), eq(EmailStatus.SUCCESS),
                    eq(""), any(Date.class));
        }

        assertThat(result.getStatus()).isEqualTo(EmailStatus.SUCCESS);
    }

    @Test
    @DisplayName("should record failed when transport reports a send failure")
    void shouldRecordFailed_whenTransportReportsFailure() {
        EmailData emailData = emailData(123);
        when(emailConfigDao.findActiveEmailConfigById(123)).thenReturn(activeSenderConfig());
        doAnswer(invocation -> {
            assertThat(((EmailLog) invocation.getArgument(0)).getStatus())
                    .isEqualTo(EmailStatus.PENDING);
            return null;
        }).when(emailLogDao).persistForCurrentRecipients(any(EmailLog.class));

        EmailLog result;
        try (MockedConstruction<EmailSender> ignored = mockConstruction(
                EmailSender.class,
                (sender, context) -> doThrow(new EmailSendingException("transport failed"))
                        .when(sender).sendPrepared())) {
            result = emailManager.sendEmail(loggedInInfo, emailData);
        }

        assertThat(result.getStatus()).isEqualTo(EmailStatus.FAILED);
        assertThat(result.getErrorMessage()).isEqualTo("Failed to send email (uncategorized delivery failure)");
        verify(emailLogDao).transitionEmailStatus(
                nullable(Integer.class), eq(EmailStatus.PENDING), eq(EmailStatus.FAILED),
                eq("Failed to send email (uncategorized delivery failure)"), any(Date.class));
    }

    @Test
    @DisplayName("should audit a definite failure when its status cannot be persisted")
    void shouldAuditDefiniteFailure_whenFailedStatusWriteFails() {
        EmailData emailData = emailData(123);
        when(emailConfigDao.findActiveEmailConfigById(123)).thenReturn(activeSenderConfig());
        doThrow(new IllegalStateException("database unavailable"))
                .when(emailLogDao).transitionEmailStatus(
                        nullable(Integer.class), eq(EmailStatus.PENDING), eq(EmailStatus.FAILED),
                        eq("Failed to send email (uncategorized delivery failure)"), any(Date.class));

        EmailSendResult result;
        try (MockedConstruction<EmailSender> ignored = mockConstruction(
                EmailSender.class,
                (sender, context) -> doThrow(new EmailSendingException("transport failed"))
                        .when(sender).sendPrepared())) {
            result = emailManager.sendEmailWithResult(loggedInInfo, emailData);
        }

        assertThat(result.getEmailLog().getStatus()).isEqualTo(EmailStatus.FAILED);
        assertThat(result.isTransportOutcomeRecorded()).isFalse();
        ArgumentCaptor<OscarLog> auditCaptor = ArgumentCaptor.forClass(OscarLog.class);
        verify(oscarLogDao).persist(auditCaptor.capture());
        assertThat(auditCaptor.getValue().getAction())
                .isEqualTo("EmailManager.transportOutcomeNotRecorded");
        assertThat(auditCaptor.getValue().getData())
                .isEqualTo("transportOutcome=FAILED; statusRecorded=false");
    }

    @Test
    @DisplayName("should keep pending when transport cannot confirm whether dispatch succeeded")
    void shouldKeepPending_whenTransportOutcomeIsUnconfirmed() {
        EmailData emailData = emailData(123);
        when(emailConfigDao.findActiveEmailConfigById(123)).thenReturn(activeSenderConfig());

        EmailSendResult result;
        try (MockedConstruction<EmailSender> ignored = mockConstruction(
                EmailSender.class,
                (sender, context) -> doThrow(new EmailSendingException(
                        "transport timed out", new java.io.IOException("timeout"), true))
                        .when(sender).sendPrepared())) {
            result = emailManager.sendEmailWithResult(loggedInInfo, emailData);
        }

        assertThat(result.isDeliveryUnconfirmed()).isTrue();
        assertThat(result.isTransportAccepted()).isFalse();
        assertThat(result.isTransportOutcomeRecorded()).isFalse();
        assertThat(result.getEmailLog().getStatus()).isEqualTo(EmailStatus.PENDING);
        verify(emailLogDao, never()).transitionEmailStatus(
                nullable(Integer.class), any(EmailStatus.class), any(EmailStatus.class),
                nullable(String.class), any(Date.class));
    }

    @Test
    @DisplayName("should report accepted without inviting retry when success status cannot be persisted")
    void shouldReportAccepted_whenSuccessStatusWriteFails() {
        EmailData emailData = emailData(123);
        when(emailConfigDao.findActiveEmailConfigById(123)).thenReturn(activeSenderConfig());
        AtomicReference<EmailLog> persistedLog = new AtomicReference<>();
        doAnswer(invocation -> {
            EmailLog emailLog = invocation.getArgument(0);
            assertThat(emailLog.getStatus()).isEqualTo(EmailStatus.PENDING);
            persistedLog.set(emailLog);
            return null;
        }).when(emailLogDao).persistForCurrentRecipients(any(EmailLog.class));
        doThrow(new IllegalStateException("database unavailable"))
                .when(emailLogDao).transitionEmailStatus(
                        nullable(Integer.class), eq(EmailStatus.PENDING), eq(EmailStatus.SUCCESS),
                        eq(""), any(Date.class));

        EmailSendResult result;
        try (MockedConstruction<EmailSender> ignored = mockConstruction(EmailSender.class)) {
            result = emailManager.sendEmailWithResult(loggedInInfo, emailData);
        }

        assertThat(result.isTransportAccepted()).isTrue();
        assertThat(result.isTransportOutcomeRecorded()).isFalse();
        assertThat(persistedLog.get()).isNotNull();
        assertThat(persistedLog.get().getStatus()).isEqualTo(EmailStatus.PENDING);
    }

    @Test
    @DisplayName("should resolve failed email atomically while preserving diagnostic and auditing actor")
    void shouldResolveFailedEmail_atomicallyAndWithAudit() {
        EmailLog failed = mock(EmailLog.class);
        Date originalTimestamp = new Date(1_700_000_000_000L);
        when(failed.getId()).thenReturn(42);
        when(failed.getStatus()).thenReturn(EmailStatus.FAILED);
        when(failed.getErrorMessage()).thenReturn("SMTP 550 rejected");
        when(failed.getTimestamp()).thenReturn(originalTimestamp);
        when(failed.getDemographic()).thenReturn(demographic);
        when(emailLogDao.find((Object) 42)).thenReturn(failed);

        assertThat(emailManager.resolveEmailStatus(loggedInInfo, 42))
                .isEqualTo(EmailManager.EmailResolutionResult.RESOLVED);

        verify(emailLogDao).transitionEmailStatus(
                42, EmailStatus.FAILED, EmailStatus.RESOLVED,
                "SMTP 550 rejected", originalTimestamp);
        verify(failed).setStatus(EmailStatus.RESOLVED);
        ArgumentCaptor<OscarLog> auditCaptor = ArgumentCaptor.forClass(OscarLog.class);
        verify(oscarLogDao).persist(auditCaptor.capture());
        OscarLog audit = auditCaptor.getValue();
        assertThat(audit.getAction()).isEqualTo("EmailManager.resolveEmailStatus");
        assertThat(audit.getContent()).isEqualTo("Email");
        assertThat(audit.getContentId()).isEqualTo("42");
        assertThat(audit.getDemographicId()).isEqualTo(123);
        assertThat(audit.getData())
                .isEqualTo("previousStatus=FAILED; diagnosticPreserved=true");
    }

    @Test
    @DisplayName("should declare resolution transactional and propagate audit failures")
    void shouldDeclareResolutionTransactional_andPropagateAuditFailure() throws NoSuchMethodException {
        assertThat(EmailManager.class.getMethod(
                "resolveEmailStatus", LoggedInInfo.class, Integer.class)
                .getAnnotation(Transactional.class)).isNotNull();

        EmailLog failed = mock(EmailLog.class);
        when(failed.getId()).thenReturn(42);
        when(failed.getStatus()).thenReturn(EmailStatus.FAILED);
        when(failed.getTimestamp()).thenReturn(new Date());
        when(emailLogDao.find((Object) 42)).thenReturn(failed);
        doThrow(new IllegalStateException("audit unavailable"))
                .when(oscarLogDao).persist(any(OscarLog.class));

        assertThatThrownBy(() -> emailManager.resolveEmailStatus(loggedInInfo, 42))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("audit unavailable");
    }

    @Test
    @DisplayName("should distinguish missing, active, and conclusive records during resolution")
    void shouldRejectResolution_whenRecordIsMissingActiveOrConclusive() {
        when(emailLogDao.find((Object) 42)).thenReturn(null);
        assertThat(emailManager.resolveEmailStatus(loggedInInfo, 42))
                .isEqualTo(EmailManager.EmailResolutionResult.NOT_FOUND);

        EmailLog active = mock(EmailLog.class);
        when(active.getStatus()).thenReturn(EmailStatus.PENDING);
        when(active.getTimestamp()).thenReturn(new Date());
        when(emailLogDao.find((Object) 43)).thenReturn(active);
        assertThat(emailManager.resolveEmailStatus(loggedInInfo, 43))
                .isEqualTo(EmailManager.EmailResolutionResult.PENDING_TOO_RECENT);

        EmailLog successful = mock(EmailLog.class);
        when(successful.getStatus()).thenReturn(EmailStatus.SUCCESS);
        when(emailLogDao.find((Object) 44)).thenReturn(successful);
        assertThat(emailManager.resolveEmailStatus(loggedInInfo, 44))
                .isEqualTo(EmailManager.EmailResolutionResult.NOT_RESOLVABLE);

        verify(emailLogDao, never()).transitionEmailStatus(
                anyInt(), any(EmailStatus.class), any(EmailStatus.class),
                nullable(String.class), any(Date.class));
    }

    @Test
    @DisplayName("should expose recovery only after a pending record is stale")
    void shouldAllowResolution_whenPendingRecordIsStale() {
        EmailLog fresh = mock(EmailLog.class);
        when(fresh.getStatus()).thenReturn(EmailStatus.PENDING);
        when(fresh.getTimestamp()).thenReturn(new Date());

        EmailLog stale = mock(EmailLog.class);
        when(stale.getStatus()).thenReturn(EmailStatus.PENDING);
        when(stale.getTimestamp()).thenReturn(new Date(
                System.currentTimeMillis() - EmailManager.PENDING_RESOLUTION_MIN_AGE_MILLIS - 1));

        assertThat(emailManager.isManuallyResolvable(fresh)).isFalse();
        assertThat(emailManager.isManuallyResolvable(stale)).isTrue();
    }

    @Test
    @DisplayName("should not offer manual resolution of an invitation whose delivery is still open")
    void shouldNotOfferResolution_whileTheInvitationDeliveryIsOpen() {
        EmailLog failed = portalInvitation(41, EmailStatus.FAILED);
        EmailLog stalePending = stale(portalInvitation(42, EmailStatus.PENDING));
        deliveryFor(41, PatientPortalInviteDelivery.State.QUEUED);
        deliveryFor(42, PatientPortalInviteDelivery.State.SEND_UNCERTAIN);

        assertThat(emailManager.isManuallyResolvable(failed)).isFalse();
        assertThat(emailManager.isManuallyResolvable(stalePending)).isFalse();
    }

    @Test
    @DisplayName("should refuse to resolve an invitation whose delivery is open as not resolvable, whatever its age")
    void shouldRefuseResolution_whileTheInvitationDeliveryIsOpen() {
        EmailLog stalePending = stale(portalInvitation(42, EmailStatus.PENDING));
        EmailLog freshPending = portalInvitation(43, EmailStatus.PENDING);
        deliveryFor(42, PatientPortalInviteDelivery.State.SEND_UNCERTAIN);
        deliveryFor(43, PatientPortalInviteDelivery.State.COMMITTED);
        when(emailLogDao.find((Object) 42)).thenReturn(stalePending);
        when(emailLogDao.find((Object) 43)).thenReturn(freshPending);

        assertThat(emailManager.resolveEmailStatus(loggedInInfo, 42))
                .isEqualTo(EmailManager.EmailResolutionResult.NOT_RESOLVABLE);
        assertThat(emailManager.resolveEmailStatus(loggedInInfo, 43))
                .isEqualTo(EmailManager.EmailResolutionResult.NOT_RESOLVABLE);
        verify(emailLogDao, never()).transitionEmailStatus(
                nullable(Integer.class), any(EmailStatus.class), eq(EmailStatus.RESOLVED),
                nullable(String.class), any(Date.class));
    }

    @ParameterizedTest
    @EnumSource(value = PatientPortalInviteDelivery.State.class,
            names = {"SENT", "SEND_FAILED", "ABANDONED", "REVOKED"})
    @DisplayName("should resolve an invitation left pending after its delivery finished, as nothing else can")
    void shouldResolve_whenTheInvitationDeliveryHasFinished(PatientPortalInviteDelivery.State finished) {
        // For example: the transport accepted and the delivery was recorded SENT, but writing SUCCESS to
        // the email row failed, which leaves it PENDING.
        EmailLog stalePending = stale(portalInvitation(42, EmailStatus.PENDING));
        deliveryFor(42, finished);
        when(emailLogDao.find((Object) 42)).thenReturn(stalePending);

        assertThat(emailManager.isManuallyResolvable(stalePending)).isTrue();
        assertThat(emailManager.resolveEmailStatus(loggedInInfo, 42))
                .isEqualTo(EmailManager.EmailResolutionResult.RESOLVED);
        verify(emailLogDao).transitionEmailStatus(eq(42), eq(EmailStatus.PENDING), eq(EmailStatus.RESOLVED),
                nullable(String.class), any(Date.class));
    }

    @Test
    @DisplayName("should keep an invitation whose revocation was interrupted with its delivery, as its code may be live")
    void shouldNotOfferResolution_whileTheRevocationIsUnconfirmed() {
        EmailLog stalePending = stale(portalInvitation(42, EmailStatus.PENDING));
        deliveryFor(42, PatientPortalInviteDelivery.State.REVOKING);

        assertThat(emailManager.isManuallyResolvable(stalePending)).isFalse();
    }

    @Test
    @DisplayName("should not look up the delivery of an invitation email its status already rules out")
    void shouldSkipTheDeliveryLookup_whenTheStatusRulesTheRowOut() {
        // The email list asks this of every row, and the lookup is a query.
        EmailLog sent = portalInvitation(41, EmailStatus.SUCCESS);
        EmailLog freshPending = portalInvitation(42, EmailStatus.PENDING);

        assertThat(emailManager.isManuallyResolvable(sent)).isFalse();
        assertThat(emailManager.isManuallyResolvable(freshPending)).isFalse();
        verifyNoInteractions(inviteDeliveries);
    }

    @Test
    @DisplayName("should look up an invitation's delivery once per resolution")
    void shouldLookUpTheDeliveryOnce_whenResolving() {
        EmailLog stalePending = stale(portalInvitation(42, EmailStatus.PENDING));
        deliveryFor(42, PatientPortalInviteDelivery.State.SENT);
        when(emailLogDao.find((Object) 42)).thenReturn(stalePending);

        assertThat(emailManager.resolveEmailStatus(loggedInInfo, 42))
                .isEqualTo(EmailManager.EmailResolutionResult.RESOLVED);
        verify(inviteDeliveries, times(1)).findByEmailLogId(42);
    }

    @Test
    @DisplayName("should resolve an invitation email that no delivery names, like any other email")
    void shouldResolve_whenNoDeliveryNamesTheInvitation() {
        EmailLog failed = portalInvitation(42, EmailStatus.FAILED);
        when(emailLogDao.find((Object) 42)).thenReturn(failed);

        assertThat(emailManager.isManuallyResolvable(failed)).isTrue();
        assertThat(emailManager.resolveEmailStatus(loggedInInfo, 42))
                .isEqualTo(EmailManager.EmailResolutionResult.RESOLVED);
    }

    @Test
    @DisplayName("should point a portal invitation in the email list at the patient's portal page")
    void shouldNamePortalPage_forAPortalInvitationInTheList() {
        EmailLog invitation = portalInvitation(41, EmailStatus.SUCCESS);
        EmailLog ordinary = new EmailLog(null, "", new String[] {"recipient@example.invalid"}, "Subject", "Body",
                EmailStatus.FAILED);
        ordinary.setDemographic(demographic);
        ordinary.setProvider(provider);
        when(emailLogDao.getEmailStatusByDateDemographicSenderStatus(any(), any(), nullable(String.class),
                nullable(String.class), nullable(String.class))).thenReturn(List.of(invitation, ordinary));

        List<EmailStatusResult> results = emailManager.getEmailStatusByDateDemographicSenderStatus(
                loggedInInfo, "2026-07-16", "2026-07-16", null, null, null);

        assertThat(results).hasSize(2);
        EmailStatusResult invitationResult = results.stream()
                .filter(result -> result.getStatus() == EmailStatus.SUCCESS).findFirst().orElseThrow();
        EmailStatusResult ordinaryResult = results.stream()
                .filter(result -> result.getStatus() == EmailStatus.FAILED).findFirst().orElseThrow();
        assertThat(invitationResult.getPortalInviteDemographicNo()).isEqualTo(123);
        assertThat(invitationResult.isResolvable()).isFalse();
        assertThat(ordinaryResult.getPortalInviteDemographicNo()).isNull();
        assertThat(ordinaryResult.isResolvable()).isTrue();
    }

    /** #5887: Manage Emails labels the reminder job's emails, and its Type filter reaches the query. */
    @Test
    @DisplayName("should label appointment reminders and pass the Type filter to the query")
    void shouldLabelAppointmentReminders_andFilterByType() {
        EmailLog reminder = new EmailLog(null, "", new String[] {"patient@example.invalid"},
                "Appointment reminder: FAKE Clinic", "Body", EmailStatus.SUCCESS);
        injectDependency(reminder, "id", 51);
        reminder.setDemographic(demographic);
        reminder.setProvider(provider);
        reminder.setTransactionType(TransactionType.APPOINTMENT_REMINDER);
        when(emailLogDao.getEmailStatusByDateDemographicSenderStatusType(any(), any(), nullable(String.class),
                nullable(String.class), nullable(String.class), eq(TransactionType.APPOINTMENT_REMINDER)))
                .thenReturn(List.of(reminder));

        List<EmailStatusResult> results = emailManager.getEmailStatusByDateDemographicSenderStatus(
                loggedInInfo, "2026-11-12", "2026-11-12", null, null, null, TransactionType.APPOINTMENT_REMINDER);

        assertThat(results).singleElement().satisfies(result -> assertThat(result.isAppointmentReminder()).isTrue());
        verify(emailLogDao, never()).getEmailStatusByDateDemographicSenderStatus(any(), any(), nullable(String.class),
                nullable(String.class), nullable(String.class));
    }

    private EmailLog portalInvitation(int id, EmailStatus status) {
        EmailLog emailLog = new EmailLog(null, "", new String[] {"patient@example.invalid"},
                "Your patient portal invitation", "Body", status);
        injectDependency(emailLog, "id", id);
        emailLog.setDemographic(demographic);
        emailLog.setProvider(provider);
        emailLog.setTransactionType(TransactionType.PORTAL_INVITE);
        return emailLog;
    }

    private static EmailLog stale(EmailLog emailLog) {
        emailLog.setTimestamp(new Date(
                System.currentTimeMillis() - EmailManager.PENDING_RESOLUTION_MIN_AGE_MILLIS - 60_000));
        return emailLog;
    }

    /** Records that the invitation delivery which sent email row {@code emailLogId} stands in {@code state}. */
    private void deliveryFor(int emailLogId, PatientPortalInviteDelivery.State state) {
        PatientPortalInviteDelivery delivery = new PatientPortalInviteDelivery("inv-" + emailLogId, 123, "clinic",
                "https://portal-api.example", PatientPortalInviteDelivery.Channel.EMAIL, null, "999998");
        delivery.setState(state);
        delivery.setEmailLogId(emailLogId);
        when(inviteDeliveries.findByEmailLogId(emailLogId)).thenReturn(delivery);
    }

    @Test
    @DisplayName("should report conflict when compare-and-set resolution loses a race")
    void shouldReportConflict_whenResolutionLosesRace() {
        EmailLog failed = mock(EmailLog.class);
        when(failed.getId()).thenReturn(42);
        when(failed.getStatus()).thenReturn(EmailStatus.FAILED);
        when(failed.getTimestamp()).thenReturn(new Date());
        when(emailLogDao.find((Object) 42)).thenReturn(failed);
        when(emailLogDao.transitionEmailStatus(
                eq(42), eq(EmailStatus.FAILED), eq(EmailStatus.RESOLVED),
                nullable(String.class), any(Date.class))).thenReturn(0);

        assertThat(emailManager.resolveEmailStatus(loggedInInfo, 42))
                .isEqualTo(EmailManager.EmailResolutionResult.CONFLICT);

        verify(failed, never()).setStatus(EmailStatus.RESOLVED);
    }

    @Test
    @DisplayName("should not overwrite a concurrent manual resolution with transport completion")
    void shouldKeepPersistedStatus_whenTransportTransitionLosesRace() {
        EmailLog sending = mock(EmailLog.class);
        when(sending.getId()).thenReturn(42);
        when(sending.getStatus()).thenReturn(EmailStatus.PENDING);
        EmailLog resolved = mock(EmailLog.class);
        when(resolved.getId()).thenReturn(42);
        when(resolved.getStatus()).thenReturn(EmailStatus.RESOLVED);
        when(resolved.getErrorMessage()).thenReturn("original diagnostic");
        Date resolvedTimestamp = new Date(1_700_000_000_000L);
        when(resolved.getTimestamp()).thenReturn(resolvedTimestamp);
        when(emailLogDao.transitionEmailStatus(
                eq(42), eq(EmailStatus.PENDING), eq(EmailStatus.FAILED),
                eq("SMTP rejected patient@example.invalid"), any(Date.class))).thenReturn(0);
        when(emailLogDao.find((Object) 42)).thenReturn(resolved);

        EmailLog result = emailManager.updateEmailStatus(
                loggedInInfo, sending, EmailStatus.FAILED,
                "SMTP rejected patient@example.invalid");

        assertThat(result).isSameAs(sending);
        verify(sending).setStatus(EmailStatus.RESOLVED);
        verify(sending).setErrorMessage("original diagnostic");
        verify(sending).setTimestamp(resolvedTimestamp);
        ArgumentCaptor<OscarLog> auditCaptor = ArgumentCaptor.forClass(OscarLog.class);
        verify(oscarLogDao).persist(auditCaptor.capture());
        assertThat(auditCaptor.getValue().getAction())
                .isEqualTo("EmailManager.transportOutcomeAfterResolution");
        assertThat(auditCaptor.getValue().getContentId()).isEqualTo("42");
        assertThat(auditCaptor.getValue().getData())
                .isEqualTo("transportOutcome=FAILED; diagnosticPresent=true")
                .doesNotContain("patient@example.invalid");
    }

    @Test
    @DisplayName("should preserve accepted transport outcome when resolution wins the status race")
    void shouldPreserveAcceptedOutcome_whenResolutionWinsStatusRace() {
        EmailData emailData = emailData(123);
        when(emailConfigDao.findActiveEmailConfigById(123)).thenReturn(activeSenderConfig());
        EmailLog resolved = mock(EmailLog.class);
        when(resolved.getStatus()).thenReturn(EmailStatus.RESOLVED);
        when(resolved.getTimestamp()).thenReturn(new Date());
        when(emailLogDao.transitionEmailStatus(
                nullable(Integer.class), eq(EmailStatus.PENDING), eq(EmailStatus.SUCCESS),
                eq(""), any(Date.class))).thenReturn(0);
        when(emailLogDao.find(nullable(Integer.class))).thenReturn(resolved);

        EmailSendResult result;
        try (MockedConstruction<EmailSender> ignored = mockConstruction(EmailSender.class)) {
            result = emailManager.sendEmailWithResult(loggedInInfo, emailData);
        }

        assertThat(result.isTransportAccepted()).isTrue();
        assertThat(result.isTransportOutcomeRecorded()).isFalse();
        assertThat(result.getEmailLog().getStatus()).isEqualTo(EmailStatus.RESOLVED);
    }

    @Test
    @DisplayName("should return email status result when sender config association is missing")
    void shouldReturnEmailStatusResult_whenSenderConfigAssociationIsMissing() {
        EmailLog emailLog = new EmailLog(null, "", new String[] {"recipient@example.invalid"}, "Subject", "Body", EmailStatus.FAILED);
        emailLog.setDemographic(demographic);
        emailLog.setProvider(provider);
        emailLog.setErrorMessage(EmailManager.SENDER_CONFIG_MISCONFIGURATION_ERROR);
        when(emailLogDao.getEmailStatusByDateDemographicSenderStatus(any(), any(), nullable(String.class), nullable(String.class), nullable(String.class)))
                .thenReturn(Collections.singletonList(emailLog));

        List<EmailStatusResult> results = emailManager.getEmailStatusByDateDemographicSenderStatus(loggedInInfo, "2026-07-16", "2026-07-16", null, null, "FAILED");

        assertThat(results).hasSize(1);
        EmailStatusResult result = results.get(0);
        assertThat(result.getSenderFullName()).isEqualTo("Unknown Sender");
        assertThat(result.getSenderEmail()).isEmpty();
        assertThat(result.getStatus()).isEqualTo(EmailStatus.FAILED);
        assertThat(result.getErrorMessage()).isEqualTo(EmailManager.SENDER_CONFIG_MISCONFIGURATION_ERROR);
    }

    @Test
    @DisplayName("should include alias for email status result when demographic has legal name")
    void shouldIncludeAlias_whenEmailStatusDemographicHasLegalName() {
        demographic.setAlias("  CJ Patient  ");
        EmailLog emailLog = new EmailLog(null, "", new String[] {"recipient@example.invalid"}, "Subject", "Body", EmailStatus.FAILED);
        emailLog.setDemographic(demographic);
        emailLog.setProvider(provider);
        emailLog.setErrorMessage(EmailManager.SENDER_CONFIG_MISCONFIGURATION_ERROR);
        when(emailLogDao.getEmailStatusByDateDemographicSenderStatus(any(), any(), nullable(String.class), nullable(String.class), nullable(String.class)))
                .thenReturn(Collections.singletonList(emailLog));

        List<EmailStatusResult> results = emailManager.getEmailStatusByDateDemographicSenderStatus(loggedInInfo, "2026-07-16", "2026-07-16", null, null, "FAILED");

        assertThat(results).hasSize(1);
        EmailStatusResult result = results.get(0);
        assertThat(result.getRecipientFirstName()).isEqualTo("Patient");
        assertThat(result.getRecipientLastName()).isEqualTo("Example (CJ Patient)");
        assertThat(result.getRecipientFullName()).isEqualTo("Patient Example (CJ Patient)");
    }

    @Test
    @DisplayName("should use alias for email status result when demographic has no legal name")
    void shouldUseAlias_whenEmailStatusDemographicHasNoLegalName() {
        Demographic aliasOnlyDemographic = new Demographic();
        aliasOnlyDemographic.setAlias("  CJ Patient  ");
        EmailLog emailLog = new EmailLog(null, "", new String[] {"recipient@example.invalid"}, "Subject", "Body", EmailStatus.FAILED);
        emailLog.setDemographic(aliasOnlyDemographic);
        emailLog.setProvider(provider);
        emailLog.setErrorMessage(EmailManager.SENDER_CONFIG_MISCONFIGURATION_ERROR);
        when(emailLogDao.getEmailStatusByDateDemographicSenderStatus(any(), any(), nullable(String.class), nullable(String.class), nullable(String.class)))
                .thenReturn(Collections.singletonList(emailLog));

        List<EmailStatusResult> results = emailManager.getEmailStatusByDateDemographicSenderStatus(loggedInInfo, "2026-07-16", "2026-07-16", null, null, "FAILED");

        assertThat(results).hasSize(1);
        EmailStatusResult result = results.get(0);
        assertThat(result.getRecipientFirstName()).isEmpty();
        assertThat(result.getRecipientLastName()).isEqualTo("(CJ Patient)");
        assertThat(result.getRecipientFullName()).isEqualTo("(CJ Patient)");
    }

    @Test
    void shouldWarnWithoutRetrying_whenChartNoteFailsAfterAcceptance() {
        EmailData data = emailData(123);
        data.setChartDisplayOption(ChartDisplayOption.WITH_FULL_NOTE);
        when(emailConfigDao.findActiveEmailConfigById(123)).thenReturn(activeSenderConfig());
        EmailManager manager = spy(emailManager);
        doThrow(new IllegalStateException("chart unavailable"))
                .when(manager).addEmailNote(eq(loggedInInfo), any(EmailLog.class));
        try (MockedConstruction<EmailSender> ignored = mockConstruction(EmailSender.class)) {
            EmailSendResult result = manager.sendEmailWithResult(loggedInInfo, data);
            assertThat(result.isTransportAccepted()).isTrue();
            assertThat(result.isTransportOutcomeRecorded()).isTrue();
            assertThat(result.isFollowUpRequired()).isTrue();
            verify(ignored.constructed().get(0)).sendPrepared();
        } catch (EmailSendingException e) {
            throw new AssertionError(e);
        }
    }

    private void assertMisconfiguredSenderFailure(EmailLog result) {
        assertThat(result.getStatus()).isEqualTo(EmailStatus.FAILED);
        assertThat(result.getErrorMessage()).isEqualTo(EmailManager.SENDER_CONFIG_MISCONFIGURATION_ERROR);
        assertThat(result.getEmailConfig()).isNull();
    }

    private EmailConfig activeSenderConfig() {
        EmailConfig emailConfig = new EmailConfig(
                EmailConfig.EmailType.SMTP,
                EmailConfig.EmailProvider.LOCAL,
                "sender@example.invalid");
        emailConfig.setActive(true);
        return emailConfig;
    }

    private EmailData emailData(Integer senderConfigId) {
        EmailData emailData = new EmailData();
        emailData.setSenderConfigId(senderConfigId);
        emailData.setRecipients(new String[] {"recipient@example.invalid"});
        emailData.setSubject("Subject");
        emailData.setBody("Body");
        emailData.setEncryptedMessage("");
        emailData.setPassword("");
        emailData.setPasswordClue("");
        emailData.setIsEncrypted(false);
        emailData.setIsAttachmentEncrypted(false);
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
