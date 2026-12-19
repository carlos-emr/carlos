/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.hospitalReportManager;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplay2Action;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayViewModel;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayViewModel.AccompanyingObservationRow;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayViewModel.AssignedProviderRow;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayViewModel.BinaryPreviewKind;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayViewModel.CategoryChoiceRow;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayViewModel.CommentRow;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayViewModel.RelatedReportRow;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayViewModel.SubClassRow;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayViewModel.VersionHistoryRow;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import java.util.List;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Clean-room render tests for {@code /WEB-INF/jsp/hospitalReportManager/displayHRMReport.jsp}
 * covering standalone mode, inline multi-card mode, PDF iframe CSP compliance, refusal banner,
 * semantic CARLOS DOM IDs, and preserved Tier A hooks.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@Tag("cleanroom")
@DisplayName("Batch 7 displayHRMReport.jsp clean-room render tests")
class HrmBatch7DisplayAndNavbarCleanRoomUnitTest {

    private static final String DISPLAY_JSP = "/WEB-INF/jsp/hospitalReportManager/displayHRMReport.jsp";

    @Test
    void shouldRenderStandaloneReportWithSemanticIdsPdfIframeAndTierAHooks_whenNotInline(@TempDir Path tempDir)
            throws Exception {
        HrmReportDisplayViewModel vm = sampleViewModel(false, true, BinaryPreviewKind.PDF, 1);

        try (JspRenderServer server = JspRenderServer.builder(tempDir)
                .jsp(DISPLAY_JSP)
                .grantRole("doctor", "x")
                .start()) {
            JspRenderServer.RenderedPage page = server.render(DISPLAY_JSP, req -> {
                req.getSession().setAttribute("userrole", "doctor");
                req.getSession().setAttribute("user", "999998");
                req.setAttribute(HrmReportDisplay2Action.VIEW_MODEL_ATTR, vm);
            }).assertOk();
            Document html = page.document();

            assertThat(html.selectFirst("html").attr("lang")).isNotBlank();
            assertThat(html.select("form[action*='PrintHRMReport'] input[name='CSRF-TOKEN']")).hasSize(1);
            assertThat(html.select("form form")).isEmpty();

            Element root = html.getElementById("hrmdoc_88");
            assertThat(root).isNotNull();
            assertThat(root.attr("data-inbox-inline")).isEqualTo("false");
            assertThat(root.attr("data-inbox-window")).isEqualTo("true");

            assertThat(html.getElementById("carlos-hrm-action-bar")).isNotNull();
            assertThat(html.getElementById("carlos-hrm-header")).isNotNull();
            assertThat(html.getElementById("carlos-hrm-notice").text()).contains("not the most current version");
            assertThat(html.getElementById("carlos-hrm-similar-notice88")).isNotNull();
            assertThat(html.getElementById("carlos-hrm-info-panel")).isNotNull();
            assertThat(html.getElementById("carlos-hrm-subclass-status88")).isNotNull();
            assertThat(html.getElementById("carlos-hrm-category-picker_88").attr("style")).contains("display:none");
            assertThat(html.getElementById("carlos-hrm-metadata-panel")).isNotNull();

            // Category status outside both picker and display wrappers
            Element catStatus = html.getElementById("categorystatus88");
            assertThat(catStatus).isNotNull();
            assertThat(html.getElementById("carlos-hrm-category-picker_88").select("#categorystatus88")).isEmpty();
            assertThat(html.getElementById("showCategory_88").select("#categorystatus88")).isEmpty();

            // Description input has data-max-code-points and no size or maxlength
            Element descField = html.getElementById("descriptionField_88_hrm");
            assertThat(descField).isNotNull();
            assertThat(descField.attr("data-max-code-points")).isEqualTo("255");
            assertThat(descField.attr("data-too-long-message")).isNotBlank();
            assertThat(descField.hasAttr("size")).isFalse();
            assertThat(descField.hasAttr("maxlength")).isFalse();

            // Exact detached-delete onclick on provider remove link
            assertThat(html.select("#assignedProviders88 a[onclick=\"removeProvFromHrm('301', '88'); return false;\"]"))
                    .hasSize(1);

            // PDF renders via same-origin iframe with disposition=inline, zero object/embed
            assertThat(html.select("#hrmReportContent iframe[src*='disposition=inline']")).hasSize(1);
            assertThat(html.select("#hrmReportContent object, #hrmReportContent embed")).isEmpty();

            // Version history table with Unknown date fallback and unavailable alert
            assertThat(html.select("#duplicatesMessage tbody tr td:first-child a")).hasSize(2);
            assertThat(html.getElementById("duplicatesMessage").text()).contains("Unknown date");
            assertThat(html.select("#duplicatesMessage [role=alert]")).isNotEmpty();

            // Singular comment header
            assertThat(html.getElementById("commentBox").text()).contains("Displaying 1 comment");
            assertThat(html.getElementById("commentBox").text()).doesNotContain("Displaying 1 comments");

            // Never defines global popup clobberers
            assertThat(page.body())
                    .doesNotContain("window.popupPatient")
                    .doesNotContain("window.popupPatientTickler")
                    .doesNotContain("window.popupPage");
        }
    }

    @Test
    void shouldOmitHtmlWrapperAndFormAndDisableUnlinkedButtons_whenRenderedInline(@TempDir Path tempDir)
            throws Exception {
        HrmReportDisplayViewModel inlineVm = sampleViewModel(true, false, BinaryPreviewKind.NONE, 2);

        try (JspRenderServer server = JspRenderServer.builder(tempDir)
                .jsp(DISPLAY_JSP)
                .grantRole("doctor", "x")
                .start()) {
            JspRenderServer.RenderedPage page = server.render(DISPLAY_JSP, req -> {
                req.getSession().setAttribute("userrole", "doctor");
                req.getSession().setAttribute("user", "999998");
                req.setAttribute(HrmReportDisplay2Action.VIEW_MODEL_ATTR, inlineVm);
            }).assertOk();
            String rawBody = page.body();

            assertThat(rawBody).doesNotContain("<!DOCTYPE");
            assertThat(rawBody).doesNotContain("<html");
            assertThat(rawBody).doesNotContain("<form");
            assertThat(rawBody).contains("carlosHrmPrintReport('88')");

            Document html = page.document();
            assertThat(html.getElementById("msgBtn_88").hasAttr("disabled")).isTrue();
            assertThat(html.getElementById("mainTickler_88").hasAttr("disabled")).isTrue();
            assertThat(html.getElementById("mainEchart_88").hasAttr("disabled")).isTrue();
            assertThat(html.getElementById("mainMaster_88").hasAttr("disabled")).isTrue();
            assertThat(html.getElementById("mainApptHistory_88").hasAttr("disabled")).isTrue();
            assertThat(html.getElementById("commentBox").text()).contains("Displaying 2 comments");
        }
    }

    @Test
    void shouldRenderInlineRefusalBanner_whenAccessRefused(@TempDir Path tempDir) throws Exception {
        HrmReportDisplayViewModel refused = HrmReportDisplayViewModel.refused(88, true, false);

        try (JspRenderServer server = JspRenderServer.builder(tempDir)
                .jsp(DISPLAY_JSP)
                .grantRole("doctor", "x")
                .start()) {
            Document html = server.render(DISPLAY_JSP, req -> {
                req.getSession().setAttribute("userrole", "doctor");
                req.getSession().setAttribute("user", "999998");
                req.setAttribute(HrmReportDisplay2Action.VIEW_MODEL_ATTR, refused);
            }).assertOk().document();

            assertThat(html.select("div.hrm-report-refused[role=alert]")).hasSize(1);
            assertThat(html.getElementById("hrmReportContent")).isNull();
        }
    }

    private static HrmReportDisplayViewModel sampleViewModel(
            boolean inline, boolean linked, BinaryPreviewKind kind, int commentCount) {
        List<CommentRow> comments = commentCount == 1
                ? List.of(new CommentRow(701, "999998", "FAKE-Doc", "FAKE note", "2026-10-15 10:00"))
                : List.of(
                        new CommentRow(701, "999998", "FAKE-Doc", "FAKE note 1", "2026-10-15 10:00"),
                        new CommentRow(702, "999998", "FAKE-Doc", "FAKE note 2", "2026-10-15 11:00"));
        return new HrmReportDisplayViewModel(
                false, false, inline, !inline, 88,
                "2026-10-14", "2026-10-15 09:00:00", "Medical Records Report", "Discharge Summary", "Signed",
                "FAKE Hospital", "FAC-88", "FAKE Author, MD", "MSG-88",
                "FAKE-Patient, FAKE-One", "1980-01-01", "F", "1234567890", "AB",
                "123 FAKE St", "555-0100",
                linked, linked ? "4242" : "", linked ? "FAKE-Patient, FAKE-One" : "",
                false, true,
                kind, kind == BinaryPreviewKind.PDF ? "pdf" : "", "hash-88",
                "FAKE report text line 1\nFAKE report text line 2",
                "FAKE discharge summary", 255, "Too long",
                2, "Cardiology", "", "999998", "N", "2026-12-19", true,
                List.of(new AssignedProviderRow(301, "999998", "FAKE-Provider", false, "")),
                List.of(new SubClassRow(401, "Cardiology", "CARD", "Cardiology Consult", "2026-10-14", false)),
                List.of(new AccompanyingObservationRow("ECG", "ECG", "Normal sinus rhythm", "2026-10-14")),
                List.of(
                        new RelatedReportRow(88, true, "2026-10-14", "Current"),
                        new RelatedReportRow(87, false, "2026-10-10", "Prior")),
                comments,
                List.of(new CategoryChoiceRow(2, "Cardiology"), new CategoryChoiceRow(3, "Surgery")),
                List.of(
                        new VersionHistoryRow(88, "2026-10-14", "2026-10-15", "v2"),
                        new VersionHistoryRow(87, "", "2026-10-10", "v1")));
    }
}
