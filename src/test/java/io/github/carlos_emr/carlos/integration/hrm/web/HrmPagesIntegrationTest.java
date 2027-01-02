/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.integration.hrm.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.admin.web.AdministrationIndexViewModelAssembler;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.hrm.crypto.HrmVaultStatus;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollRun.RunStatus;
import io.github.carlos_emr.carlos.integration.hrm.web.HrmAdminCategoriesViewModel.CategoryRow;
import io.github.carlos_emr.carlos.integration.hrm.web.HrmAdminCategoriesViewModel.SubClassRuleRow;
import io.github.carlos_emr.carlos.integration.hrm.web.HrmAdminConfigViewModel.AlertSummary;
import io.github.carlos_emr.carlos.integration.hrm.web.HrmFetchReportsViewModel.Outcome;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.lang.reflect.RecordComponent;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/** What the browser gets from the HRM pages, and from the pages that lead to them. */
@Tag("integration")
@Tag("hrm")
@DisplayName("HRM pages")
class HrmPagesIntegrationTest {

    private static final String SETTINGS = "/WEB-INF/jsp/hospitalReportManager/adminHrmConfig.jsp";
    private static final String CATEGORIES = "/WEB-INF/jsp/hospitalReportManager/adminHrmCategories.jsp";
    private static final String FETCH = "/WEB-INF/jsp/hospitalReportManager/fetchReports.jsp";
    private static final String ADMINISTRATION = "/WEB-INF/jsp/administration/index.jsp";
    private static final String INBOX = "/WEB-INF/jsp/web/inboxhub/InboxhubTopbar.jsp";
    private static final String UNREADABLE = "Stored but unreadable, enter again";

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static AdministrationIndexViewModelAssembler adminIndexViews;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), any(), any(), nullable(String.class)))
                .thenAnswer(call -> SecurityInfoManager.READ.equals(call.getArgument(2)));
        adminIndexViews = new AdministrationIndexViewModelAssembler(security);
        server = JspRenderServer.builder(directory).jsp(SETTINGS, CATEGORIES, FETCH, ADMINISTRATION, INBOX)
                .grantRole("FAKE clerk", "r", security).start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @Test
    void shouldAskForUnreadableSecretsAgain_insteadOfCallingThemConfigured() throws Exception {
        assertThat(badges(settings(status(false, false, false)))).noneMatch(text -> text.contains(UNREADABLE));
        assertThat(badges(settings(status(true, true, true)))).contains(
                "SSH Private Key: " + UNREADABLE,
                "SSH Private Key Passphrase (optional): " + UNREADABLE,
                "AES Decryption Key: " + UNREADABLE);
    }

    @Test
    void shouldKeepTheNumbers_withinWhatHrmAllows() throws Exception {
        Document page = settings(status(false, false, false));

        assertThat(page.getElementById("hrm-poll-interval").attr("min")).as("minutes").isEqualTo("30");
        assertThat(page.getElementById("hrm-max-size").attr("min")).as("bytes").isEqualTo("1048576");
        assertThat(page.getElementById("hrm-max-size").attr("max")).as("bytes").isEqualTo("26214400");
    }

    @Test
    void shouldSendTheFieldsThatCarlosReads_fromEachForm() throws Exception {
        assertThat(fields(settings(status(false, false, false)), "SaveHrmConfig"))
                .containsExactlyInAnyOrderElementsOf(components(HrmConfigForm.class));

        Document categories = categories(true, null);
        assertThat(fields(categories, "SaveHrmSubClassMapping"))
                .containsExactlyInAnyOrderElementsOf(components(HrmSubClassMappingForm.class));
        assertThat(fields(categories, "DeleteHrmSubClassMapping")).containsExactly("mappingId");
        assertThat(fields(categories, "SaveHrmCategory")).as("a new category, so without its id")
                .containsExactly("carlosFormSubmission", "categoryName", "subClassNameMnemonic", "sendingFacilityId");
        assertThat(categories.select("input[name=carlosFormSubmission]").val()).isEqualTo("FAKE-token");
    }

    @ParameterizedTest
    @EnumSource
    void shouldSayWhatWasDone_afterEachChangeOfTheSettings(HrmAdminConfigViewModel.Outcome outcome) throws Exception {
        Document page = settings(new HrmAdminConfigViewModel(true, true, outcome, RunStatus.PARTIAL, List.of(),
                status(false, false, false), List.of(), List.of(), 0, 1));

        assertThat(page.select("#hrmConfigOutcome").text()).isNotBlank().doesNotContain("???");
    }

    @ParameterizedTest
    @EnumSource
    void shouldSayWhatWasDone_afterEachChangeOfTheCategories(HrmAdminCategoriesViewModel.Outcome outcome)
            throws Exception {
        assertThat(categories(true, outcome).select("#hrmCatOutcome").text()).isNotBlank().doesNotContain("???");
    }

    @Test
    void shouldShowTheCategories_withoutFormsToSomebodyWhoMayOnlyRead() throws Exception {
        Document page = categories(false, null);

        assertThat(page.select("form")).isEmpty();
        assertThat(page.select("tbody tr").eachText()).containsExactly("11 FAKE Cardiology CARD FAKE-HOSP",
                "* Cardio Respiratory Report ECG E1 FAKE description FAKE Cardiology");
    }

    @Test
    void shouldMarkInformation_differentlyFromTrouble() throws Exception {
        Document page = settings(status(false, false, false),
                new AlertSummary(1, "ENCODING_CONVERTED", "INFO", "FAKE information", "FAKE time"),
                new AlertSummary(2, "FILE_REFUSED", "WARNING", "FAKE warning", "FAKE time"));

        assertThat(page.select("section[aria-labelledby=hrmAlertsHeading] td .badge").eachAttr("class"))
                .containsExactly("badge text-bg-info", "badge text-bg-danger");
    }

    @Test
    void shouldSayThatHrmRequiresDeletion_besideTheOption() throws Exception {
        Document page = settings(status(false, false, false));

        assertThat(page.getElementById(page.getElementById("hrm-delete-remote").attr("aria-describedby")).text())
                .contains("OntarioMD requires");
    }

    @Test
    void shouldLeadThroughTheAlerts_whenOnePageDoesNotHoldThem() throws Exception {
        List<AlertSummary> full =
                Collections.nCopies(50, new AlertSummary(1, "FILE_REFUSED", "WARNING", "FAKE", "FAKE time"));

        assertThat(alertPages(full, 120, 1)).containsExactly("Entries 1 to 50 of 120", "next 2");
        assertThat(alertPages(full, 120, 2)).containsExactly("Entries 51 to 100 of 120", "prev 1", "next 3");
        assertThat(alertPages(full.subList(0, 20), 120, 3)).containsExactly("Entries 101 to 120 of 120", "prev 2");
        assertThat(alertPages(full, 50, 1)).containsExactly("Entries 1 to 50 of 50");
    }

    @ParameterizedTest
    @ValueSource(strings = {ADMINISTRATION, INBOX})
    void shouldTellAdministratorsOfOpenAlerts_onOtherPages(String page) throws Exception {
        String billRegion = CarlosProperties.getInstance().getProperty("billregion");
        CarlosProperties.getInstance().setProperty("billregion", "ON");
        try {
            assertThat(openAlertNotice(page, 7)).containsExactly("HRM alerts: 7");
            assertThat(openAlertNotice(page, 0)).isEmpty();
            assertThat(openAlertNotice(page, null)).isEmpty();
        } finally {
            CarlosProperties.getInstance().setProperty("billregion", billRegion == null ? "" : billRegion);
        }
    }

    @Test
    void shouldLeadToTheFetchPage_fromTheInbox() throws Exception {
        var link = shown(INBOX, "hrmFetchOffered", true).select("#hrmFetchReports");
        assertThat(link.attr("href")).isEqualTo(JspRenderServer.CONTEXT_PATH + "/hospitalReportManager/ViewFetchReports");
        assertThat(link.attr("data-on-click")).isEqualTo("open-window");
        assertThat(shown(INBOX, "hrmFetchOffered", false).select("#hrmFetchReports")).isEmpty();
    }

    @Test
    void shouldTellAProviderHowTheFetchEnded_inPlainWords() throws Exception {
        Document page = fetchPage(null, 0, true, "");
        assertThat(page.select("#hrmFetchOutcome")).isEmpty();
        assertThat(page.select("form[method=post][action=/carlos/hospitalReportManager/FetchReports] button").text())
                .isEqualTo("Fetch reports now");
        assertThat(page.text()).contains("every 30 minutes", "Last fetched without an error: FAKE last");

        assertThat(fetchOutcome(Outcome.FETCHED, 3)).startsWith("Fetched at FAKE time, new reports: 3.");
        assertThat(fetchOutcome(Outcome.FETCHED, 0)).isEqualTo("Fetched at FAKE time. There are no new reports.");
        assertThat(fetchOutcome(Outcome.INCOMPLETE, 2)).contains("new reports: 2", "were not received");
        assertThat(fetchOutcome(Outcome.FAILED, 0)).contains("could not be fetched", "CARLOS administrator");
        assertThat(fetchOutcome(Outcome.BUSY, 0)).contains("already fetching");
    }

    @Test
    void shouldOfferNoFetch_whenNothingWouldBeFetched() throws Exception {
        Document early = fetchPage(Outcome.FETCHED, 1, true, "FAKE next");
        assertThat(early.select("form")).isEmpty();
        assertThat(early.select("#hrmFetchNext").text()).isEqualTo("You can fetch reports again from FAKE next.");

        Document off = fetchPage(null, 0, false, "");
        assertThat(off.select("form")).isEmpty();
        assertThat(off.select("#hrmFetchOff").text()).contains("switched off");
    }

    private static List<String> badges(Document page) {
        return page.select("section[aria-labelledby=hrmVaultStatusHeading] .badge").eachText();
    }

    private static List<String> fields(Document page, String save) {
        return page.select("form[action=/carlos/admin/" + save + "] [name]").eachAttr("name");
    }

    private static List<String> components(Class<? extends Record> form) {
        return Arrays.stream(form.getRecordComponents()).map(RecordComponent::getName).toList();
    }

    /** The total, and what the links to other pages lead to. */
    private static List<String> alertPages(List<AlertSummary> shown, long count, int page) throws Exception {
        Document html = settings(new HrmAdminConfigViewModel(true, true, null, null, List.of(),
                status(false, false, false), List.of(), shown, count, page));
        assertThat(html.select("input[name=alertsPage]").eachAttr("value")).containsOnly(String.valueOf(page));
        List<String> texts = new ArrayList<>(html.select("#hrmAlertsShown").eachText());
        html.select("#hrmAlertsPager a").forEach(link -> texts.add(
                link.attr("rel") + " " + link.attr("href").replace("/carlos/admin/ViewHrmConfig?alertsPage=", "")));
        return texts;
    }

    private static List<String> openAlertNotice(String page, Integer openAlerts) throws Exception {
        return server.render(page, request -> {
            Provider provider = new Provider();
            provider.setProviderNo("999998");
            LoggedInInfo login = new LoggedInInfo();
            login.setLoggedInProvider(provider);
            LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
            request.getSession().setAttribute("userrole", "FAKE clerk");
            request.getSession().setAttribute("user", "999998");
            request.setAttribute("hrmOpenAlertCount", openAlerts);
            if (ADMINISTRATION.equals(page)) {
                request.setAttribute("page", adminIndexViews.assemble(request, login));
            }
        }).assertOk().document().select(".hrm-open-alerts").eachText();
    }

    private static String fetchOutcome(Outcome outcome, int newReports) throws Exception {
        return fetchPage(outcome, newReports, true, "").select("#hrmFetchOutcome").text();
    }

    private static Document fetchPage(Outcome outcome, int newReports, boolean enabled, String next) throws Exception {
        return shown(FETCH, "hrmFetchReports",
                new HrmFetchReportsViewModel(outcome, newReports, "FAKE time", enabled, 30, "FAKE last", next));
    }

    private static Document categories(boolean canWrite, HrmAdminCategoriesViewModel.Outcome outcome) throws Exception {
        var model = new HrmAdminCategoriesViewModel(canWrite, outcome, List.of(),
                List.of(new CategoryRow(11, "FAKE Cardiology", "CARD", "FAKE-HOSP")),
                List.of(new SubClassRuleRow(21, "*", "Cardio Respiratory Report", "ECG", "E1", "FAKE description",
                        "FAKE Cardiology")));
        return server.render(CATEGORIES, request -> {
            request.setAttribute("hrmAdminCategories", model);
            request.setAttribute("formSubmissionToken", "FAKE-token");
        }).assertOk().document();
    }

    private static Document settings(HrmVaultStatus status, AlertSummary... alerts) throws Exception {
        return settings(new HrmAdminConfigViewModel(
                true, true, null, null, List.of(), status, List.of(), List.of(alerts), alerts.length, 1));
    }

    private static Document settings(HrmAdminConfigViewModel model) throws Exception {
        return shown(SETTINGS, "hrmAdminConfig", model);
    }

    private static Document shown(String page, String name, Object value) throws Exception {
        return server.render(page, request -> request.setAttribute(name, value)).assertOk().document();
    }

    private static HrmVaultStatus status(boolean sshKeyLost, boolean passphraseLost, boolean aesKeyLost) {
        return new HrmVaultStatus(true, "sftp.fake-hrm.example", 22, "FAKE-USER", "Test", 30, 26214400, true, 3, 0,
                null, null, null, "FOUR_WAY", null, true, true, "FAKE", true, true, "FAKE", 0,
                sshKeyLost, passphraseLost, aesKeyLost);
    }
}
