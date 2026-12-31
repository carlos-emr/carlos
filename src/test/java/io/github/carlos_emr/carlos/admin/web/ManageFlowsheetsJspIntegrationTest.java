/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.web;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.github.carlos_emr.carlos.admin.service.ManagedFlowsheetLoader;
import io.github.carlos_emr.carlos.admin.service.ManagedFlowsheetLoader.ManagedFlowsheet;
import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("integration")
@Tag("web")
@Tag("admin")
@DisplayName("Page of the flowsheets")
class ManageFlowsheetsJspIntegrationTest {

    private static final String EDITOR = "/encounter/oscarMeasurements/adminFlowsheet/ViewEditFlowsheet";

    @TempDir
    static Path directory;
    private static JspRenderServer writer;
    private static JspRenderServer reader;

    @BeforeAll
    static void startServers() throws Exception {
        writer = server("writer", true);
        reader = server("reader", false);
    }

    private static JspRenderServer server(String name, boolean mayWrite) throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), anyString(), eq("r"), nullable(String.class))).thenReturn(true);
        when(rights.hasPrivilege(any(), anyString(), eq("w"), nullable(String.class))).thenReturn(mayWrite);
        ManagedFlowsheetLoader flowsheets = mock(ManagedFlowsheetLoader.class);
        when(flowsheets.load()).thenReturn(List.of(
                new ManagedFlowsheet("fake&on", "FAKE <on>", true, "icd9:250", "10", false, true, true),
                new ManagedFlowsheet("fakeOff", "FAKE off", false, "", "", true, false, false)));
        return JspRenderServer.builder(Files.createDirectory(directory.resolve(name)))
                .jsp("/WEB-INF/jsp/admin/manageFlowsheets.jsp")
                .grantRole("doctor", mayWrite ? "x" : "r", rights)
                .controller(ManageFlowsheetsController.class, () -> new ManageFlowsheetsController(flowsheets, rights))
                .start();
    }

    @AfterAll
    static void stopServers() throws Exception {
        for (JspRenderServer started : new JspRenderServer[]{writer, reader}) {
            if (started != null) {
                started.close();
            }
        }
    }

    private static Document open(JspRenderServer server, String address, String language) throws Exception {
        return server.open(address).header("Accept-Language", language)
                .render(setup -> PageServletFixture.signIn(setup.getSession())).assertOk().document();
    }

    @Test
    void shouldOfferTheOtherState_forEachFlowsheet() throws Exception {
        Document page = open(writer, "/admin/ManageFlowsheets", "en");

        assertThat(page.select("tbody tr").eachText()).containsExactly(
                "FAKE <on> true icd9:250 10 System true Edit Disable", "FAKE off false Custom false Enable");
        assertThat(page.select("tbody a").eachAttr("href")).containsExactly(JspRenderServer.CONTEXT_PATH + EDITOR
                + "?flowsheet=fake%26on&displayName=FAKE%20%3Con%3E");
        List<Element> buttons = page.select("tbody button");
        assertThat(buttons).extracting(button -> button.attr("formaction").substring(JspRenderServer.CONTEXT_PATH.length()))
                .containsExactly("/admin/ManageFlowsheetsDisable", "/admin/ManageFlowsheetsEnable")
                .allMatch(PageRoutes::has);
        assertThat(buttons).extracting(button -> button.attr("name") + "=" + button.val()).containsExactly("name=fake&on", "name=fakeOff");
        // The table stands outside of the form, so each button names it.
        assertThat(buttons).allMatch(button -> page.expectFirst("form#" + button.attr("form")).attr("method").equals("post"));
        assertThat(page.expectFirst("form[enctype]").attr("action")).endsWith("/admin/ManageFlowsheetsUpload");
        assertThat(page.select("[type=file]").eachAttr("name")).containsExactly("flowsheet_file");
        assertThat(page.select("[role=alert]")).isEmpty();
    }

    @Test
    void shouldOnlyShowTheList_toAReader() throws Exception {
        Document page = open(reader, "/admin/ManageFlowsheets", "en");

        assertThat(page.select("tbody tr").eachText()).containsExactly(
                "FAKE <on> true icd9:250 10 System true Edit", "FAKE off false Custom false");
        assertThat(page.select("form, button, input")).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "change     | en | Something went wrong while the flowsheet was switched on or off.",
            "change     | pl | Wystąpił błąd",
            "fileName   | en | Invalid filename. Use letters",
            "definition | en | Flowsheet upload failed: invalid flowsheet definition.",
            "unverified | en | The stored flowsheet could not be verified.",
            "pending    | en | The flowsheet was saved. The system will retry",
            "upload     | en | Flowsheet upload failed. Please contact support.",
            "upload     | fr | Échec du téléversement"})
    void shouldSayWhatWentWrong_inTheLanguageOfTheUser(String problem, String language, String text) throws Exception {
        assertThat(open(writer, "/admin/ManageFlowsheets?problem=" + problem, language).expectFirst("[role=alert]").text())
                .startsWith(text);
    }

    @Test
    void shouldShowNoMessage_forAProblemThatDoesNotExist() throws Exception {
        assertThat(open(writer, "/admin/ManageFlowsheets?problem=%3Cb%3EFAKE", "en").select("[role=alert]")).isEmpty();
    }
}
