/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.commn.web;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.model.DxRegistedPTInfo;
import io.github.carlos_emr.carlos.dxresearch.service.DiseaseRegistryReportService;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/** The Disease Registry report must not show a group without providers as a clinic without patients. */
@Tag("integration")
@Tag("dxresearch")
@DisplayName("Disease Registry report page")
class OscarReportDxRegJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/oscarReport/oscarReportDxReg.jsp";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory).jsp(PAGE).grantRole("admin", "x")
                .bean(ProviderDao.class, mock(ProviderDao.class)).bean(MyGroupDao.class, mock(MyGroupDao.class))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static Document page(String language, boolean unknownGroup) throws Exception {
        return server.request(PAGE).header("Accept-Language", language).render(request -> {
            request.getSession().setAttribute("user", "999998");
            request.getSession().setAttribute("userrole", "admin");
            request.setAttribute("listview", List.of());
            request.setAttribute("page", new DxRegistryReportViewModel(List.of("icd9"), true, List.of()));
            if (unknownGroup) {
                request.setAttribute("dxReportUnknownGroup", Boolean.TRUE);
            }
        }).assertOk().document();
    }

    @ParameterizedTest
    @CsvSource({"en, no providers", "es, no tiene proveedores", "fr, ne contient aucun", "pl, nie ma w niej", "pt-BR, não tem profissionais"})
    @DisplayName("a group without providers is named as the reason, in the user's language")
    void shouldNameTheReason_whenTheGroupHasNoProviders(String language, String words) throws Exception {
        Document html = page(language, true);

        assertThat(html.select("[role=alert]").text()).contains(words).doesNotContain("???").doesNotContain("''");
        assertThat(html.select("#listview")).as("the results table stays on the page").hasSize(1);
    }

    @Test
    @DisplayName("Search, Download and the buttons for the codes are forms of their own")
    void shouldSendEachButton_toItsOwnAddress() throws Exception {
        Document html = server.request(PAGE).render(request -> {
            request.getSession().setAttribute("user", "999998");
            request.getSession().setAttribute("userrole", "admin");
            request.setAttribute("radiostatus", DiseaseRegistryReportService.Status.DELETED);
            request.setAttribute("dxExportToken", "FAKE-token");
            request.setAttribute("page", new DxRegistryReportViewModel(List.of("icd9"), true, List.of()));
            request.setAttribute("listview", List.of(new DxRegistedPTInfo("FAKE-First", "FAKE-Last", "X", "2000-01-01",
                    "555-0100", "FAKE-HIN", "icd9", "250", "2026-01-01", "2026-08-06", "A")));
        }).assertOk().document();

        Element search = html.selectFirst("input[value=Search]").closest("form");
        assertThat(search.attr("method")).isEqualTo("get");
        assertThat(search.attr("action")).endsWith("/report/DxresearchReportSearch");
        assertThat(search.select("input[name=SearchBy]").eachAttr("value")).containsExactlyInAnyOrder(
                Stream.of(DiseaseRegistryReportService.Status.values()).map(Enum::name).toArray(String[]::new));
        assertThat(search.select("input[checked]").eachAttr("value")).containsExactly("DELETED");
        assertThat(search.select("[name=exportToken]")).as("the token stays out of the address").isEmpty();
        Element download = html.selectFirst("input[value=Download Excel]").closest("form");
        assertThat(download.attr("method")).isEqualTo("post");
        assertThat(download.attr("action")).endsWith("/report/DxresearchReportDownload");
        assertThat(download.select("input[name=exportToken]").eachAttr("value")).containsExactly("FAKE-token");
        assertThat(html.selectFirst("input[value=Add]").closest("form").attr("action")).endsWith("/report/DxresearchReportAddCode");
        assertThat(html.selectFirst("input[value=Clear]").attr("formaction")).endsWith("/report/DxresearchReportClearCodes");
    }

    @Test
    @DisplayName("an ordinary empty result shows no such message")
    void shouldShowNoMessage_forAnOrdinaryEmptyResult() throws Exception {
        assertThat(page("en", false).select("[role=alert]")).isEmpty();
    }
}
