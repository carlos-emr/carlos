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

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.service.QueryByExampleFavouriteService;
import io.github.carlos_emr.carlos.report.service.QueryByExampleFavouriteService.Favourite;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@DisplayName("Favourite queries of Query by Example")
@Tag("unit")
@Tag("report")
@Tag("security")
class QueryByExampleFavouriteControllerUnitTest {

    private static final String LIST = "/oscarReport/RptByExamplesAllFavorites";
    private static final String EDIT = "/oscarReport/RptByExamplesFavoriteEdit";
    private static final String SAVE = "/oscarReport/RptByExamplesFavorite";
    private static final String DELETE = "/oscarReport/RptByExamplesFavoriteDelete";
    private static final String EDITOR = "/WEB-INF/jsp/oscarReport/RptByExamplesFavorite.jsp";
    private static final String SQL = "select last_name, first_name from demographic";

    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final QueryByExampleFavouriteService favourites = mock(QueryByExampleFavouriteService.class);
    private final QueryByExampleFavouriteController controller = new QueryByExampleFavouriteController(favourites);
    private PageServletFixture pages;
    private MockHttpServletRequest request;

    @BeforeEach
    void setUp() {
        when(security.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        pages = PageServletFixture.with(security, QueryByExampleFavouriteController.class, () -> controller);
    }

    @AfterEach
    void close() {
        pages.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"list", "edit", "save", "delete"})
    void shouldNeedTheRightToReports_forEveryPage(String handler) {
        DeclaredRights.assertNeeds(controller, handler, "r", "_admin", "_report");
    }

    @ParameterizedTest
    @ValueSource(strings = {EDIT, SAVE, DELETE})
    void shouldChangeNothing_forAnyMethodButPost(String address) throws Exception {
        for (String method : List.of("GET", "HEAD", "PUT", "DELETE", "PATCH")) {
            MockHttpServletResponse response = send(method, address, "id", "42", "query", SQL);

            assertThat(response.getStatus()).as(method).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
        }
        verifyNoInteractions(favourites);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "POST"})
    void shouldListTheFavourites_ofTheUser(String method) throws Exception {
        List<Favourite> own = List.of(new Favourite(42, "FAKE mine", SQL));
        when(favourites.all("999998")).thenReturn(own);

        assertThat(send(method, LIST).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/oscarReport/RptByExamplesAllFavorites.jsp");

        assertThat(request.getAttribute("favorites")).isEqualTo(own);
    }

    @Test
    void shouldOpenAFavourite_withItsStoredText() throws Exception {
        Favourite own = new Favourite(42, "FAKE mine", SQL);
        when(favourites.own("999998", 42)).thenReturn(own);

        assertThat(send("POST", EDIT, "id", "42", "newQuery", "select 2").getForwardedUrl()).isEqualTo(EDITOR);

        assertThat(request.getAttribute("favorite")).isEqualTo(own);
        verify(favourites).own("999998", 42);
        verifyNoMoreInteractions(favourites);
    }

    /** A query of the history that the user keeps already comes with its name. */
    @ParameterizedTest
    @CsvSource({"FAKE mine,FAKE mine", ",''"})
    void shouldOpenAQueryOfTheHistory_asANewFavourite(String knownName, String shownName) throws Exception {
        when(favourites.nameOf("999998", SQL)).thenReturn(Optional.ofNullable(knownName));

        assertThat(send("POST", EDIT, "newQuery", SQL).getForwardedUrl()).isEqualTo(EDITOR);

        assertThat(request.getAttribute("favorite")).isEqualTo(new Favourite(null, shownName, SQL));
        verify(favourites).nameOf("999998", SQL);
        verifyNoMoreInteractions(favourites);
    }

    @Test
    void shouldKeepANewFavourite_andShowTheList() throws Exception {
        assertThat(send("POST", SAVE, "id", "", "favoriteName", "FAKE, new", "query", SQL).getRedirectedUrl()).endsWith(LIST);

        verify(favourites).add("999998", "FAKE, new", SQL);
        verifyNoMoreInteractions(favourites);
    }

    @Test
    void shouldChangeTheFavourite_whenTheEditorNamesOne() throws Exception {
        assertThat(send("POST", SAVE, "id", "42", "favoriteName", "FAKE new", "query", "").getRedirectedUrl()).endsWith(LIST);

        verify(favourites).change("999998", 42, "FAKE new", "");
        verifyNoMoreInteractions(favourites);
    }

    @Test
    void shouldDeleteTheFavourite_andShowTheList() throws Exception {
        assertThat(send("POST", DELETE, "id", "42").getRedirectedUrl()).endsWith(LIST);

        verify(favourites).delete("999998", 42);
        verifyNoMoreInteractions(favourites);
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-a-number", "2147483648", ""})
    void shouldRefuseANumber_thatIsNone(String id) throws Exception {
        assertThat(send("POST", DELETE, "id", id).getStatus()).isEqualTo(400);

        verifyNoInteractions(favourites);
    }

    /** The two parameters that opened the editor and deleted at this address have addresses of their own. */
    @ParameterizedTest
    @CsvSource({"newQuery,select 1", "newQuery,''", "toDelete,true", "toDelete,false"})
    void shouldRefuseTheChoiceOfAnotherOperation_atTheAddressThatSaves(String parameter, String value) throws Exception {
        assertThat(send("POST", SAVE, "id", "42", "favoriteName", "FAKE", "query", SQL, parameter, value).getStatus())
                .isEqualTo(400);

        verifyNoInteractions(favourites);
    }

    @Test
    void shouldAnswerForbidden_whenTheFavouriteIsOfAnotherUser() throws Exception {
        SecurityException refused = new SecurityException("Favorite does not belong to the current provider");
        when(favourites.own("999998", 42)).thenThrow(refused);
        doThrow(refused).when(favourites).change(eq("999998"), anyInt(), any(), any());
        doThrow(refused).when(favourites).delete("999998", 42);

        for (String address : List.of(EDIT, SAVE, DELETE)) {
            MockHttpServletResponse response = send("POST", address, "id", "42", "favoriteName", "FAKE", "query", SQL);

            assertThat(response.getStatus()).as(address).isEqualTo(403);
            assertThat(response.getRedirectedUrl()).isNull();
        }
    }

    private MockHttpServletResponse send(String method, String address, String... parameters) throws Exception {
        request = pages.signedIn(method, address);
        for (int i = 0; i < parameters.length; i += 2) {
            request.addParameter(parameters[i], parameters[i + 1]);
        }
        return pages.send(request);
    }
}
