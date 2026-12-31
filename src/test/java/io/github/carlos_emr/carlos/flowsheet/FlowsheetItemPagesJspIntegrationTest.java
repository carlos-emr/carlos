/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.flowsheet;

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
        Document page = render(server.request(PAGES + name + ".jsp").parameter("flowsheetId", "7")
                .parameter("kind", "PREVENTION").parameter("measurementType", "PSA"));

        assertThat(page.select("form [name=kind]").val()).isEqualTo("PREVENTION");
        assertThat(page.select("script").html().replaceAll("\\s+", " "))
                .contains("measurementType=PSA").doesNotContainPattern("(?<!kind=PREVENTION&)measurementType=PSA")
                .doesNotContainPattern("(?<!kind: 'PREVENTION', )type: 'PSA'");
    }

    @Test
    void shouldPassTheKindOfTheRow_toTheItemEditorAndTheRemoval() throws Exception {
        String script = render(server.request(PAGES + "FlowsheetEditor.jsp").parameter("id", "7"))
                .select("script").html().replaceAll("\\s+", " ");

        assertThat(script).contains("removeItem(i)", "kind: item.kind,", "editItem('7', i)",
                "'&kind=' + encodeURIComponent(item.kind)");
    }

    private static Document render(JspRenderServer.Request request) throws Exception {
        return request.render(setup -> {
            LoggedInInfo login = new LoggedInInfo();
            login.setLoggedInProvider(new Provider("999998"));
            LoggedInInfo.setLoggedInInfoIntoSession(setup.getSession(), login);
            setup.getSession().setAttribute("userrole", "admin");
            setup.getSession().setAttribute("user", "999998");
        }).assertOk().document();
    }
}
