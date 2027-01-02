/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.pageUtil;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.RptByExampleData.QueryResult;
import io.github.carlos_emr.carlos.report.service.QueryByExampleFavouriteService;
import io.github.carlos_emr.carlos.report.service.QueryByExampleFavouriteService.Favourite;
import io.github.carlos_emr.carlos.report.service.QueryByExampleHistoryService;
import io.github.carlos_emr.carlos.report.service.QueryByExampleHistoryService.PastQuery;
import io.github.carlos_emr.carlos.report.service.QueryByExampleService;
import io.github.carlos_emr.carlos.report.service.QueryByExampleService.Problem;
import io.github.carlos_emr.carlos.report.service.QueryByExampleService.Run;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;

/** The pages of Query by Example, whose buttons are pressed as a browser does it. */
@Tag("integration")
@Tag("report")
@DisplayName("Pages of Query by Example")
class QueryByExamplePagesJspIntegrationTest {

    private static final String PAGE = "/oscarReport/RptByExample";
    private static final String QUERY = "select '<b>\"&' as x from demographic where last_name = 'O''Neil'";
    private static final String NAME = "FAKE \"A&B\" <O'Neil>";
    private static final QueryByExampleService QUERIES = mock(QueryByExampleService.class);
    private static final QueryByExampleFavouriteService FAVOURITES = mock(QueryByExampleFavouriteService.class);
    private static final QueryByExampleHistoryService HISTORY = mock(QueryByExampleHistoryService.class);

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/oscarReport/RptByExample.jsp",
                        "/WEB-INF/jsp/oscarReport/RptByExamplesAllFavorites.jsp",
                        "/WEB-INF/jsp/oscarReport/RptByExamplesFavorite.jsp",
                        "/WEB-INF/jsp/oscarReport/RptViewAllQueryByExamples.jsp")
                .controller(QueryByExampleController.class,
                        () -> new QueryByExampleController(QUERIES, FAVOURITES, HISTORY))
                .controller(QueryByExampleFavouriteController.class,
                        () -> new QueryByExampleFavouriteController(FAVOURITES))
                .grantRole("doctor", "x", security)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void keepOneFavourite() {
        reset(QUERIES, FAVOURITES, HISTORY);
        when(FAVOURITES.all(any())).thenReturn(List.of(new Favourite(7, NAME, QUERY), new Favourite(8, "FAKE other", "select 1")));
        when(FAVOURITES.own(any(), eq(7))).thenReturn(new Favourite(7, NAME, QUERY));
        when(FAVOURITES.nameOf(any(), any())).thenReturn(Optional.empty());
    }

    @Test
    void shouldOfferTheFavourites_withoutAResult() throws Exception {
        Document page = page(PAGE);

        assertThat(page.select("#selectedRecentSearch option").eachAttr("value")).containsExactly("", QUERY, "select 1");
        assertThat(page.select(".alert:not(#jsAlertBanner)")).isEmpty();
        assertThat(page.select("p.text-muted.small")).isEmpty();
        assertThat(page.selectFirst("#queryForm").attr("action")).isEqualTo("/carlos" + PAGE);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "DISABLED|currently disabled", "ACCOUNT_UNAVAILABLE|reporting database account is not set up",
            "INVALID|Only one read-only SELECT", "ACCESS_DENIED|The database refused this query",
            "ACCOUNT_SCOPE|not available to your account", "PATIENT_RESTRICTED_SHAPE|only a plain query",
            "TIMEOUT|exceeded the 15-second time limit", "FAILED|could not be completed",
            "PREVENTION_DATES|Prevention timing requires review"})
    void shouldNameOneReason_whenAQueryHasNoResult(Problem problem, String text) throws Exception {
        when(QUERIES.run(any(), eq(QUERY))).thenReturn(new Run(null, problem, false));

        Document page = run();

        assertThat(page.select(".alert:not(#jsAlertBanner)")).singleElement()
                .satisfies(alert -> assertThat(alert.text()).contains(text));
        assertThat(page.selectFirst("#sql").wholeText()).isEqualTo(QUERY);
        assertThat(page.select("table#results")).isEmpty();
    }

    @Test
    void shouldShowTheResult_withItsNumbers() throws Exception {
        when(QUERIES.run(any(), eq(QUERY))).thenReturn(new Run(
                new QueryResult("<table id='results'><tr><td>FAKE</td></tr></table>", 1, false, false, 4, 0, false), null, false));

        Document page = run();

        assertThat(page.select("table#results td").eachText()).containsExactly("FAKE");
        assertThat(page.selectFirst("p.text-muted.small").text()).isEqualTo("Returned 1 rows (limit: 1,000).");
        assertThat(page.select(".alert:not(#jsAlertBanner)")).isEmpty();
    }

    @Test
    void shouldNameEveryLimit_thatTheResultReached() throws Exception {
        when(QUERIES.run(any(), eq(QUERY))).thenReturn(new Run(
                new QueryResult("<table id='results'></table>", 1000, true, true, 4, 3, false), null, true));

        assertThat(run().select(".alert:not(#jsAlertBanner)").eachText()).satisfiesExactly(
                notKept -> assertThat(notKept).contains("could not be saved to your query history"),
                cut -> assertThat(cut).contains("truncated after 1,000,000 characters"),
                more -> assertThat(more).contains("1,000-row display limit"),
                withheld -> assertThat(withheld).startsWith("3 rows were left out"));
    }

    @Test
    void shouldGiveNoCount_toAUserWithPatientLockouts() throws Exception {
        when(QUERIES.run(any(), eq(QUERY))).thenReturn(new Run(
                new QueryResult("<table id='results'></table>", 1, false, false, 4, 2, true), null, false));

        Document page = run();

        assertThat(page.selectFirst("#resultPatientRestricted")).isNotNull();
        assertThat(page.selectFirst("#resultRowsWithheld")).isNull();
    }

    @Test
    void shouldOpenTheFavourite_whoseButtonIsPressed() throws Exception {
        Document list = page("/oscarReport/RptByExamplesAllFavorites");
        Element row = list.selectFirst("#favoritesForm tbody tr");
        assertThat(row.select("td").eachText().subList(0, 2)).containsExactly(NAME, QUERY);
        assertThat(row.select("button").eachText()).containsExactly("Edit", "Delete");
        assertThat(list.selectFirst("#favoritesForm").attr("action")).isEqualTo("/carlos/oscarReport/RptByExamplesFavoriteEdit");
        assertThat(row.selectFirst("button:contains(Delete)").attr("formaction"))
                .isEqualTo("/carlos/oscarReport/RptByExamplesFavoriteDelete");
        assertThat(row.selectFirst("button:contains(Delete)").attr("data-on-click"))
                .isEqualTo("report.qbe.confirmDelete");
        assertThat(row.selectFirst("button:contains(Delete)").attr("data-confirm-message")).isNotEmpty();

        Document editor = server.open("/oscarReport/RptByExamplesFavoriteEdit").post()
                .parameter("id", row.selectFirst("button:contains(Edit)").attr("value"))
                .render(QueryByExamplePagesJspIntegrationTest::signIn).assertOk().document();

        assertThat(editor.selectFirst("input[name=id]").attr("value")).isEqualTo("7");
        assertThat(editor.selectFirst("#favoriteName").attr("value")).isEqualTo(NAME);
        assertThat(editor.selectFirst("#query").wholeText()).isEqualTo(QUERY);
    }

    @Test
    void shouldOpenAPastQuery_asANewFavourite() throws Exception {
        when(HISTORY.between("2031-02-01", "2031-02-08")).thenReturn(List.of(
                new PastQuery("2031-02-03", QUERY, "FAKE-<Last>", "FAKE-First")));
        Document past = server.open("/oscarReport/RptViewAllQueryByExamples").post()
                .parameter("startDate", "2031-02-01").parameter("endDate", "2031-02-08")
                .render(QueryByExamplePagesJspIntegrationTest::signIn).assertOk().document();

        assertThat(past.select("#favouriteForm tbody td").eachText().subList(0, 3))
                .containsExactly("2031-02-03", QUERY, "FAKE-<Last>, FAKE-First");
        assertThat(past.selectFirst("#startDateInput").attr("value")).isEqualTo("2031-02-01");
        assertThat(past.selectFirst("#endDateInput").attr("value")).isEqualTo("2031-02-08");
        assertThat(past.selectFirst("#favouriteForm").attr("action")).isEqualTo("/carlos/oscarReport/RptByExamplesFavoriteEdit");

        Document editor = server.open("/oscarReport/RptByExamplesFavoriteEdit").post().parameter("newQuery", QUERY)
                .render(QueryByExamplePagesJspIntegrationTest::signIn).assertOk().document();

        assertThat(editor.selectFirst("input[name=id]").attr("value")).isEmpty();
        assertThat(editor.selectFirst("#favoriteName").attr("value")).isEmpty();
        assertThat(editor.selectFirst("#query").wholeText()).isEqualTo(QUERY);
    }

    private static Document run() throws Exception {
        return server.open(PAGE).post().parameter("sql", QUERY)
                .render(QueryByExamplePagesJspIntegrationTest::signIn).assertOk().document();
    }

    private static Document page(String address) throws Exception {
        return server.open(address).render(QueryByExamplePagesJspIntegrationTest::signIn).assertOk().document();
    }

    private static void signIn(jakarta.servlet.http.HttpServletRequest request) {
        request.getSession().setAttribute("userrole", "doctor");
        request.getSession().setAttribute("user", "999998");
        PageServletFixture.signIn(request.getSession());
    }
}
