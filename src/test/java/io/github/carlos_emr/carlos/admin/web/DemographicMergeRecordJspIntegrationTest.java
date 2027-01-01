/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.web;

import java.nio.file.Path;
import java.util.List;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeSearch;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("integration")
@Tag("admin")
@DisplayName("Search of the page Merge Patient Records")
class DemographicMergeRecordJspIntegrationTest {

    private static final DemographicDao PATIENTS = mock(DemographicDao.class);
    private static final DemographicMergeResolver MERGE_RESOLVER = mock(DemographicMergeResolver.class);

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/admin/demographicmergerecord.jsp")
                .controller(DemographicMergeRecordController.class,
                        () -> new DemographicMergeRecordController(PATIENTS, MERGE_RESOLVER))
                .grantRole("admin", "x", rights)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void findNobody() {
        reset(PATIENTS, MERGE_RESOLVER);
        when(PATIENTS.searchForMerge(any(), anyString(), anyBoolean())).thenReturn(List.of());
    }

    private static Document send(JspRenderServer.Request request) throws Exception {
        return request.render(setup -> {
            PageServletFixture.signIn(setup.getSession());
            setup.getSession().setAttribute("userrole", "admin");
            setup.getSession().setAttribute("user", "999998");
        }).assertOk().document();
    }

    private static Document searchFor(String button) throws Exception {
        Element form = send(server.open("/admin/DemographicMergeRecord")).expectFirst("form[name=titlesearch]");
        form.expectFirst("[name=keyword]").val("FAKE-<b>\"Adams");
        return send(server.press(form.expectFirst(button)));
    }

    @Test
    void shouldSearchTheMergedRecords_withTheirButton() throws Exception {
        Document page = searchFor("button[name=mergedOnly]");

        verify(PATIENTS).searchForMerge(
                new DemographicMergeSearch("search_name", "FAKE-<b>\"Adams", "last_name", 0, 10, true), "999998", true);
        assertThat(page.body().text()).contains("FAKE-<b>\"Adams");
    }

    @Test
    void shouldKeepTheLimitToMergedRecords_whenTheListIsSorted() throws Exception {
        Document page = searchFor("button[name=mergedOnly]");

        Element sort = page.expectFirst("#search-sort");
        assertThat(sort.expectFirst("[name=keyword]").val()).isEqualTo("FAKE-<b>\"Adams");
        assertThat(sort.expectFirst("[name=mergedOnly]").val()).isEqualTo("true");
        assertThat(page.expectFirst("#search-page [name=mergedOnly]").val()).isEqualTo("true");
    }

    @Test
    void shouldSearchAllRecords_withTheButtonSearch() throws Exception {
        Document page = searchFor("input[name=button]");

        verify(PATIENTS).searchForMerge(
                new DemographicMergeSearch("search_name", "FAKE-<b>\"Adams", "last_name", 0, 10, false), "999998", true);
        assertThat(page.expectFirst("#search-sort [name=mergedOnly]").val()).isEqualTo("false");
    }

    @Test
    void shouldRenderEncodedRowsAndResolvedHeadLink_whenPatientsMatch() throws Exception {
        Demographic patient = new Demographic();
        patient.setDemographicNo(42);
        patient.setLastName("FAKE <Last>");
        patient.setFirstName("FAKE \"First\"");
        patient.setYearOfBirth("1985");
        patient.setMonthOfBirth("05");
        patient.setDateOfBirth("10");
        patient.setSex("F");
        patient.setRosterStatus("RO");
        when(PATIENTS.searchForMerge(any(), anyString(), anyBoolean())).thenReturn(List.of(patient));
        when(MERGE_RESOLVER.findHead(42)).thenReturn(7);

        Document page = searchFor("button[name=mergedOnly]");

        Element link = page.expectFirst("form[name=mergeform] table a");
        assertThat(link.attr("href")).isEqualTo(JspRenderServer.CONTEXT_PATH + "/demographic/DemographicEdit?demographic_no=7");
        assertThat(link.attr("data-on-click")).isEqualTo("open-window");
        assertThat(link.text()).isEqualTo("42");
        assertThat(page.expectFirst("form[name=mergeform] table").text()).contains("FAKE <Last>", "FAKE \"First\"");
        assertThat(page.expectFirst("input[formaction]").attr("formaction"))
                .isEqualTo(JspRenderServer.CONTEXT_PATH + "/admin/UnmergePatientRecords");
    }
}
