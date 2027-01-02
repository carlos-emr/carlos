/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.mds.web;

import java.nio.file.Path;
import java.util.List;

import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingFavoritesDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingFavorite;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.mds.gate.ViewSelectProviderController;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The page on which a user chooses who gets a lab or a document, as a window and in the dialog of the Inbox. */
@Tag("integration")
@Tag("lab")
@DisplayName("Choice of the providers to forward to")
class ForwardRecipientsPageTest {

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void start() throws Exception {
        ProviderLabRoutingFavoritesDao favourites = mock(ProviderLabRoutingFavoritesDao.class);
        when(favourites.findFavorites("999998")).thenReturn(List.of(favourite("100001"), favourite("100002")));
        when(favourites.findFavorites("100001")).thenReturn(List.of());
        ProviderDao providers = mock(ProviderDao.class);
        when(providers.getProvider("100001")).thenReturn(provider("100001", "FAKE-One", "Anna"));
        when(providers.getProvider("100002")).thenReturn(provider("100002", "FAKE \"<b>'&", "é"));
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        server = JspRenderServer.builder(directory)
                .grantRole("doctor", "x", rights)
                .bean(ProviderLabRoutingFavoritesDao.class, favourites)
                .bean(ProviderDao.class, providers)
                .controller(ViewSelectProviderController.class)
                .start();
    }

    @AfterAll
    static void stop() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static ProviderLabRoutingFavorite favourite(String providerNo) {
        ProviderLabRoutingFavorite favourite = new ProviderLabRoutingFavorite();
        favourite.setRoute_to_provider_no(providerNo);
        return favourite;
    }

    private static Provider provider(String number, String lastName, String firstName) {
        Provider provider = new Provider(number);
        provider.setLastName(lastName);
        provider.setFirstName(firstName);
        return provider;
    }

    private static Document page(JspRenderServer.Request request, String user) throws Exception {
        return request.render(setup -> {
            setup.getSession().setAttribute("user", user);
            setup.getSession().setAttribute("userrole", "doctor");
            LoggedInInfo signedIn = new LoggedInInfo();
            signedIn.setLoggedInProvider(new Provider(user));
            LoggedInInfo.setLoggedInInfoIntoSession(setup.getSession(), signedIn);
        }).assertOk().document();
    }

    private static JspRenderServer.Request open() {
        return server.open("/oscarMDS/ViewSelectProvider");
    }

    @Test
    void shouldListTheFavouritesOfTheUser_inTheirOrder() throws Exception {
        Document page = page(open(), "999998");

        assertThat(page.select("#favorites option").eachAttr("value")).containsExactly("100001", "100002");
        assertThat(page.select("#favorites option").eachAttr("id")).containsExactly("100001", "100002");
        assertThat(page.select("#favorites option").eachText()).containsExactly("FAKE-One, Anna", "FAKE \"<b>'&, é");
        assertThat(page.select("#fwdProviders option")).isEmpty();
        assertThat(page(open(), "100001").select("#favorites option")).isEmpty();
    }

    @Test
    void shouldHaveItsOwnButton_onlyAsAWindow() throws Exception {
        assertThat(page(open(), "999998").select("#submitButton").text()).isEqualTo("Forward");

        Document dialog = page(open().post().header("X-Requested-With", "XMLHttpRequest, OWASP CSRFGuard Project")
                .parameter("isListView", "true").parameter("forwardList", "17:HL7,18:DOC\"><b>"), "999998");
        assertThat(dialog.select("#submitButton")).isEmpty();
        assertThat(dialog.select("#forwardList").val()).isEqualTo("17:HL7,18:DOC\"><b>");
        assertThat(dialog.select("#autocompleteprov, #fwdProviders, #favorites")).hasSize(3);
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "es", "fr", "pl", "pt-BR"})
    void shouldShowAllTexts_inTheLanguageOfTheUser(String language) throws Exception {
        assertThat(page(open().header("Accept-Language", language), "999998").html()).doesNotContain("???");
    }
}
