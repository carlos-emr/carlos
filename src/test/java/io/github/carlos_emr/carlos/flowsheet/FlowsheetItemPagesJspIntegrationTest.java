/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.flowsheet;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosFlowsheetEditorViewModelAssembler;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The pages for one item of a flowsheet name its kind in every request, because two items can have the same type. */
@Tag("integration")
@Tag("measurement")
class FlowsheetItemPagesJspIntegrationTest {

    private static final String PAGES = "/WEB-INF/jsp/encounter/oscarMeasurements/adminFlowsheet/";
    private static final Path JS_DIR = Path.of("src/main/webapp/js/encounter/flowsheet");
    private static final CarlosFlowsheetEditorViewModelAssembler ASSEMBLER =
            new CarlosFlowsheetEditorViewModelAssembler();

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        server = JspRenderServer.builder(directory)
                .jsp(PAGES + "FlowsheetEditor.jsp", PAGES + "FlowsheetItemEditor.jsp", PAGES + "FlowsheetAddWarning.jsp",
                        PAGES + "FlowsheetAddTarget.jsp")
                .grantRole("admin", "x", rights)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"FlowsheetItemEditor", "FlowsheetAddWarning", "FlowsheetAddTarget"})
    void shouldNameTheKind_whereverAPageNamesTheItem(String name) throws Exception {
        Document page = render(name, server.request(PAGES + name + ".jsp").parameter("flowsheetId", "7")
                .parameter("kind", "PREVENTION").parameter("measurementType", "PSA"));

        assertThat(page.select("form [name=kind]").val()).isEqualTo("PREVENTION");
        assertThat(page.select("body").attr("data-settings"))
                .contains("measurementType=PSA")
                .doesNotContainPattern("(?<!kind=PREVENTION&)measurementType=PSA");
        assertThat(page.select("script:not([src])")).isEmpty();
        if ("FlowsheetItemEditor".equals(name)) {
            assertThat(Files.readString(JS_DIR.resolve("carlosFlowsheetItemEditor.js"), StandardCharsets.UTF_8))
                    .contains("kind: settings.kind,", "type: settings.measurementType,");
        }
    }

    @Test
    void shouldPassTheKindOfTheRow_toTheItemEditorAndTheRemoval() throws Exception {
        Document page = render("FlowsheetEditor", server.request(PAGES + "FlowsheetEditor.jsp").parameter("id", "7"));
        String script = Files.readString(JS_DIR.resolve("carlosFlowsheetEditor.js"), StandardCharsets.UTF_8)
                .replaceAll("\\s+", " ");

        assertThat(page.select("body").attr("data-settings"))
                .contains("\"flowsheetId\":\"7\"", "/admin/FlowsheetDetails?id=7");
        assertThat(page.select("script:not([src])")).isEmpty();
        assertThat(script).contains("removeItem(control.dataset.itemKind || '', control.dataset.itemType || '')",
                "kind: kind,",
                "editItem(settings.flowsheetId, control.dataset.itemKind || '', control.dataset.itemType || '')",
                "'&kind=' + encodeURIComponent(kind)");
    }

    private static Document render(String name, JspRenderServer.Request request) throws Exception {
        return request.render(setup -> {
            LoggedInInfo login = new LoggedInInfo();
            login.setLoggedInProvider(new Provider("999998"));
            LoggedInInfo.setLoggedInInfoIntoSession(setup.getSession(), login);
            setup.getSession().setAttribute("userrole", "admin");
            setup.getSession().setAttribute("user", "999998");
            String ctx = setup.getContextPath();
            Object model = switch (name) {
                case "FlowsheetEditor" -> ASSEMBLER.assembleEditor(ctx, setup.getParameter("id"));
                case "FlowsheetItemEditor" -> ASSEMBLER.assembleItemEditor(
                        ctx, setup.getParameter("flowsheetId"), setup.getParameter("kind"),
                        setup.getParameter("measurementType"));
                case "FlowsheetAddWarning" -> ASSEMBLER.assembleAddWarning(
                        ctx, setup.getParameter("flowsheetId"), setup.getParameter("kind"),
                        setup.getParameter("measurementType"));
                case "FlowsheetAddTarget" -> ASSEMBLER.assembleAddTarget(
                        ctx, setup.getParameter("flowsheetId"), setup.getParameter("kind"),
                        setup.getParameter("measurementType"));
                default -> throw new IllegalArgumentException("Unexpected page " + name);
            };
            setup.setAttribute("page", model);
        }).assertOk().document();
    }
}
