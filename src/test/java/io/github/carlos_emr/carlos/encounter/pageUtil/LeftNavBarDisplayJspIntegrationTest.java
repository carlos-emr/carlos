/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Date;
import java.util.Locale;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Renders {@code LeftNavBarDisplay.jsp}, the box of a module in the classic chart's left column.
 * The style sheets write a box title in white, so it can be read only on the module's coloured bar.
 *
 * @since 2026-12-24
 */
@Tag("integration")
@Tag("encounter")
class LeftNavBarDisplayJspIntegrationTest {
    private static final String BOX_PAGE = "/WEB-INF/jsp/encounter/LeftNavBarDisplay.jsp";
    private static final String COLOUR = "6C2DC7";
    private static final String COLOURED_BAR = ".nav-menu-heading[style*=background-color: #" + COLOUR + "]";

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static SecurityInfoManager security;

    @BeforeAll
    static void startServer() throws Exception {
        security = mock(SecurityInfoManager.class);
        server = JspRenderServer.builder(directory).jsp(BOX_PAGE).grantRole("doctor", "x", security).start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @Test
    void shouldPutTheTitleOnTheModulesColour_whenTheModuleOffersNoAddLink() throws Exception {
        Document box = render(module("FAKE eConsult", null), true);

        assertTitleOnColour(box, "FAKE eConsult");
        assertThat(box.select(".nav-menu-add-button")).isEmpty();
    }

    @Test
    void shouldKeepTheHeadingWithoutAPlus_whenThereIsNoAction() throws Exception {
        NavBarDisplayDAO dao = module("FAKE Hospital Reports", null);
        dao.setRightHeadingID("hrm");
        dao.setRightURL("  ");

        Document box = render(dao, true);

        assertTitleOnColour(box, "FAKE Hospital Reports");
        assertThat(box.select("#menuTitlehrm")).hasSize(1);
        assertThat(box.select("#menuTitlehrm a")).isEmpty();
    }

    @Test
    void shouldPutTheTitleOnTheModulesColour_whenTheReaderMayNotAdd() throws Exception {
        Document box = render(module("FAKE Consultations", "consultation"), false);

        assertTitleOnColour(box, "FAKE Consultations");
        assertThat(box.select("#menuTitleconsultation")).hasSize(1);
        assertThat(box.select("#menuTitleconsultation a")).isEmpty();
    }

    @Test
    void shouldPutTheTitleAndTheAddLinkOnTheModulesColour_whenTheReaderMayAdd() throws Exception {
        Document box = render(module("FAKE Consultations", "consultation"), true);

        assertTitleOnColour(box, "FAKE Consultations");
        assertThat(box.select(COLOURED_BAR + " > #menuTitleconsultation a").eachText()).containsExactly("+");
    }

    @Test
    void shouldShowNoColouredBar_forAModuleWithoutATitle() throws Exception {
        // A module that the reader may not open answers without a title.
        Document box = render(module(null, null), true);

        assertThat(box.select("[style*=" + COLOUR + "]")).isEmpty();
    }

    @Test
    void shouldKeepTheActionsOrder_forTheEconsultReports() throws Exception {
        NavBarDisplayDAO dao = module("FAKE eConsult", null);
        dao.addItem(item("FAKE older", Date.from(Instant.parse("2020-01-05T12:00:00Z"))));
        dao.addItem(item("FAKE undated", null));

        Document box = render(dao, "eConsult", true);

        assertThat(box.select("#eConsultlist > li > span:first-of-type > a").eachText())
                .containsExactly("FAKE dated", "FAKE older", "FAKE undated");
    }

    @Test
    void shouldShowTheTextOfADate_whenTheModuleGivesOne() throws Exception {
        NavBarDisplayDAO dao = module("FAKE Hospital Reports", null);
        NavBarDisplayDAO.Item year = item("FAKE year", Date.from(Instant.parse("2018-01-01T12:00:00Z")));
        year.setDateText("2018 <FAKE>");
        dao.addItem(year);
        NavBarDisplayDAO.Item undated = item("FAKE undated", null);
        undated.setDateText("Unknown date");
        dao.addItem(undated);

        Document box = render(dao, true);

        assertThat(box.select("li > span:last-of-type > a").eachText())
                .containsExactly("Unknown date", "20-Dec-2026", "2018 <FAKE>");
    }

    @Test
    void shouldRenderCollapsibleFolders_whenFiledInFolders() throws Exception {
        NavBarDisplayDAO dao = new NavBarDisplayDAO();
        dao.setHeadingColour(COLOUR);
        dao.setReloadUrl("/carlos/encounter/displayDocuments?hC=" + COLOUR);
        dao.setDivId("docs");
        dao.setLeftHeading("FAKE Documents");
        dao.setFiledInFolders(true);
        NavBarDisplayDAO.Item lab = item("FAKE Lab doc", Date.from(Instant.parse("2026-12-19T12:00:00Z")));
        lab.setFolder("Lab");
        NavBarDisplayDAO.Item consult = item("FAKE Consult doc", Date.from(Instant.parse("2026-12-20T12:00:00Z")));
        consult.setFolder("Consult <FAKE>");
        dao.addItem(lab);
        dao.addItem(consult);

        Document box = render(dao, "docs", true);

        assertThat(box.select("#docslist").attr("data-filed-in-folders")).isEqualTo("true");
        assertThat(box.select("button.nav-folder-toggle").eachText()).containsExactly("Consult <FAKE> (1)", "Lab (1)");
        assertThat(box.select("button.nav-folder-toggle").first().attr("aria-expanded")).isEqualTo("false");
        assertThat(box.select("button.nav-folder-toggle").first().attr("data-on-click"))
                .isEqualTo("encounter.nav-folder-toggle");
        assertThat(box.select("ul.nav-folder-items[hidden]")).hasSize(2);
        assertThat(box.select("#docsnum").val()).isEqualTo("2");
    }

    @Test
    void shouldRenderAutoCompletePayloadAndFormGuardAttributes_withoutInlineScriptsOrHandlers() throws Exception {
        NavBarDisplayDAO dao = module("FAKE Forms", "4");
        dao.setRightURL("return !showMenu('4', event);");
        dao.setMenuHeader("FAKE Add Form");
        dao.addPopUpMenu(700, 960, "form1new", "/carlos/form/FAKE?demographic_no=101");
        dao.addPopUpText("FAKE Assessment");
        dao.addAutoCompleteItem("FAKE Form (new)",
                "openEncounterForm.apply(null,[\"/carlos/form/FAKE\",\"form1new\",\"FAKE Assessment\"]);", COLOUR);
        NavBarDisplayDAO.Item richItem = item(
                "<span style='color:red'>&#9873;</span> <b>FAKE &lt;img src=x onerror=alert(1)&gt;</b>"
                        + "<script>alert(1)</script><i class=\"fa-solid fa-triangle-exclamation\" role=\"img\" "
                        + "aria-label=\"FAKE warn\" title=\"FAKE warn\"></i>",
                Date.from(Instant.parse("2026-12-21T12:00:00Z")));
        richItem.setValue("120/80 <script>");
        dao.addItem(richItem);

        Document box = render(dao, "forms", true);

        assertThat(box.select("script")).allSatisfy(script -> {
            assertThat(script.attr("src")).isNotBlank();
            assertThat(script.attr("integrity")).startsWith("sha384-");
            assertThat(script.hasAttr("defer")).isTrue();
            assertThat(script.data()).isEmpty();
        });
        assertThat(box.select("[onclick], [onmouseover], [onmouseout]")).isEmpty();
        assertThat(box.select("a[href^=javascript:]")).isEmpty();
        Element starter = box.selectFirst("[data-start=encounter.left-nav]");
        assertThat(starter).isNotNull();
        assertThat(starter.attr("data-autocomplete")).contains("\"forms\":true").contains("FAKE Form (new)");
        Element formLink = box.selectFirst("#forms .menu a[data-encounter-form-name], .menu a[data-encounter-form-name]");
        assertThat(formLink).isNotNull();
        assertThat(formLink.attr("data-encounter-form-url")).isEqualTo("/carlos/form/FAKE?demographic_no=101");
        assertThat(formLink.attr("data-encounter-form-window")).isEqualTo("form1new");
        assertThat(formLink.attr("data-encounter-form-name")).isEqualTo("FAKE Assessment");
        assertThat(box.select("li > span:first-of-type > a b").text()).contains("FAKE <img src=x onerror=alert(1)>");
        assertThat(box.select("li > span:first-of-type > a span[style*=color: red]").text()).isEqualTo("\u2691");
        assertThat(box.select("li > span:first-of-type > a i.fa-triangle-exclamation").attr("aria-label"))
                .isEqualTo("FAKE warn");
        assertThat(box.select("li > span:last-of-type > a").text()).contains("120/80 <script>");
    }

    @Test
    void shouldRenderFixedClearIssueFilterButton_forIssueHeadings() throws Exception {
        NavBarDisplayDAO dao = module("FAKE Unresolved Issues", null);
        dao.setLeftURL("$('check_issue').value='';document.caseManagementViewForm.submit();");

        Document box = render(dao, "unresolvedIssues", true);

        Element button = box.selectFirst(".nav-menu-title button[type=button]");
        assertThat(button).isNotNull();
        assertThat(button.text()).isEqualTo("FAKE Unresolved Issues");
        assertThat(button.attr("data-on-click")).isEqualTo("encounter.clear-issue-filter");
    }

    @Test
    void shouldRenderExpandControl_whenItemsExceedNumToDisplay() throws Exception {
        NavBarDisplayDAO dao = module("FAKE Docs", null);
        for (int i = 0; i < 7; i++) {
            dao.addItem(item("FAKE item " + i, Date.from(Instant.parse("2026-12-1" + i + "T12:00:00Z"))));
        }

        Document box = render(dao, "docs", true, "/carlos/encounter/displayDocs", "6");

        assertThat(box.select("a[data-on-click=encounter.nav-expand]")).hasSize(1);
        assertThat(box.selectFirst("a[data-on-click=encounter.nav-expand]").attr("title")).isEqualTo("2 more items");
        assertThat(box.select("#docsnum").val()).isEqualTo("6");
    }

    /** The title is in the module's coloured bar, and the list of items follows below the bar. */
    private static void assertTitleOnColour(Document box, String title) {
        Element bar = box.selectFirst(COLOURED_BAR);
        assertThat(bar).as("coloured bar in %s", box.body().html()).isNotNull();
        assertThat(bar.select("> .nav-menu-title a").eachText()).containsExactly(title);
        assertThat(bar.nextElementSibling().id()).isEqualTo("FAKEmodulelist");
    }

    private static NavBarDisplayDAO module(String title, String addId) {
        NavBarDisplayDAO dao = new NavBarDisplayDAO();
        dao.setHeadingColour(COLOUR);
        dao.setReloadUrl("/carlos/encounter/displayFAKE?hC=" + COLOUR);
        dao.setDivId("FAKEmodule");
        dao.setLeftHeading(title);
        if (addId != null) {
            dao.setRightHeadingID(addId);
            dao.setRightPopup(700, 960, "FAKEadd", "/carlos/FAKE/add");
        }
        dao.addItem(item("FAKE dated", Date.from(Instant.parse("2026-12-20T12:00:00Z"))));
        return dao;
    }

    private static NavBarDisplayDAO.Item item(String title, Date date) {
        NavBarDisplayDAO.Item item = NavBarDisplayDAO.Item();
        item.setTitle(title);
        item.setLinkTitle(title);
        item.setURL("return false;");
        item.setDate(date);
        return item;
    }

    private static Document render(NavBarDisplayDAO dao, boolean mayAdd) throws Exception {
        return render(dao, "FAKEmodule", mayAdd, null, null);
    }

    private static Document render(NavBarDisplayDAO dao, String name, boolean mayAdd) throws Exception {
        return render(dao, name, mayAdd, null, null);
    }

    private static Document render(NavBarDisplayDAO dao, String name, boolean mayAdd,
                                   String reloadUrlParam, String numToDisplayParam) throws Exception {
        when(security.hasPrivilege(any(LoggedInInfo.class), any(String.class), any(String.class), isNull(String.class)))
                .thenAnswer(call -> mayAdd || !SecurityInfoManager.WRITE.equals(call.getArgument(2)));
        return server.render(BOX_PAGE, request -> {
            request.getSession().setAttribute("userrole", "doctor");
            request.getSession().setAttribute("user", "999998");
            LoggedInInfo reader = new LoggedInInfo();
            reader.setLoggedInProvider(new Provider("999998"));
            reader.setLocale(Locale.ENGLISH);
            LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), reader);
            CarlosLeftNavBarViewModel viewModel = new CarlosLeftNavBarViewModelAssembler(security)
                    .assemble(dao, name, name, reloadUrlParam, numToDisplayParam, reader, Locale.ENGLISH);
            request.setAttribute("DAO", dao);
            request.setAttribute("leftNavBar", viewModel);
            request.setAttribute("navbarName", name);
            request.setAttribute("cmd", name);
        }).assertOk().document();
    }
}
