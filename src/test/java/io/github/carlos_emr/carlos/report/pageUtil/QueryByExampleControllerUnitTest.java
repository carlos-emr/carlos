/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.report.pageUtil;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.RptByExampleData;
import io.github.carlos_emr.carlos.report.service.QueryByExampleFavouriteService;
import io.github.carlos_emr.carlos.report.service.QueryByExampleFavouriteService.Favourite;
import io.github.carlos_emr.carlos.report.service.QueryByExampleHistoryService;
import io.github.carlos_emr.carlos.report.service.QueryByExampleHistoryService.PastQuery;
import io.github.carlos_emr.carlos.report.service.QueryByExampleService;
import io.github.carlos_emr.carlos.report.service.QueryByExampleService.Problem;
import io.github.carlos_emr.carlos.report.service.QueryByExampleService.Run;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("Pages of Query by Example")
@Tag("unit")
@Tag("report")
@Tag("security")
class QueryByExampleControllerUnitTest {

    private static final String QUERY = "/oscarReport/RptByExample";
    private static final String HISTORY = "/oscarReport/RptViewAllQueryByExamples";
    private static final String PAGE = "/WEB-INF/jsp/oscarReport/RptByExample.jsp";
    private static final String SQL = "select last_name, first_name from demographic";
    private static final List<Favourite> FAVOURITES = List.of(new Favourite(7, "FAKE mine", SQL));

    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final QueryByExampleService queries = mock(QueryByExampleService.class);
    private final QueryByExampleFavouriteService favourites = mock(QueryByExampleFavouriteService.class);
    private final QueryByExampleHistoryService history = mock(QueryByExampleHistoryService.class);
    private final QueryByExampleController controller = new QueryByExampleController(queries, favourites, history);
    private PageServletFixture pages;
    private MockHttpServletRequest request;

    @BeforeEach
    void setUp() {
        when(security.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        when(favourites.all("999998")).thenReturn(FAVOURITES);
        when(queries.knownProblem()).thenReturn(Optional.empty());
        pages = PageServletFixture.with(security, QueryByExampleController.class, () -> controller);
    }

    @AfterEach
    void close() {
        pages.close();
    }

    /** A user of the reports sees the history, but runs a query only with a right to the administration of reports. */
    @Test
    void shouldNeedTheRight_forEveryPage() {
        DeclaredRights.assertNeeds(controller, "open", "r", "_admin", "_admin.reporting");
        DeclaredRights.assertNeeds(controller, "run", "r", "_admin", "_admin.reporting");
        DeclaredRights.assertNeeds(controller, "history", "r", "_admin", "_report");
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "POST"})
    void shouldRunNothing_withoutSignInOrRight(String method) throws Exception {
        MockHttpServletRequest signedOut = pages.request(method, QUERY);
        signedOut.addParameter("sql", SQL);
        assertThat(pages.send(signedOut).getStatus()).isEqualTo(403);

        when(security.hasPrivilege(any(), any(), any(), any())).thenReturn(false);
        when(security.hasPrivilege(any(), eq("_report"), any(), any())).thenReturn(true);
        assertThat(send(method, QUERY, "sql", SQL).getStatus()).isEqualTo(403);

        verifyNoInteractions(queries, favourites, history);
    }

    /** An address can name a query, for example in a bookmark. It fills the field, and only the button runs it. */
    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldShowTheQueryAndNotRunIt_whenThePageIsOpened(String method) throws Exception {
        assertThat(send(method, QUERY, "sql", SQL).getForwardedUrl()).isEqualTo(PAGE);

        assertThat(request.getAttribute("submittedSql")).isEqualTo(SQL);
        assertThat(request.getAttribute("favorites")).isEqualTo(FAVOURITES);
        assertThat(request.getAttribute("problem")).isNull();
        verify(queries, never()).run(any(), any());
    }

    @Test
    void shouldSayThatTheAccountIsMissing_whenThePageIsOpened() throws Exception {
        when(queries.knownProblem()).thenReturn(Optional.of(Problem.ACCOUNT_UNAVAILABLE));

        send("GET", QUERY);

        assertThat(request.getAttribute("problem")).isEqualTo(Problem.ACCOUNT_UNAVAILABLE);
        assertThat(request.getAttribute("submittedSql")).isEqualTo("");
    }

    @Test
    void shouldRunTheQueryOfTheUser_withItsCommas() throws Exception {
        RptByExampleData.QueryResult result = new RptByExampleData.QueryResult("<table></table>", 3, false, false, 23, 2, false);
        when(queries.run(argThat(user -> "999998".equals(user.getLoggedInProviderNo())), eq(SQL)))
                .thenReturn(new Run(result, null, true));

        assertThat(send("POST", QUERY, "sql", SQL).getForwardedUrl()).isEqualTo(PAGE);

        assertThat(request.getAttribute("result")).isEqualTo(result);
        assertThat(request.getAttribute("missingInHistory")).isEqualTo(true);
        assertThat(request.getAttribute("problem")).isNull();
        assertThat(request.getAttribute("submittedSql")).isEqualTo(SQL);
        assertThat(request.getAttribute("favorites")).isEqualTo(FAVOURITES);
        assertThat(request.getAttribute("rowLimit")).isEqualTo(RptByExampleData.MAX_ROWS);
        assertThat(request.getAttribute("characterLimit")).isEqualTo(RptByExampleData.MAX_OUTPUT_CHARACTERS);
    }

    @Test
    void shouldKeepTheTypedQuery_whenItDidNotRun() throws Exception {
        when(queries.run(any(), eq(SQL))).thenReturn(new Run(null, Problem.TIMEOUT, false));

        assertThat(send("POST", QUERY, "sql", SQL).getForwardedUrl()).isEqualTo(PAGE);

        assertThat(request.getAttribute("problem")).isEqualTo(Problem.TIMEOUT);
        assertThat(request.getAttribute("timeoutSeconds")).isEqualTo(RptByExampleData.QUERY_TIMEOUT_SECONDS);
        assertThat(request.getAttribute("result")).isNull();
        assertThat(request.getAttribute("submittedSql")).isEqualTo(SQL);
    }

    /** The second day is not part of the list, so tomorrow stands for today. */
    @ParameterizedTest
    @ValueSource(strings = {"GET", "POST"})
    void shouldShowTheLastYear_whenNoDaysAreChosen(String method) throws Exception {
        LocalDate tomorrow = LocalDate.now().plusDays(1);
        List<PastQuery> past = List.of(new PastQuery("2026-12-30", SQL, "FAKE-Doctor", "Pat"));
        when(history.between(tomorrow.minusYears(1).toString(), tomorrow.toString())).thenReturn(past);

        assertThat(send(method, HISTORY).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/oscarReport/RptViewAllQueryByExamples.jsp");

        assertThat(request.getAttribute("queries")).isEqualTo(past);
        assertThat(request.getAttribute("startDate")).isEqualTo(tomorrow.minusYears(1).toString());
        assertThat(request.getAttribute("endDate")).isEqualTo(tomorrow.toString());
    }

    @Test
    void shouldShowTheChosenDays_asTheyWereTyped() throws Exception {
        send("POST", HISTORY, "startDate", "2026-02-01", "endDate", "x");

        verify(history).between("2026-02-01", "x");
        assertThat(request.getAttribute("startDate")).isEqualTo("2026-02-01");
        assertThat(request.getAttribute("endDate")).isEqualTo("x");
    }

    private MockHttpServletResponse send(String method, String address, String... parameters) throws Exception {
        request = pages.signedIn(method, address);
        for (int i = 0; i < parameters.length; i += 2) {
            request.addParameter(parameters[i], parameters[i + 1]);
        }
        return pages.send(request);
    }
}
