/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mds;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Pending Docs loads each queued document as a fragment of {@code showDocument.jsp} whose inline
 * scripts wire up the patient and provider searches, the description suggestions, the PDF preview
 * and the macros. The loader had stopped running those scripts, so a queued document could not be
 * linked to a patient or flagged to a provider from that page (issue #6914, BUG-D20-02).
 *
 * <p>The behaviour is checked in Chromium by
 * {@code scripts/pending-docs-fragment-scripts-browser-checks.js}; this test keeps the two halves
 * of the fix in the build: the loader runs the fragment's scripts, and the page loads the helper
 * scripts those scripts call.</p>
 */
@Tag("unit")
@Tag("document")
@DisplayName("Pending Docs document fragment scripts")
class PendingDocsFragmentScriptsRegressionTest {

    private static final Path PENDING_DOCS =
            Path.of("src/main/webapp/WEB-INF/jsp/oscarMDS/documentsInQueues.jsp");
    private static final Path PENDING_DOCS_JS =
            Path.of("src/main/webapp/js/mds/documentsInQueues.js");
    private static final Path DOCUMENT_FRAGMENT =
            Path.of("src/main/webapp/WEB-INF/jsp/documentManager/showDocument.jsp");

    private static final Path DOCUMENT_VIEWER_JS =
            Path.of("src/main/webapp/js/documentManager/showDocumentViewer.js");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    @Test
    void shouldRunTheLoadedDocumentsScripts_whenShowingAQueuedDocument() throws IOException {
        String script = read(PENDING_DOCS_JS);
        int start = script.indexOf("function showDocLab(");
        int end = script.indexOf("function createNewElement(", start);
        assertThat(start).as("showDocLab()").isNotNegative();
        assertThat(end).as("the end of showDocLab()").isGreaterThan(start);

        assertThat(script.substring(start, end))
                .contains("carlosPage.load(");
    }

    /**
     * The page itself loads every pinned helper script the document fragment calls into.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "setupDocDescriptionTypeahead(|/js/documentDescriptionTypeahead.js",
            "fetchCsrfToken(|/share/javascript/csrfTokenFetch.js",
            "carlosEnsureCsrfParam(|/share/javascript/csrfTokenFetch.js"})
    void shouldLoadTheHelperScript_forEachFunctionTheFragmentCalls(String functionAndScript) throws IOException {
        String function = functionAndScript.substring(0, functionAndScript.indexOf('|'));
        String script = functionAndScript.substring(functionAndScript.indexOf('|') + 1);

        assertThat(read(DOCUMENT_VIEWER_JS)).as("showDocumentViewer.js still calls %s", function).contains(function);
        assertThat(read(PENDING_DOCS))
                .contains("<carlos:script src=\"" + script + "\"");
    }

    /**
     * Every loaded document's fragment shares {@code showDocumentViewer.js}, so the macro handler
     * must take the document to check from the clicked document's form, or a macro runs on one
     * document with another document's patient.
     */
    @Test
    void shouldCheckTheClickedDocument_whenAMacroRunsWithSeveralDocumentsLoaded() throws IOException {
        String viewer = read(DOCUMENT_VIEWER_JS);
        int start = viewer.indexOf("function runDocMacro(");
        int end = viewer.indexOf("window.carlosPage.start(", start);
        assertThat(start).as("runDocMacro()").isNotNegative();
        assertThat(end).as("the end of runDocMacro()").isGreaterThan(start);

        String macroCheck = viewer.substring(start, end);
        assertThat(macroCheck)
                .as("no document id may be written into the function by the server")
                .doesNotContain("docId %>")
                .doesNotContain("docId%>")
                .as("the macro reads the clicked document's id from its form")
                .contains("String(formid).replace(/^acknowledgeForm_/, '')")
                .contains("docId: macroDocId");
        assertThat(read(DOCUMENT_FRAGMENT))
                .as("the macro button names the clicked document's id")
                .contains("data-on-click=\"documentManager.showDocument.macro\"")
                .contains("data-doc-id=\"${carlos:forHtmlAttribute(page.docId())}\"");
    }
}
