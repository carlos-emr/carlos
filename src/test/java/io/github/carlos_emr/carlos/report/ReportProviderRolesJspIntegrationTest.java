/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.commn.dao.BilledProviderReportDao;
import io.github.carlos_emr.carlos.commn.dao.BilledProviderReportDao.ProviderDetails;
import io.github.carlos_emr.carlos.commn.dao.BilledProviderReportDao.ProviderRole;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.gate.ReportProviderListViewModelAssembler;
import io.github.carlos_emr.carlos.report.gate.ReportProviderRolesViewModelAssembler;
import io.github.carlos_emr.carlos.report.gate.ReportProvidersController;
import io.github.carlos_emr.carlos.report.service.ReportProviderRoleService;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@Tag("integration")
@Tag("web")
@Tag("report")
class ReportProviderRolesJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/report/reportonbilledvisitprovider.jsp";

    @Test
    void shouldEnableOnlyPermittedRoleChanges_whenAdministratorHasLimitedScope(@TempDir Path directory) throws Exception {
        var actor = new LoggedInInfo();
        var provider = new Provider();
        provider.setProviderNo("999990");
        actor.setLoggedInProvider(provider);
        var targets = mock(UserAdminTargetValidator.class);
        when(targets.filterAdministrableProviderNos(eq(actor), anyCollection()))
                .thenReturn(Set.of("990001", "990003", "990004", "990005"));
        when(targets.assignableRoleNames(actor)).thenReturn(List.of("nurse", "resident"));
        var report = mock(BilledProviderReportDao.class);
        when(report.providers()).thenReturn(List.of(
                new ProviderDetails("990001", "FAKE", "Allowed", "nurse", "", ""),
                new ProviderDetails("990002", "FAKE", "Outside", "nurse", "", ""),
                new ProviderDetails("990003", "FAKE", "Unassignable default", "FAKE-type", "FAKE-specialty", "FAKE-ohip"),
                new ProviderDetails("990004", "FAKE", "Multiple", "nurse", "", ""),
                new ProviderDetails("990005", "FAKE", "Editable", "nurse", "", "")));
        when(report.providerRoles()).thenReturn(List.of(
                new ProviderRole("990004", "FAKE", "Multiple", "nurse"),
                new ProviderRole("990004", "FAKE", "Multiple", "doctor"),
                new ProviderRole("990005", "FAKE", "Editable", "nurse")));
        var roleService = mock(ReportProviderRoleService.class);
        when(roleService.canManage(actor)).thenReturn(true);
        var rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(eq(actor), eq("_report"), eq("r"), nullable(String.class))).thenReturn(true);
        var assembler = new ReportProviderRolesViewModelAssembler(report, targets);

        var listAssembler = mock(ReportProviderListViewModelAssembler.class);

        try (var server = JspRenderServer.builder(directory).jsp(PAGE)
                .bean(SecurityInfoManager.class, rights)
                .controller(ReportProvidersController.class,
                        () -> new ReportProvidersController(roleService, assembler, listAssembler))
                .start()) {
            var response = server.open("/report/ViewReportonbilledvisitprovider").render(request -> {
                request.getSession().setAttribute("userrole", "admin");
                request.getSession().setAttribute("user", actor.getLoggedInProviderNo());
                LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor);
            }).assertOk();
            // Check the response body too, since HTML comments are hidden in the rendered text.
            assertThat(response.body()).doesNotContain("FAKE-type", "FAKE-specialty", "FAKE-ohip");
            var page = response.document();

            // The batch submits all checked, enabled radios, even those the administrator never touched.
            assertThat(page.select("input[type=radio][checked]:not([disabled])").eachAttr("name"))
                    .containsExactly("type990001");
            assertThat(page.select("input[name=type990002]:not([disabled])")).isEmpty();
            assertThat(page.select("input[name=type990003][value=doctor][disabled]")).hasSize(1);
            assertThat(page.select("input[name=type990003][value=nurse]:not([disabled])")).hasSize(1);

            var selectors = page.select("select[name=role]");
            assertThat(selectors.eachAttr("id")).hasSize(3).doesNotHaveDuplicates();
            for (var selector : selectors) {
                var label = page.select("label[for=" + selector.id() + "]");
                assertThat(label).hasSize(1);
                assertThat(label.text()).contains(selector.closest("tr").selectFirst("input[name=providerId]").val());
            }

            // An update replaces all clinical rows, so one protected role disables both rows.
            assertThat(page.select("tr:has(input[name=providerId][value=990004]) select[disabled]")).hasSize(2);
            assertThat(page.select("tr:has(input[name=providerId][value=990004]) input[type=submit][disabled]")).hasSize(2);
            assertThat(page.select("tr:has(input[name=providerId][value=990005]) select:not([disabled]) option[value=doctor][disabled]")).hasSize(1);
            assertThat(page.select("tr:has(input[name=providerId][value=990005]) option[value=resident]:not([disabled])")).hasSize(1);
        }
    }
}
