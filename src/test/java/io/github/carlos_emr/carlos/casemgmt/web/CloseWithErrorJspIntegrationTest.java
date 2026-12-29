/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Renders the page that replaces the chart when a note was not stored, with the text to copy.
 *
 * @since 2026-12-25
 */
@Tag("integration")
@Tag("casemgmt")
class CloseWithErrorJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/casemgmt/closeWithError.jsp";
    private static final String TYPED = "FAKE typed text\n</textarea><b id=injected>FAKE</b> & co";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory).jsp(PAGE).start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) server.close();
    }

    /** Whether the first click stored the note is not known or it did, so the page must not say "not saved". */
    @ParameterizedTest
    @CsvSource({"inProgress,still being saved from an earlier click", "unconfirmed,This form was already submitted"})
    void shouldNotClaimThatTheNoteIsUnsaved_whenAnEarlierClickMayHaveSavedIt(String reason, String sentence) throws Exception {
        Document html = render("global.formSubmission." + reason);

        assertThat(html.select("h3").text()).contains(sentence, "Nothing more was saved");
        assertTextToCopy(html, "Encounter Note");
        assertThat(html.body().text()).doesNotContainIgnoringCase("lock").doesNotContain("has not been saved");
    }

    @Test
    void shouldAskToReopenTheChart_whenTheNoteLockIsLost() throws Exception {
        Document html = render(null);

        assertThat(html.select("h3").text()).startsWith("Your note lock has been lost");
        assertTextToCopy(html, "this note has not been saved yet!");
    }

    private static void assertTextToCopy(Document html, String label) {
        Element text = html.getElementById("unsaved-note-text");
        assertThat(text.val()).isEqualTo(TYPED);
        assertThat(text.hasAttr("readonly")).isTrue();
        assertThat(html.select("label[for=unsaved-note-text]").text()).isEqualTo(label);
        assertThat(html.getElementById("injected")).isNull();
    }

    private static Document render(String messageKey) throws Exception {
        return server.request(PAGE).render(request -> {
            request.setAttribute("noteRevisionConflict", true);
            request.setAttribute("unsavedNoteText", TYPED);
            if (messageKey != null) request.setAttribute("formSubmissionMessageKey", messageKey);
        }).assertOk().document();
    }
}
