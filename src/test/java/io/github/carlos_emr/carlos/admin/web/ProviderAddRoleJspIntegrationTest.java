/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.admin.web;

import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import java.util.List;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("integration")
@Tag("admin")
class ProviderAddRoleJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/admin/providerAddRole.jsp";

    @Test
    void shouldRenderOnlyTheActionsDecision_whenRequestParametersDisagree(@TempDir Path directory) throws Exception {
        try (var server = JspRenderServer.builder(directory).jsp(PAGE).grantRole("admin", "x").start()) {
            Document form = server.request(PAGE).parameter("submit", "Save").parameter("action", "editOther")
                    .parameter("role_name", "Other").render(request -> {
                        request.getSession().setAttribute("user", "999998");
                        request.getSession().setAttribute("userrole", "admin");
                        request.setAttribute("roleName", "Care Team");
                        request.setAttribute("roleOperation", "editCare Team");
                        request.setAttribute("roleMessage", "admin.provideraddrole.msgCanEdit");
                        request.setAttribute("roleNames", List.of("Care Team"));
                        request.setAttribute("canSaveRole", true);
                    }).assertOk().document();
            assertThat(form.select("#role_name").val()).isEqualTo("Care Team");
            assertThat(form.select("input[name=action]").val()).isEqualTo("editCare Team");
            assertThat(form.select("button[value=Save]")).hasSize(1);
            assertThat(form.select("span.alert").text()).contains("You can edit the role");

            Document saved = server.render(PAGE, request -> {
                request.getSession().setAttribute("user", "999998");
                request.getSession().setAttribute("userrole", "admin");
                request.setAttribute("roleName", "Intake");
                request.setAttribute("roleOperation", "search");
                request.setAttribute("roleMessage", "admin.provideraddrole.msgAdded");
                request.setAttribute("canSaveRole", true);
                request.setAttribute("roleSaved", true);
            }).assertOk().document();
            assertThat(saved.select("span.alert").text()).contains("Intake is added.");
            assertThat(saved.select("button[value=Save]")).isEmpty();
        }
    }
}
