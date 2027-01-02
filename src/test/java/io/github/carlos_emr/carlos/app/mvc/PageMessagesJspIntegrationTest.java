/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.nio.file.Path;
import java.util.List;

import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pages that no other test draws show the messages of their controller, which {@link PageMessages}
 * publishes as {@code actionErrors} and {@code actionMessages}.
 *
 * @since 2026-12-29
 */
@Tag("integration")
@Tag("mvc")
@DisplayName("Messages of a controller on its page")
class PageMessagesJspIntegrationTest {

    private static final String CREATE_LAB = "/WEB-INF/jsp/oscarMDS/CreateLab.jsp";
    private static final String OVERNIGHT_BATCH = "/WEB-INF/jsp/oscarReport/obec.jsp";
    private static final String TEXT = "FAKE <b>message</b>";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void start() throws Exception {
        server = JspRenderServer.builder(directory).jsp(CREATE_LAB, OVERNIGHT_BATCH).grantRole("doctor", "x").start();
    }

    @AfterAll
    static void stop() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @ParameterizedTest
    @CsvSource({
            CREATE_LAB + ", actionErrors, ul.errorMessage",
            CREATE_LAB + ", actionMessages, ul.actionMessage",
            OVERNIGHT_BATCH + ", actionErrors, ul.errorMessage"})
    @DisplayName("should show the text of a message, not its markup")
    void shouldShowMessage_asText(String page, String attribute, String list) throws Exception {
        Document document = draw(page, attribute);

        assertThat(document.select(list + " > li > span").eachText()).containsExactly(TEXT);
        assertThat(document.select(list + " b")).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({CREATE_LAB, OVERNIGHT_BATCH})
    @DisplayName("should show no list without messages")
    void shouldShowNoList_withoutMessages(String page) throws Exception {
        assertThat(draw(page, null).select("ul.errorMessage, ul.actionMessage")).isEmpty();
    }

    @Test
    @DisplayName("should show errors and notices of one request apart")
    void shouldShowErrorsAndNotices_apart() throws Exception {
        Document document = server.render(CREATE_LAB, request -> {
            signIn(request.getSession());
            request.setAttribute("actionErrors", List.of("FAKE error"));
            request.setAttribute("actionMessages", List.of("FAKE notice"));
        }).assertOk().document();

        assertThat(document.select("ul.errorMessage").text()).isEqualTo("FAKE error");
        assertThat(document.select("ul.actionMessage").text()).isEqualTo("FAKE notice");
    }

    private static Document draw(String page, String attribute) throws Exception {
        return server.render(page, request -> {
            signIn(request.getSession());
            if (attribute != null) {
                request.setAttribute(attribute, List.of(TEXT));
            }
        }).assertOk().document();
    }

    private static void signIn(jakarta.servlet.http.HttpSession session) {
        session.setAttribute("userrole", "doctor");
        session.setAttribute("user", "999998");
    }
}
