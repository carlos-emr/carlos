/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.pageUtil;

import java.nio.file.Path;
import java.util.List;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.dao.ReportProviderDao;
import io.github.carlos_emr.carlos.commn.model.MyGroup;
import io.github.carlos_emr.carlos.commn.model.MyGroupPrimaryKey;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ReportProvider;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.gate.ReportProviderListViewModelAssembler;
import io.github.carlos_emr.carlos.report.gate.ReportProviderRolesViewModelAssembler;
import io.github.carlos_emr.carlos.report.gate.ReportProvidersController;
import io.github.carlos_emr.carlos.report.service.ReportProviderListService;
import io.github.carlos_emr.carlos.report.service.ReportProviderListService.Member;
import io.github.carlos_emr.carlos.report.service.ReportProviderRoleService;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The window that lists the providers of a report, and the one that answers when it is saved.
 *
 * @since 2026-12-31
 */
@DisplayName("Pages for the providers of a report")
@Tag("integration")
@Tag("report")
class ReportProviderPagesIntegrationTest {

    private static final String LIST = "/WEB-INF/jsp/oscarReport/manageProvider.jsp";
    private static final String TEAM = "FAKE team, north";

    @TempDir
    private static Path directory;
    private static ReportProviderListService lists;
    private static JspRenderServer server;

    @BeforeAll
    static void start() throws Exception {
        lists = mock(ReportProviderListService.class);
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
        MyGroupDao teams = mock(MyGroupDao.class);
        when(teams.getGroups()).thenReturn(List.of(TEAM));
        when(teams.getGroupByGroupNo(TEAM)).thenReturn(List.of(member("999998"), member("999997"), member("999996")));
        ProviderDao providers = mock(ProviderDao.class);
        Provider listed = provider("999998", "FAKE-One");
        Provider other = provider("999997", "FAKE-Two");
        when(providers.getProvider("999998")).thenReturn(listed);
        when(providers.getProvider("999997")).thenReturn(other);
        ReportProvider ticked = new ReportProvider();
        ticked.setStatus("A");
        ReportProviderDao reports = mock(ReportProviderDao.class);
        when(reports.findByProviderNoTeamAndAction("999998", TEAM, "visitreport")).thenReturn(List.of(ticked));

        ReportProviderListViewModelAssembler listAssembler =
                new ReportProviderListViewModelAssembler(teams, providers, reports);
        server = JspRenderServer.builder(directory).jsp(LIST).grantRole("admin", "x", rights)
                .controller(ReportProvidersController.class, () -> new ReportProvidersController(
                        mock(ReportProviderRoleService.class),
                        mock(ReportProviderRolesViewModelAssembler.class),
                        listAssembler))
                .controller(DbManageProviderController.class, () -> new DbManageProviderController(lists)).start();
    }

    private static MyGroup member(String providerNo) {
        return new MyGroup(new MyGroupPrimaryKey(TEAM, providerNo), "", "");
    }

    private static Provider provider(String number, String name) {
        Provider provider = new Provider();
        provider.setProviderNo(number);
        provider.setLastName(name);
        provider.setFirstName("FAKE");
        return provider;
    }

    @AfterAll
    static void stop() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void forgetEarlierSaves() {
        clearInvocations(lists);
    }

    @Test
    @DisplayName("should save the providers that are ticked in the window")
    void shouldSaveTickedProviders_ofTheWindow() throws Exception {
        Element form = openWindow();
        assertThat(form.select("input[type=checkbox]")).extracting(box -> box.val() + " " + box.hasAttr("checked"))
                .containsExactly("999998|" + TEAM + " true", "999997|" + TEAM + " false");

        send(form);

        assertThat(form.attr("action")).isEqualTo("DbManageProvider");
        verify(lists).replace("visitreport", List.of(new Member("999998", TEAM)));
    }

    @Test
    @DisplayName("should save an empty list when the last tick is taken away")
    void shouldSaveEmptyList_withoutTickInTheWindow() throws Exception {
        Element form = openWindow();
        form.select("input[type=checkbox]").removeAttr("checked");

        send(form);

        verify(lists).replace("visitreport", List.of());
    }

    @Test
    @DisplayName("should show the visit report again after its list is saved")
    void shouldOpenVisitReport_afterSaving() throws Exception {
        assertThat(answer("visitreport"))
                .contains("data-start=\"report.manageProviderSaved\"",
                        "data-redirect-visit-report=\"true\"",
                        "data-visit-report-url=\"/carlos/administration?show=visitreport\"",
                        "manageProviderSaved.js");
    }

    @Test
    @DisplayName("should load the window behind again for any other report")
    void shouldReloadOpener_afterSavingAnotherReport() throws Exception {
        assertThat(answer("FAKE\"report"))
                .contains("data-start=\"report.manageProviderSaved\"",
                        "data-redirect-visit-report=\"false\"",
                        "manageProviderSaved.js")
                .doesNotContain("data-visit-report-url")
                .doesNotContain("FAKE");
    }

    private static Element openWindow() throws Exception {
        return server.open("/oscarReport/ViewManageProvider").parameter("action", "visitreport").render(request -> {
            request.getSession().setAttribute("userrole", "admin");
            request.getSession().setAttribute("user", "999998");
        }).assertOk().document().expectForm("form");
    }

    /** Sends what a browser sends: of the boxes only those with a tick. */
    private static void send(Element form) throws Exception {
        JspRenderServer.Request saving = server.open("/oscarReport/DbManageProvider").post();
        form.select("input[name]:not([type=submit])").stream().filter(field -> !field.attr("type").equals("checkbox") || field.hasAttr("checked"))
                .forEach(field -> saving.parameter(field.attr("name"), field.val()));
        saving.render(request -> { }).assertOk();
    }

    private static String answer(String report) throws Exception {
        return server.open("/oscarReport/DbManageProvider").post().parameter("action", report).parameter("provider", "").render(request -> { }).assertOk().body();
    }
}
