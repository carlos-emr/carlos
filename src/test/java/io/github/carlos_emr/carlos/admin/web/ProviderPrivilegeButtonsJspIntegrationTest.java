/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.admin.web;

import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Render the production JSP's action cell with a protected role, a protected grant and both together. */
@Tag("integration")
class ProviderPrivilegeButtonsJspIntegrationTest {
    @Test
    void shouldProtectOnlyBootstrapRow_whenSuperAdminEditsPrivileges(@TempDir Path directory) throws Exception {
        String jsp = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/admin/providerPrivilege.jsp"));
        int start = jsp.indexOf("boolean isGlobalRoleRow =");
        String page = "/WEB-INF/jsp/test/privilegeButtons.jsp";
        String header = """
                <%@ page import="io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator" %>
                <%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
                <%@ taglib uri="carlos" prefix="carlos" %>
                <fmt:setBundle basename="oscarResources"/>
                <%
                var targetValidator = (UserAdminTargetValidator) request.getAttribute("validator");
                boolean isFullAdmin = true, isSiteScoped = false;
                boolean isSuperAdmin = (boolean) request.getAttribute("superAdmin");
                var allRoleNamesSet = java.util.Set.of("admin", "doctor");
                String rawRoleUser = (String) request.getAttribute("role");
                String rawObj = (String) request.getAttribute("object");
                String keyword = "", obj = rawObj, roleUser = rawRoleUser;
                """;
        var validator = mock(UserAdminTargetValidator.class);
        when(validator.isPrivilegedRoleGroup("admin")).thenReturn(true);
        when(validator.isProtectedSecurityObject("_admin")).thenReturn(true);
        try (var server = JspRenderServer.builder(directory)
                .file(page, header + jsp.substring(start, jsp.indexOf("</td>", start))).jsp(page).start()) {
            for (boolean superAdmin : new boolean[]{false, true}) {
                for (String role : new String[]{"doctor", "admin"}) {
                    for (String object : new String[]{"_billing", "_admin"}) {
                        var result = server.request(page).render(request -> {
                            request.setAttribute("validator", validator);
                            request.setAttribute("superAdmin", superAdmin);
                            request.setAttribute("role", role);
                            request.setAttribute("object", object);
                        }).assertOk().document();
                        boolean editable = ("doctor".equals(role) && "_billing".equals(object))
                                || (superAdmin && ("doctor".equals(role) || "_billing".equals(object)));
                        assertThat(result.select("input[type=submit]")).as("%s %s %s", superAdmin, role, object)
                                .hasSize(editable ? 2 : 0);
                    }
                }
            }
        }
    }
}
