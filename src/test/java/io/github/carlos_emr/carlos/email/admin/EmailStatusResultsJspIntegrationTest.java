/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.email.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.EmailLogDaoImpl;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.EmailConfig;
import io.github.carlos_emr.carlos.commn.model.EmailLog;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.email.core.EmailStatusResult;
import io.github.carlos_emr.carlos.managers.EmailManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Date;
import java.util.List;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

/** Renders {@code emailStatusResults.jspf}, the cards of Manage Emails, from stored email logs. */
@Tag("integration")
@Tag("email")
@DisplayName("Manage Emails cards")
class EmailStatusResultsJspIntegrationTest {
    private static final Path CARDS = Path.of("src/main/webapp/WEB-INF/jsp/admin/emailStatusResults.jspf");
    private static final String PAGE = "/WEB-INF/jsp/test/emailStatusResults.jsp";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory)
                .file(PAGE, "<%@ page contentType=\"text/html; charset=UTF-8\" pageEncoding=\"UTF-8\" %>\n"
                        + Files.readString(CARDS))
                .jsp(PAGE)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static EmailLog storedEmail(EmailLog.EmailStatus status) {
        EmailConfig sender = new EmailConfig(null, null, "clinic@example.invalid");
        sender.setSenderFirstName("FAKE");
        sender.setSenderLastName("Clinic");
        Demographic patient = new Demographic(7311);
        patient.setFirstName("FAKE");
        patient.setLastName("Patient");
        Provider provider = new Provider("999998");
        provider.setFirstName("FAKE");
        provider.setLastName("Provider");
        EmailLog log = new EmailLog(sender, "clinic@example.invalid", new String[] {"patient@example.invalid"},
                "FAKE subject", "FAKE body", status);
        ReflectionTestUtils.setField(log, "id", 7003);
        log.setDemographic(patient);
        log.setProvider(provider);
        return log;
    }

    /** The list as the page gets it: read through the manager, then rendered. */
    private static Document cards(EmailLog log) throws Exception {
        LoggedInInfo user = new LoggedInInfo();
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(user, "_email", SecurityInfoManager.READ, null)).thenReturn(true);
        EmailLogDaoImpl logs = mock(EmailLogDaoImpl.class);
        when(logs.getEmailStatusByDateDemographicSenderStatus(any(), any(), any(), any(), any())).thenReturn(List.of(log));
        EmailManager manager = new EmailManager();
        ReflectionTestUtils.setField(manager, "securityInfoManager", security);
        ReflectionTestUtils.setField(manager, "emailLogDao", logs);
        List<EmailStatusResult> results = manager.getEmailStatusByDateDemographicSenderStatus(
                user, "2026-01-01", "2026-12-31", null, null, null);
        return server.render(PAGE, request -> request.setAttribute("emailStatusResults", results)).assertOk().document();
    }

    @Test
    @DisplayName("should say that an email was encrypted without showing its password")
    void shouldNotShowThePassword_forEncryptedEmail() throws Exception {
        EmailLog log = storedEmail(EmailLog.EmailStatus.SUCCESS);
        log.setIsEncrypted(true);
        log.setPassword("FAKE-pdf-password");

        Document page = cards(log);

        assertThat(page.html()).doesNotContain("FAKE-pdf-password");
        assertThat(page.select(".email-info-table .fa-lock").parents().first().text()).isEqualTo("Encrypted");
    }

    @Test
    @DisplayName("should offer Resolve and a copy once an unconfirmed email has waited 15 minutes")
    void shouldOfferResolveAndCopy_whenUnconfirmedEmailHasWaited() throws Exception {
        EmailLog log = storedEmail(EmailLog.EmailStatus.UNCONFIRMED);
        log.setTimestamp(new Date(System.currentTimeMillis() - 16 * 60_000L));

        Document page = cards(log);

        assertThat(page.select("#btnResolve7003")).hasSize(1);
        assertThat(page.select("#btnResend7003")).hasSize(1);
        assertThat(page.select("#deliveryNote7003").text()).contains("Delivery is unconfirmed").doesNotContain("15 minutes");
    }

    @Test
    @DisplayName("should ask to wait while an unconfirmed email may still be sending")
    void shouldAskToWait_whenUnconfirmedEmailIsRecent() throws Exception {
        EmailLog log = storedEmail(EmailLog.EmailStatus.UNCONFIRMED);
        log.setTimestamp(new Date(System.currentTimeMillis() - 14 * 60_000L));

        Document page = cards(log);

        assertThat(page.select("#btnResolve7003, #btnResend7003")).isEmpty();
        assertThat(page.select("#deliveryNote7003").text()).contains("Delivery is unconfirmed", "15 minutes");
    }

    @Test
    @DisplayName("should keep offering Resolve for a failed email and only a copy for a sent one")
    void shouldKeepTheOtherButtons_forFailedAndSentEmails() throws Exception {
        Document failed = cards(storedEmail(EmailLog.EmailStatus.FAILED));
        assertThat(failed.select("#btnResolve7003, #btnResend7003")).hasSize(2);
        Document sent = cards(storedEmail(EmailLog.EmailStatus.SUCCESS));
        assertThat(sent.select("#btnResolve7003")).isEmpty();
        assertThat(sent.select("#btnResend7003")).hasSize(1);
        assertThat(sent.select("#deliveryNote7003")).isEmpty();
    }
}
