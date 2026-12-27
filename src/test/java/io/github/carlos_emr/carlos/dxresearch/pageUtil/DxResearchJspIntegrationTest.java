/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.dxresearch.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.SoftAssertions;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Renders a patient's Disease Registry, the view of
 * {@code oscarResearch/oscarDxResearch/setupDxResearch}, and reads each diagnosis under the heading
 * a clinician reads it under. The diagnoses are maps with the properties of {@code dxResearchBean}:
 * that class keeps a DAO in a static field, which a test must not fill for the rest of the JVM.
 */
@Tag("integration")
@Tag("dxresearch")
class DxResearchJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/oscarResearch/oscarDxResearch/dxResearch.jsp";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), any(), any(), nullable(String.class))).thenReturn(true);
        server = JspRenderServer.builder(directory)
                .jsp(PAGE)
                .file("/WEB-INF/jsp/oscarResearch/oscarDxResearch/dxQuickList.jsp", "")
                .grantRole("doctor", "x", security)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @Test
    @DisplayName("should show each value under its heading for active and resolved diagnoses")
    void shouldShowEachValueUnderItsHeading_forActiveAndResolvedDiagnoses() throws Exception {
        Elements rows = render(
                diagnosis("A", "icd9", "250", "FAKE diabetes", "2011", "2026-12-23T21:10:25"),
                diagnosis("C", "ichppccode", "K86", "FAKE hypertension", "2015-01-01", "2026-12-23T21:10:33"));

        assertThat(cells(rows.get(0))).containsExactly("System", "Code", "Diagnosis", "First Visit", "Last Visit",
                "Action");
        SoftAssertions.assertSoftly(softly -> {
            softly.assertThat(cells(rows.get(1))).hasSize(6)
                    .startsWith("icd9", "250", "FAKE diabetes", "2011", "2026-12-23");
            softly.assertThat(cells(rows.get(2))).hasSize(6)
                    .startsWith("ichppccode", "K86", "FAKE hypertension", "2015-01-01", "2026-12-23");
        });
    }

    private static Elements render(Map<?, ?>... diagnoses) throws Exception {
        return server.render(PAGE, request -> {
            request.getSession().setAttribute("userrole", "doctor");
            request.getSession().setAttribute("user", "999998");
            // Without a signed-in user the page leaves out the Action column.
            LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), new LoggedInInfo());
            request.setAttribute("allDiagnostics", Map.of("dxResearchBeanVector", List.of(diagnoses)));
        }).assertOk().document().select("#displayDxCodeTable tr");
    }

    private static List<String> cells(Element row) {
        return row.children().stream().map(Element::text).toList();
    }

    private static Map<String, String> diagnosis(String status, String system, String code, String description,
            String firstVisit, String lastChange) {
        return Map.of("status", status, "type", system, "dxSearchCode", code, "description", description,
                "start_date", firstVisit, "end_date", lastChange, "dxResearchNo", "4711");
    }
}
