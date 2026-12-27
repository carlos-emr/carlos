/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.email.helpers;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.model.EmailAttachment;
import io.github.carlos_emr.carlos.commn.model.EmailConfig;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.EmailSendingException;
import io.github.carlos_emr.carlos.utility.EncryptionUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Exercises the sender entry points without contacting any mail provider. */
@Tag("unit")
@Tag("email")
class EmailTransportConfigurationUnitTest extends CarlosUnitTestBase {
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "null", "[]", "true", "{}", "{\"host\":null}",
            "{\"host\":\"localhost\",\"port\":\"invalid\"}",
            "{\"host\":\"localhost\",\"port\":65536}",
            "{\"password\":\"private-sentinel\",invalid}"})
    void shouldReportCheckedPrivateErrors_withInvalidStoredConfiguration(String json) {
        createAndRegisterMock(SecurityInfoManager.class);
        createAndRegisterMock(org.springframework.mail.javamail.JavaMailSender.class);
        EmailConfig config = new EmailConfig();
        config.setConfigDetailsJson(json);
        for (SMTPEmailSender sender : List.of(
                new SMTPEmailSender(null, config, new String[0], "", "", List.of()),
                new LocalSMTPEmailSender(null, config, new String[0], "", "", List.of()))) {
            assertThatThrownBy(() -> sender.createTLSMailSender(config))
                    .isInstanceOf(EmailSendingException.class)
                    .hasMessageNotContaining("private-sentinel")
                    .hasNoCause();
        }
    }

    @Test
    void shouldKeepValidTransportSettings_withStringOrNumericPorts() throws Exception {
        createAndRegisterMock(SecurityInfoManager.class);
        createAndRegisterMock(org.springframework.mail.javamail.JavaMailSender.class);
        EmailConfig config = new EmailConfig();
        config.setConfigDetailsJson("{\"host\":\"localhost\",\"port\":25}");
        var local = new LocalSMTPEmailSender(null, config, new String[0], "", "", List.of());
        assertThat(((JavaMailSenderImpl) local.createTLSMailSender(config)).getPort()).isEqualTo(25);
        config.setConfigDetailsJson("{\"host\":\"smtp.example.invalid\",\"port\":\"587\","
                + "\"username\":\"operator\",\"password\":\"private-sentinel\"}");
        var smtp = new SMTPEmailSender(null, config, new String[0], "", "", List.of());
        var sender = (JavaMailSenderImpl) smtp.createTLSMailSender(config);
        assertThat(sender.getHost()).isEqualTo("smtp.example.invalid");
        assertThat(sender.getPort()).isEqualTo(587);
        assertThat(sender.getJavaMailProperties())
                .containsEntry("mail.smtp.ssl.checkserveridentity", "true")
                .containsEntry("mail.smtp.starttls.required", "true")
                .containsEntry("mail.smtp.ssl.protocols", "TLSv1.2 TLSv1.3")
                .containsEntry("mail.smtp.connectiontimeout", "30000")
                .containsEntry("mail.smtp.timeout", "30000")
                .containsEntry("mail.smtp.writetimeout", "30000");
        assertThat(sender.getPassword()).isEqualTo("private-sentinel");
    }

    @Test
    void shouldEncodeTheOriginalAttachmentBytes_inSendGridJson(@TempDir Path folder) throws Exception {
        createAndRegisterMock(SecurityInfoManager.class);
        EmailConfig config = new EmailConfig();
        config.setSenderEmail("sender@example.invalid");
        config.setSenderFirstName("Test");
        config.setSenderLastName("Sender");
        byte[] bytes = {'%', 'P', 'D', 'F', '-', 0, (byte) 0xfb, (byte) 0xff};
        Path file = Files.write(folder.resolve("stored.pdf"), bytes);
        EmailAttachment attachment = new EmailAttachment();
        attachment.setFileName("report.pdf");
        attachment.setFilePath(file.toString());
        var sender = new APISendGridEmailSender(new LoggedInInfo(), config,
                new String[]{"recipient@example.invalid"}, "Subject", "Body", List.of(attachment));

        // Build the request body without invoking the transport or resolving an endpoint.
        String body = ReflectionTestUtils.invokeMethod(sender, "createEmailJSON");
        var attachments = new ObjectMapper().readTree(body).path("attachments");
        assertThat(attachments.isArray()).isTrue();
        assertThat(attachments.size()).isEqualTo(1);
        var part = attachments.get(0);
        assertThat(part.path("filename").asText()).isEqualTo("report.pdf");
        assertThat(part.path("type").asText()).isEqualTo("application/pdf");
        assertThat(part.path("disposition").asText()).isEqualTo("attachment");
        assertThat(part.path("content").asText()).isEqualTo("JVBERi0A+/8=");
        assertThat(part.path("content").binaryValue()).containsExactly(bytes);
    }

    @Test
    void shouldSignInWithTheRealPassword_whenItIsStoredEncrypted() throws Exception {
        createAndRegisterMock(SecurityInfoManager.class);
        createAndRegisterMock(org.springframework.mail.javamail.JavaMailSender.class);
        prepareEncryptionKey();
        EmailConfig config = new EmailConfig();
        config.setConfigDetailsJson("{\"host\":\"localhost\",\"port\":25,\"username\":\"operator\",\"password\":\""
                + EncryptionUtils.encrypt("private-sentinel") + "\"}");

        for (SMTPEmailSender sender : List.of(
                new SMTPEmailSender(null, config, new String[0], "", "", List.of()),
                new LocalSMTPEmailSender(null, config, new String[0], "", "", List.of()))) {
            assertThat(((JavaMailSenderImpl) sender.createTLSMailSender(config)).getPassword())
                    .isEqualTo("private-sentinel");
        }
    }

    @Test
    void shouldNameTheSettingOnly_whenStoredPasswordCannotBeRead() throws Exception {
        createAndRegisterMock(SecurityInfoManager.class);
        createAndRegisterMock(org.springframework.mail.javamail.JavaMailSender.class);
        prepareEncryptionKey();
        EmailConfig config = new EmailConfig();
        config.setConfigDetailsJson("{\"host\":\"localhost\",\"port\":25,\"username\":\"operator\","
                + "\"password\":\"{ENC}bm90IG1hZGUgd2l0aCB0aGlzIGtleQ==\"}");
        var sender = new SMTPEmailSender(null, config, new String[0], "", "", List.of());

        assertThatThrownBy(() -> sender.createTLSMailSender(config))
                .isInstanceOf(EmailSendingException.class)
                .hasMessageContaining("password").hasMessageNotContaining("{ENC}").hasNoCause();
    }

    private static void prepareEncryptionKey() throws Exception {
        CarlosProperties.getInstance().setProperty(EncryptionUtils.SECRET_KEY_ENV_VAR, EncryptionUtils.generateSecretKey());
        EncryptionUtils.prepareSecretKeySpec();
    }

    @Test
    void shouldRejectAbsentApiCredentials_withSendGridConfiguration() throws Exception {
        EmailConfig config = new EmailConfig();
        config.setConfigDetailsJson("{\"api_key\":null}");
        // Parsed outside the assertion: parse and requiredText throw the same checked
        // exception, and the test is about the missing key, not the JSON.
        var settings = EmailTransportConfiguration.parse(config);
        assertThatThrownBy(() -> EmailTransportConfiguration.requiredText(settings, "api_key"))
                .isInstanceOf(EmailSendingException.class).hasMessageContaining("api_key");
    }
}
