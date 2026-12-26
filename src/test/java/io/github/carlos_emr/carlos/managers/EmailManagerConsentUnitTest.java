/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.managers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.EmailConfigDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.EmailLogDaoImpl;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.EmailConfig;
import io.github.carlos_emr.carlos.commn.model.EmailLog;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.email.core.EmailConsentRefusedException;
import io.github.carlos_emr.carlos.email.core.EmailData;
import io.github.carlos_emr.carlos.email.core.EmailSender;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** The send itself reads the patient's consent, whatever the window that posted the email showed. */
@ExtendWith(MockitoExtension.class)
@Tag("unit")
@Tag("email")
@DisplayName("EmailManager patient consent")
class EmailManagerConsentUnitTest extends CarlosUnitTestBase {
    @Mock private SecurityInfoManager securityInfoManager;
    @Mock private EmailConfigDaoImpl emailConfigDao;
    @Mock private EmailLogDaoImpl emailLogDao;
    @Mock private DemographicManager demographicManager;
    @Mock private ProviderManager2 providerManager;
    @Mock private EmailComposeManager emailComposeManager;
    @InjectMocks private EmailManager emailManager;
    private final LoggedInInfo user = new LoggedInInfo();

    @BeforeEach
    void allowSending() {
        when(securityInfoManager.hasPrivilege(user, "_email", SecurityInfoManager.WRITE, null)).thenReturn(true);
        lenient().when(emailConfigDao.findActiveEmailConfigById(1)).thenReturn(new EmailConfig(
                EmailConfig.EmailType.SMTP, EmailConfig.EmailProvider.LOCAL, "sender@example.invalid"));
        lenient().when(demographicManager.getDemographic(user, 7311)).thenReturn(new Demographic(7311));
        lenient().when(providerManager.getProvider(user, "999998")).thenReturn(new Provider("999998"));
    }

    private static EmailData email() {
        EmailData data = new EmailData();
        data.setSenderConfigId(1);
        data.setDemographicNo(7311);
        data.setProviderNo("999998");
        data.setRecipients(new String[]{"recipient@example.invalid"});
        data.setSubject("FAKE subject");
        data.setBody("FAKE body");
        data.setEncryptedMessage("");
        data.setInternalComment("");
        data.setAttachments(List.of());
        data.setChartDisplayOption(EmailLog.ChartDisplayOption.WITHOUT_NOTE);
        return data;
    }

    @Test
    @DisplayName("should send and store nothing, and leave an audit entry, when the patient refused email")
    void shouldSendNothing_whenThePatientRefusedEmail() {
        when(emailComposeManager.hasRefusedEmail(user, 7311)).thenReturn(true);

        try (var senders = mockConstruction(EmailSender.class)) {
            assertThatThrownBy(() -> emailManager.sendEmail(user, email())).isInstanceOf(EmailConsentRefusedException.class);
            assertThat(senders.constructed()).isEmpty();
            logActionMock.verify(() -> LogAction.addLog(user, "EmailManager.sendEmail", "Email", "refused: patient consent", "7311", ""));
        }
        verifyNoInteractions(emailConfigDao, emailLogDao);
    }

    @Test
    @DisplayName("should send when the chart holds no refusal")
    void shouldSend_whenThePatientDidNotRefuse() {
        try (var senders = mockConstruction(EmailSender.class)) {
            assertThat(emailManager.sendEmail(user, email()).getStatus()).isEqualTo(EmailLog.EmailStatus.SUCCESS);
            assertThat(senders.constructed()).hasSize(1);
        }
    }
}
