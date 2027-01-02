/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; version 3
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
 */
package io.github.carlos_emr.carlos.lab.ca.all;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Regression coverage for the lab display acknowledgement controls, embedded PDF previews,
 * unreadable report handling, and lab-specific row guards across the Spring MVC assemblers,
 * JSP views, and external page scripts.
 *
 * @since 2026-05-19
 */
@DisplayName("Lab display JSP regression tests")
@Tag("unit")
@Tag("lab")
class LabDisplayJspRegressionTest {

    private static final Path LAB_DISPLAY_JSP = Path.of(
            "src", "main", "webapp", "WEB-INF", "jsp", "lab", "CA", "ALL", "labDisplay.jsp");
    private static final Path LAB_DISPLAY_AJAX_JSP = Path.of(
            "src", "main", "webapp", "WEB-INF", "jsp", "lab", "CA", "ALL", "labDisplayAjax.jsp");
    private static final Path LAB_DISPLAY_JS = Path.of(
            "src", "main", "webapp", "js", "lab", "labDisplay.js");
    private static final Path LAB_DISPLAY_ASSEMBLER = Path.of(
            "src", "main", "java", "io", "github", "carlos_emr", "carlos",
            "lab", "pageUtil", "LabDisplayViewModelAssembler.java");
    private static final Path LAB_DISPLAY_AJAX_ASSEMBLER = Path.of(
            "src", "main", "java", "io", "github", "carlos_emr", "carlos",
            "lab", "pageUtil", "LabDisplayAjaxViewModelAssembler.java");

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "src/main/webapp/WEB-INF/jsp/lab/CA/ALL/labDisplay.jsp",
            "src/main/webapp/WEB-INF/jsp/lab/CA/ALL/labDisplayAjax.jsp",
            "src/main/webapp/WEB-INF/jspf/lab-embedded-pdf-preview.jspf",
            "src/main/webapp/WEB-INF/jsp/admin/labDisplaySettings.jsp"})
    @DisplayName("should set the negotiated locale immediately before every oscarResources bundle")
    void shouldSetNegotiatedLocale_beforeEveryBundle(String file) throws IOException {
        String jsp = Files.readString(Path.of(file), StandardCharsets.UTF_8);
        Matcher bundles = Pattern.compile("<fmt:setBundle basename=\"oscarResources\"/>").matcher(jsp);
        int count = 0;
        while (bundles.find()) {
            count++;
            String before = jsp.substring(0, bundles.start()).stripTrailing();
            if (file.endsWith("lab-embedded-pdf-preview.jspf")) {
                assertThat(before).as("%s: the line before setBundle", file)
                        .endsWith("<fmt:setLocale value=\"${labPdfPreview.locale}\"/>");
            } else if (file.endsWith("labDisplaySettings.jsp")) {
                assertThat(before).as("%s: the line before setBundle", file)
                        .endsWith("<fmt:setLocale value=\"${pageContext.response.locale}\"/>");
            } else {
                assertThat(before).as("%s: the line before setBundle", file)
                        .endsWith("<fmt:setLocale value=\"${page.locale}\"/>");
            }
        }
        assertThat(count).as("%s declares the oscarResources bundle", file).isPositive();
    }

    @Test
    @DisplayName("should explain an unreadable report instead of dereferencing a missing handler")
    void shouldExplainUnreadableReport_beforeUsingTheHandler() throws IOException {
        String display = Files.readString(LAB_DISPLAY_JSP, StandardCharsets.UTF_8);
        assertThat(display).contains("test=\"${page.unreadable}\"")
                .contains("oscarMDS.segmentDisplay.msgUnreadable");
        String displayAssembler = Files.readString(LAB_DISPLAY_ASSEMBLER, StandardCharsets.UTF_8);
        assertThat(displayAssembler).contains("primaryHandler == null || handlers.contains(null)");

        String ajax = Files.readString(LAB_DISPLAY_AJAX_JSP, StandardCharsets.UTF_8);
        assertThat(ajax).contains("oscarMDS.segmentDisplay.msgUnreadable");
        String ajaxAssembler = Files.readString(LAB_DISPLAY_AJAX_ASSEMBLER, StandardCharsets.UTF_8);
        assertThat(ajaxAssembler).contains("handler == null");
    }

    @Test
    @DisplayName("should declare the language its messages render in on every html element of the lab display")
    void shouldDeclareNegotiatedLanguage_onEveryHtmlElement() throws IOException {
        String display = Files.readString(LAB_DISPLAY_JSP, StandardCharsets.UTF_8);
        // The report page and the unreadable-report page; <html:...> tags are not html elements.
        long elements = Pattern.compile("<html(?=[\\s>])").matcher(display).results().count();
        long declared = Pattern.compile(Pattern.quote(
                "<html lang=\"${carlos:forHtmlAttribute(page.languageTag)}\">"))
                .matcher(display).results().count();

        assertThat(elements).isEqualTo(2);
        assertThat(declared).isEqualTo(elements);
    }

    @Test
    @DisplayName("should open both shortcut forms under the CARLOS context path")
    void shouldUseTheApplicationContext_forBothShortcutForms() throws IOException {
        String assembler = Files.readString(LAB_DISPLAY_ASSEMBLER, StandardCharsets.UTF_8);
        assertThat(assembler).contains("contextPath + LocalAddress.of(\"/form/forwardshortcutname\")");
        String display = Files.readString(LAB_DISPLAY_JSP, StandardCharsets.UTF_8);
        assertThat(display).doesNotContain("'/form/forwardshortcutname?");
    }

    @Test
    @DisplayName("should render acknowledgement controls without inline onclick handlers in lab display")
    void shouldRenderAcknowledgementHandler_withHtmlAttributeEncodingInLabDisplay() throws IOException {
        String jsp = Files.readString(LAB_DISPLAY_JSP, StandardCharsets.UTF_8);
        assertThat(jsp).contains("data-on-click=\"lab.acknowledge\"")
                .doesNotContain("onclick=\"<%= SafeEncode.forJavaScriptAttribute(ackLabFunc");
    }

    @Test
    @DisplayName("should render acknowledgement controls without inline onclick handlers in ajax lab display")
    void shouldRenderAcknowledgementHandler_withHtmlAttributeEncodingInAjaxLabDisplay() throws IOException {
        String jsp = Files.readString(LAB_DISPLAY_AJAX_JSP, StandardCharsets.UTF_8);
        assertThat(jsp).contains("data-on-click=\"labAjax.ack\"")
                .doesNotContain("onclick=\"<%= SafeEncode.forJavaScriptAttribute(ackLabFunc");
    }

    @Test
    @DisplayName("should route embedded document observation links to the download address in lab display")
    void shouldRouteEmbeddedDocumentObservationLinks_toDownloadAddressInLabDisplay() throws IOException {
        String assembler = Files.readString(LAB_DISPLAY_ASSEMBLER, StandardCharsets.UTF_8);
        String jsp = Files.readString(LAB_DISPLAY_JSP, StandardCharsets.UTF_8);
        assertThat(assembler).contains("\"/lab/DownloadEmbeddedDocumentFromLab\"")
                .contains("\"/lab/ViewEmbeddedDocumentFromLab\"");
        assertThat(jsp).contains("href=\"${carlos:forHtmlAttribute(row.observationHref)}\"")
                .contains("class=\"lab-embedded-pdf-download\"")
                .contains("<fmt:message key=\"lab.embeddedPdf.download\"/>")
                .doesNotContain("javascript:popupStart('660','900'");
    }

    @Test
    @DisplayName("should route embedded document observation links to the download address in ajax lab display")
    void shouldRouteEmbeddedDocumentObservationLinks_toDownloadAddressInAjaxLabDisplay() throws IOException {
        String assembler = Files.readString(LAB_DISPLAY_AJAX_ASSEMBLER, StandardCharsets.UTF_8);
        String jsp = Files.readString(LAB_DISPLAY_AJAX_JSP, StandardCharsets.UTF_8);
        assertThat(assembler).contains("\"/lab/DownloadEmbeddedDocumentFromLab\"")
                .contains("String observationHref = isPdf ? downloadHref : labValuesUrl;");
        assertThat(jsp).contains("href=\"${carlos:forHtmlAttribute(row.embeddedPdfHref)}\" class=\"lab-embedded-pdf-download\"")
                .contains("<fmt:message key=\"lab.embeddedPdf.download\"/>")
                .doesNotContain("javascript:popupStart('660','900'");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "src/main/webapp/WEB-INF/jsp/lab/CA/ALL/labDisplay.jsp",
            "src/main/webapp/WEB-INF/jsp/lab/CA/ALL/labDisplayAjax.jsp"})
    @DisplayName("should open the test-history popup from a real URL, not a javascript: link")
    void shouldOpenTestHistoryPopup_fromRealUrl(String file) throws IOException {
        String jsp = Files.readString(Path.of(file), StandardCharsets.UTF_8);
        assertThat(jsp).doesNotContain("javascript:popupStart('660','900'");
        String assembler = Files.readString(
                file.endsWith("labDisplayAjax.jsp") ? LAB_DISPLAY_AJAX_ASSEMBLER : LAB_DISPLAY_ASSEMBLER,
                StandardCharsets.UTF_8);
        assertThat(assembler).contains("LocalAddress.of(")
                .contains("/lab/CA/ON/ViewLabValues")
                .contains("\"labType\", \"HL7\"")
                .contains("\"identifier\", ");
    }

    @Test
    @DisplayName("should render the inline embedded PDF preview in lab display")
    void shouldRenderEmbeddedPdfPreview_inLabDisplay() throws IOException {
        String assembler = Files.readString(LAB_DISPLAY_ASSEMBLER, StandardCharsets.UTF_8);
        String jsp = Files.readString(LAB_DISPLAY_JSP, StandardCharsets.UTF_8);
        assertThat(assembler)
                .contains("EmbeddedLabDocumentLoader.Inspection embeddedDocument = handler.isOBXEmbeddedDocument(j, k)")
                .contains("boolean isUndisplayable = embeddedDocument != null && embeddedDocument.isUndisplayable();")
                .contains("\"/lab/ViewEmbeddedDocumentFromLab\"")
                .doesNotContain("&legacy=true");
        assertThat(jsp)
                .contains("<%@ include file=\"/WEB-INF/jspf/lab-embedded-pdf-preview.jspf\" %>")
                .contains("<em class=\"lab-embedded-document-unsupported\"><fmt:message key=\"lab.embeddedPdf.notPdf\"/></em>")
                .doesNotContain("&legacy=true");
    }

    @Test
    @DisplayName("should render the inline embedded PDF preview in ajax lab display")
    void shouldRenderEmbeddedPdfPreview_inAjaxLabDisplay() throws IOException {
        String assembler = Files.readString(LAB_DISPLAY_AJAX_ASSEMBLER, StandardCharsets.UTF_8);
        String jsp = Files.readString(LAB_DISPLAY_AJAX_JSP, StandardCharsets.UTF_8);
        assertThat(assembler)
                .contains("EmbeddedLabDocumentLoader.Inspection embeddedDocument = handler.isOBXEmbeddedDocument(j, k)")
                .contains("boolean isUnsupported = embeddedDocument != null && embeddedDocument.isUndisplayable();")
                .contains("\"/lab/ViewEmbeddedDocumentFromLab\"")
                .doesNotContain("&legacy=true");
        assertThat(jsp)
                .contains("<%@ include file=\"/WEB-INF/jspf/lab-embedded-pdf-preview.jspf\" %>")
                .contains("<fmt:message key=\"lab.embeddedPdf.notPdf\"/>")
                .doesNotContain("&legacy=true");
    }

    @Test
    @DisplayName("should render Epsilon ED rows with the download link, note and preview in lab display")
    void shouldRenderEpsilonEmbeddedDocuments_inLabDisplay() throws IOException {
        String assembler = Files.readString(LAB_DISPLAY_ASSEMBLER, StandardCharsets.UTF_8);
        int start = assembler.indexOf("\"epsilon-unnamed\"");
        assertThat(start).isPositive();
        String section = assembler.substring(Math.max(0, start - 1600), start + 100);
        assertThat(section)
                .contains("preparePreview(")
                .contains("resolveResultKind(isEmbeddedPdf, isUndisplayable)")
                .contains("resolveEmbeddedOrResultText(handler, embeddedDocument, j, k)");
    }

    @Test
    @DisplayName("should render Epsilon ED rows with the download link, note and preview in ajax lab display")
    void shouldRenderEpsilonEmbeddedDocuments_inAjaxLabDisplay() throws IOException {
        String assembler = Files.readString(LAB_DISPLAY_AJAX_ASSEMBLER, StandardCharsets.UTF_8);
        int start = assembler.indexOf("if (\"EPSILON\".equals(msgType))");
        assertThat(start).as("Epsilon row branch").isNotNegative();
        int end = assembler.indexOf("} else if (embeddedDocument == null && \"HHSEMR\".equals(msgType))", start);
        assertThat(end).as("branch after the Epsilon row branch").isGreaterThan(start);
        String branch = assembler.substring(start, end);
        assertThat(branch)
                .contains("if (preview.rendersFrame()) {")
                .contains("previewCount++;")
                .contains("isEdText")
                .contains("handler.getOBXEmbeddedDocumentText(j, k)")
                .contains("downloadHref")
                .contains("isPdf, isUnsupported");
    }

    @Test
    @DisplayName("should match the viewer's acknowledgement by CARLOS provider number in ajax lab display")
    void shouldMatchAcknowledgement_byCarlosProviderNumberInAjaxLabDisplay() throws IOException {
        String assembler = Files.readString(LAB_DISPLAY_AJAX_ASSEMBLER, StandardCharsets.UTF_8);

        assertThat(assembler)
                .contains("if (providerNo != null && providerNo.equals(reportStatus.getOscarProviderNo()))")
                .doesNotContain("reportStatus.getProviderNo().equals(");
    }

    @Test
    @DisplayName("should frame the preview lazily, encoded, and without inline script")
    void shouldFramePreviewLazily_withoutInlineScript() throws IOException {
        String fragment = Files.readString(Path.of("src/main/webapp/WEB-INF/jspf/lab-embedded-pdf-preview.jspf"),
                StandardCharsets.UTF_8);

        assertThat(fragment)
                .contains("src=\"${carlos:forHtmlAttribute(labPdfPreview.viewHref)}\"")
                .contains("loading=\"lazy\"")
                .contains("<details class=\"lab-embedded-pdf\"${labPdfPreview.open ? ' open' : ''}>")
                .contains("${not empty labPdfPreview and labPdfPreview.visible}")
                .contains("${labPdfPreview.tooLarge}")
                .doesNotContain("<script")
                .doesNotMatch("(?s).*<%(?![-@]).*");
    }

    @Test
    @DisplayName("should encode the preview's localised text and count only rendered frames")
    void shouldEncodePreviewMessages_andCountOnlyRenderedFrames() throws IOException {
        String fragment = Files.readString(Path.of("src/main/webapp/WEB-INF/jspf/lab-embedded-pdf-preview.jspf"),
                StandardCharsets.UTF_8);

        assertThat(fragment)
                .contains("title=\"<carlos:encode value=\"${labEmbeddedPdfFrameTitle}\" context=\"htmlAttribute\"/>\"")
                .contains("<carlos:encode value=\"${labEmbeddedPdfTooLarge}\"/>")
                .contains("<carlos:encode value=\"${labEmbeddedPdfPreview}\"/>")
                .contains("<carlos:encode value=\"${labEmbeddedPdfFallback}\"/>");
        assertThat(fmtMessagesWithoutVar(fragment)).isEmpty();

        String displayAssembler = Files.readString(LAB_DISPLAY_ASSEMBLER, StandardCharsets.UTF_8);
        assertThat(displayAssembler).contains("if (preview.rendersFrame()) {");
        String ajaxAssembler = Files.readString(LAB_DISPLAY_AJAX_ASSEMBLER, StandardCharsets.UTF_8);
        assertThat(occurrences(ajaxAssembler, "if (preview.rendersFrame()) {")).isGreaterThanOrEqualTo(2);
        assertThat(occurrences(ajaxAssembler, "previewCount++;")).isGreaterThanOrEqualTo(2);
    }

    @Test
    @DisplayName("should flag every fmt:message without var, whatever its form or attribute order")
    void shouldFlagFmtMessageWithoutVar_inEitherForm() {
        assertThat(fmtMessagesWithoutVar("<fmt:message key=\"a\"/>")).hasSize(1);
        assertThat(fmtMessagesWithoutVar("<fmt:message key=\"a\"><fmt:param value=\"1\"/></fmt:message>")).hasSize(1);
        assertThat(fmtMessagesWithoutVar("<fmt:message\n    key=\"a\" bundle=\"${b}\">x</fmt:message>")).hasSize(1);
        assertThat(fmtMessagesWithoutVar("<fmt:message key=\"a\" var=\"v\"/>")).isEmpty();
        assertThat(fmtMessagesWithoutVar("<fmt:message var=\"v\" key=\"a\"><fmt:param value=\"1\"/></fmt:message>")).isEmpty();
        assertThat(fmtMessagesWithoutVar("</fmt:message><fmt:messageFormat key=\"a\"/>")).isEmpty();
    }

    @Test
    @DisplayName("should send ED rows past the HHSEMR, CML and Spire renderers in lab display")
    void shouldRouteEmbeddedDocumentRows_pastLabSpecificRenderersInLabDisplay() throws IOException {
        String assembler = Files.readString(LAB_DISPLAY_ASSEMBLER, StandardCharsets.UTF_8);

        assertThat(assembler)
                .contains("} else if (embeddedDocument == null && (\"HHSEMR\".equals(msgType) || \"CML\".equals(msgType))) {")
                .contains("} else if (embeddedDocument == null && \"Spire\".equals(msgType)) {");
    }

    @Test
    @DisplayName("should keep lab-specific result cells off ED rows so each gets one result cell")
    void shouldGuardLabSpecificResultCells_againstEmbeddedDocumentRows() throws IOException {
        String assembler = Files.readString(LAB_DISPLAY_ASSEMBLER, StandardCharsets.UTF_8);

        assertThat(assembler)
                .contains("} else if (embeddedDocument == null && handler instanceof CLSHandler cls")
                .contains("embeddedDocument == null")
                .contains("&& handler instanceof MEDITECHHandler && obxName.isEmpty();");
    }

    @Test
    @DisplayName("should send ED rows past the HHSEMR renderer in ajax lab display")
    void shouldRouteEmbeddedDocumentRows_pastLabSpecificRendererInAjaxLabDisplay() throws IOException {
        String assembler = Files.readString(LAB_DISPLAY_AJAX_ASSEMBLER, StandardCharsets.UTF_8);

        assertThat(assembler).contains("} else if (embeddedDocument == null && \"HHSEMR\".equals(msgType)) {");
    }

    @Test
    @DisplayName("should send PDF and binary ED rows past the unstructured-report layout in both lab views")
    void shouldRouteEmbeddedPdfRows_pastUnstructuredLayoutInBothViews() throws IOException {
        for (Path view : List.of(LAB_DISPLAY_ASSEMBLER, LAB_DISPLAY_AJAX_ASSEMBLER)) {
            String src = Files.readString(view, StandardCharsets.UTF_8);

            assertThat(src).as(view.toString())
                    .containsPattern("if \\(isUnstructuredDoc && !(?:isEmbeddedPdf && !isUndisplayable|isPdf && !isUnsupported)\\)")
                    .contains("EmbeddedLabDocumentLoader.Status.TEXT")
                    .contains("handler.getOBXEmbeddedDocumentText(j, k)");
        }
    }

    @Test
    @DisplayName("should show ED text normalised and keep the Excelleris sub-ID label in both lab views")
    void shouldRenderEmbeddedText_withExcellerisSubIdInBothViews() throws IOException {
        for (Path view : List.of(LAB_DISPLAY_ASSEMBLER, LAB_DISPLAY_AJAX_ASSEMBLER)) {
            String src = Files.readString(view, StandardCharsets.UTF_8);

            assertThat(src).as(view.toString())
                    .contains("getOBXSubIdWithEmbeddedDocumentText(j, k)")
                    .contains("handler.getOBXEmbeddedDocumentText(j, k)")
                    .doesNotContain("handler.getOBXEmbeddedDocumentData(j, k)");
        }
    }

    @Test
    @DisplayName("should close inboxhub iframe after successful lab macro")
    void shouldCloseInboxhubIframe_afterSuccessfulLabMacro() throws IOException {
        String script = Files.readString(LAB_DISPLAY_JS, StandardCharsets.UTF_8);

        assertThat(script)
                .contains(".then((response) => response.json())")
                .contains("if (json && json.success)")
                .contains("closeLabAfterMacro(formid, json.acknowledged);")
                .contains("if (window.frameElement)")
                .contains("window.frameElement.closest('.document-card.card')")
                .contains("new BroadcastChannel('inboxhub-refresh')");
    }

    private static final Pattern FMT_MESSAGE_START_TAG = Pattern.compile("<fmt:message(?=[\\s/>])[^>]*>");
    private static final Pattern VAR_ATTRIBUTE = Pattern.compile("\\svar\\s*=");

    /** Every {@code <fmt:message>} start or self-closing tag that has no {@code var} attribute. */
    private static List<String> fmtMessagesWithoutVar(String jsp) {
        Matcher matcher = FMT_MESSAGE_START_TAG.matcher(jsp);
        List<String> tags = new ArrayList<>();
        while (matcher.find()) {
            if (!VAR_ATTRIBUTE.matcher(matcher.group()).find()) {
                tags.add(matcher.group());
            }
        }
        return tags;
    }

    private static int occurrences(String text, String needle) {
        int count = 0;
        for (int at = text.indexOf(needle); at >= 0; at = text.indexOf(needle, at + needle.length())) {
            count++;
        }
        return count;
    }
}
