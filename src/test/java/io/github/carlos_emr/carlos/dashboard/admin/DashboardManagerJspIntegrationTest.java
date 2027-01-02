/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.dashboard.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.model.Dashboard;
import io.github.carlos_emr.carlos.managers.DashboardManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import java.nio.file.Path;
import java.util.Date;
import java.util.List;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.transaction.PlatformTransactionManager;

/** What the Dashboard Manager shows, and what its forms send, drawn by Jasper. */
@Tag("integration")
class DashboardManagerJspIntegrationTest {
    private static final String LIST = "/web/dashboard/admin/DashboardManager";
    private static final String SAVE = "/web/dashboard/admin/DashboardManagerSave";
    private static final DashboardManager MANAGER = mock(DashboardManager.class);
    private static final SecurityInfoManager SECURITY = mock(SecurityInfoManager.class);
    @TempDir static Path directory;
    private static JspRenderServer server;
    private Dashboard current;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/web/dashboard/admin/DashboardManager.jsp")
                .controller(DashboardManagerController.class,
                        () -> new DashboardManagerController(MANAGER, SECURITY, mock(PlatformTransactionManager.class)))
                .grantRole("admin", "x", SECURITY)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void setUp() {
        reset(MANAGER);
        when(SECURITY.hasPrivilege(any(), eq("_dashboardManager"), any(), any())).thenReturn(true);
        current = new Dashboard();
        current.setId(17);
        current.setName("FAKE current name");
        current.setDescription("The other administrator's description");
        current.setEdited(new Date(2000));
        when(MANAGER.getDashboards(any())).thenReturn(List.of(current));
    }

    private static JspRenderServer.RenderedPage draw(JspRenderServer.Request request) throws Exception {
        return request.render(prepared -> { });
    }

    private static JspRenderServer.RenderedPage save(String revision, String name) throws Exception {
        return draw(server.open(SAVE).post().parameter("dashboardId", "17").parameter("dashboardRevision", revision)
                .parameter("name", name).parameter("description", "FAKE older description"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "FAKE submitted name"})
    void shouldKeepTheSubmittedRevision_whenRedisplayingAnInvalidOrStaleEdit(String name) throws Exception {
        JspRenderServer.RenderedPage refused = save("1000", name);

        assertThat(refused.status()).isEqualTo(name.isEmpty() ? 400 : 409);
        Document html = refused.document();
        var editor = html.getElementById("dashboard-editor");
        assertThat(editor.selectFirst("input[name=dashboardRevision]").val()).isEqualTo("1000");
        assertThat(editor.selectFirst("input[name=name]").val()).isEqualTo(name);
        assertThat(editor.selectFirst("textarea[name=description]").val()).isEqualTo("FAKE older description");
        assertThat(html.selectFirst("#dashboards input[name=dashboardRevision]").val()).isEqualTo("2000");
        assertThat(html.selectFirst("[role=alert]").text()).isNotBlank();
        if (name.isEmpty()) {
            verify(MANAGER, never()).addDashboard(any(), any(), any());
        } else {
            verify(MANAGER).addDashboard(any(), any(), eq("1000"));
            assertThat(html.selectFirst("[role=alert]").text()).contains("not saved", "Reopen");
            assertThat(address(editor.selectFirst("a#dashboard-reopen").attr("href"))).isEqualTo("/carlos" + LIST + "?dashboardId=17");
        }

        // Correcting validation or simply pressing Save again must still carry the old revision.
        String retryRevision = editor.selectFirst("input[name=dashboardRevision]").val();
        assertThat(save(retryRevision, "FAKE retry name").status()).isEqualTo(409);
        verify(MANAGER, atLeastOnce()).addDashboard(any(), any(), eq("1000"));
        verify(MANAGER, never()).addDashboard(any(), any(), eq("2000"));
    }

    @Test
    void shouldLoadTheCurrentRevisionAndEscapeStoredFields_whenReopeningTheEdit() throws Exception {
        current.setName("FAKE <b>name</b> & \"quote\"");
        current.setDescription("</textarea><script>bad()</script>");

        Document html = draw(server.open(LIST).parameter("dashboardId", "17")).assertOk().document();

        var editor = html.getElementById("dashboard-editor");
        assertThat(editor.selectFirst("input[name=dashboardRevision]").val()).isEqualTo("2000");
        assertThat(editor.selectFirst("input[name=name]").val()).isEqualTo(current.getName());
        assertThat(editor.selectFirst("textarea[name=description]").val()).isEqualTo(current.getDescription());
        assertThat(html.select("b, script, [role=alert]")).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldHideMutationControls_whenReadOnlyOrLocked(boolean readOnly) throws Exception {
        when(SECURITY.hasPrivilege(any(), eq("_dashboardManager"), eq("w"), any())).thenReturn(!readOnly);
        current.setLocked(!readOnly);

        Document html = draw(server.open(LIST).parameter("dashboardId", "17")).assertOk().document();

        assertThat(html.select("form")).isEmpty();
        assertThat(html.selectFirst("#dashboards th[scope=row]").text()).isEqualTo(current.getName());
    }

    @Test
    void shouldOfferAnEmptyFormWithAToken_whenOpeningTheList() throws Exception {
        Document html = draw(server.open(LIST)).assertOk().document();

        var editor = html.getElementById("dashboard-editor");
        assertThat(address(editor.attr("action"))).isEqualTo("/carlos" + SAVE);
        assertThat(editor.attr("method")).isEqualTo("post");
        assertThat(editor.selectFirst("input[name=" + FormSubmissionGuard.PARAMETER + "]").val()).hasSize(36);
        assertThat(editor.selectFirst("input[name=name]").val()).isEmpty();
        assertThat(editor.selectFirst("textarea[name=description]").val()).isEmpty();
    }

    @Test
    void shouldSendTheOppositeState_whenADashboardIsSwitchedInTheList() throws Exception {
        current.setActive(true);

        var form = draw(server.open(LIST)).assertOk().document().selectFirst("#dashboards form");

        assertThat(address(form.attr("action"))).isEqualTo("/carlos/web/dashboard/admin/DashboardManagerSetActive");
        assertThat(form.selectFirst("input[name=dashboardId]").val()).isEqualTo("17");
        assertThat(form.selectFirst("input[name=dashboardRevision]").val()).isEqualTo("2000");
        assertThat(form.selectFirst("[name=active]").val()).isEqualTo("false");
    }

    private static String address(String link) {
        return link.replaceFirst(";jsessionid=[^?]*", "");
    }
}
