/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.web;

import java.nio.file.Path;
import java.util.List;

import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.carlos_emr.carlos.admin.service.NoteRoleRepairService;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The page that repairs the notes without a role, with its form.
 *
 * @since 2026-12-31
 */
@Tag("integration")
@Tag("admin")
@DisplayName("Repair of the notes without a role, in the page")
class FixRolesOnNotesJspIntegrationTest {

    private static final NoteRoleRepairService REPAIR = mock(NoteRoleRepairService.class);

    @TempDir
    static Path directory;

    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        List<SecRole> roles = List.of(role(1200, "doctor"), role(1201, "FAKE <b>role</b>"));
        when(REPAIR.roles()).thenReturn(roles);
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/admin/fixRolesOnNotes.jsp")
                .grantRole("admin", "x", rights)
                .controller(FixRolesOnNotesController.class, () -> new FixRolesOnNotesController(REPAIR))
                .start();
    }

    private static SecRole role(int number, String name) {
        SecRole role = mock(SecRole.class);
        when(role.getId()).thenReturn(number);
        when(role.getName()).thenReturn(name);
        return role;
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static JspRenderServer.RenderedPage answer(JspRenderServer.Request request) throws Exception {
        return request.render(setup -> {
            PageServletFixture.signIn(setup.getSession());
            setup.getSession().setAttribute("userrole", "admin");
        });
    }

    @Test
    void shouldGiveTheChosenRole_whenTheFormIsSent() throws Exception {
        when(REPAIR.giveRoleToNotesWithoutOne(any(), eq(1201))).thenReturn(true);
        Document page = answer(server.open("/admin/FixRolesOnNotes")).assertOk().document();
        assertThat(page.select("select[name=role_to] option").eachAttr("value")).containsExactly("1200", "1201");
        assertThat(page.select("select[name=role_to] option").eachText()).containsExactly("doctor", "FAKE <b>role</b>");
        assertThat(page.select("h2")).hasSize(1);
        page.expectFirst("option[value=1201]").attr("selected", "selected");

        var answer = answer(server.press(page.expectFirst("form [type=submit]")));

        assertThat(answer.status()).isEqualTo(302);
        assertThat(answer.header("Location")).hasValueSatisfying(place -> assertThat(place).endsWith("/admin/FixRolesOnNotes?fixed=true"));
        verify(REPAIR).giveRoleToNotesWithoutOne(any(), eq(1201));
        verify(REPAIR, never()).giveRoleToNotesWithoutOne(any(), eq(1200));
    }

    @Test
    void shouldConfirmWithoutTheForm_afterTheRepair() throws Exception {
        Document page = answer(server.open("/admin/FixRolesOnNotes").parameter("fixed", "true")).assertOk().document();

        assertThat(page.select("h2").eachText()).containsExactly("Fix Roles in Notes", "FIXED");
        assertThat(page.select("form")).isEmpty();
    }
}
