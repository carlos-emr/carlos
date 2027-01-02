/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.scratch;

import java.nio.file.Path;
import java.sql.Timestamp;
import java.util.List;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.carlos_emr.carlos.commn.dao.ScratchPadDao;
import io.github.carlos_emr.carlos.commn.dao.ScratchPadDao.ScratchPadHistoryPage;
import io.github.carlos_emr.carlos.commn.dao.ScratchPadDao.ScratchPadVersionSummary;
import io.github.carlos_emr.carlos.commn.model.ScratchPad;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;

/** Draws the scratch pad and one of its versions through their controller. */
@Tag("integration")
@DisplayName("Pages of the scratch pad")
class ScratchPadJspIntegrationTest {

    private static final String USER = "999998";
    private static final Timestamp WRITTEN = Timestamp.valueOf("2026-08-01 10:00:00");
    private static final ScratchPadDao SCRATCH_PADS = mock(ScratchPadDao.class);

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/scratch/index.jsp", "/WEB-INF/jsp/scratch/version.jsp")
                .controller(ScratchController.class, 
                        () -> new ScratchController(SCRATCH_PADS, new ScratchPadService(SCRATCH_PADS)))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void forgetNotes() {
        reset(SCRATCH_PADS);
    }

    @Test
    void shouldOfferTheTextAndItsVersions_whenTheUserHasNotes() throws Exception {
        when(SCRATCH_PADS.findByProviderNo(USER)).thenReturn(note());
        when(SCRATCH_PADS.findDateSummaryPageByProviderNo(USER, 0, 50)).thenReturn(new ScratchPadHistoryPage(
                List.of(new ScratchPadVersionSummary(7, WRITTEN), new ScratchPadVersionSummary(3, WRITTEN)), true,
                "2026-08-01"));

        Document page = open("/Scratch");

        Element form = page.getElementById("scratch");
        assertThat(form.attr("action")).matches("/carlos/Scratch(;jsessionid=\\w+)?");
        assertThat(form.getElementById("curr_id").val()).isEqualTo("7");
        assertThat(form.getElementById("thetext").val()).isEqualTo("FAKE <b>note</b>");
        assertThat(form.attr("data-versions-offset")).isEqualTo("2");
        assertThat(form.attr("data-history-day")).isEqualTo("2026-08-01");
        assertThat(page.select("#scratchVersions option").eachAttr("value")).containsExactly("showVersion", "7", "3");
        assertThat(page.select("#scratchVersions option").last().text()).isEqualTo("2026-08-01 10:00:00");
        assertThat(page.getElementById("loadMoreVersions").hasAttr("hidden")).isFalse();
    }

    @Test
    void shouldBeginEmpty_whenTheUserHasNoNotes() throws Exception {
        when(SCRATCH_PADS.findDateSummaryPageByProviderNo(USER, 0, 50)).thenReturn(
                new ScratchPadHistoryPage(List.of(), false, "2026-08-01"));

        Document page = open("/Scratch");

        assertThat(page.getElementById("curr_id").val()).isEqualTo("0");
        assertThat(page.getElementById("thetext").val()).isEmpty();
        assertThat(page.select("#scratchVersions option")).hasSize(1);
        assertThat(page.getElementById("loadMoreVersions").hasAttr("hidden")).isTrue();
    }

    @Test
    void shouldShowTheTextOfAVersion_withItsDate() throws Exception {
        when(SCRATCH_PADS.find(7)).thenReturn(note());

        Document page = open("/ScratchShowVersion?id=7");

        assertThat(page.title()).endsWith("Version from 2026-08-01 10:00:00");
        assertThat(page.getElementById("scratchpad-version").text()).isEqualTo("FAKE <b>note</b>");
        assertThat(page.selectFirst("button[name=deleteVersion]").attr("data-on-click"))
                .isEqualTo("scratch.deleteVersion");
        assertThat(page.selectFirst("button[name=deleteVersion]").attr("data-version-id")).isEqualTo("7");
    }

    private static Document open(String address) throws Exception {
        return server.open(address).render(request -> { }).assertOk().document();
    }

    private static ScratchPad note() {
        ScratchPad note = new ScratchPad();
        note.setId(7);
        note.setProviderNo(USER);
        note.setText("FAKE <b>note</b>");
        note.setDateTime(WRITTEN);
        return note;
    }
}
