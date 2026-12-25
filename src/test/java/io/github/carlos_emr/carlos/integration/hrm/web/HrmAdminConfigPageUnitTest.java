/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.integration.hrm.web;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.integration.hrm.crypto.HrmVaultStatus;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import java.util.List;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Renders the HRM transport settings page as an administrator sees it. */
@Tag("unit")
@Tag("hrm")
@DisplayName("HRM settings page")
class HrmAdminConfigPageUnitTest {

    private static final String PAGE = "/WEB-INF/jsp/hospitalReportManager/adminHrmConfig.jsp";
    private static final String UNREADABLE = "Stored but unreadable, enter again";

    @TempDir
    Path directory;

    @Test
    void shouldAskForUnreadableSecretsAgain_insteadOfCallingThemConfigured() throws Exception {
        assertThat(badges(render(status(false, false, false)))).noneMatch(text -> text.contains(UNREADABLE));
        assertThat(badges(render(status(true, true, true)))).contains(
                "SSH Private Key: " + UNREADABLE,
                "SSH Private Key Passphrase (optional): " + UNREADABLE,
                "AES Decryption Key: " + UNREADABLE);
    }

    @Test
    void shouldOfferNoPollInterval_belowThirtyMinutes() throws Exception {
        assertThat(render(status(false, false, false)).getElementById("hrm-poll-interval").attr("min")).isEqualTo("30");
    }

    @Test
    void shouldMarkInformation_differentlyFromTrouble() throws Exception {
        Document page = render(status(false, false, false),
                new HrmAdminConfigViewModel.AlertSummary(1, "ENCODING_CONVERTED", "INFO", "FAKE information", "FAKE time"),
                new HrmAdminConfigViewModel.AlertSummary(2, "FILE_REFUSED", "WARNING", "FAKE warning", "FAKE time"));

        assertThat(page.select("section[aria-labelledby=hrmAlertsHeading] td .badge").eachAttr("class"))
                .containsExactly("badge text-bg-info", "badge text-bg-danger");
    }

    @Test
    void shouldSayThatHrmRequiresDeletion_besideTheOption() throws Exception {
        Document page = render(status(false, false, false));

        assertThat(page.getElementById(page.getElementById("hrm-delete-remote").attr("aria-describedby")).text())
                .contains("OntarioMD requires");
    }

    private static List<String> badges(Document page) {
        return page.select("section[aria-labelledby=hrmVaultStatusHeading] .badge").eachText();
    }

    private Document render(HrmVaultStatus status, HrmAdminConfigViewModel.AlertSummary... alerts) throws Exception {
        HrmAdminConfigViewModel model = new HrmAdminConfigViewModel(
                true, true, "", "", List.of(), status, List.of(), List.of(alerts));
        try (JspRenderServer server = JspRenderServer.builder(directory).jsp(PAGE).start()) {
            return server.render(PAGE, request -> request.setAttribute(ViewHrmConfig2Action.VIEW_MODEL_ATTR, model))
                    .assertOk().document();
        }
    }

    private static HrmVaultStatus status(boolean sshKeyLost, boolean passphraseLost, boolean aesKeyLost) {
        return new HrmVaultStatus(true, "sftp.fake-hrm.example", 22, "FAKE-USER", "Test", 30, 26214400, true, 3, 0,
                null, null, null, "FOUR_WAY", null, true, true, "FAKE", true, true, "FAKE", 0,
                sshKeyLost, passphraseLost, aesKeyLost);
    }
}
