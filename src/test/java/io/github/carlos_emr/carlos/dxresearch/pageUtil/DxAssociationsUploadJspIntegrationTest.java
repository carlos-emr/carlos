/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.dxresearch.pageUtil;

import io.github.carlos_emr.carlos.commn.dao.DxDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/** The upload of a list of associations; {@link DxAssociationControlsJspIntegrationTest} covers what the page offers. */
@Tag("integration")
@Tag("dxresearch")
class DxAssociationsUploadJspIntegrationTest {
    private static final String UPLOAD = "/oscarResearch/oscarDxResearch/dxResearchUploadAssociations";
    private static final String TITLES = "Issue Type,Issue,Registry Type,Registry\r\n";
    private static final String INCOMPLETE = "Choose a file, and whether it replaces the stored associations or is added to them.";
    private static final DxDao ASSOCIATIONS = mock(DxDao.class);

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/oscarResearch/oscarDxResearch/dxResearchSelectAssociations.jsp")
                .controller(DxAssociationsController.class, () -> newController(DxAssociationsController.class))
                .grantRole("doctor", "x", security)
                .bean(DxDao.class, ASSOCIATIONS)
                .bean(OscarLogDao.class, mock(OscarLogDao.class))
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

    private static JspRenderServer.Request upload(String csv) {
        return server.open(UPLOAD).post().file("file", "FAKE.csv", "text/csv", csv);
    }

    private static void assertNothingChanged(Document page, String reason) {
        assertThat(page.select("ul.alert.alert-danger li").eachText()).containsExactly(reason);
        assertThat(page.select("form[action$=" + UPLOAD + "] input[type=file][name=file]")).hasSize(1);
        assertThat(page.select("#replaceRadio, #clear_list, #automatch")).hasSize(3);
        verifyNoInteractions(ASSOCIATIONS);
    }

    @Test
    void shouldShowNoAlert_beforeAnythingIsSent() throws Exception {
        Document page = draw(server.open("/oscarResearch/oscarDxResearch/dxResearchLoadAssociations"));

        assertThat(page.select("form[enctype=multipart/form-data] input[type=file][name=file]")).hasSize(1);
        assertThat(page.select(".alert")).isEmpty();
    }

    @Test
    void shouldKeepTheStoredList_whenNeitherReplaceNorAppendIsChosen() throws Exception {
        assertNothingChanged(draw(upload(TITLES + "icd9,2500,icd9,250\r\n")), INCOMPLETE);
    }

    @Test
    void shouldKeepTheStoredList_whenNoFileIsChosen() throws Exception {
        assertNothingChanged(draw(server.open(UPLOAD).post().parameter("replace", "true")), INCOMPLETE);
    }

    @Test
    void shouldKeepTheStoredList_whenTheFileIsEmpty() throws Exception {
        assertNothingChanged(draw(upload("").parameter("replace", "true")), "The file \"FAKE.csv\" is empty.");
    }

    @ParameterizedTest
    @ValueSource(strings = {TITLES, TITLES + "icd9;2500;icd9;250\r\n"})
    void shouldKeepTheStoredList_whenTheFileHoldsNoAssociation(String csv) throws Exception {
        assertNothingChanged(draw(upload(csv).parameter("replace", "true")),
                "The file holds no associations: each needs a line with four values. Nothing was changed.");
    }

    @Test
    void shouldAddTheListToTheStoredOne_whenAppendIsChosen() throws Exception {
        Document page = draw(upload(TITLES + "icd9,2500,icd9,250\r\nonly,three,values\r\n").parameter("replace", "false"));

        ArgumentCaptor<DxAssociation> stored = ArgumentCaptor.forClass(DxAssociation.class);
        verify(ASSOCIATIONS).persist(stored.capture());
        verify(ASSOCIATIONS, never()).removeAssociations();
        DxAssociation association = stored.getValue();
        assertThat(List.of(association.getCodeType(), association.getCode(), association.getDxCodeType(), association.getDxCode()))
                .containsExactly("icd9", "2500", "icd9", "250");
        assertThat(page.select(".alert")).isEmpty();
    }

    @Test
    void shouldRemoveTheStoredListFirst_whenReplaceIsChosen() throws Exception {
        draw(upload(TITLES + "icd9,2500,icd9,250\r\n").parameter("replace", "true"));

        InOrder order = inOrder(ASSOCIATIONS);
        order.verify(ASSOCIATIONS).removeAssociations();
        order.verify(ASSOCIATIONS).persist(any());
    }
}
