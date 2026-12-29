/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.dxresearch.pageUtil;

import io.github.carlos_emr.carlos.commn.dao.DxDao;
import io.github.carlos_emr.carlos.commn.model.DxAssociation;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import java.nio.file.Path;
import java.util.List;

import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/** The page that manages the associations of issues with diagnoses, and the upload of a list of them. */
@Tag("integration")
@Tag("dxresearch")
class DxAssociationsUploadJspIntegrationTest {
    private static final String ADDRESS = "/oscarResearch/oscarDxResearch/dxResearchLoadAssociations";
    private static final DxDao ASSOCIATIONS = mock(DxDao.class);

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        server = JspRenderServer.builder(directory)
                .controller(DxResearchLoadAssociationsController.class, () -> newController(DxResearchLoadAssociationsController.class))
                .grantRole("doctor", "x", security)
                .bean(DxDao.class, ASSOCIATIONS)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void forgetEarlierLists() {
        reset(ASSOCIATIONS);
    }

    private static Document draw(JspRenderServer.Request request) throws Exception {
        return request.render(prepared -> prepared.getSession().setAttribute("user", "999998")).assertOk().document();
    }

    /** The address of the page's upload form, which names the method in the query. */
    private static JspRenderServer.Request upload() {
        return server.open(ADDRESS + "?method=uploadFile").post();
    }

    @Test
    void shouldShowNoAlert_beforeAnythingIsSent() throws Exception {
        Document page = draw(server.open(ADDRESS));

        assertThat(page.select("form[enctype=multipart/form-data] input[type=file][name=file]")).hasSize(1);
        assertThat(page.select(".alert")).isEmpty();
    }

    @Test
    void shouldSayWhyAndStoreNothing_whenTheListIsEmpty() throws Exception {
        Document page = draw(upload().parameter("replace", "true").file("file", "FAKE.csv", "text/csv", ""));

        assertThat(page.select("ul.alert.alert-danger li").eachText()).containsExactly("The file \"FAKE.csv\" is empty.");
        assertThat(page.select("form[enctype=multipart/form-data]")).hasSize(1);
        verifyNoInteractions(ASSOCIATIONS);
    }

    @Test
    void shouldSayWhyAndStoreNothing_whenNoListIsChosen() throws Exception {
        Document page = draw(upload().parameter("replace", "true"));

        assertThat(page.select("ul.alert.alert-danger li").eachText()).containsExactly("File not uploaded.");
        verifyNoInteractions(ASSOCIATIONS);
    }

    @Test
    void shouldAddTheListToTheStoredOne_whenAppendIsChosen() throws Exception {
        Document page = draw(upload().parameter("replace", "false").file("file", "FAKE.csv", "text/csv",
                "Issue Type,Issue,Registry Type,Registry\r\nicd9,2500,icd9,250\r\nonly,three,values\r\n"));

        ArgumentCaptor<DxAssociation> stored = ArgumentCaptor.forClass(DxAssociation.class);
        verify(ASSOCIATIONS).persist(stored.capture());
        verify(ASSOCIATIONS, never()).removeAssociations();
        DxAssociation association = stored.getValue();
        assertThat(List.of(association.getCodeType(), association.getCode(), association.getDxCodeType(), association.getDxCode()))
                .containsExactly("icd9", "2500", "icd9", "250");
        assertThat(page.select(".alert")).isEmpty();
    }
}
