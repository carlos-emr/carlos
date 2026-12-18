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

import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.EmailConfigDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.EmailLogDaoImpl;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.EmailAttachment;
import io.github.carlos_emr.carlos.commn.model.EmailConfig;
import io.github.carlos_emr.carlos.commn.model.EmailLog;
import io.github.carlos_emr.carlos.commn.model.OutboundEmailArchive;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.email.archive.OutboundEmailArchiveDto;
import io.github.carlos_emr.carlos.email.core.EmailData;
import io.github.carlos_emr.carlos.email.core.EmailDocumentManifestComposer;
import io.github.carlos_emr.carlos.email.core.EmailSender;
import io.github.carlos_emr.carlos.email.core.PdfAttachmentSigningService;
import io.github.carlos_emr.carlos.email.core.PdfSignatureService;
import io.github.carlos_emr.carlos.email.helpers.APISendGridEmailSender;
import io.github.carlos_emr.carlos.email.helpers.SMTPEmailSender;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.util.PdfSigningTestSupport;
import io.github.carlos_emr.carlos.utility.EmailSendingException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PDFSigningConfig;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;
import org.springframework.mail.javamail.JavaMailSender;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("EmailManager outbound archive")
@Tag("unit")
class EmailManagerOutboundArchiveUnitTest extends CarlosUnitTestBase {

    private static final String PROVIDER_NO = "999998";

    private EmailConfigDaoImpl emailConfigDao;
    private EmailLogDaoImpl emailLogDao;
    private SecurityInfoManager securityInfoManager;
    private OutboundEmailArchiveService outboundEmailArchiveService;
    private JavaMailSender javaMailSender;
    private LoggedInInfo loggedInInfo;
    private EmailManager emailManager;
    private EmailDocumentManifestComposer documentManifestComposer;
    private PdfSignatureService pdfSignatureService;

    @BeforeEach
    void setUp() {
        emailConfigDao = mock(EmailConfigDaoImpl.class);
        emailLogDao = mock(EmailLogDaoImpl.class);
        securityInfoManager = mock(SecurityInfoManager.class);
        outboundEmailArchiveService = mock(OutboundEmailArchiveService.class);
        javaMailSender = mock(JavaMailSender.class);
        loggedInInfo = mock(LoggedInInfo.class);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(NioFileManager.class, mock(NioFileManager.class));
        registerMock(JavaMailSender.class, javaMailSender);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_email", SecurityInfoManager.WRITE, null)).thenReturn(true);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn(PROVIDER_NO);

        var consentResolver = mock(io.github.carlos_emr.carlos.email.core.EmailConsentResolver.class);
        when(consentResolver.resolve(any(), any())).thenReturn(
                new io.github.carlos_emr.carlos.email.core.EmailConsentResult("Email",
                        EmailLog.EmailConsentStatus.OPT_IN, null, null));
        // Only the tests that turn PDF signing on reach the signer; their PDFs carry no manifest.
        // The signing service itself is real, so these send-level tests pin the call site through
        // its injected seam rather than through static mocks (carlos-emr/carlos#3851).
        documentManifestComposer = mock(EmailDocumentManifestComposer.class);
        when(documentManifestComposer.forSend(any(), any()))
                .thenReturn(EmailDocumentManifestComposer.AttachmentManifests.NONE);
        pdfSignatureService = mock(PdfSignatureService.class);
        when(pdfSignatureService.currentConfiguration()).thenReturn(PdfSigningTestSupport.disabledConfig());
        emailManager = new EmailManager(consentResolver,
                new io.github.carlos_emr.carlos.email.core.EmailSenderFactory(), securityInfoManager,
                outboundEmailArchiveService,
                new PdfAttachmentSigningService(documentManifestComposer, pdfSignatureService));
        injectDependency(emailManager, "oscarLogDao", mock(io.github.carlos_emr.carlos.commn.dao.OscarLogDao.class));
        when(emailLogDao.transitionEmailStatus(any(), any(), any(), any(), any())).thenReturn(1);
        injectDependency(emailManager, "clinicFooterService", io.github.carlos_emr.carlos.email.core.ConfiguredClinicFooterFixture.service());
        injectDependency(emailManager, "emailConfigDao", emailConfigDao);
        injectDependency(emailManager, "emailLogDao", emailLogDao);
        injectDependency(emailManager, "caseManagementManager", mock(CaseManagementManager.class));
        injectDependency(emailManager, "demographicManager", mockDemographicManager());
        injectDependency(emailManager, "documentAttachmentManager", mock(DocumentAttachmentManager.class));
        injectDependency(emailManager, "programManager", mock(ProgramManager.class));
        injectDependency(emailManager, "providerManager", mockProviderManager());
        injectDependency(emailManager, "securityInfoManager", securityInfoManager);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    @Tag("integration")
    void shouldCommitArchiveBeforeTransport_whenCallerTransactionRollsBack(boolean compatibilityApi) throws Exception {
        var dataSource = new org.springframework.jdbc.datasource.DriverManagerDataSource(
                "jdbc:h2:mem:smtp_archive_" + java.util.UUID.randomUUID() + ";DB_CLOSE_DELAY=-1", "sa", "");
        var jdbc = new org.springframework.jdbc.core.JdbcTemplate(dataSource);
        jdbc.execute("CREATE TABLE archive_capture (id INT PRIMARY KEY)");
        var manager = new org.springframework.jdbc.datasource.DataSourceTransactionManager(dataSource);
        var transaction = new org.springframework.transaction.support.TransactionTemplate(manager);
        var factory = new org.springframework.aop.framework.ProxyFactory(emailManager);
        factory.setProxyTargetClass(true);
        factory.addAdvice(new org.springframework.transaction.interceptor.TransactionInterceptor(manager,
                new org.springframework.transaction.annotation.AnnotationTransactionAttributeSource()));
        EmailManager proxiedManager = (EmailManager) factory.getProxy();
        when(emailConfigDao.findActiveEmailConfigById(12)).thenReturn(smtpEmailConfig());
        doAnswer(invocation -> {
            injectDependency(invocation.getArgument(0), "id", 71);
            return null;
        }).when(emailLogDao).persistForCurrentRecipients(any(EmailLog.class));
        doAnswer(invocation -> transaction.execute(status -> {
            jdbc.update("INSERT INTO archive_capture(id) VALUES (?)", 71);
            return null;
        })).when(outboundEmailArchiveService).archive(eq(loggedInInfo), any(OutboundEmailArchiveDto.class));

        try (MockedConstruction<SMTPEmailSender> smtpSenders = mockConstruction(SMTPEmailSender.class,
                (sender, context) -> {
                    when(sender.prepareArtifactBytes()).thenReturn("message".getBytes(StandardCharsets.UTF_8));
                    doAnswer(invocation -> {
                        assertThat(org.springframework.transaction.support.TransactionSynchronizationManager
                                .isActualTransactionActive()).isFalse();
                        // A separate connection can see the row only after the archive transaction commits.
                        try (var connection = dataSource.getConnection();
                                var statement = connection.createStatement();
                                var rows = statement.executeQuery("SELECT COUNT(*) FROM archive_capture")) {
                            assertThat(rows.next()).isTrue();
                            assertThat(rows.getInt(1)).isEqualTo(1);
                        }
                        return null;
                    }).when(sender).sendPrepared();
                })) {
            transaction.executeWithoutResult(status -> {
                if (compatibilityApi) {
                    proxiedManager.sendEmail(loggedInInfo, emailData());
                } else {
                    proxiedManager.sendEmailWithResult(loggedInInfo, emailData());
                }
                status.setRollbackOnly();
            });
            verify(smtpSenders.constructed().get(0)).sendPrepared();
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM archive_capture", Integer.class)).isEqualTo(1);
        } finally {
            jdbc.execute("SHUTDOWN");
        }
    }

    @Test
    void shouldFreezeClinicAcrossPreparedArchiveGateAndActualMimeTransport() throws Exception {
        var clinic = mock(io.github.carlos_emr.carlos.email.core.ClinicEmailFooterService.class);
        var oldLogo = new io.github.carlos_emr.carlos.email.core.EmailInlineImage(
                "old-clinic@carlos", "image/png", new byte[]{1, 2, 3});
        var original = new io.github.carlos_emr.carlos.email.core.ClinicEmailFooterSnapshot("<b>Old Clinic</b>", oldLogo);
        var current = new java.util.concurrent.atomic.AtomicReference<>(original);
        when(clinic.snapshot()).thenAnswer(invocation -> current.get());
        injectDependency(emailManager, "clinicFooterService", clinic);
        when(emailConfigDao.findActiveEmailConfigById(12)).thenReturn(smtpEmailConfig());
        doAnswer(invocation -> { injectDependency(invocation.getArgument(0), "id", 88);
            return null;
        })
                .when(emailLogDao).persistForCurrentRecipients(any(EmailLog.class));
        var capturedMime = new java.util.concurrent.atomic.AtomicReference<byte[]>();
        var mail = new org.springframework.mail.javamail.JavaMailSenderImpl() {
            @Override
            public void send(jakarta.mail.internet.MimeMessage message) {
                try {
                    var out = new java.io.ByteArrayOutputStream();
                    // Match the real SMTP transport's newline framing in this sender double.
                    message.writeTo(new org.eclipse.angus.mail.util.CRLFOutputStream(out));
                    capturedMime.set(out.toByteArray());
                } catch (Exception failure) { throw new AssertionError(failure); }
            }
        };
        var factory = new io.github.carlos_emr.carlos.email.core.EmailSenderFactory() {
            @Override
            public EmailSender create(LoggedInInfo user, EmailConfig config, EmailData data) {
                var transport = new SMTPEmailSender(user, config, data.getRecipients(), data.getSubject(),
                        data.getTransmittedBody(), List.of()) {
                    @Override
                    protected JavaMailSender createTLSMailSender(EmailConfig ignored) { return mail; }
                };
                transport.setFormattedVersion(data.getTransmittedHtml(), data.getFooterLogo());
                return new EmailSender(user, config, data) {
                    @Override
                    public OutboundEmailArchiveDto prepareOutboundArchive(EmailLog log)
                            throws EmailSendingException {
                        var dto = new OutboundEmailArchiveDto();
                        dto.setEmailLog(log);
                        dto.setArtifactBytes(transport.prepareArtifactBytes());
                        dto.setArtifactType(transport.getArchiveArtifactType());
                        dto.setFileName(transport.getArchiveFileName(log));
                        dto.setContentType(transport.getArchiveContentType());
                        dto.setAttachments(List.of());
                        return dto;
                    }
                    @Override public void sendPrepared() throws EmailSendingException { transport.sendPrepared(); }
                    @Override public void discardPrepared() { transport.discardPrepared(); }
                };
            }
        };
        injectDependency(emailManager, "emailSenderFactory", factory);
        EmailData data = emailData();
        data.setFooter("<i>Personal</i>");
        data.setClinicFooterSnapshot(original);
        var result = emailManager.sendEmailWithResult(loggedInInfo, data, log -> {
            var archive = ArgumentCaptor.forClass(OutboundEmailArchiveDto.class);
            try {
                verify(outboundEmailArchiveService).archive(eq(loggedInInfo), archive.capture());
            } catch (IOException impossible) {
                throw new AssertionError(impossible);
            }
            assertThat(archive.getValue().getArtifactBytes()).isNotEmpty();
            assertThat(capturedMime.get()).isNull();
            current.set(new io.github.carlos_emr.carlos.email.core.ClinicEmailFooterSnapshot("New Clinic", null));
            oldLogo.bytes()[0] = 99;
        });
        assertThat(result.isTransportAccepted()).isTrue();
        assertThat(result.getEmailLog().getFooter()).contains("Personal", "Old Clinic").doesNotContain("New Clinic");
        var archive = ArgumentCaptor.forClass(OutboundEmailArchiveDto.class);
        verify(outboundEmailArchiveService).archive(eq(loggedInInfo), archive.capture());
        assertThat(capturedMime.get()).isEqualTo(archive.getValue().getArtifactBytes());
        var mime = new jakarta.mail.internet.MimeMessage(jakarta.mail.Session.getInstance(new java.util.Properties()),
                new java.io.ByteArrayInputStream(capturedMime.get()));
        var parts = new ArrayList<String>();
        var logos = new ArrayList<byte[]>();
        collectMimeParts(mime, parts, logos);
        assertThat(parts).hasSize(2).allSatisfy(text -> {
            assertThat(text).contains("Personal", "Old Clinic").doesNotContain("New Clinic");
            assertThat(text.indexOf("Personal")).isLessThan(text.indexOf("Old Clinic"));
        });
        assertThat(logos).hasSize(1);
        assertThat(logos.get(0)).containsExactly((byte) 1, (byte) 2, (byte) 3);
        verify(clinic, org.mockito.Mockito.times(1)).snapshot();
    }

    private static void collectMimeParts(jakarta.mail.Part part, List<String> text, List<byte[]> logos)
            throws Exception {
        if (part.isMimeType("multipart/*")) {
            var multi = (jakarta.mail.Multipart) part.getContent();
            for (int i = 0; i < multi.getCount(); i++) collectMimeParts(multi.getBodyPart(i), text, logos);
        } else if (part.isMimeType("text/plain") || part.isMimeType("text/html")) {
            text.add((String) part.getContent());
        } else if (part.isMimeType("image/png")) {
            assertThat(part.getHeader("Content-ID")).containsExactly("<old-clinic@carlos>");
            logos.add(part.getInputStream().readAllBytes());
        }
    }

    @Test
    void shouldAcceptUnencryptedSmtp_whenOptionalMessageFieldsAreOmitted() throws Exception {
        when(emailConfigDao.findActiveEmailConfigById(12)).thenReturn(smtpEmailConfig());
        doAnswer(invocation -> {
            injectDependency(invocation.getArgument(0), "id", 72);
            return null;
        }).when(emailLogDao).persistForCurrentRecipients(any(EmailLog.class));
        // Omitted fields do not invoke EmailData's null-normalizing setters.
        EmailData data = new EmailData();
        data.setSenderConfigId(12);
        data.setDemographicNo(123);
        data.setProviderNo(PROVIDER_NO);
        data.setRecipients(new String[]{"patient@example.test"});
        data.setSubject("Optional fields");
        data.setBody("Body");
        try (MockedConstruction<SMTPEmailSender> helpers = mockConstruction(SMTPEmailSender.class,
                (helper, context) -> when(helper.prepareArtifactBytes())
                        .thenReturn("message".getBytes(StandardCharsets.UTF_8)))) {
            var result = emailManager.sendEmailWithResult(loggedInInfo, data);

            assertThat(result.getTransportOutcome()).isEqualTo(
                    io.github.carlos_emr.carlos.email.core.EmailSendResult.TransportOutcome.ACCEPTED);
            assertThat(result.getEmailLog().getEncryptedMessage()).isEmpty();
            assertThat(result.getEmailLog().getInternalComment()).isEmpty();
            verify(helpers.constructed().get(0)).sendPrepared();
        }
    }

    @Test
    @DisplayName("should mark SMTP email failed when archive creation fails before send")
    void shouldMarkSmtpEmailFailed_whenArchiveCreationFailsBeforeSend() throws Exception {
        EmailConfig emailConfig = smtpEmailConfig();
        when(emailConfigDao.findActiveEmailConfigById(12)).thenReturn(emailConfig);
        doAnswer(invocation -> {
            EmailLog emailLog = invocation.getArgument(0);
            injectDependency(emailLog, "id", 44);
            return null;
        }).when(emailLogDao).persistForCurrentRecipients(any(EmailLog.class));
        doThrow(new IOException("archive unavailable"))
                .when(outboundEmailArchiveService).archive(eq(loggedInInfo), any(OutboundEmailArchiveDto.class));

        // Isolated behind MockedConstruction like every sibling test. Left unmocked, this
        // depends on the real SMTPEmailSender parsing config JSON and serializing a
        // MimeMessage, so a change in that unrelated path would fail this test for the wrong
        // reason and its assertion would exercise a different branch than intended.
        try (MockedConstruction<SMTPEmailSender> smtpSenders = mockSmtpSenders(
                (smtpSender, context) -> when(smtpSender.prepareArtifactBytes())
                        .thenReturn("prepared message".getBytes(StandardCharsets.UTF_8)))) {

            EmailLog emailLog = emailManager.sendEmail(loggedInInfo, emailData());

            assertThat(emailLog.getStatus()).isEqualTo(EmailLog.EmailStatus.FAILED);
            assertThat(emailLog.getErrorMessage()).isEqualTo("Failed to archive outbound email (I/O failure)");
            ArgumentCaptor<OutboundEmailArchiveDto> archiveCaptor = ArgumentCaptor.forClass(OutboundEmailArchiveDto.class);
            verify(outboundEmailArchiveService).archive(eq(loggedInInfo), archiveCaptor.capture());
            assertThat(archiveCaptor.getValue().getContentType()).isEqualTo("message/rfc822");
            verifyNoInteractions(javaMailSender);
            verify(emailLogDao).transitionEmailStatus(44, EmailLog.EmailStatus.PENDING, EmailLog.EmailStatus.FAILED, "Failed to archive outbound email (I/O failure)", emailLog.getTimestamp());
        }
    }

    @Test
    @DisplayName("should report a definite archive failure when archive creation throws an unchecked exception")
    void shouldReportDefiniteArchiveFailure_whenArchiveCreationThrowsUnchecked() throws Exception {
        when(emailConfigDao.findActiveEmailConfigById(12)).thenReturn(smtpEmailConfig());
        stubPersistedEmailLogId(51);
        doThrow(new IllegalStateException("archive store unavailable"))
                .when(outboundEmailArchiveService).archive(eq(loggedInInfo), any(OutboundEmailArchiveDto.class));

        try (MockedConstruction<SMTPEmailSender> smtpSenders = mockSmtpSenders(
                (smtpSender, context) -> when(smtpSender.prepareArtifactBytes())
                        .thenReturn("prepared message".getBytes(StandardCharsets.UTF_8)))) {

            EmailLog emailLog = emailManager.sendEmail(loggedInInfo, emailData());

            // Nothing was dispatched, so this must not fall through to sendWithArchive's
            // catch-all and be reported as "the transport did not confirm". That wording is
            // reserved for a fault inside sendPrepared(), where the outcome really is unknown.
            assertThat(emailLog.getStatus()).isEqualTo(EmailLog.EmailStatus.FAILED);
            assertThat(emailLog.getErrorMessage()).startsWith("Failed to archive outbound email");
            verify(smtpSenders.constructed().get(0), never()).sendPrepared();
            verifyNoInteractions(javaMailSender);
            verify(outboundEmailArchiveService, never()).recordSendOutcome(any(), any(), any());
        }
    }

    @Test
    @DisplayName("should archive SMTP email before sending prepared message")
    void shouldArchiveSmtpEmail_beforeSendingPreparedMessage() throws Exception {
        EmailConfig emailConfig = smtpEmailConfig();
        when(emailConfigDao.findActiveEmailConfigById(12)).thenReturn(emailConfig);
        doAnswer(invocation -> {
            EmailLog emailLog = invocation.getArgument(0);
            injectDependency(emailLog, "id", 45);
            return null;
        }).when(emailLogDao).persistForCurrentRecipients(any(EmailLog.class));

        try (MockedConstruction<SMTPEmailSender> smtpSenders = mockSmtpSenders(
                (smtpSender, context) -> when(smtpSender.prepareArtifactBytes())
                        .thenReturn("prepared message".getBytes(StandardCharsets.UTF_8)))) {

            EmailLog emailLog = emailManager.sendEmail(loggedInInfo, emailData());

            assertThat(emailLog.getStatus()).isEqualTo(EmailLog.EmailStatus.SUCCESS);
            assertThat(smtpSenders.constructed()).hasSize(1);
            SMTPEmailSender smtpSender = smtpSenders.constructed().get(0);
            verify(smtpSender).prepareArtifactBytes();
            org.mockito.InOrder archiveBeforeSend = inOrder(outboundEmailArchiveService, smtpSender);
            archiveBeforeSend.verify(outboundEmailArchiveService)
                    .archive(eq(loggedInInfo), any(OutboundEmailArchiveDto.class));
            archiveBeforeSend.verify(smtpSender).sendPrepared();
            verify(emailLogDao).transitionEmailStatus(45, EmailLog.EmailStatus.PENDING, EmailLog.EmailStatus.SUCCESS, "", emailLog.getTimestamp());
        }
    }

    @Test
    @DisplayName("should advance the archive to accepted when the transport takes the message")
    void shouldAdvanceArchiveToAccepted_whenTransportTakesTheMessage() throws Exception {
        when(emailConfigDao.findActiveEmailConfigById(12)).thenReturn(smtpEmailConfig());
        stubPersistedEmailLogId(46);
        stubArchiveWithId(91);

        try (MockedConstruction<SMTPEmailSender> smtpSenders = mockSmtpSenders(
                (smtpSender, context) -> when(smtpSender.prepareArtifactBytes())
                        .thenReturn("prepared message".getBytes(StandardCharsets.UTF_8)))) {

            emailManager.sendEmail(loggedInInfo, emailData());

            // ATTEMPTED must be written before the transport runs, so a crash mid-dispatch leaves
            // an unresolved attempt rather than a row that looks like it was never sent.
            // EmailLog is authoritative, so its SUCCESS lands before the archive's ACCEPTED: the
            // archive write takes a row lock and must not hold an accepted send at PENDING.
            org.mockito.InOrder lifecycle = inOrder(outboundEmailArchiveService,
                    smtpSenders.constructed().get(0), emailLogDao);
            lifecycle.verify(outboundEmailArchiveService)
                    .recordSendOutcome(loggedInInfo, 91, OutboundEmailArchiveService.SendOutcome.ATTEMPTED);
            lifecycle.verify(smtpSenders.constructed().get(0)).sendPrepared();
            lifecycle.verify(emailLogDao).transitionEmailStatus(eq(46), eq(EmailLog.EmailStatus.PENDING),
                    eq(EmailLog.EmailStatus.SUCCESS), any(), any());
            lifecycle.verify(outboundEmailArchiveService)
                    .recordSendOutcome(loggedInInfo, 91, OutboundEmailArchiveService.SendOutcome.ACCEPTED);
        }
    }

    @Test
    @DisplayName("should still dispatch when the attempt marker cannot be written")
    void shouldStillDispatch_whenAttemptMarkerCannotBeWritten() throws Exception {
        when(emailConfigDao.findActiveEmailConfigById(12)).thenReturn(smtpEmailConfig());
        stubPersistedEmailLogId(52);
        stubArchiveWithId(95);
        // Bookkeeping ahead of the transport must not become a reason the email never leaves.
        doThrow(new IllegalStateException("archive row locked"))
                .when(outboundEmailArchiveService)
                .recordSendOutcome(loggedInInfo, 95, OutboundEmailArchiveService.SendOutcome.ATTEMPTED);

        try (MockedConstruction<SMTPEmailSender> smtpSenders = mockSmtpSenders(
                (smtpSender, context) -> when(smtpSender.prepareArtifactBytes())
                        .thenReturn("prepared message".getBytes(StandardCharsets.UTF_8)))) {

            EmailLog emailLog = emailManager.sendEmail(loggedInInfo, emailData());

            verify(smtpSenders.constructed().get(0)).sendPrepared();
            assertThat(emailLog.getStatus()).isEqualTo(EmailLog.EmailStatus.SUCCESS);
        }
    }

    @Test
    @DisplayName("should record an archive send failure when the transport refuses on authorization")
    void shouldRecordArchiveSendFailure_whenTransportRefusesOnAuthorization() throws Exception {
        when(emailConfigDao.findActiveEmailConfigById(12)).thenReturn(smtpEmailConfig());
        stubPersistedEmailLogId(53);
        stubArchiveWithId(96);

        try (MockedConstruction<SMTPEmailSender> smtpSenders = mockSmtpSenders(
                (smtpSender, context) -> {
                    when(smtpSender.prepareArtifactBytes())
                            .thenReturn("prepared message".getBytes(StandardCharsets.UTF_8));
                    doThrow(new SecurityException("missing required sec object (_email)"))
                            .when(smtpSender).sendPrepared();
                })) {

            EmailData emailData = emailData();

            assertThatThrownBy(() -> emailManager.sendEmail(loggedInInfo, emailData))
                    .isInstanceOf(SecurityException.class);

            // The privilege check runs before hand-off, so this refusal is a definite failure.
            verify(outboundEmailArchiveService)
                    .recordSendOutcome(loggedInInfo, 96, OutboundEmailArchiveService.SendOutcome.FAILED);
        }
    }

    @Test
    @DisplayName("should leave the archive at attempted when the transport fails unchecked")
    void shouldLeaveArchiveAtAttempted_whenTransportFailsUnchecked() throws Exception {
        when(emailConfigDao.findActiveEmailConfigById(12)).thenReturn(smtpEmailConfig());
        stubPersistedEmailLogId(54);
        stubArchiveWithId(97);

        try (MockedConstruction<SMTPEmailSender> smtpSenders = mockSmtpSenders(
                (smtpSender, context) -> {
                    when(smtpSender.prepareArtifactBytes())
                            .thenReturn("prepared message".getBytes(StandardCharsets.UTF_8));
                    doThrow(new IllegalStateException("connection dropped mid-transfer"))
                            .when(smtpSender).sendPrepared();
                })) {

            emailManager.sendEmail(loggedInInfo, emailData());

            // An unclassified fault inside the transport proves nothing either way, so neither
            // outcome may be asserted: the row keeps ATTEMPTED, which reads as "not known".
            verify(outboundEmailArchiveService)
                    .recordSendOutcome(loggedInInfo, 97, OutboundEmailArchiveService.SendOutcome.ATTEMPTED);
            verify(outboundEmailArchiveService, never())
                    .recordSendOutcome(loggedInInfo, 97, OutboundEmailArchiveService.SendOutcome.FAILED);
            verify(outboundEmailArchiveService, never())
                    .recordSendOutcome(loggedInInfo, 97, OutboundEmailArchiveService.SendOutcome.ACCEPTED);
        }
    }

    @Test
    @DisplayName("should record an archive send failure when the transport refuses the message")
    void shouldRecordArchiveSendFailure_whenTransportRefusesTheMessage() throws Exception {
        when(emailConfigDao.findActiveEmailConfigById(12)).thenReturn(smtpEmailConfig());
        stubPersistedEmailLogId(47);
        stubArchiveWithId(92);

        try (MockedConstruction<SMTPEmailSender> smtpSenders = mockSmtpSenders(
                (smtpSender, context) -> {
                    when(smtpSender.prepareArtifactBytes())
                            .thenReturn("prepared message".getBytes(StandardCharsets.UTF_8));
                    doThrow(new EmailSendingException("relay refused the message"))
                            .when(smtpSender).sendPrepared();
                })) {

            EmailLog emailLog = emailManager.sendEmail(loggedInInfo, emailData());

            assertThat(emailLog.getStatus()).isEqualTo(EmailLog.EmailStatus.FAILED);
            verify(outboundEmailArchiveService)
                    .recordSendOutcome(loggedInInfo, 92, OutboundEmailArchiveService.SendOutcome.FAILED);
        }
    }

    @Test
    @DisplayName("should leave the archive at attempted when the delivery outcome is uncertain")
    void shouldLeaveArchiveAtAttempted_whenDeliveryOutcomeIsUncertain() throws Exception {
        when(emailConfigDao.findActiveEmailConfigById(12)).thenReturn(smtpEmailConfig());
        stubPersistedEmailLogId(48);
        stubArchiveWithId(93);

        try (MockedConstruction<SMTPEmailSender> smtpSenders = mockSmtpSenders(
                (smtpSender, context) -> {
                    when(smtpSender.prepareArtifactBytes())
                            .thenReturn("prepared message".getBytes(StandardCharsets.UTF_8));
                    doThrow(new EmailSendingException("transport outcome unknown", null, true))
                            .when(smtpSender).sendPrepared();
                })) {

            emailManager.sendEmail(loggedInInfo, emailData());

            // Recording FAILED here would assert the message never went out -- exactly what an
            // uncertain outcome cannot establish. The row stays at ATTEMPTED, which reads as
            // "not known" rather than "not sent".
            verify(outboundEmailArchiveService)
                    .recordSendOutcome(loggedInInfo, 93, OutboundEmailArchiveService.SendOutcome.ATTEMPTED);
            verify(outboundEmailArchiveService, never())
                    .recordSendOutcome(loggedInInfo, 93, OutboundEmailArchiveService.SendOutcome.FAILED);
        }
    }

    @Test
    @DisplayName("should still report success when archive lifecycle bookkeeping fails")
    void shouldStillReportSuccess_whenLifecycleBookkeepingFails() throws Exception {
        when(emailConfigDao.findActiveEmailConfigById(12)).thenReturn(smtpEmailConfig());
        stubPersistedEmailLogId(49);
        stubArchiveWithId(94);
        // The message is already with the transport by the time ACCEPTED is written. Turning a
        // bookkeeping fault into a failed send would invite a clinician to send a duplicate.
        doThrow(new IllegalStateException("archive row locked"))
                .when(outboundEmailArchiveService)
                .recordSendOutcome(loggedInInfo, 94, OutboundEmailArchiveService.SendOutcome.ACCEPTED);

        try (MockedConstruction<SMTPEmailSender> smtpSenders = mockSmtpSenders(
                (smtpSender, context) -> when(smtpSender.prepareArtifactBytes())
                        .thenReturn("prepared message".getBytes(StandardCharsets.UTF_8)))) {

            EmailLog emailLog = emailManager.sendEmail(loggedInInfo, emailData());

            assertThat(emailLog.getStatus()).isEqualTo(EmailLog.EmailStatus.SUCCESS);
        }
    }

    private void stubPersistedEmailLogId(int emailLogId) {
        doAnswer(invocation -> {
            injectDependency(invocation.getArgument(0), "id", emailLogId);
            return null;
        }).when(emailLogDao).persistForCurrentRecipients(any(EmailLog.class));
    }

    private void stubArchiveWithId(int archiveId) throws Exception {
        OutboundEmailArchive archive = new OutboundEmailArchive();
        archive.setId(archiveId);
        when(outboundEmailArchiveService.archive(eq(loggedInInfo), any(OutboundEmailArchiveDto.class)))
                .thenReturn(archive);
    }

    @Test
    @DisplayName("should hand the sender the signed attachment when PDF signing is enabled")
    void shouldHandSenderSignedAttachment_whenPdfSigningIsEnabled() throws Exception {
        when(emailConfigDao.findActiveEmailConfigById(12)).thenReturn(smtpEmailConfig());
        Path source = writeSinglePagePdf("source");
        Path signed = writeSinglePagePdf("signedPDF_");
        // Give the stand-in signed copy content of its own: the working directory moves the
        // signed file, so its path is not what reaches the sender, but its bytes are.
        try (org.apache.pdfbox.pdmodel.PDDocument document =
                org.apache.pdfbox.Loader.loadPDF(Files.readAllBytes(signed))) {
            document.getDocumentInformation().setTitle("FAKE signed copy");
            document.save(signed.toFile());
        }
        byte[] signedBytes = Files.readAllBytes(signed);
        assertThat(signedBytes).isNotEqualTo(Files.readAllBytes(source));
        EmailData emailData = emailDataWithAttachment(source);
        List<String> pathSeenBySender = new ArrayList<>();
        List<byte[]> bytesSeenBySender = new ArrayList<>();

        try (MockedConstruction<SMTPEmailSender> _ = mockSmtpSenders((smtpSender, context) -> {
                    // The sender is built with the attachment list itself, so the paths it holds at
                    // construction are what get archived and dispatched.
                    for (Object argument : context.arguments()) {
                        if (argument instanceof List<?> attachments && !attachments.isEmpty()
                                && attachments.get(0) instanceof EmailAttachment first) {
                            pathSeenBySender.add(first.getFilePath());
                            bytesSeenBySender.add(Files.readAllBytes(Path.of(first.getFilePath())));
                        }
                    }
                    when(smtpSender.prepareArtifactBytes())
                            .thenReturn("prepared message".getBytes(StandardCharsets.UTF_8));
                })) {
            when(pdfSignatureService.currentConfiguration()).thenReturn(PdfSigningTestSupport.stubbedEnabledConfig());
            when(pdfSignatureService.sign(any(Path.class), any(PDFSigningConfig.class), any(), any()))
                    .thenReturn(signed);

            EmailLog emailLog = emailManager.sendEmail(loggedInInfo, emailData);

            assertThat(emailLog.getStatus()).isEqualTo(EmailLog.EmailStatus.SUCCESS);
            // Signing ran before the sender existed: moving or deleting the signAttachments call
            // in sendEmailInternal would leave the sender holding the unsigned source.
            assertThat(pathSeenBySender).hasSize(1);
            assertThat(pathSeenBySender.get(0)).isNotEqualTo(source.toString());
            assertThat(bytesSeenBySender.get(0)).isEqualTo(signedBytes);
            verify(pdfSignatureService).sign(
                    eq(source.toRealPath()), any(PDFSigningConfig.class), any(), any());
            // The send hands its session and email log to the manifest composer.
            verify(documentManifestComposer).forSend(eq(loggedInInfo), any(EmailLog.class));
            assertThat(source).exists();
        } finally {
            Files.deleteIfExists(source);
            Files.deleteIfExists(signed);
        }
    }

    @Test
    @DisplayName("should fail the send before any sender exists when an attachment cannot be signed")
    void shouldFailSendBeforeAnySenderExists_whenAttachmentCannotBeSigned() throws Exception {
        when(emailConfigDao.findActiveEmailConfigById(12)).thenReturn(smtpEmailConfig());
        doAnswer(invocation -> {
            injectDependency(invocation.getArgument(0), "id", 71);
            return null;
        }).when(emailLogDao).persistForCurrentRecipients(any(EmailLog.class));
        Path source = writeSinglePagePdf("source");

        try (MockedConstruction<SMTPEmailSender> smtpSenders = mockSmtpSenders((smtpSender, context) -> { })) {
            when(pdfSignatureService.currentConfiguration()).thenReturn(PdfSigningTestSupport.stubbedEnabledConfig());
            when(pdfSignatureService.sign(any(Path.class), any(PDFSigningConfig.class), any(), any()))
                    .thenThrow(new IOException("Failed to load PDF signing key material"));

            EmailLog emailLog = emailManager.sendEmail(loggedInInfo, emailDataWithAttachment(source));

            // Fail closed and definite: nothing was archived or dispatched, and the administrator
            // is told it was signing rather than the transport.
            assertThat(emailLog.getStatus()).isEqualTo(EmailLog.EmailStatus.FAILED);
            assertThat(emailLog.getErrorMessage()).isEqualTo("Failed to sign email PDF attachment");
            assertThat(smtpSenders.constructed()).isEmpty();
            verifyNoInteractions(outboundEmailArchiveService, javaMailSender);
        } finally {
            Files.deleteIfExists(source);
        }
    }

    @Test
    @DisplayName("should fail the send before any sender exists when an attachment cannot be encrypted")
    void shouldFailSendBeforeAnySenderExists_whenAttachmentEncryptionFailsUnchecked() throws Exception {
        when(emailConfigDao.findActiveEmailConfigById(12)).thenReturn(smtpEmailConfig());
        doAnswer(invocation -> {
            injectDependency(invocation.getArgument(0), "id", 73);
            return null;
        }).when(emailLogDao).persistForCurrentRecipients(any(EmailLog.class));
        EmailData emailData = emailData();
        // A path the trusted-path check cannot canonicalize: resolveTrustedPath reports it as an
        // unchecked SecurityException, which used to escape and strand the log at PENDING.
        emailData.setAttachments(new ArrayList<>(List.of(
                new EmailAttachment("document.pdf", "unreadable\0document.pdf", DocumentType.DOC, 1))));
        emailData.setIsEncrypted(true);
        emailData.setIsAttachmentEncrypted(true);
        emailData.setPassword("FAKE-encryption-passphrase");

        try (MockedConstruction<SMTPEmailSender> smtpSenders = mockSmtpSenders((smtpSender, context) -> { })) {
            EmailLog emailLog = emailManager.sendEmail(loggedInInfo, emailData);

            // The same definite failure as a signing fault (carlos-emr/carlos#3851): nothing was
            // archived, signed or dispatched.
            assertThat(emailLog.getStatus()).isEqualTo(EmailLog.EmailStatus.FAILED);
            assertThat(emailLog.getErrorMessage()).isEqualTo("Failed to create encrypted email attachments");
            assertThat(smtpSenders.constructed()).isEmpty();
            verifyNoInteractions(outboundEmailArchiveService, javaMailSender);
            verify(pdfSignatureService, never()).sign(any(), any(), any(), any());
        }
    }

    @Test
    @DisplayName("should archive SendGrid payload before sending the prepared request")
    void shouldArchiveSendGridPayload_beforeSendingPreparedRequest() throws Exception {
        EmailConfig emailConfig = sendGridEmailConfig();
        when(emailConfigDao.findActiveEmailConfigById(12)).thenReturn(emailConfig);
        doAnswer(invocation -> {
            EmailLog emailLog = invocation.getArgument(0);
            injectDependency(emailLog, "id", 61);
            return null;
        }).when(emailLogDao).persistForCurrentRecipients(any(EmailLog.class));

        byte[] preparedPayload = "{\"personalizations\":[]}".getBytes(StandardCharsets.UTF_8);
        try (MockedConstruction<APISendGridEmailSender> sendGridSenders = mockConstruction(
                APISendGridEmailSender.class,
                (sendGridSender, context) -> {
                    when(sendGridSender.prepareArtifactBytes()).thenReturn(preparedPayload);
                    when(sendGridSender.getArchiveContentType()).thenReturn("application/json");
                    when(sendGridSender.getArchiveArtifactType())
                            .thenReturn(OutboundEmailArchive.ARTIFACT_TYPE_API_PAYLOAD);
                    when(sendGridSender.getArchiveFileName(any())).thenReturn("outbound-email-sendgrid.json");
                    when(sendGridSender.describePreparedAttachments()).thenReturn(List.of());
                })) {

            EmailLog emailLog = emailManager.sendEmail(loggedInInfo, emailData());

            assertThat(emailLog.getStatus()).isEqualTo(EmailLog.EmailStatus.SUCCESS);
            assertThat(sendGridSenders.constructed()).hasSize(1);
            APISendGridEmailSender sendGridSender = sendGridSenders.constructed().get(0);
            org.mockito.InOrder archiveBeforeSend = inOrder(outboundEmailArchiveService, sendGridSender);
            archiveBeforeSend.verify(outboundEmailArchiveService)
                    .archive(eq(loggedInInfo), any(OutboundEmailArchiveDto.class));
            archiveBeforeSend.verify(sendGridSender).sendPrepared();

            ArgumentCaptor<OutboundEmailArchiveDto> archiveCaptor =
                    ArgumentCaptor.forClass(OutboundEmailArchiveDto.class);
            verify(outboundEmailArchiveService).archive(eq(loggedInInfo), archiveCaptor.capture());
            assertThat(archiveCaptor.getValue().getArtifactBytes()).containsExactly(preparedPayload);
            assertThat(archiveCaptor.getValue().getContentType()).isEqualTo("application/json");
            assertThat(archiveCaptor.getValue().getArtifactType())
                    .isEqualTo(OutboundEmailArchive.ARTIFACT_TYPE_API_PAYLOAD);
            verify(emailLogDao).transitionEmailStatus(61, EmailLog.EmailStatus.PENDING, EmailLog.EmailStatus.SUCCESS, "", emailLog.getTimestamp());
        }
    }

    @Test
    @DisplayName("should persist a fixed safe error when SMTP transport returns untrusted text")
    void shouldPersistFixedSafeError_whenSmtpTransportReturnsUntrustedText() throws Exception {
        EmailConfig emailConfig = smtpEmailConfig();
        when(emailConfigDao.findActiveEmailConfigById(12)).thenReturn(emailConfig);
        doAnswer(invocation -> {
            EmailLog emailLog = invocation.getArgument(0);
            injectDependency(emailLog, "id", 46);
            return null;
        }).when(emailLogDao).persistForCurrentRecipients(any(EmailLog.class));
        String transportFailure = "x".repeat(5000);
        try (MockedConstruction<SMTPEmailSender> smtpSenders = mockSmtpSenders(
                (smtpSender, context) -> {
                    when(smtpSender.prepareArtifactBytes()).thenReturn("prepared message".getBytes(StandardCharsets.UTF_8));
                    doThrow(new EmailSendingException(transportFailure))
                            .when(smtpSender).sendPrepared();
                })) {

            EmailLog emailLog = emailManager.sendEmail(loggedInInfo, emailData());

            assertThat(emailLog.getStatus()).isEqualTo(EmailLog.EmailStatus.FAILED);
            assertThat(emailLog.getErrorMessage()).isEqualTo("Failed to send email (uncategorized delivery failure)");
            verify(emailLogDao).transitionEmailStatus(eq(46), eq(EmailLog.EmailStatus.PENDING), eq(EmailLog.EmailStatus.FAILED),
                    eq("Failed to send email (uncategorized delivery failure)"), any());
            verify(outboundEmailArchiveService).archive(eq(loggedInInfo), any(OutboundEmailArchiveDto.class));
        }
    }

    @Test
    @DisplayName("should persist a safe actionable category for SMTP authentication failures")
    void shouldPersistSafeCategory_whenSmtpAuthenticationFails() {
        EmailConfig emailConfig = smtpEmailConfig();
        when(emailConfigDao.findActiveEmailConfigById(12)).thenReturn(emailConfig);
        doAnswer(invocation -> {
            EmailLog emailLog = invocation.getArgument(0);
            injectDependency(emailLog, "id", 47);
            return null;
        }).when(emailLogDao).persistForCurrentRecipients(any(EmailLog.class));
        String untrustedProviderText = "credential for patient@example.test was rejected";
        try (MockedConstruction<SMTPEmailSender> smtpSenders = mockSmtpSenders(
                (smtpSender, context) -> {
                    when(smtpSender.prepareArtifactBytes()).thenReturn("prepared message".getBytes(StandardCharsets.UTF_8));
                    doThrow(new EmailSendingException(
                            "transport failed", new jakarta.mail.AuthenticationFailedException(untrustedProviderText)))
                            .when(smtpSender).sendPrepared();
                })) {

            EmailLog emailLog = emailManager.sendEmail(loggedInInfo, emailData());

            assertThat(emailLog.getErrorMessage()).isEqualTo("Failed to send email (SMTP authentication failure)");
            assertThat(emailLog.getErrorMessage()).doesNotContain(untrustedProviderText);
            verify(emailLogDao).transitionEmailStatus(eq(47), eq(EmailLog.EmailStatus.PENDING), eq(EmailLog.EmailStatus.FAILED),
                    eq("Failed to send email (SMTP authentication failure)"), any());
        }
    }

    @Test
    @DisplayName("should report the recipient failure Spring aggregates inside MailSendException")
    void shouldPersistRecipientCategory_whenMailSendExceptionAggregatesTheFailure() {
        EmailConfig emailConfig = smtpEmailConfig();
        when(emailConfigDao.findActiveEmailConfigById(12)).thenReturn(emailConfig);
        doAnswer(invocation -> {
            EmailLog emailLog = invocation.getArgument(0);
            injectDependency(emailLog, "id", 48);
            return null;
        }).when(emailLogDao).persistForCurrentRecipients(any(EmailLog.class));

        // JavaMailSenderImpl does not put per-recipient faults on the cause chain: it
        // collects them per message and throws MailSendException(failedMessages) with a
        // null cause. Walking getCause() alone therefore degraded every one of these to
        // the generic "SMTP send failure".
        String untrustedProviderText = "550 5.1.1 <patient@example.test> recipient rejected";
        java.util.Map<Object, Exception> failedMessages = new java.util.LinkedHashMap<>();
        failedMessages.put("prepared-message", new jakarta.mail.SendFailedException(untrustedProviderText));
        org.springframework.mail.MailSendException aggregated =
                new org.springframework.mail.MailSendException(failedMessages);
        assertThat(aggregated.getCause()).as("precondition: Spring leaves the cause chain empty").isNull();

        try (MockedConstruction<SMTPEmailSender> smtpSenders = mockSmtpSenders(
                (smtpSender, context) -> {
                    when(smtpSender.prepareArtifactBytes()).thenReturn("prepared message".getBytes(StandardCharsets.UTF_8));
                    doThrow(new EmailSendingException("transport failed", aggregated))
                            .when(smtpSender).sendPrepared();
                })) {

            EmailLog emailLog = emailManager.sendEmail(loggedInInfo, emailData());

            assertThat(emailLog.getErrorMessage()).isEqualTo("Failed to send email (SMTP recipient failure)");
            assertThat(emailLog.getErrorMessage()).doesNotContain(untrustedProviderText);
            assertThat(emailLog.getErrorMessage()).doesNotContain("patient@example.test");
        }
    }

    @Test
    @DisplayName("should label a refused sender and report the refusal on the result")
    void shouldReportSenderRefusal_whenServerRefusesMailFrom() {
        EmailConfig emailConfig = smtpEmailConfig();
        when(emailConfigDao.findActiveEmailConfigById(12)).thenReturn(emailConfig);
        doAnswer(invocation -> {
            EmailLog emailLog = invocation.getArgument(0);
            injectDependency(emailLog, "id", 49);
            return null;
        }).when(emailLogDao).persistForCurrentRecipients(any(EmailLog.class));
        when(emailLogDao.transitionEmailStatus(eq(49), eq(EmailLog.EmailStatus.PENDING),
                eq(EmailLog.EmailStatus.FAILED), any(String.class), any())).thenReturn(1);

        // The shape Angus throws for a non-250 reply to MAIL FROM, as Spring aggregates it.
        String untrustedProviderText = "550 5.7.1 <clinic@example.test> sender rejected";
        java.util.Map<Object, Exception> failedMessages = new java.util.LinkedHashMap<>();
        failedMessages.put("prepared-message", new org.eclipse.angus.mail.smtp.SMTPSendFailedException(
                "MAIL FROM:<clinic@example.test>", 550, untrustedProviderText, null, null, null, null));
        org.springframework.mail.MailSendException aggregated =
                new org.springframework.mail.MailSendException(failedMessages);

        try (MockedConstruction<SMTPEmailSender> smtpSenders = mockSmtpSenders(
                (smtpSender, context) -> {
                    when(smtpSender.prepareArtifactBytes()).thenReturn("prepared message".getBytes(StandardCharsets.UTF_8));
                    doThrow(new EmailSendingException("SMTP failed before accepting the message.", aggregated,
                            EmailSendingException.Refusal.SENDER))
                            .when(smtpSender).sendPrepared();
                })) {

            var result = emailManager.sendEmailWithResult(loggedInInfo, emailData());

            assertThat(result.getTransportOutcome()).isEqualTo(
                    io.github.carlos_emr.carlos.email.core.EmailSendResult.TransportOutcome.FAILED);
            assertThat(result.isTransportOutcomeRecorded()).isTrue();
            assertThat(result.getRefusal()).isEqualTo(EmailSendingException.Refusal.SENDER);
            assertThat(result.getEmailLog().getErrorMessage())
                    .isEqualTo("Failed to send email (SMTP sender refused)")
                    .doesNotContain(untrustedProviderText)
                    .doesNotContain("clinic@example.test");
        }
    }

    @Test
    @DisplayName("should still report the refusal when the FAILED status cannot be recorded")
    void shouldReportRefusal_whenFailedStatusCannotBeRecorded() {
        EmailConfig emailConfig = smtpEmailConfig();
        when(emailConfigDao.findActiveEmailConfigById(12)).thenReturn(emailConfig);
        doAnswer(invocation -> {
            EmailLog emailLog = invocation.getArgument(0);
            injectDependency(emailLog, "id", 52);
            return null;
        }).when(emailLogDao).persistForCurrentRecipients(any(EmailLog.class));
        doThrow(new IllegalStateException("status write failed"))
                .when(emailLogDao).transitionEmailStatus(eq(52), eq(EmailLog.EmailStatus.PENDING),
                        eq(EmailLog.EmailStatus.FAILED), any(String.class), any());
        java.util.Map<Object, Exception> failedMessages = new java.util.LinkedHashMap<>();
        failedMessages.put("prepared-message", new org.eclipse.angus.mail.smtp.SMTPSendFailedException(
                "MAIL FROM:<clinic@example.test>", 553, "553 rejected", null, null, null, null));
        org.springframework.mail.MailSendException aggregated =
                new org.springframework.mail.MailSendException(failedMessages);

        try (MockedConstruction<SMTPEmailSender> smtpSenders = mockSmtpSenders(
                (smtpSender, context) -> {
                    when(smtpSender.prepareArtifactBytes()).thenReturn("prepared message".getBytes(StandardCharsets.UTF_8));
                    doThrow(new EmailSendingException("SMTP failed before accepting the message.", aggregated,
                            EmailSendingException.Refusal.SENDER))
                            .when(smtpSender).sendPrepared();
                })) {

            var result = emailManager.sendEmailWithResult(loggedInInfo, emailData());

            assertThat(result.isTransportOutcomeRecorded()).isFalse();
            assertThat(result.getRefusal()).isEqualTo(EmailSendingException.Refusal.SENDER);
        }
    }

    @Test
    @DisplayName("should carry a refused recipient through to the result")
    void shouldReportRecipientRefusal_whenServerRefusesRcptTo() {
        EmailConfig emailConfig = smtpEmailConfig();
        when(emailConfigDao.findActiveEmailConfigById(12)).thenReturn(emailConfig);
        doAnswer(invocation -> {
            EmailLog emailLog = invocation.getArgument(0);
            injectDependency(emailLog, "id", 50);
            return null;
        }).when(emailLogDao).persistForCurrentRecipients(any(EmailLog.class));
        when(emailLogDao.transitionEmailStatus(eq(50), eq(EmailLog.EmailStatus.PENDING),
                eq(EmailLog.EmailStatus.FAILED), any(String.class), any())).thenReturn(1);
        java.util.Map<Object, Exception> failedMessages = new java.util.LinkedHashMap<>();
        failedMessages.put("prepared-message", new jakarta.mail.SendFailedException("Invalid Addresses"));
        org.springframework.mail.MailSendException aggregated =
                new org.springframework.mail.MailSendException(failedMessages);

        try (MockedConstruction<SMTPEmailSender> smtpSenders = mockSmtpSenders(
                (smtpSender, context) -> {
                    when(smtpSender.prepareArtifactBytes()).thenReturn("prepared message".getBytes(StandardCharsets.UTF_8));
                    doThrow(new EmailSendingException("SMTP failed before accepting the message.", aggregated,
                            EmailSendingException.Refusal.RECIPIENT))
                            .when(smtpSender).sendPrepared();
                })) {

            var result = emailManager.sendEmailWithResult(loggedInInfo, emailData());

            assertThat(result.getRefusal()).isEqualTo(EmailSendingException.Refusal.RECIPIENT);
            assertThat(result.getEmailLog().getErrorMessage()).isEqualTo("Failed to send email (SMTP recipient failure)");
        }
    }

    @Test
    @DisplayName("should label a DATA-stage failure neutrally and report no refused address")
    void shouldLabelMessageTransferFailure_whenServerFailsAfterData() {
        EmailConfig emailConfig = smtpEmailConfig();
        when(emailConfigDao.findActiveEmailConfigById(12)).thenReturn(emailConfig);
        doAnswer(invocation -> {
            EmailLog emailLog = invocation.getArgument(0);
            injectDependency(emailLog, "id", 51);
            return null;
        }).when(emailLogDao).persistForCurrentRecipients(any(EmailLog.class));
        java.util.Map<Object, Exception> failedMessages = new java.util.LinkedHashMap<>();
        failedMessages.put("prepared-message", new org.eclipse.angus.mail.smtp.SMTPSendFailedException(
                ".", 554, "554 5.7.1 message content rejected", null, null, null, null));
        org.springframework.mail.MailSendException aggregated =
                new org.springframework.mail.MailSendException(failedMessages);

        try (MockedConstruction<SMTPEmailSender> smtpSenders = mockSmtpSenders(
                (smtpSender, context) -> {
                    when(smtpSender.prepareArtifactBytes()).thenReturn("prepared message".getBytes(StandardCharsets.UTF_8));
                    // The sender keeps an end-of-data (".") refusal uncertain (#3857); only the label changes.
                    doThrow(new EmailSendingException("SMTP transport did not confirm whether the message was accepted.",
                            aggregated, true))
                            .when(smtpSender).sendPrepared();
                })) {

            var result = emailManager.sendEmailWithResult(loggedInInfo, emailData());

            assertThat(result.isDeliveryUnconfirmed()).isTrue();
            assertThat(result.getRefusal()).isEqualTo(EmailSendingException.Refusal.NONE);
            // Neutral: the row stays PENDING, and the message may have been delivered.
            assertThat(result.getEmailLog().getErrorMessage()).isEqualTo("Failed to send email (SMTP message transfer failure)");
        }
    }

    @Test
    @DisplayName("should report the underlying connection failure a MailSendException wraps")
    void shouldPersistConnectionCategory_whenMailSendExceptionWrapsTheCause() {
        EmailConfig emailConfig = smtpEmailConfig();
        when(emailConfigDao.findActiveEmailConfigById(12)).thenReturn(emailConfig);
        doAnswer(invocation -> {
            EmailLog emailLog = invocation.getArgument(0);
            injectDependency(emailLog, "id", 49);
            return null;
        }).when(emailLogDao).persistForCurrentRecipients(any(EmailLog.class));

        // The other half of the old bug: MailSendException matched eagerly and
        // short-circuited the search, so even the cases where Spring DOES supply a cause
        // never got walked.
        org.springframework.mail.MailSendException wrapped = new org.springframework.mail.MailSendException(
                "Mail server connection failed",
                new jakarta.mail.MessagingException("connect", new java.net.ConnectException("refused")));

        try (MockedConstruction<SMTPEmailSender> smtpSenders = mockSmtpSenders(
                (smtpSender, context) -> {
                    when(smtpSender.prepareArtifactBytes()).thenReturn("prepared message".getBytes(StandardCharsets.UTF_8));
                    doThrow(new EmailSendingException("transport failed", wrapped))
                            .when(smtpSender).sendPrepared();
                })) {

            EmailLog emailLog = emailManager.sendEmail(loggedInInfo, emailData());

            assertThat(emailLog.getErrorMessage()).isEqualTo("Failed to send email (connection failure)");
        }
    }

    @Test
    @DisplayName("should not classify a transport failure as an archive failure from provider text")
    void shouldClassifyAsSendFailure_whenTransportErrorTextMimicsTheArchiveMessage() {
        EmailConfig emailConfig = smtpEmailConfig();
        when(emailConfigDao.findActiveEmailConfigById(12)).thenReturn(emailConfig);
        doAnswer(invocation -> {
            EmailLog emailLog = invocation.getArgument(0);
            injectDependency(emailLog, "id", 52);
            return null;
        }).when(emailLogDao).persistForCurrentRecipients(any(EmailLog.class));

        // SMTPEmailSender rethrows with e.getMessage() straight from JavaMail, so this text
        // is provider-controlled. Classifying on it let a remote server decide whether its own
        // transport failure was reported as an archive failure.
        try (MockedConstruction<SMTPEmailSender> smtpSenders = mockSmtpSenders(
                (smtpSender, context) -> {
                    when(smtpSender.prepareArtifactBytes()).thenReturn("prepared message".getBytes(StandardCharsets.UTF_8));
                    doThrow(new EmailSendingException("Failed to archive outbound email"))
                            .when(smtpSender).sendPrepared();
                })) {

            EmailLog emailLog = emailManager.sendEmail(loggedInInfo, emailData());

            assertThat(emailLog.getErrorMessage()).startsWith("Failed to send email");
            assertThat(emailLog.getErrorMessage()).doesNotStartWith("Failed to archive");
        }
    }

    @Test
    @DisplayName("should report SMTP configuration faults as a send failure, not an archive failure")
    void shouldClassifyAsSendFailure_whenMessagePreparationFails() throws Exception {
        EmailConfig emailConfig = smtpEmailConfig();
        when(emailConfigDao.findActiveEmailConfigById(12)).thenReturn(emailConfig);
        doAnswer(invocation -> {
            EmailLog emailLog = invocation.getArgument(0);
            injectDependency(emailLog, "id", 53);
            return null;
        }).when(emailLogDao).persistForCurrentRecipients(any(EmailLog.class));

        // prepareArtifactBytes validates SMTP host/port/credentials. A mistyped password is a
        // send-configuration fault; reporting it as an archive failure would send an operator
        // to inspect the archive subsystem instead of the mail account.
        try (MockedConstruction<SMTPEmailSender> smtpSenders = mockSmtpSenders(
                (smtpSender, context) -> when(smtpSender.prepareArtifactBytes())
                        .thenThrow(new EmailSendingException("Invalid SMTP credentials configured")))) {

            EmailLog emailLog = emailManager.sendEmail(loggedInInfo, emailData());

            assertThat(emailLog.getErrorMessage()).startsWith("Failed to send email");
            assertThat(emailLog.getErrorMessage()).doesNotStartWith("Failed to archive");
            // Fail-closed still holds: nothing was archived and nothing was transmitted.
            verify(outboundEmailArchiveService, never()).archive(any(), any());
            verifyNoInteractions(javaMailSender);
        }
    }

    @Test
    @DisplayName("should record the failed attempt when preparation throws an unchecked exception")
    void shouldRecordFailedAttempt_whenPreparationThrowsUncheckedException() throws Exception {
        EmailConfig emailConfig = smtpEmailConfig();
        when(emailConfigDao.findActiveEmailConfigById(12)).thenReturn(emailConfig);
        doAnswer(invocation -> {
            EmailLog emailLog = invocation.getArgument(0);
            injectDependency(emailLog, "id", 54);
            return null;
        }).when(emailLogDao).persistForCurrentRecipients(any(EmailLog.class));

        // sendEmail has two failure catches: EmailSendingException records and returns,
        // RuntimeException records and rethrows. An ordinary unchecked preparation fault
        // (config JSON parsing, MIME construction) is converted so it lands in the first,
        // giving the caller a FAILED EmailLog rather than a raw stack. SecurityException is
        // deliberately exempt from that conversion -- see
        // shouldPropagateSecurityException_whenPreparationAuthorizationIsRevoked.
        try (MockedConstruction<SMTPEmailSender> smtpSenders = mockSmtpSenders(
                (smtpSender, context) -> when(smtpSender.prepareArtifactBytes())
                        .thenThrow(new IllegalStateException("malformed SMTP config JSON")))) {

            EmailLog emailLog = emailManager.sendEmail(loggedInInfo, emailData());

            assertThat(emailLog.getStatus()).isEqualTo(EmailLog.EmailStatus.FAILED);
            assertThat(emailLog.getErrorMessage()).startsWith("Failed to send email");
            verify(emailLogDao).transitionEmailStatus(eq(54), eq(EmailLog.EmailStatus.PENDING), eq(EmailLog.EmailStatus.FAILED), any(String.class), any());
            verify(outboundEmailArchiveService, never()).archive(any(), any());
            verifyNoInteractions(javaMailSender);
        }
    }

    @Test
    @DisplayName("should still record the archive failure when cleanup itself throws")
    void shouldRecordArchiveFailure_whenPreparedCleanupThrows() throws Exception {
        EmailConfig emailConfig = smtpEmailConfig();
        when(emailConfigDao.findActiveEmailConfigById(12)).thenReturn(emailConfig);
        doAnswer(invocation -> {
            EmailLog emailLog = invocation.getArgument(0);
            injectDependency(emailLog, "id", 55);
            return null;
        }).when(emailLogDao).persistForCurrentRecipients(any(EmailLog.class));
        doThrow(new IOException("archive unavailable"))
                .when(outboundEmailArchiveService).archive(eq(loggedInInfo), any(OutboundEmailArchiveDto.class));

        // Cleanup runs on the failure path. If it throws, it must not propagate in place of
        // the archive failure -- that would lose the real fault and skip the FAILED update,
        // leaving an operator with a snapshot-deletion error and no idea the archive broke.
        try (MockedConstruction<SMTPEmailSender> smtpSenders = mockSmtpSenders(
                (smtpSender, context) -> {
                    when(smtpSender.prepareArtifactBytes()).thenReturn("prepared message".getBytes(StandardCharsets.UTF_8));
                    doThrow(new IllegalStateException("snapshot handle already closed"))
                            .when(smtpSender).discardPrepared();
                })) {

            EmailLog emailLog = emailManager.sendEmail(loggedInInfo, emailData());

            assertThat(emailLog.getStatus()).isEqualTo(EmailLog.EmailStatus.FAILED);
            assertThat(emailLog.getErrorMessage()).isEqualTo("Failed to archive outbound email (I/O failure)");
            verifyNoInteractions(javaMailSender);
        }
    }

    @Test
    @DisplayName("should record the attempt and still propagate when transport throws unchecked")
    void shouldRecordAttemptAndPropagate_whenTransportThrowsUnchecked() {
        EmailConfig emailConfig = smtpEmailConfig();
        when(emailConfigDao.findActiveEmailConfigById(12)).thenReturn(emailConfig);
        doAnswer(invocation -> {
            EmailLog emailLog = invocation.getArgument(0);
            injectDependency(emailLog, "id", 56);
            return null;
        }).when(emailLogDao).persistForCurrentRecipients(any(EmailLog.class));

        // A privilege revoked between sendEmail's entry check and transport. The attempt must
        // be recorded, but the SecurityException must still reach the caller -- swallowing it
        // would turn a security signal into a routine failed send.
        try (MockedConstruction<SMTPEmailSender> smtpSenders = mockSmtpSenders(
                (smtpSender, context) -> {
                    when(smtpSender.prepareArtifactBytes()).thenReturn("prepared message".getBytes(StandardCharsets.UTF_8));
                    doThrow(new SecurityException("missing required sec object (_email)"))
                            .when(smtpSender).sendPrepared();
                })) {

            EmailData preparedData = emailData();
            assertThatThrownBy(() -> emailManager.sendEmail(loggedInInfo, preparedData))
                    .isInstanceOf(SecurityException.class);

            verify(emailLogDao).transitionEmailStatus(eq(56), eq(EmailLog.EmailStatus.PENDING), eq(EmailLog.EmailStatus.FAILED), eq("Failed to send email (authorization failure)"), any());
        }
    }

    @Test
    @DisplayName("should propagate SecurityException when archive storage denies access")
    void shouldPropagateSecurityException_whenArchiveStorageDeniesAccess() throws Exception {
        EmailConfig emailConfig = smtpEmailConfig();
        when(emailConfigDao.findActiveEmailConfigById(12)).thenReturn(emailConfig);
        doAnswer(invocation -> {
            EmailLog emailLog = invocation.getArgument(0);
            injectDependency(emailLog, "id", 60);
            return null;
        }).when(emailLogDao).persistForCurrentRecipients(any(EmailLog.class));
        // OutboundEmailArchiveService.archive throws SecurityException for a missing _edoc w
        // right and for patient-record access denial. Wrapping either as an archive fault
        // would tell the operator storage broke when access was actually refused.
        doThrow(new SecurityException("missing required sec object (_edoc w)"))
                .when(outboundEmailArchiveService).archive(eq(loggedInInfo), any(OutboundEmailArchiveDto.class));

        try (MockedConstruction<SMTPEmailSender> smtpSenders = mockSmtpSenders(
                (smtpSender, context) -> when(smtpSender.prepareArtifactBytes())
                        .thenReturn("prepared message".getBytes(StandardCharsets.UTF_8)))) {

            EmailData preparedData = emailData();
            assertThatThrownBy(() -> emailManager.sendEmail(loggedInInfo, preparedData))
                    .isInstanceOf(SecurityException.class);

            verify(emailLogDao).transitionEmailStatus(eq(60), eq(EmailLog.EmailStatus.PENDING), eq(EmailLog.EmailStatus.FAILED), eq("Failed to send email (authorization failure)"), any());
            verifyNoInteractions(javaMailSender);
        }
    }

    @Test
    @DisplayName("should propagate SecurityException when preparation authorization is revoked")
    void shouldPropagateSecurityException_whenPreparationAuthorizationIsRevoked() throws Exception {
        EmailConfig emailConfig = smtpEmailConfig();
        when(emailConfigDao.findActiveEmailConfigById(12)).thenReturn(emailConfig);
        doAnswer(invocation -> {
            EmailLog emailLog = invocation.getArgument(0);
            injectDependency(emailLog, "id", 59);
            return null;
        }).when(emailLogDao).persistForCurrentRecipients(any(EmailLog.class));

        // Model a genuine mid-flight revocation: _email WRITE passes sendEmail's entry check,
        // then is revoked. updateEmailStatus re-checks the same right, so it refuses the
        // FAILED write too -- the reason recordDeliveryFailure needs its DAO fallback. Simply
        // leaving the privilege granted would make this test pass against a code path that
        // cannot occur for this failure in production.
        // _email WRITE is consulted four times: sendEmail's entry check, prepareEmailForOutbox,
        // EmailSender.assertEmailWritePrivilege, then updateEmailStatus. Revoking from the
        // third models the privilege being withdrawn after the send was admitted.
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_email", SecurityInfoManager.WRITE, null))
                .thenReturn(true, true, false);

        // The transport path already rethrows SecurityException. Preparation must match, or
        // the same revoked privilege behaves differently depending on which side of the
        // archive call it lands on -- and converting it would report an authorization
        // failure as an ordinary failed send.
        try (MockedConstruction<SMTPEmailSender> smtpSenders = mockSmtpSenders(
                (smtpSender, context) -> when(smtpSender.prepareArtifactBytes())
                        .thenThrow(new SecurityException("missing required sec object (_email)")))) {

            EmailData preparedData = emailData();
            assertThatThrownBy(() -> emailManager.sendEmail(loggedInInfo, preparedData))
                    .isInstanceOf(SecurityException.class);

            // The category survives via the DAO fallback despite the refused manager write.
            verify(emailLogDao).transitionEmailStatus(eq(59), eq(EmailLog.EmailStatus.PENDING), eq(EmailLog.EmailStatus.FAILED), eq("Failed to send email (authorization failure)"), any());
            verify(outboundEmailArchiveService, never()).archive(any(), any());
            verifyNoInteractions(javaMailSender);
        }
    }

    @Test
    @DisplayName("should report accepted delivery when SUCCESS status persistence fails")
    void shouldReportAcceptedDelivery_whenSuccessStatusPersistenceFails() {
        EmailConfig emailConfig = smtpEmailConfig();
        when(emailConfigDao.findActiveEmailConfigById(12)).thenReturn(emailConfig);
        doAnswer(invocation -> {
            EmailLog emailLog = invocation.getArgument(0);
            injectDependency(emailLog, "id", 57);
            return null;
        }).when(emailLogDao).persistForCurrentRecipients(any(EmailLog.class));

        // Stand in for any post-delivery bookkeeping fault (status write, chart note). The
        // message is already on the wire by the time this throws.
        doThrow(new IllegalStateException("bookkeeping failed after delivery"))
                .when(emailLogDao).transitionEmailStatus(eq(57), eq(EmailLog.EmailStatus.PENDING), eq(EmailLog.EmailStatus.SUCCESS), eq(""), any());

        try (MockedConstruction<SMTPEmailSender> smtpSenders = mockSmtpSenders(
                (smtpSender, context) -> when(smtpSender.prepareArtifactBytes())
                        .thenReturn("prepared message".getBytes(StandardCharsets.UTF_8)))) {

            var result = emailManager.sendEmailWithResult(loggedInInfo, emailData());
            assertThat(result.getEmailLog().getStatus()).isEqualTo(EmailLog.EmailStatus.PENDING);
            assertThat(result.getTransportOutcome()).isEqualTo(
                    io.github.carlos_emr.carlos.email.core.EmailSendResult.TransportOutcome.ACCEPTED);
            assertThat(result.isTransportOutcomeRecorded()).isFalse();

            // The message was transmitted. Bookkeeping breaking afterwards must not rewrite
            // that verdict to FAILED -- doing so invites a retry that sends a second copy.
            //
            // Verify the PENDING-to-SUCCESS transition as well as absence of a FAILED write.
            verify(emailLogDao).transitionEmailStatus(eq(57), eq(EmailLog.EmailStatus.PENDING), eq(EmailLog.EmailStatus.SUCCESS), eq(""), any());
            verify(emailLogDao, never()).transitionEmailStatus(eq(57), eq(EmailLog.EmailStatus.PENDING), eq(EmailLog.EmailStatus.FAILED), any(String.class), any());
        }
    }

    @Test
    @DisplayName("should preserve the original failure when persisting FAILED status throws")
    void shouldPreserveOriginalFailure_whenPersistingFailedStatusThrows() {
        EmailConfig emailConfig = smtpEmailConfig();
        when(emailConfigDao.findActiveEmailConfigById(12)).thenReturn(emailConfig);
        doAnswer(invocation -> {
            EmailLog emailLog = invocation.getArgument(0);
            injectDependency(emailLog, "id", 58);
            return null;
        }).when(emailLogDao).persistForCurrentRecipients(any(EmailLog.class));
        // Status persistence is a database call and can fail. Unguarded in a catch block it
        // would propagate in place of the real fault, hiding why the send failed.
        doThrow(new IllegalStateException("status write failed"))
                .when(emailLogDao).transitionEmailStatus(eq(58), eq(EmailLog.EmailStatus.PENDING), eq(EmailLog.EmailStatus.FAILED), any(String.class), any());

        try (MockedConstruction<SMTPEmailSender> smtpSenders = mockSmtpSenders(
                (smtpSender, context) -> {
                    when(smtpSender.prepareArtifactBytes()).thenReturn("prepared message".getBytes(StandardCharsets.UTF_8));
                    doThrow(new SecurityException("missing required sec object (_email)"))
                            .when(smtpSender).sendPrepared();
                })) {

            EmailData preparedData = emailData();
            assertThatThrownBy(() -> emailManager.sendEmail(loggedInInfo, preparedData))
                    .isInstanceOf(SecurityException.class)
                    .satisfies(thrown -> assertThat(thrown.getSuppressed())
                            .as("the failed status write is attached, not substituted for the authorization failure")
                            .hasSize(1));
        }
    }

    @Test
    @DisplayName("should follow the Jakarta Mail next-exception chain to the underlying fault")
    void shouldPersistNetworkCategory_whenMessagingExceptionChainsViaNextException() {
        EmailConfig emailConfig = smtpEmailConfig();
        when(emailConfigDao.findActiveEmailConfigById(12)).thenReturn(emailConfig);
        doAnswer(invocation -> {
            EmailLog emailLog = invocation.getArgument(0);
            injectDependency(emailLog, "id", 51);
            return null;
        }).when(emailLogDao).persistForCurrentRecipients(any(EmailLog.class));

        // Jakarta Mail chains via setNextException, not initCause. This pins that the
        // plain getCause() walk still reaches it: MessagingException overrides getCause()
        // to return `next`, so no separate getNextException() traversal is required. If a
        // future Jakarta Mail drops that override, this test fails rather than silently
        // degrading every SMTP fault to the generic category.
        jakarta.mail.MessagingException chained = new jakarta.mail.MessagingException("send failed");
        chained.setNextException(new java.net.UnknownHostException("smtp.example.test"));
        assertThat(chained.getCause())
                .as("precondition: MessagingException.getCause() exposes the next exception")
                .isInstanceOf(java.net.UnknownHostException.class);

        try (MockedConstruction<SMTPEmailSender> smtpSenders = mockSmtpSenders(
                (smtpSender, context) -> {
                    when(smtpSender.prepareArtifactBytes()).thenReturn("prepared message".getBytes(StandardCharsets.UTF_8));
                    doThrow(new EmailSendingException("transport failed", chained))
                            .when(smtpSender).sendPrepared();
                })) {

            EmailLog emailLog = emailManager.sendEmail(loggedInInfo, emailData());

            assertThat(emailLog.getErrorMessage()).isEqualTo("Failed to send email (host lookup failure)");
        }
    }

    @Test
    @DisplayName("should fall back to the generic label when a MailSendException carries nothing specific")
    void shouldPersistGenericCategory_whenMailSendExceptionCarriesNothingSpecific() {
        EmailConfig emailConfig = smtpEmailConfig();
        when(emailConfigDao.findActiveEmailConfigById(12)).thenReturn(emailConfig);
        doAnswer(invocation -> {
            EmailLog emailLog = invocation.getArgument(0);
            injectDependency(emailLog, "id", 50);
            return null;
        }).when(emailLogDao).persistForCurrentRecipients(any(EmailLog.class));

        try (MockedConstruction<SMTPEmailSender> smtpSenders = mockSmtpSenders(
                (smtpSender, context) -> {
                    when(smtpSender.prepareArtifactBytes()).thenReturn("prepared message".getBytes(StandardCharsets.UTF_8));
                    doThrow(new EmailSendingException("transport failed",
                            new org.springframework.mail.MailSendException("bare")))
                            .when(smtpSender).sendPrepared();
                })) {

            EmailLog emailLog = emailManager.sendEmail(loggedInInfo, emailData());

            assertThat(emailLog.getErrorMessage()).isEqualTo("Failed to send email (SMTP send failure)");
        }
    }

    @Test
    @DisplayName("should disable direct sends and refuse archive preparation with no transport")
    void shouldDisableDirectSendAndRefuseArchive_whenEmailConfigurationIsMissing() {
        EmailSender emailSender = new EmailSender(loggedInInfo, null, emailData());

        assertThatThrownBy(emailSender::send)
                .isInstanceOf(EmailSendingException.class)
                .hasMessageContaining("without outbound archiving is disabled");

        assertThatThrownBy(() -> emailSender.prepareOutboundArchive(new EmailLog()))
                .isInstanceOf(EmailSendingException.class)
                .hasMessage("Invalid email configuration");
    }

    /**
     * Builds a mocked SMTP transport with its archive descriptors already answered.
     *
     * <p>Those descriptors are constants on the real transport, so faking them per test would add
     * noise without adding coverage. Stubbing them here lets each test's own initializer express
     * only the behaviour that test is about, and stops a bare mock from silently reporting a null
     * content type into the archive request.</p>
     */
    private static MockedConstruction<SMTPEmailSender> mockSmtpSenders(
            MockedConstruction.MockInitializer<SMTPEmailSender> initializer) {
        return mockConstruction(SMTPEmailSender.class, (smtpSender, context) -> {
            when(smtpSender.getArchiveContentType()).thenReturn("message/rfc822");
            when(smtpSender.getArchiveArtifactType()).thenReturn(OutboundEmailArchive.ARTIFACT_TYPE_SMTP_RFC822);
            when(smtpSender.getArchiveFileName(any())).thenReturn("outbound-email.eml");
            when(smtpSender.describePreparedAttachments()).thenReturn(List.of());
            initializer.prepare(smtpSender, context);
        });
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.MethodSource("transportFailureCases")
    void shouldRecordTransportOutcome_whenFailureStageVaries(String kind, String stage) throws Exception {
        EmailConfig config = smtpEmailConfig();
        config.setEmailProvider(EmailConfig.EmailProvider.LOCAL);
        config.setConfigDetailsJson("{\"host\":\"127.0.0.1\",\"port\":\"2525\"}");
        when(emailConfigDao.findActiveEmailConfigById(12)).thenReturn(config);
        doAnswer(invocation -> {
            injectDependency(invocation.getArgument(0), "id", 79);
            return null;
        }).when(emailLogDao).persistForCurrentRecipients(any(EmailLog.class));
        Exception cause = switch (kind) {
            case "connection" -> new java.net.ConnectException("synthetic secret");
            case "dns" -> new java.net.UnknownHostException("synthetic secret");
            case "handshake" -> new javax.net.ssl.SSLHandshakeException("synthetic secret");
            case "timeout" -> new java.net.SocketTimeoutException("synthetic secret");
            case "tls-record" -> new javax.net.ssl.SSLException("synthetic secret");
            case "mixed" -> new org.springframework.mail.MailSendException(java.util.Map.of(
                    "first", new java.net.ConnectException("synthetic secret"),
                    "second", new java.net.SocketTimeoutException("synthetic secret")));
            case "partial" -> new jakarta.mail.SendFailedException("synthetic secret",
                    new java.net.ConnectException("synthetic secret"),
                    new jakarta.mail.Address[]{new jakarta.mail.internet.InternetAddress("accepted@example.test")},
                    null, null);
            default -> throw new IllegalArgumentException(kind);
        };
        boolean uncertain = !stage.equals("connect");
        var message = new jakarta.mail.internet.MimeMessage(jakarta.mail.Session.getInstance(new java.util.Properties()));
        var nested = new jakarta.mail.MessagingException("synthetic remote text", cause);
        var wire = mock(jakarta.mail.Transport.class);
        if (stage.equals("send")) {
            doThrow(nested).when(wire).sendMessage(any(), any());
        } else if (stage.equals("close")) {
            doThrow(nested).when(wire).close();
        }
        // Exercise Spring's real connect/send/close exception reporting, rather than inventing wrappers.
        var springSender = new org.springframework.mail.javamail.JavaMailSenderImpl() {
            @Override
            protected jakarta.mail.Transport connectTransport() throws jakarta.mail.MessagingException {
                if (stage.equals("connect")) {
                    throw nested;
                }
                return wire;
            }
        };
        try (var transports = mockConstruction(org.springframework.mail.javamail.JavaMailSenderImpl.class,
                (transport, context) -> {
                    when(transport.createMimeMessage()).thenReturn(message);
                    doAnswer(invocation -> {
                        springSender.send((jakarta.mail.internet.MimeMessage) invocation.getArgument(0));
                        return null;
                    }).when(transport).send(any(jakarta.mail.internet.MimeMessage.class));
                })) {
            var result = emailManager.sendEmailWithResult(loggedInInfo, emailData());

            assertThat(result.getTransportOutcome()).isEqualTo(uncertain
                    ? io.github.carlos_emr.carlos.email.core.EmailSendResult.TransportOutcome.UNCONFIRMED
                    : io.github.carlos_emr.carlos.email.core.EmailSendResult.TransportOutcome.FAILED);
            assertThat(result.getEmailLog().getStatus()).isEqualTo(uncertain
                    ? EmailLog.EmailStatus.PENDING : EmailLog.EmailStatus.FAILED);
            assertThat(result.isTransportOutcomeRecorded()).isEqualTo(!uncertain);
            var order = inOrder(outboundEmailArchiveService, transports.constructed().get(0));
            order.verify(outboundEmailArchiveService).archive(eq(loggedInInfo), any(OutboundEmailArchiveDto.class));
            order.verify(transports.constructed().get(0)).send(message);
            if (uncertain) {
                verify(emailLogDao, never()).transitionEmailStatus(any(), any(), eq(EmailLog.EmailStatus.FAILED), any(), any());
            } else {
                String category = switch (kind) {
                    case "connection" -> "connection failure";
                    case "dns" -> "host lookup failure";
                    case "handshake" -> "TLS negotiation failure";
                    case "timeout" -> "network timeout";
                    default -> "I/O failure";
                };
                assertThat(result.getEmailLog().getErrorMessage()).isEqualTo("Failed to send email (" + category + ")");
                verify(emailLogDao).transitionEmailStatus(eq(79), eq(EmailLog.EmailStatus.PENDING),
                        eq(EmailLog.EmailStatus.FAILED), eq("Failed to send email (" + category + ")"), any());
            }
        }
    }

    private static java.util.stream.Stream<org.junit.jupiter.params.provider.Arguments> transportFailureCases() {
        return java.util.stream.Stream.of("connection", "dns", "handshake", "timeout", "tls-record", "partial", "mixed")
                .flatMap(kind -> java.util.stream.Stream.of("connect", "send", "close")
                        .filter(stage -> !stage.equals("connect") || !(kind.equals("partial") || kind.equals("mixed")))
                        .map(stage -> org.junit.jupiter.params.provider.Arguments.of(kind, stage)));
    }

    private EmailData emailData() {
        EmailData emailData = new EmailData();
        emailData.setSenderConfigId(12);
        emailData.setRecipients(new String[]{"patient@example.test"});
        emailData.setSubject("Test subject");
        emailData.setBody("Body text");
        emailData.setEncryptedMessage("");
        emailData.setPassword("");
        emailData.setPasswordClue("");
        emailData.setAttachments(List.of());
        emailData.setChartDisplayOption(EmailLog.ChartDisplayOption.WITHOUT_NOTE);
        emailData.setTransactionType(EmailLog.TransactionType.DIRECT);
        emailData.setDemographicNo(123);
        emailData.setProviderNo(PROVIDER_NO);
        return emailData;
    }

    private EmailConfig smtpEmailConfig() {
        EmailConfig emailConfig = new EmailConfig(EmailConfig.EmailType.SMTP, EmailConfig.EmailProvider.GMAIL, "provider@example.test");
        emailConfig.setSenderFirstName("Provider");
        emailConfig.setSenderLastName("One");
        emailConfig.setConfigDetailsJson("{\"host\":\"smtp.example.test\",\"port\":\"587\",\"username\":\"user\",\"password\":\"secret\"}");
        return emailConfig;
    }

    private EmailConfig sendGridEmailConfig() {
        EmailConfig emailConfig = new EmailConfig(
                EmailConfig.EmailType.API, EmailConfig.EmailProvider.SENDGRID, "provider@example.test");
        emailConfig.setSenderFirstName("Provider");
        emailConfig.setSenderLastName("One");
        emailConfig.setConfigDetailsJson("{\"api_key\":\"test-key\"}");
        return emailConfig;
    }

    private DemographicManager mockDemographicManager() {
        DemographicManager demographicManager = mock(DemographicManager.class);
        when(demographicManager.getDemographic(loggedInInfo, 123)).thenReturn(new Demographic(123));
        return demographicManager;
    }

    private ProviderManager2 mockProviderManager() {
        ProviderManager2 providerManager = mock(ProviderManager2.class);
        when(providerManager.getProvider(loggedInInfo, PROVIDER_NO)).thenReturn(new Provider());
        return providerManager;
    }

    private EmailData emailDataWithAttachment(Path pdf) {
        EmailData emailData = emailData();
        emailData.setAttachments(new ArrayList<>(List.of(new EmailAttachment("document.pdf", pdf.toString(), DocumentType.DOC, 1))));
        return emailData;
    }

    /** A real one-page PDF in the secure temp directory, where the signer's own output would be. */
    private static Path writeSinglePagePdf(String prefix) throws IOException {
        return PdfSigningTestSupport.writeSinglePagePdf(PathValidationUtils.createSecureTempFile(prefix, ".pdf").toPath());
    }

}
