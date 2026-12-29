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
    private static final Path DOCUMENT_FRAGMENT =
            Path.of("src/main/webapp/WEB-INF/jsp/documentManager/showDocument.jsp");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    @Test
    void shouldRunTheLoadedDocumentsScripts_whenShowingAQueuedDocument() throws IOException {
        String page = read(PENDING_DOCS);
        int start = page.indexOf("function showDocLab(");
        int end = page.indexOf("function createNewElement(", start);
        assertThat(start).as("showDocLab()").isNotNegative();
        assertThat(end).as("the end of showDocLab()").isGreaterThan(start);

        assertThat(page.substring(start, end))
                .contains("CarlosAjax.updater(")
                .containsPattern("evalScripts:\\s*true");
    }

    /**
     * The loader runs inline scripts only, so the page itself must load every helper script the
     * fragment's inline script calls into.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "setupDocDescriptionTypeahead(|/js/documentDescriptionTypeahead.js",
            "fetchCsrfToken(|/share/javascript/csrfTokenFetch.js",
            "carlosEnsureCsrfParam(|/share/javascript/csrfTokenFetch.js"})
    void shouldLoadTheHelperScript_forEachFunctionTheFragmentCalls(String functionAndScript) throws IOException {
        String function = functionAndScript.substring(0, functionAndScript.indexOf('|'));
        String script = functionAndScript.substring(functionAndScript.indexOf('|') + 1);

        assertThat(read(DOCUMENT_FRAGMENT)).as("showDocument.jsp still calls %s", function).contains(function);
        assertThat(read(PENDING_DOCS))
                .contains("src=\"${pageContext.servletContext.contextPath}" + script + "\"");
    }

    /**
     * Every loaded document's fragment defines {@code runDocMacro} again, so the function left on
     * the page belongs to the document loaded last. It must take the document to check from the
     * clicked document's form, or a macro runs on one document with another document's patient.
     */
    @Test
    void shouldCheckTheClickedDocument_whenAMacroRunsWithSeveralDocumentsLoaded() throws IOException {
        String fragment = read(DOCUMENT_FRAGMENT);
        int start = fragment.indexOf("function runDocMacro(");
        int end = fragment.indexOf("function runDocMacroInternal(", start);
        assertThat(start).as("runDocMacro()").isNotNegative();
        assertThat(end).as("the end of runDocMacro()").isGreaterThan(start);

        String macroCheck = fragment.substring(start, end);
        assertThat(macroCheck)
                .as("no document id may be written into the function by the server")
                .doesNotContain("docId %>")
                .doesNotContain("docId%>")
                .as("the macro reads the clicked document's id from its form")
                .contains("String(formid).replace(/^acknowledgeForm_/, '')")
                .contains("docId: macroDocId");
        assertThat(fragment)
                .as("the macro link names the clicked document's form")
                .containsPattern("runDocMacro\\([^)]*'acknowledgeForm_<carlos:encode value='<%= docId %>'");
    }
}
