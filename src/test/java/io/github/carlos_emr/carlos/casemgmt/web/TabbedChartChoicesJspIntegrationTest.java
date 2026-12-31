/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import java.nio.file.Path;

import jakarta.servlet.http.HttpServletRequest;

import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.web.context.WebApplicationContext;

import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsSourceFieldPresenceResolver;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The tabbed chart keeps what the user has chosen to see, and offers the other choice. */
@Tag("integration")
@Tag("casemgmt")
class TabbedChartChoicesJspIntegrationTest {

    private static final String CHART = "/WEB-INF/jsp/casemgmt/CaseManagementView.jsp";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory)
                .jsp(CHART, "/WEB-INF/jsp/casemgmt/current_issues.jsp", "/WEB-INF/jsp/casemgmt/prescriptions.jsp")
                .grantRole("doctor", "x")
                .bean(CdsSourceFieldPresenceResolver.class, mock(CdsSourceFieldPresenceResolver.class))
                .bean(CaseManagementManager.class, mock(CaseManagementManager.class))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @ParameterizedTest
    @CsvSource({"true,show resolved issues", "false,hide resolved issues"})
    void shouldOfferTheOtherChoice_forTheResolvedIssues(boolean hidden, String offered) throws Exception {
        Document page = chart("Current Issues", request -> request.setAttribute("resolvedIssuesHidden", hidden));

        assertThat(page.select("button:containsOwn(resolved issues)").eachText()).containsExactly(offered);
        assertThat(page.getElementById("hideActiveIssue").val()).as("another tab leaves the choice as it is")
                .isEqualTo(String.valueOf(hidden));
    }

    @ParameterizedTest
    @CsvSource({"true,show current,all", "false,show all,current"})
    void shouldOfferTheOtherChoice_forTheExpiredPrescriptions(boolean shown, String offered, String kept) throws Exception {
        Document page = chart("Prescriptions", request -> request.setAttribute("expiredPrescriptionsShown", shown));

        assertThat(page.select("span:containsOwn(show all), span:containsOwn(show current)").eachText())
                .containsExactly(offered);
        assertThat(page.getElementById("prescipt_view").val()).isEqualTo(kept);
    }

    @ParameterizedTest
    @CsvSource({"detailed,detailed", "summary,summary", "'',summary", "FAKE,summary"})
    void shouldKeepTheKindOfTheNotes_forTheNextRequest(String chosen, String kept) throws Exception {
        Document page = server.request(CHART).parameter("tab", "Current Issues").parameter("note_view", chosen)
                .render(TabbedChartChoicesJspIntegrationTest::signIn).assertOk().document();

        assertThat(page.getElementById("note_view").val()).isEqualTo(kept);
    }

    private static Document chart(String tab, JspRenderServer.RequestSetup choice) throws Exception {
        return server.request(CHART).parameter("tab", tab).render(request -> {
            signIn(request);
            choice.prepare(request);
        }).assertOk().document();
    }

    private static void signIn(HttpServletRequest request) {
        request.getSession().setAttribute("userrole", "doctor");
        request.getSession().setAttribute("user", "999998");
        LoggedInInfo login = new LoggedInInfo();
        login.setLoggedInProvider(new Provider("999998"));
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
        // The tag that asks for the rights of the program looks for its service here.
        WebApplicationContext web = mock(WebApplicationContext.class);
        when(web.getBean(CaseManagementManager.class)).thenReturn(mock(CaseManagementManager.class));
        request.getServletContext().setAttribute(WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, web);
    }
}
