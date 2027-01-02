/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.eform;

import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import io.github.carlos_emr.carlos.eform.web.VisualEFormEditorController;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Source regressions for making the Visual eForm Editor the eForm Library's default editor
 * (issue #3166). The behaviour itself is driven in a browser by
 * {@code scripts/eform-visual-editor-default-edit-playwright-checks.js}; these pin the invariants a
 * refactor could silently drop.
 *
 * @since 2026-10-22
 */
@DisplayName("Visual eForm Editor default edit regressions")
@Tag("unit")
@Tag("eform")
class VisualEFormEditorDefaultEditRegressionTest {

    private static final Path EFORM_JSP_DIR = Path.of("src", "main", "webapp", "WEB-INF", "jsp", "eform");
    private static final Path VISUAL_EDITOR_JSP = EFORM_JSP_DIR.resolve("visualEformEditor.jsp");
    private static final Path LIBRARY_JSP = EFORM_JSP_DIR.resolve("efmformmanager.jsp");
    private static final Path FOOTER_JSPF = EFORM_JSP_DIR.resolve("efmFooter.jspf");
    private static final Path LEFT_NAV_JSPF =
            Path.of("src", "main", "webapp", "WEB-INF", "jsp", "administration", "leftNav.jspf");
    private static final Path ADMIN_INDEX_JSP =
            Path.of("src", "main", "webapp", "WEB-INF", "jsp", "administration", "index.jsp");
    private static final Path LEFT_NAV_JS =
            Path.of("src", "main", "webapp", "js", "administration", "leftNav.js");

    private static String read(Path path) throws Exception {
        return Files.readString(path, StandardCharsets.UTF_8).replaceAll("\\s+", " ");
    }

    @Test
    @DisplayName("should stamp the same marker the library routes on, over the finished markup")
    void shouldShareMarker_betweenEditorAndResolver() throws Exception {
        String js = read(Path.of("src", "main", "webapp", "js", "eform", "visualEformEditor.js"));

        assertThat(js)
                .contains("var VISUAL_EDITOR_MARKER_NAME = \"" + EFormEditorResolver.VISUAL_EDITOR_MARKER_NAME + "\";")
                .contains("var VISUAL_EDITOR_MARKER_CONTENT = \""
                        + EFormEditorResolver.VISUAL_EDITOR_MARKER_CONTENT + "\";")
                .contains("+ \"' data-fingerprint='\" + fingerprint + \"'>\";");
        // The fingerprint must cover the markup exactly as stored, so it is stamped after the last rewrite.
        int normalize = js.indexOf("source = source.replace(/>\\s*</g, \">\\n<\");");
        int stamp = js.indexOf("source = stampVisualEditorMarker(source);");
        assertThat(normalize).isPositive();
        assertThat(stamp).isGreaterThan(normalize);
    }

    @Test
    @DisplayName("should attach the editor to a stored form only after it loaded onto the canvas")
    void shouldAttachFormId_onlyAfterSuccessfulLoad() throws Exception {
        String js = read(Path.of("src", "main", "webapp", "js", "eform", "visualEformEditor.js"));
        String loader = js.substring(js.indexOf("function loadEformById(id)"),
                js.indexOf("function showEditingBanner("));

        assertThat(loader).contains("loaded = (loadEformData(formHtml) === true);");
        assertThat(loader.indexOf("if (!loaded) { return; }"))
                .as("the id must only be attached after the load succeeded")
                .isPositive()
                .isLessThan(loader.indexOf("setEformId(data.body.id);"));
        assertThat(js)
                .as("a refused conversion must report false, not undefined")
                .contains("as it lacks any recognisable background images.\"); return false;")
                .contains("as it lacks a recognisable page structure.\"); return false;")
                .as("the in-page Load button goes through the same guarded loader")
                .contains("if (selectedId > 0) { loadEformById(selectedId); }")
                .as("an older load answering late must not replace a newer one")
                .contains("var seq = ++eformLoadSeq;")
                .contains("if (seq !== eformLoadSeq) { return; // superseded by a later load")
                .as("saving while a stored form is still loading would create a copy of it")
                .contains("function saveToOscarEforms(include_fax) { if (eformLoadPending) {");
    }

    @Test
    @DisplayName("should read a widget's input as its first element, which a re-opened form keeps")
    void shouldReadWidgetInputByElement_forReopenedForms() throws Exception {
        // A form re-opened from its saved source has a whitespace text node first in every widget,
        // so childNodes[0].className threw on every double-click (#3166).
        String js = read(Path.of("src", "main", "webapp", "js", "eform", "visualEformEditor.js"));
        assertThat(js).doesNotContain("vthis.childNodes[0]").contains("vthis.firstElementChild");
    }

    @Test
    @DisplayName("should pre-load only the id the gate validated")
    void shouldPreloadValidatedFid_fromGateAttribute() throws Exception {
        String jsp = read(VISUAL_EDITOR_JSP);
        String js = read(Path.of("src", "main", "webapp", "js", "eform", "visualEformEditor.js"));

        assertThat(jsp)
                .contains("data-settings=\"${carlos:forJsonAttribute(page.settings)}\"")
                .doesNotContain("request.getParameter(\"fid\")");
        assertThat(js)
                .contains("INITIAL_EFORM_FID = Number(EDITOR_SETTINGS.initialFid || 0);")
                .contains("if (INITIAL_EFORM_FID > 0) { loadEformById(INITIAL_EFORM_FID); }");
        assertThat(PageRoutes.of("/eform/visualEformEditor").controllerType()).isEqualTo(VisualEFormEditorController.class);
    }

    @Test
    @DisplayName("should keep the HTML source editor reachable from every authorized library row")
    void shouldKeepHtmlEditorLink_onEveryLibraryRow() throws Exception {
        String jsp = read(LIBRARY_JSP);
        String assembler = read(Path.of("src", "main", "java", "io", "github", "carlos_emr", "carlos",
                "eform", "web", "EFormLibraryViewModelAssembler.java"));

        assertThat(assembler)
                .contains("EFormUtil.listEFormsWithEditor(orderBy, EFormUtil.CURRENT)")
                .as("visual editor preloading requires library write and clinical read")
                .contains("boolean canWrite = EFormLibraryAccess.canWrite(securityInfoManager, user);")
                .contains("boolean canRead = securityInfoManager.hasPrivilege(user, \"_eform\", SecurityInfoManager.READ, null);")
                .contains("EFormEditorResolver.EditorKind kind = canWrite && canRead "
                        + "? (EFormEditorResolver.EditorKind) curForm.get(\"editorKind\") "
                        + ": EFormEditorResolver.EditorKind.HTML;");
        // One HTML-editor link in the visual branch (Advanced) and one in the other branch (the pencil).
        assertThat(jsp.split("/eform/efmformmanageredit\\?fid=", -1)).hasSize(3);
        assertThat(jsp.split("/eform/visualEformEditor\\?fid=", -1)).hasSize(3);
    }

    @Test
    @DisplayName("should frame the visual editor inside the Administration panel instead of injecting it")
    void shouldFrameVisualEditor_insideAdministrationPanel() throws Exception {
        String footerJs = read(Path.of("src", "main", "webapp", "js", "eform", "eformAdminFooter.js"));
        assertThat(read(FOOTER_JSPF)).contains("/js/eform/eformAdminFooter.js");
        assertThat(footerJs)
                .contains("event.target.closest('#dynamic-content a.eformVisualEditorLink')")
                .contains("window.carlosOpenInAdminFrame(href, visualLink.getAttribute('title'));");
        assertThat(read(LEFT_NAV_JSPF)).contains("/js/administration/leftNav.js");
        assertThat(read(ADMIN_INDEX_JSP))
                .contains("<carlos:script src=\"/js/administration/leftNav.js\" defer=\"defer\"/>");
        assertThat(read(LEFT_NAV_JS))
                .contains("function carlosOpenInAdminFrame(source, iframeTitle, submitForm) {")
                .contains("carlosOpenInAdminFrame($(this).attr('rel'), iframeTitle, $(this).data('submit-form'));");
    }
}
