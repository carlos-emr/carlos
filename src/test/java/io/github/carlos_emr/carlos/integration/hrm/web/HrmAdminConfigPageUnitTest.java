/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.integration.hrm.web;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.hrm.crypto.HrmVaultStatus;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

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

    @ParameterizedTest
    @ValueSource(strings = {
            "/WEB-INF/jsp/administration/index.jsp", "/WEB-INF/jsp/web/inboxhub/InboxhubTopbar.jsp"})
    void shouldTellAdministratorsOfOpenAlerts_onOtherPages(String page) throws Exception {
        String billRegion = CarlosProperties.getInstance().getProperty("billregion");
        CarlosProperties.getInstance().setProperty("billregion", "ON");
        try (JspRenderServer server = JspRenderServer.builder(directory).jsp(page)
                .grantRole("FAKE clerk", "r").start()) {
            Document told = menu(server, page, 7);
            assertThat(told.select(".hrm-open-alerts").eachText()).containsExactly("HRM alerts: 7");
            assertThat(menu(server, page, 0).select(".hrm-open-alerts")).isEmpty();
            assertThat(menu(server, page, null).select(".hrm-open-alerts")).isEmpty();
        } finally {
            CarlosProperties.getInstance().setProperty("billregion", billRegion == null ? "" : billRegion);
        }
    }

    private static Document menu(JspRenderServer server, String page, Integer openAlerts) throws Exception {
        return server.render(page, request -> {
            Provider provider = new Provider();
            provider.setProviderNo("999998");
            LoggedInInfo login = new LoggedInInfo();
            login.setLoggedInProvider(provider);
            LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
            request.getSession().setAttribute("userrole", "FAKE clerk");
            request.getSession().setAttribute("user", "999998");
            request.setAttribute("hrmOpenAlertCount", openAlerts);
        }).assertOk().document();
    }

    private static List<String> badges(Document page) {
        return page.select("section[aria-labelledby=hrmVaultStatusHeading] .badge").eachText();
    }

    @Test
    void shouldLeadThroughTheAlerts_whenOnePageDoesNotHoldThem() throws Exception {
        var alert = new HrmAdminConfigViewModel.AlertSummary(1, "FILE_REFUSED", "WARNING", "FAKE", "FAKE time");
        List<HrmAdminConfigViewModel.AlertSummary> full = Collections.nCopies(50, alert);

        assertThat(alertPages(full, 120, 1)).containsExactly("Entries 1 to 50 of 120", "next 2");
        assertThat(alertPages(full, 120, 2)).containsExactly("Entries 51 to 100 of 120", "prev 1", "next 3");
        assertThat(alertPages(full.subList(0, 20), 120, 3)).containsExactly("Entries 101 to 120 of 120", "prev 2");
        assertThat(alertPages(full, 50, 1)).containsExactly("Entries 1 to 50 of 50");
    }

    /** The total, and what the links to other pages lead to. */
    private List<String> alertPages(List<HrmAdminConfigViewModel.AlertSummary> shown, long count, int page)
            throws Exception {
        Document html = render(new HrmAdminConfigViewModel(true, true, "", "", List.of(), status(false, false, false),
                List.of(), shown, count, page));
        assertThat(html.select("input[name=alertsPage]").eachAttr("value")).containsOnly(String.valueOf(page));
        List<String> texts = new ArrayList<>(html.select("#hrmAlertsShown").eachText());
        html.select("#hrmAlertsPager a").forEach(link -> texts.add(
                link.attr("rel") + " " + link.attr("href").replace("/carlos/admin/ViewHrmConfig?alertsPage=", "")));
        return texts;
    }

    private Document render(HrmVaultStatus status, HrmAdminConfigViewModel.AlertSummary... alerts) throws Exception {
        return render(new HrmAdminConfigViewModel(
                true, true, "", "", List.of(), status, List.of(), List.of(alerts), alerts.length, 1));
    }

    private Document render(HrmAdminConfigViewModel model) throws Exception {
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
