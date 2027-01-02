/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import io.github.carlos_emr.carlos.billings.ca.on.assembler.GstReportViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.service.GstSettingsService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import java.math.BigDecimal;
import java.nio.file.Path;

import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The GST rate from the posted form to the drawn page. */
@Tag("integration")
@Tag("billing")
class GstControlJspIntegrationTest {
    private static final GstSettingsService RATE = mock(GstSettingsService.class);

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        server = JspRenderServer.builder(directory)
                .bean(SecurityInfoManager.class, security)
                .controller(GstController.class, () -> new GstController(mock(GstReportViewModelAssembler.class), RATE))
                .jsp("/WEB-INF/jsp/admin/gstControl.jsp")
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void storeRate() {
        reset(RATE);
        when(RATE.getCurrentPercent()).thenReturn(new BigDecimal("13"));
    }

    private static Document post(String percent) throws Exception {
        return server.open("/admin/GstControl").post().parameter("gstPercent", percent)
                .render(request -> { }).assertOk().document();
    }

    /** The page shows the rate in force: nobody may take the refused one for it. */
    @ParameterizedTest
    @ValueSource(strings = {"5.5", "101", "-1", "", "<b>"})
    void shouldSayThatNothingWasSaved_whenThePercentIsRefused(String percent) throws Exception {
        Document page = post(percent);

        assertThat(page.select("#gstControlErrors").text())
                .isEqualTo("Enter the GST percent as a whole number, for example 5 or 13. Nothing was saved.");
        assertThat(page.select("#gstPercent").val()).isEqualTo("13");
        verify(RATE, never()).setCurrentPercent(any());
    }

    /** A page that cut or cleaned the text would turn 100.5 into 100 and 5.5 into 55, and the server would save that. */
    @Test
    void shouldSendThePercentAsTyped_withoutALimitOrAScriptThatChangesIt() throws Exception {
        Document page = server.open("/admin/GstControl").render(request -> { }).assertOk().document();

        assertThat(page.select("#gstPercent").hasAttr("maxlength")).isFalse();
        assertThat(page.select("#gstPercent").attr("inputmode")).isEqualTo("numeric");
        assertThat(page.html()).doesNotContain("extractNums", "submitcheck", "replace(/\\D/g");
    }

    @Test
    void shouldShowNoError_afterTheRateIsSaved() throws Exception {
        Document page = post("5");

        verify(RATE).setCurrentPercent(new BigDecimal("5"));
        assertThat(page.select("#gstControlErrors")).isEmpty();
    }
}
