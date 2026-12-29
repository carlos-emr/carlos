/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.managers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAO;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAOImpl;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManagerImpl;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.EmailConfigDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.EmailLogDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderExtDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.EmailConfig;
import io.github.carlos_emr.carlos.commn.model.EmailLog;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.email.core.EmailData;
import io.github.carlos_emr.carlos.email.core.EmailSender;
import io.github.carlos_emr.carlos.encounter.data.EctProgram;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.EmailSendingException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * The chart note of a delivered email, written with the real program lookup. Its DAO refuses
 * program 0, which is where a clinic that does not use programs files its notes.
 */
@Tag("unit")
@Tag("email")
@DisplayName("EmailManager chart note of a sent email")
class EmailManagerChartNoteUnitTest extends CarlosUnitTestBase {
    private static final String PROVIDER = "999998";

    private final SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
    private final EmailConfigDaoImpl emailConfigDao = mock(EmailConfigDaoImpl.class);
    private final EmailLogDaoImpl emailLogDao = mock(EmailLogDaoImpl.class);
    private final CaseManagementManager caseManagementManager = mock(CaseManagementManager.class);
    private final DemographicManager demographicManager = mock(DemographicManager.class);
    private final ProviderManager2 providerManager = mock(ProviderManager2.class);
    private final ProgramManagerImpl programManager = new ProgramManagerImpl();
    private final EmailManager emailManager = new EmailManager();
    private LoggedInInfo user;
    private String previousProgram;

    @BeforeEach
    void setUp() {
        registerMock(EformDataManager.class, mock(EformDataManager.class));
        registerMock(FormsManager.class, mock(FormsManager.class));
        registerMock(ProviderExtDao.class, mock(ProviderExtDao.class));
        // CommonLabResultData looks these up when the note writer loads it.
        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(PatientLabRoutingDao.class, mock(PatientLabRoutingDao.class));
        registerMock(ProviderLabRoutingDao.class, mock(ProviderLabRoutingDao.class));
        registerMock(QueueDocumentLinkDao.class, mock(QueueDocumentLinkDao.class));
        programManager.setProgramProviderDAO(new ProgramProviderDAOImpl());
        injectDependency(emailManager, "securityInfoManager", securityInfoManager);
        injectDependency(emailManager, "emailConfigDao", emailConfigDao);
        injectDependency(emailManager, "emailLogDao", emailLogDao);
        injectDependency(emailManager, "emailComposeManager", mock(EmailComposeManager.class));
        injectDependency(emailManager, "caseManagementManager", caseManagementManager);
        injectDependency(emailManager, "demographicManager", demographicManager);
        injectDependency(emailManager, "providerManager", providerManager);
        injectDependency(emailManager, "programManager", programManager);

        Provider provider = new Provider(PROVIDER);
        provider.setFirstName("FAKE");
        provider.setLastName("Sender");
        user = new LoggedInInfo();
        user.setLoggedInProvider(provider);
        when(securityInfoManager.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        when(emailConfigDao.findActiveEmailConfigById(1)).thenReturn(new EmailConfig(
                EmailConfig.EmailType.SMTP, EmailConfig.EmailProvider.LOCAL, "sender@example.invalid"));
        when(demographicManager.getDemographic(user, 7311)).thenReturn(new Demographic(7311));
        when(providerManager.getProvider(user, PROVIDER)).thenReturn(provider);
        org.mockito.Mockito.doAnswer(call -> {
            injectDependency(call.getArgument(0), "id", 77);
            return null;
        }).when(emailLogDao).persistForCurrentRecipients(any());
        SecRole doctor = new SecRole();
        injectDependency(doctor, "id", 3);
        when(caseManagementManager.getSecRoleByRoleName("doctor")).thenReturn(doctor);
        when(caseManagementManager.saveNoteSimpleReturnID(any())).thenReturn(81L);
        previousProgram = CarlosProperties.getInstance().getProperty("program");
        CarlosProperties.getInstance().setProperty("program", "off");
    }

    @AfterEach
    void restoreProgramSetting() {
        if (previousProgram == null) CarlosProperties.getInstance().remove("program");
        else CarlosProperties.getInstance().setProperty("program", previousProgram);
    }

    @Test
    @DisplayName("should only check existing IDs while the user has email read access")
    void shouldRecheckEmailAccess_whenRenderingAnotherPage() {
        List<Integer> ids = List.of(77, 78);
        when(securityInfoManager.hasPrivilege(user, "_email", SecurityInfoManager.READ, null))
                .thenReturn(false, true, false);
        when(emailLogDao.findExistingIds(ids)).thenReturn(Set.of(77));

        assertThat(emailManager.findReadableEmailLogIds(user, ids)).isEmpty();
        verifyNoInteractions(emailLogDao);
        assertThat(emailManager.findReadableEmailLogIds(user, ids)).containsExactly(77);
        assertThat(emailManager.findReadableEmailLogIds(user, ids)).isEmpty();

        verify(securityInfoManager, times(3)).hasPrivilege(user, "_email", SecurityInfoManager.READ, null);
        verify(emailLogDao).findExistingIds(ids);
        verifyNoMoreInteractions(emailLogDao);
    }

    @Test
    @DisplayName("should skip privilege and database lookups for a chart page without email links")
    void shouldSkipEmailChecks_whenNoTargetsArePresent() {
        assertThat(emailManager.findReadableEmailLogIds(user, null)).isEmpty();
        assertThat(emailManager.findReadableEmailLogIds(user, List.of())).isEmpty();
        verifyNoInteractions(securityInfoManager, emailLogDao);
    }

    private static EmailData email() {
        EmailData data = new EmailData();
        data.setSenderConfigId(1);
        data.setDemographicNo(7311);
        data.setProviderNo(PROVIDER);
        data.setRecipients(new String[]{"recipient@example.invalid"});
        data.setSubject("FAKE subject");
        data.setBody("FAKE body");
        data.setEncryptedMessage("");
        data.setInternalComment("");
        data.setAttachments(List.of());
        data.setChartDisplayOption(EmailLog.ChartDisplayOption.WITH_FULL_NOTE);
        return data;
    }

    private EmailLog send() {
        try (var senders = mockConstruction(EmailSender.class)) {
            EmailLog log = emailManager.sendEmail(user, email());
            assertThat(senders.constructed()).hasSize(1);
            return log;
        }
    }

    private CaseManagementNote savedNote() {
        ArgumentCaptor<CaseManagementNote> note = ArgumentCaptor.forClass(CaseManagementNote.class);
        verify(caseManagementManager).saveNoteSimpleReturnID(note.capture());
        return note.getValue();
    }

    @Test
    @DisplayName("should write and link the note when the clinic does not use programs")
    void shouldWriteTheNote_whenProgramsAreOff() {
        EmailLog log = send();

        assertThat(log.getStatus()).isEqualTo(EmailLog.EmailStatus.SUCCESS);
        assertThat(log.isChartNoteMissing()).isFalse();
        CaseManagementNote note = savedNote();
        assertThat(note.getDemographic_no()).isEqualTo("7311");
        assertThat(note.getNote()).contains("FAKE subject", "FAKE body");
        assertThat(note.isSigned()).isTrue();
        assertThat(note.getProgram_no()).isEqualTo("0");
        assertThat(note.getReporter_caisi_role()).isEqualTo("3");
        ArgumentCaptor<CaseManagementNoteLink> link = ArgumentCaptor.forClass(CaseManagementNoteLink.class);
        verify(caseManagementManager).saveNoteLink(link.capture());
        assertThat(link.getValue().getTableId()).isEqualTo(77L);
        assertThat(link.getValue().getNoteId()).isEqualTo(81L);
    }

    @Test
    @DisplayName("should keep the sender's role in the program when the clinic uses programs")
    void shouldUseTheProgramRole_whenProgramsAreOn() {
        ProgramProvider membership = new ProgramProvider();
        membership.setRoleId(12L);
        ProgramProviderDAO memberships = mock(ProgramProviderDAO.class);
        when(memberships.getProgramProvider(PROVIDER, 10016L)).thenReturn(membership);
        programManager.setProgramProviderDAO(memberships);

        try (var programs = mockConstruction(EctProgram.class,
                (program, context) -> when(program.getProgram(PROVIDER)).thenReturn("10016"))) {
            send();
        }

        assertThat(savedNote().getProgram_no()).isEqualTo("10016");
        assertThat(savedNote().getReporter_caisi_role()).isEqualTo("12");
    }

    @Test
    @DisplayName("should report a delivered email as sent but not charted when the note cannot be saved")
    void shouldReportTheMissingNote_whenItFailsAfterDelivery() {
        doThrow(new IllegalStateException("FAKE database failure"))
                .when(caseManagementManager).saveNoteSimpleReturnID(any());

        EmailLog log = send();

        assertThat(log.getStatus()).isEqualTo(EmailLog.EmailStatus.SUCCESS);
        assertThat(log.isChartNoteMissing()).isTrue();
        verify(emailLogDao, never()).updateEmailStatus(any(), org.mockito.ArgumentMatchers.eq(EmailLog.EmailStatus.FAILED), any(), any());
    }

    @Test
    @DisplayName("should not write a note, or report one missing, when the email was not sent")
    void shouldNotMentionTheNote_whenTheEmailWasNotSent() {
        EmailLog log;
        try (var senders = mockConstruction(EmailSender.class, (sender, context) ->
                doThrow(new EmailSendingException("FAKE refusal")).when(sender).send())) {
            log = emailManager.sendEmail(user, email());
        }

        assertThat(log.getStatus()).isEqualTo(EmailLog.EmailStatus.FAILED);
        assertThat(log.isChartNoteMissing()).isFalse();
        verify(caseManagementManager, never()).saveNoteSimpleReturnID(any());
    }

    @Test
    @DisplayName("should fall back to role zero when programs are off and the doctor role was renamed")
    void shouldFallBackToRoleZero_whenDoctorRoleIsRenamed() {
        when(caseManagementManager.getSecRoleByRoleName("doctor")).thenReturn(null);

        EmailLog log = send();

        assertThat(log.getStatus()).isEqualTo(EmailLog.EmailStatus.SUCCESS);
        assertThat(log.isChartNoteMissing()).isFalse();
        assertThat(savedNote().getReporter_caisi_role()).isEqualTo("0");
    }
}
