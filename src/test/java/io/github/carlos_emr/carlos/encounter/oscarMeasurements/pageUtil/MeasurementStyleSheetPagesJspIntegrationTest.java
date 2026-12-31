/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctStyleSheetBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementGroupLoader;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementStyleSheetPersister;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("Pages of the style sheets of the measurement groups")
@Tag("integration")
@Tag("web")
class MeasurementStyleSheetPagesJspIntegrationTest {

    private static final String PAGES = "/WEB-INF/jsp/encounter/oscarMeasurements/";
    private static final String AREA = "/encounter/oscarMeasurements/";
    /** A name with the characters that begin a tag; an older version may have stored one. */
    private static final String MARKUP = "FAKE <b>bold</b>.css";
    private static final String CONTENT = "/* FAKE */ p { color: #000; }";

    private static final MeasurementStyleSheetPersister PERSISTER = mock(MeasurementStyleSheetPersister.class);

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void start() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        MeasurementGroupLoader groups = mock(MeasurementGroupLoader.class);
        when(groups.styleSheets()).thenReturn(List.of(new EctStyleSheetBean("FAKE.css", 3), new EctStyleSheetBean(MARKUP, 8)));
        when(PERSISTER.delete(List.of(8))).thenReturn(MARKUP);
        // The file is gone when the request is over, so its size is read while the page stores it.
        when(PERSISTER.add(eq("FAKE_new.css"), argThat(file -> file != null
                && file.getSize() == CONTENT.getBytes(StandardCharsets.UTF_8).length))).thenReturn(true);
        server = JspRenderServer.builder(directory)
                .jsp(PAGES + "DisplayMeasurementStyleSheet.jsp", PAGES + "AddMeasurementStyleSheet.jsp")
                .controller(MeasurementStyleSheetController.class, () -> new MeasurementStyleSheetController(groups, PERSISTER))
                .grantRole("admin", "x", rights)
                .start();
    }

    @AfterAll
    static void stop() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static JspRenderServer.RenderedPage send(JspRenderServer.Request request) throws Exception {
        return request.render(setup -> {
            LoggedInInfo login = new LoggedInInfo();
            login.setLoggedInProvider(new Provider("999998"));
            LoggedInInfo.setLoggedInInfoIntoSession(setup.getSession(), login);
            setup.getSession().setAttribute("userrole", "admin");
            setup.getSession().setAttribute("user", "999998");
        });
    }

    private static void assertShowsTheUploadForm(Document page) {
        Element form = page.selectFirst("form");
        assertThat(form.attr("action")).isEqualTo("/carlos/encounter/oscarMeasurements/AddMeasurementStyleSheet");
        assertThat(form.attr("method")).isEqualToIgnoringCase("post");
        assertThat(form.attr("enctype")).isEqualTo("multipart/form-data");
        assertThat(page.select("form input[type=file][name=file]")).hasSize(1);
    }

    @Test
    void shouldShowEachStyleSheetWithItsBox_inTheList() throws Exception {
        Document page = send(server.open(AREA + "SetupDisplayMeasurementStyleSheet")).assertOk().document();

        assertThat(page.select("tr.data td:first-child").eachText()).containsExactly("FAKE.css", MARKUP);
        assertThat(page.select("tr.data input[type=checkbox][name=deleteCheckbox]").eachAttr("value")).containsExactly("3", "8");
        Element form = page.selectFirst("form");
        assertThat(form.attr("method")).isEqualTo("post");
        assertThat(form.attr("action")).isEqualTo("/carlos/encounter/oscarMeasurements/DeleteMeasurementStyleSheet");
        assertThat(page.select(".action-errors")).isEmpty();
    }

    @Test
    void shouldSayWhichOneIsInUseAboveTheList_whenItIsNotDeleted() throws Exception {
        Document page = send(server.open(AREA + "DeleteMeasurementStyleSheet").post().parameter("deleteCheckbox", "8"))
                .assertOk().document();

        assertThat(page.select(".action-errors li").eachText())
                .containsExactly("The style sheet " + MARKUP + " cannot be deleted since some groups are using it");
        assertThat(page.select("tr.data")).hasSize(2);
    }

    @Test
    void shouldShowTheForm_forANewStyleSheet() throws Exception {
        Document page = send(server.open(AREA + "SetupAddMeasurementStyleSheet")).assertOk().document();

        assertShowsTheUploadForm(page);
        assertThat(page.select(".action-errors, .actionMessage")).isEmpty();
    }

    @Test
    void shouldStoreTheFileAndSaySo_whenItIsSent() throws Exception {
        Document page = send(server.open(AREA + "AddMeasurementStyleSheet").file("file", "FAKE new.css", "text/css", CONTENT))
                .assertOk().document();

        assertThat(page.select(".actionMessage li").eachText()).containsExactly("Style Sheet FAKE_new.css added successfully!");
        assertThat(page.select(".action-errors")).isEmpty();
        assertShowsTheUploadForm(page);
        verify(PERSISTER).add(eq("FAKE_new.css"), any());
    }

    @Test
    void shouldSayWhyAndShowTheFormAgain_whenTheFileIsEmpty() throws Exception {
        JspRenderServer.RenderedPage answer =
                send(server.open(AREA + "AddMeasurementStyleSheet").file("file", "FAKE empty.css", "text/css", ""));

        assertThat(answer.status()).isEqualTo(400);
        assertThat(answer.document().select(".action-errors li")).hasSize(1);
        assertShowsTheUploadForm(answer.document());
        verify(PERSISTER, never()).add(eq("FAKE_empty.css"), any());
    }
}
