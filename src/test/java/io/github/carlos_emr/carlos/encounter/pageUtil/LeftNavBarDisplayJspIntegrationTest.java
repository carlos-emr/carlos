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
        return render(dao, "FAKEmodule", mayAdd);
    }

    private static Document render(NavBarDisplayDAO dao, String name, boolean mayAdd) throws Exception {
        when(security.hasPrivilege(any(LoggedInInfo.class), any(String.class), any(String.class), isNull(String.class)))
                .thenAnswer(call -> mayAdd || !SecurityInfoManager.WRITE.equals(call.getArgument(2)));
        return server.render(BOX_PAGE, request -> {
            request.getSession().setAttribute("userrole", "doctor");
            request.getSession().setAttribute("user", "999998");
            LoggedInInfo reader = new LoggedInInfo();
            reader.setLoggedInProvider(new Provider("999998"));
            reader.setLocale(Locale.ENGLISH);
            LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), reader);
            request.setAttribute("DAO", dao);
            request.setAttribute("navbarName", name);
            request.setAttribute("cmd", name);
        }).assertOk().document();
    }
}
