/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.web;

import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;

import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.carlos_emr.carlos.admin.service.ClinicNumberService;
import io.github.carlos_emr.carlos.admin.service.ClinicNumberService.ClinicNumber;
import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("integration")
@Tag("admin")
@DisplayName("Pages of the REST clients and of the RMA codes")
class RestClientAndClinicNumberJspIntegrationTest {

    @TempDir
    static Path directory;
    private static final ClinicNumberService CODES = mock(ClinicNumberService.class);
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        when(CODES.inUse()).thenReturn(List.of(new ClinicNumber(7, "1001", "FAKE <North>"), new ClinicNumber(9, "7", null)));
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/admin/clinicNbrManage.jsp")
                .jsp("/WEB-INF/jsp/admin/api/clients.jsp")
                .grantRole("doctor", "x", rights)
                .controller(ClinicNumberController.class, () -> new ClinicNumberController(CODES))
                .controller(ApiClientController.class, () -> new ApiClientController(null, null, null, null))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static Document answer(JspRenderServer.Request request) throws Exception {
        return request.render(setup -> {
            PageServletFixture.signIn(setup.getSession());
            setup.getSession().setAttribute("userrole", "doctor");
        }).assertOk().document();
    }

    @Test
    void shouldListTheCodes_byTheNumberOfTheirRow() throws Exception {
        Document page = answer(server.open("/admin/ViewClinicNbrManage"));

        assertThat(page.select("#xml_p_nbr option").eachAttr("value")).containsExactly("7", "9");
        assertThat(page.select("#xml_p_nbr option").eachText()).containsExactly("1001 | FAKE <North>", "7 |");
        assertThat(page.select("script[src]").stream()
                .map(script -> script.attr("src").replaceFirst("\\?.*$", ""))
                .filter(src -> src.endsWith("/js/clinic-nbr-manage.js"))).hasSize(1);
    }

    @Test
    void shouldSendTheChosenRow_whenACodeIsRemoved() throws Exception {
        Document page = answer(server.open("/admin/ViewClinicNbrManage"));

        page.select("#xml_p_nbr option").last().attr("selected", "selected");
        answer(server.press(page.expectFirst("#clinicNbrRemoveForm [type=submit]")));

        verify(CODES).remove(9);
    }

    @Test
    void shouldSendTheValueAndItsDescription_whenACodeIsAdded() throws Exception {
        Document page = answer(server.open("/admin/ViewClinicNbrManage"));

        page.expectFirst("#nbr_value").val("1002");
        page.expectFirst("#nbr_string").val("FAKE South");
        answer(server.press(page.expectFirst("#clinicNbrAddForm [type=submit]")));

        verify(CODES).add("1002", "FAKE South");
    }

    @Test
    void shouldAskOnlyAddressesThatExist_onThePageOfTheClients() throws Exception {
        Document page = answer(server.open("/admin/ViewApiClients"));

        List<String> addresses = Pattern.compile("\"([^\"]*)(/admin/api/[A-Za-z]+)\"").matcher(page.html()).results()
                .map(match -> match.group(2)).toList();

        assertThat(addresses).containsExactly("/admin/api/clientManageList", "/admin/api/clientManageListTokens",
                "/admin/api/clientManageRevokeToken", "/admin/api/clientManageDelete", "/admin/api/clientManageAdd")
                .allMatch(PageRoutes::has);
    }
}
