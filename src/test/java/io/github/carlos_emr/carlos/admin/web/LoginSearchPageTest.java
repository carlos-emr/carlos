/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.web;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The list of the logins that an administrator has searched for, at its address. */
@Tag("integration")
@Tag("admin")
@DisplayName("Search results of the login records")
class LoginSearchPageTest {

    private static final Security OWN_SITE = login(11, "FAKEanna", "100001");
    private static final Security OTHER_SITE = login(12, "FAKE<b>\"o'x&", "100002");
    private static final Security WITHOUT_NAME = login(13, null, null);

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    /** Whether the user may administer everybody, or only provider 100001. */
    private static volatile boolean everybody = true;

    @BeforeAll
    static void start() throws Exception {
        SecurityDao logins = mock(SecurityDao.class);
        when(logins.findAllOrderBy("userName")).thenReturn(List.of(OWN_SITE, OTHER_SITE, WITHOUT_NAME));
        when(logins.findByLikeProviderNo("1000%")).thenReturn(List.of(OTHER_SITE, OWN_SITE));
        when(logins.findByLikeUserName("FAKE a%")).thenReturn(List.of(OWN_SITE));
        when(logins.findByLikeUserName("%")).thenReturn(List.of(OTHER_SITE));
        UserAdminTargetValidator scope = mock(UserAdminTargetValidator.class);
        when(scope.isSuperAdmin(any())).thenAnswer(call -> everybody);
        when(scope.filterAdministrableProviderNos(any(), any())).thenReturn(new HashSet<>(Set.of("100001")));
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        server = JspRenderServer.builder(directory)
                .grantRole("admin", "x", rights)
                .bean(SecurityDao.class, logins)
                .bean(UserPropertyDAO.class, mock(UserPropertyDAO.class))
                .bean(UserAdminTargetValidator.class, scope)
                .controller(LoginRecordController.class)
                .start();
    }

    @AfterAll
    static void stop() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static Security login(int number, String name, String providerNo) {
        Security login = new Security();
        login.setSecurityNo(number);
        login.setUserName(name);
        login.setProviderNo(providerNo);
        return login;
    }

    private static Document search(boolean mayAdministerEverybody, String... parameters) throws Exception {
        everybody = mayAdministerEverybody;
        JspRenderServer.Request request = server.open("/admin/SecuritySearchResults").post();
        for (int i = 0; i < parameters.length; i += 2) {
            request.parameter(parameters[i], parameters[i + 1]);
        }
        return request.render(setup -> {
            setup.getSession().setAttribute("user", "999998");
            setup.getSession().setAttribute("userrole", "admin");
        }).assertOk().document();
    }

    private static List<String> rows(Document page) {
        return page.select("#tblResults tr:has(td)").eachText();
    }

    @Test
    void shouldListAllLogins_withoutASearch() throws Exception {
        Document page = search(true);

        assertThat(rows(page)).containsExactly("FAKEanna ********* 100001 ****", "FAKE<b>\"o'x& ********* 100002 ****", "********* ****");
        assertThat(page.select("#tblResults a").eachAttr("href")).containsExactly(
                "/carlos/admin/ViewSecurityUpdateSecurity?keyword=11", "/carlos/admin/ViewSecurityUpdateSecurity?keyword=12",
                "/carlos/admin/ViewSecurityUpdateSecurity?keyword=13");
        assertThat(page.html()).doesNotContain("???");
    }

    @ParameterizedTest
    @CsvSource({"search_providerno, ' 1000 ', 2", "search_username, FAKE a, 1", "search_username, '', 1", "other, 1000, 3"})
    void shouldLookForTheBeginning_ofANameOrNumber(String mode, String keyword, int logins) throws Exception {
        Document page = search(true, "search_mode", mode, "keyword", keyword, "orderby", "user_name", "limit1", "0", "limit2", "10000");

        assertThat(rows(page)).hasSize(logins);
        assertThat(page.selectFirst("table td:has(i):contains(:)").ownText()).isEqualTo((": " + keyword.strip()).strip());
    }

    @Test
    void shouldShowTheKeywordAsText_whenItLooksLikeATag() throws Exception {
        Document page = search(true, "keyword", "<img src=x onerror=alert(1)>\"'&");

        assertThat(page.select("img")).isEmpty();
        assertThat(page.text()).contains("<img src=x onerror=alert(1)>\"'&");
    }

    @Test
    void shouldListOnlyTheLoginsInScope_forALocalAdministrator() throws Exception {
        assertThat(rows(search(false))).containsExactly("FAKEanna ********* 100001 ****");
        assertThat(rows(search(false, "search_mode", "search_username", "keyword", ""))).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"en, en-GB", "es, es-ES", "fr, fr-FR", "pl, pl", "pt-BR, pt-BR"})
    void shouldShowTheTexts_inTheLanguageOfTheUser(String language, String table) throws Exception {
        everybody = true;
        JspRenderServer.RenderedPage page = server.open("/admin/SecuritySearchResults").header("Accept-Language", language)
                .render(setup -> {
                    setup.getSession().setAttribute("user", "999998");
                    setup.getSession().setAttribute("userrole", "admin");
                }).assertOk();

        assertThat(page.body()).doesNotContain("???").contains("/carlos/library/DataTables/i18n/" + table + ".json");
    }
}
