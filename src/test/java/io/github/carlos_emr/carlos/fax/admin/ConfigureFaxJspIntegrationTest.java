/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.fax.admin;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.crypto.spec.SecretKeySpec;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.FaxJobDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDao;
import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.fax.core.FaxImporter;
import io.github.carlos_emr.carlos.managers.FaxManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.EncryptionUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The page "Configure Fax": which account its form carries, and that the stored password never gets into it. */
@Tag("integration")
@Tag("fax")
@Tag("admin")
@DisplayName("Configure Fax, the page")
class ConfigureFaxJspIntegrationTest {

    private static final String PASSWORD = "FAKE-stored-password";
    private static final SecurityInfoManager RIGHTS = mock(SecurityInfoManager.class);
    private static final FaxManager FAXES = mock(FaxManager.class);
    private static final FaxImporter IMPORTER = mock(FaxImporter.class);
    private static final QueueDao QUEUES = mock(QueueDao.class);

    @TempDir
    static Path directory;

    private static JspRenderServer server;

    private static Object originalKey;

    private static Field passwordKey() throws NoSuchFieldException {
        Field key = EncryptionUtils.class.getDeclaredField("SECRET_KEY_SPEC");
        key.setAccessible(true);
        return key;
    }

    @BeforeAll
    static void startServer() throws Exception {
        originalKey = passwordKey().get(null);
        passwordKey().set(null, new SecretKeySpec(new byte[32], "AES"));
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/admin/configureFax.jsp", "/WEB-INF/jsp/includes/spinner.jspf")
                .grantRole("admin", "x", RIGHTS)
                .controller(ConfigureFaxController.class, () -> new ConfigureFaxController(RIGHTS,
                        new FaxAccountsViewModelAssembler(RIGHTS, FAXES, IMPORTER, QUEUES), mock(FaxAccountSettingsService.class),
                        mock(FaxConnectionTestService.class), FAXES, IMPORTER))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        passwordKey().set(null, originalKey);
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void storeAccounts() {
        when(RIGHTS.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        FaxConfig second = account(9, "FAKE <b>East</b>", FaxConfig.ProviderType.SRFAX);
        second.setQueue(3);
        second.setActive(true);
        second.setDownload(true);
        when(FAXES.getFaxConfigurationAccounts(any())).thenReturn(List.of(
                account(4, "FAKE relay", FaxConfig.ProviderType.MIDDLEWARE),
                account(7, "FAKE \"West\"", FaxConfig.ProviderType.SRFAX), second));
        when(QUEUES.getHashMapOfQueues()).thenReturn(new HashMap<>(Map.of(1, "default", 3, "FAKE \"queue\"")));
        when(IMPORTER.getPollingFailures()).thenReturn(Map.of());
        when(IMPORTER.blockedAccounts(any())).thenReturn(List.of());
    }

    private static FaxConfig account(int id, String name, FaxConfig.ProviderType provider) {
        FaxConfig account = new FaxConfig();
        account.setId(id);
        account.setAccountName(name);
        account.setProviderType(provider);
        account.setFaxUser("12345" + id);
        account.setFaxPasswd(PASSWORD);
        account.setFaxNumber("416555010" + id);
        account.setSenderEmail("fake" + id + "@example.invalid");
        account.setActive(false);
        account.setDownload(false);
        return account;
    }

    private static JspRenderServer.RenderedPage answer(String address) throws Exception {
        return server.open(address).render(setup -> {
            PageServletFixture.signIn(setup.getSession());
            setup.getSession().setAttribute("userrole", "admin");
        });
    }

    private static Document page(String address) throws Exception {
        Document page = answer(address).assertOk().document();
        assertThat(page.outerHtml()).doesNotContain(PASSWORD);
        return page;
    }

    private static String value(Document page, String field) {
        return page.expectFirst("#configFrm [name=" + field + "]").val();
    }

    @Test
    void shouldShowTheFirstUsableAccount_withoutAChoice() throws Exception {
        Document page = page("/admin/ViewConfigureFax");

        assertThat(page.expectFirst("#configFrm").attr("action")).endsWith("/admin/ConfigureFax");
        assertThat(value(page, "id")).isEqualTo("7");
        assertThat(value(page, "faxUser")).isEqualTo("123457");
        assertThat(value(page, "faxPassword")).isEqualTo(FaxPasswordMask.maskPasswordForDisplay(PASSWORD));
        assertThat(value(page, "accountName")).isEqualTo("FAKE \"West\"");
        assertThat(value(page, "inboxQueue")).isEqualTo("1");
        assertThat(value(page, "activeState")).isEqualTo("false");
        assertThat(value(page, "providerType")).isEqualTo("SRFAX");
        assertThat(page.select("[name=method]")).isEmpty();
        assertThat(page.select("#faxAccountPicker a").eachAttr("href"))
                .containsExactly("?faxAccountId=7", "?faxAccountId=9", "?faxAccountId=-1");
        assertThat(page.select(".fax-poll-failure, #faxMigration")).isEmpty();
    }

    @Test
    void shouldShowTheChosenAccount_withItsQueueAndItsSwitches() throws Exception {
        Document page = page("/admin/ViewConfigureFax?faxAccountId=9");

        assertThat(value(page, "id")).isEqualTo("9");
        assertThat(value(page, "accountName")).isEqualTo("FAKE <b>East</b>");
        assertThat(value(page, "inboxQueue")).isEqualTo("3");
        assertThat(value(page, "activeState")).isEqualTo("true");
        assertThat(value(page, "downloadState")).isEqualTo("true");
        assertThat(page.select("#on[checked], #downloadCheckbox[checked]")).hasSize(2);
        assertThat(page.select("#of[checked]")).isEmpty();
        assertThat(page.select("#faxAccountPicker b")).isEmpty();
    }

    @Test
    void shouldOfferAnEmptyForm_forANewAccount() throws Exception {
        Document page = page("/admin/ViewConfigureFax?faxAccountId=-1");

        assertThat(value(page, "id")).isEqualTo("-1");
        for (String field : List.of("faxUser", "faxPassword", "faxNumber", "senderEmail", "accountName")) {
            assertThat(value(page, field)).as(field).isEmpty();
        }
        assertThat(value(page, "inboxQueue")).isEqualTo("1");
        assertThat(page.select("#of[checked]")).hasSize(1);
    }

    @Test
    void shouldOfferAnEmptyForm_whenThereIsNoUsableAccount() throws Exception {
        when(FAXES.getFaxConfigurationAccounts(any())).thenReturn(List.of());
        when(QUEUES.getHashMapOfQueues()).thenReturn(new HashMap<>());

        Document page = page("/admin/ViewConfigureFax");

        assertThat(value(page, "id")).isEqualTo("-1");
        assertThat(value(page, "inboxQueue")).isEqualTo("1");
        assertThat(page.select("#faxAccountPicker")).isEmpty();
    }

    @Test
    void shouldAnswerBadRequest_forAnAccountThatCannotBeEdited() throws Exception {
        assertThat(answer("/admin/ViewConfigureFax?faxAccountId=4").status()).isEqualTo(400);
        assertThat(answer("/admin/ViewConfigureFax?faxAccountId=4711").status()).isEqualTo(400);
        assertThat(answer("/admin/ViewConfigureFax?faxAccountId=FAKE").status()).isEqualTo(400);
    }

    @Test
    void shouldShowTheScheduler_onlyWithTheRightToRestartIt() throws Exception {
        assertThat(page("/admin/ViewConfigureFax").select("#restartFaxSchedulerBtn, #faxStatusDetails")).hasSize(2);

        when(RIGHTS.hasPrivilege(any(), eq("_admin.fax.restart"), anyString(), nullable(String.class))).thenReturn(false);

        Document page = page("/admin/ViewConfigureFax");
        assertThat(page.select("#restartFaxSchedulerBtn, #faxStatusDetails")).isEmpty();
        assertThat(page.select("#pendingFaxesSection, #submit")).hasSize(2);
    }

    @Test
    void shouldGiveTheScriptItsAddressesAndTexts_encodedOnce() throws Exception {
        Element script = page("/admin/ViewConfigureFax").expectFirst("script[src*='/js/configureFax.js']");

        assertThat(script.attr("data-restart-url")).endsWith("/admin/RestartFaxScheduler");
        assertThat(script.attr("data-status-url")).endsWith("/admin/FaxSchedulerStatus");
        assertThat(script.attr("data-test-url")).endsWith("/admin/TestFaxConnection");
        assertThat(script.attr("data-pending-url")).endsWith("/admin/PendingIncomingFaxes");
        assertThat(script.attr("data-restart-failed")).isEqualTo("Failed to restart scheduler:");
        assertThat(script.outerHtml()).doesNotContain("&amp;");
    }

    @Test
    void shouldWarn_aboutFailedPollsAndRetiredAccounts() throws Exception {
        Instant since = Instant.parse("2026-12-30T10:00:00Z");
        FaxImporter.PollingFailure failure = new FaxImporter.PollingFailure(5, since, since.plusSeconds(3600));
        // Account 7 fetches nothing, so its old failures concern nobody.
        when(IMPORTER.getPollingFailures()).thenReturn(Map.of(7, failure, 9, failure));
        when(IMPORTER.blockedAccounts(any())).thenReturn(List.of(
                new FaxImporter.BlockedAccount(4, new FaxJobDao.BlockedWork(1, 2, 3, 4), null)));

        Document page = page("/admin/ViewConfigureFax");

        Element warning = page.expectFirst(".fax-poll-failure");
        assertThat(page.select(".fax-poll-failure")).hasSize(1);
        assertThat(warning.attr("data-account-id")).isEqualTo("9");
        assertThat(warning.expectFirst("strong").text()).contains("FAKE <b>East</b>");
        assertThat(warning.expectFirst(".fax-poll-attempts").text()).isEqualTo("5");
        assertThat(page.select("#faxMigration tr[data-account-id=4] td").eachText())
                .hasSize(5).startsWith("1", "2", "3", "4");
    }
}
