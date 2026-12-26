// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
package io.github.carlos_emr.carlos.commn.dao;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.EmailConfig;
import io.github.carlos_emr.carlos.commn.model.EmailConfig.EmailProvider;
import io.github.carlos_emr.carlos.commn.model.EmailConfig.EmailType;
import io.github.carlos_emr.carlos.commn.model.EmailLog;
import io.github.carlos_emr.carlos.email.core.EmailData;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.EmailManager;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.EncryptionUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Exercises the release schema and real JPA queries; each test rolls back its owned rows. */
@Tag("integration")
@Tag("dao")
class EmailConfigDaoIntegrationTest extends CarlosTestBase {
    @Autowired private EmailConfigDao dao;
    @PersistenceContext private EntityManager entityManager;

    private EmailConfig save(String sender, EmailType type, EmailProvider provider, boolean active) {
        EmailConfig config = new EmailConfig(type, provider, sender);
        config.setActive(active);
        config.setSenderFirstName("Coverage");
        config.setSenderLastName("Fixture");
        config.setConfigDetailsJson("{}");
        dao.persist(config);
        return config;
    }

    private void reload() {
        entityManager.flush();
        entityManager.clear();
    }

    @Test
    void shouldMatchAllCriteria_whenConfigurationsShareSender() {
        String sender = "shared@example.invalid";
        EmailConfig expected = save(sender, EmailType.SMTP, EmailProvider.LOCAL, true);
        save(sender, EmailType.API, EmailProvider.LOCAL, true);
        save(sender, EmailType.SMTP, EmailProvider.GMAIL, true);
        save("other@example.invalid", EmailType.SMTP, EmailProvider.LOCAL, true);
        save(sender, EmailType.SMTP, EmailProvider.LOCAL, false);
        reload();
        assertThat(dao.findActiveEmailConfig(new EmailConfig(EmailType.SMTP, EmailProvider.LOCAL, sender)).getId())
                .isEqualTo(expected.getId());
    }

    @Test
    void shouldExcludeInactiveConfigurations_fromEveryActiveLookup() {
        EmailConfig inactive = save("inactive@example.invalid", EmailType.SMTP, EmailProvider.LOCAL, false);
        EmailConfig active = save("active@example.invalid", EmailType.SMTP, EmailProvider.LOCAL, true);
        reload();
        assertThat(dao.findActiveEmailConfig(inactive)).isNull();
        assertThat(dao.findActiveEmailConfig(inactive.getSenderEmail())).isNull();
        assertThat(dao.findActiveEmailConfigById(inactive.getId())).isNull();
        assertThat(dao.fillAllActiveEmailConfigs()).extracting(EmailConfig::getId)
                .contains(active.getId()).doesNotContain(inactive.getId());
        assertThat(dao.findActiveEmailConfig(active.getSenderEmail()).getId()).isEqualTo(active.getId());
    }

    @Test
    void shouldReturnNull_whenNoConfigurationMatches() {
        assertThat(dao.findActiveEmailConfig("missing@example.invalid")).isNull();
        assertThat(dao.findActiveEmailConfigById(-1)).isNull();
        assertThat(dao.findActiveEmailConfig(new EmailConfig(EmailType.API, EmailProvider.SENDGRID,
                "missing@example.invalid"))).isNull();
    }

    @Test
    void shouldPersistLongJson_withoutTruncation() {
        // Synthetic payload exceeds VARCHAR(255), exercising this release's TEXT mapping.
        EmailConfig config = save("long@example.invalid", EmailType.SMTP, EmailProvider.LOCAL, true);
        String json = "{\"fixture\":\"" + "synthetic-only-".repeat(1000) + "\"}";
        config.setConfigDetailsJson(json);
        dao.merge(config);
        reload();
        assertThat(dao.findActiveEmailConfigById(config.getId()).getConfigDetailsJson()).isEqualTo(json);
    }

    @ParameterizedTest
    @EnumSource(EmailProvider.class)
    void shouldRoundTripProvider_whenReloadedFromDatabase(EmailProvider provider) {
        EmailConfig config = save("provider@example.invalid", EmailType.SMTP, provider, true);
        reload();
        EmailConfig loaded = dao.findActiveEmailConfigById(config.getId());
        assertThat(loaded.getEmailProvider()).isEqualTo(provider);
        assertThat(loaded.getEmailType()).isEqualTo(EmailType.SMTP);
    }

    @ParameterizedTest
    @EnumSource(EmailType.class)
    void shouldRoundTripType_whenReloadedFromDatabase(EmailType type) {
        EmailConfig config = save("type@example.invalid", type, EmailProvider.LOCAL, true);
        reload();
        assertThat(dao.findActiveEmailConfigById(config.getId()).getEmailType()).isEqualTo(type);
    }

    @Test
    void shouldStopSelectingConfiguration_afterDeactivation() {
        EmailConfig config = save("toggle@example.invalid", EmailType.SMTP, EmailProvider.LOCAL, true);
        reload();
        EmailConfig loaded = dao.findActiveEmailConfigById(config.getId());
        loaded.setActive(false);
        dao.merge(loaded);
        reload();
        assertThat(dao.findActiveEmailConfigById(config.getId())).isNull();
        assertThat(dao.findActiveEmailConfig(config.getSenderEmail())).isNull();
    }

    @Test
    void shouldTreatQuotedSenderAsData_whenQuerying() {
        String sender = "quote' OR '1'='1@example.invalid";
        EmailConfig config = save(sender, EmailType.SMTP, EmailProvider.LOCAL, true);
        save("unrelated@example.invalid", EmailType.SMTP, EmailProvider.LOCAL, true);
        reload();
        assertThat(dao.findActiveEmailConfig(sender).getId()).isEqualTo(config.getId());
    }

    /** Takes the account for one email, as every send does, and returns what its row holds afterwards. */
    private String storedDetailsAfterUse(String details) {
        EmailConfig config = save("stored@example.invalid", EmailType.SMTP, EmailProvider.LOCAL, true);
        config.setConfigDetailsJson(details);
        dao.merge(config);
        reload();
        LoggedInInfo user = new LoggedInInfo();
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(user, "_email", SecurityInfoManager.WRITE, null)).thenReturn(true);
        DemographicManager demographics = mock(DemographicManager.class);
        when(demographics.getDemographic(user, Integer.valueOf(7311))).thenReturn(new Demographic(7311));
        EmailManager manager = new EmailManager();
        ReflectionTestUtils.setField(manager, "securityInfoManager", security);
        ReflectionTestUtils.setField(manager, "emailConfigDao", dao);
        ReflectionTestUtils.setField(manager, "emailLogDao", mock(EmailLogDaoImpl.class));
        ReflectionTestUtils.setField(manager, "demographicManager", demographics);
        ReflectionTestUtils.setField(manager, "providerManager", mock(ProviderManager2.class));
        EmailData email = new EmailData();
        email.setSenderConfigId(config.getId());
        email.setDemographicNo(7311);
        email.setProviderNo("999998");
        email.setRecipients(new String[] {"recipient@example.invalid"});
        email.setSubject("FAKE subject");
        email.setBody("FAKE body");
        email.setEncryptedMessage("");
        email.setInternalComment("");
        email.setAttachments(List.of());
        email.setChartDisplayOption(EmailLog.ChartDisplayOption.WITHOUT_NOTE);
        try (var _ = mockStatic(LogAction.class)) {
            manager.prepareEmailForOutbox(user, email);
        }
        reload();
        return dao.find(config.getId()).getConfigDetailsJson();
    }

    @ParameterizedTest
    @ValueSource(strings = {"password", "api_key"})
    void shouldStoreCredentialEncrypted_onceTheAccountIsUsed(String credential) throws Exception {
        prepareEncryptionKey();

        String stored = storedDetailsAfterUse("{\"host\":\"localhost\",\"port\":25,\"" + credential + "\":\"FAKE-credential\"}");

        JsonNode settings = new ObjectMapper().readTree(stored);
        assertThat(settings.get(credential).textValue()).startsWith("{ENC}").doesNotContain("FAKE-credential");
        assertThat(EncryptionUtils.decrypt(settings.get(credential).textValue())).isEqualTo("FAKE-credential");
        assertThat(settings.get("host").textValue()).isEqualTo("localhost");
        assertThat(settings.get("port").intValue()).isEqualTo(25);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{ \"host\": \"127.0.0.1\", \"port\": \"25\" }",
            "{\"host\":\"127.0.0.1\",\"password\":\"{ENC}FAKE\"}",
            "{\"host\":\"127.0.0.1\",\"password\":\"\"}",
            "not JSON, \"password\":\"FAKE\""})
    void shouldLeaveSettingsAsTheyAre_whenNothingNeedsEncrypting(String details) throws Exception {
        prepareEncryptionKey();

        assertThat(storedDetailsAfterUse(details)).isEqualTo(details);
    }

    private static void prepareEncryptionKey() throws Exception {
        CarlosProperties.getInstance().setProperty(EncryptionUtils.SECRET_KEY_ENV_VAR, EncryptionUtils.generateSecretKey());
        EncryptionUtils.prepareSecretKeySpec();
    }
}
