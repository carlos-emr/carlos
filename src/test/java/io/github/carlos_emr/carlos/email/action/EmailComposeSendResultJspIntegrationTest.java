/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.email.action;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.commn.model.EmailLog;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Renders what the compose window shows after a send, taken from {@code emailCompose.jsp} as it
 * stands: the result panel and the script that closes the window.
 */
@Tag("integration")
@Tag("email")
@DisplayName("Email compose send result")
class EmailComposeSendResultJspIntegrationTest {
    private static final Path COMPOSE = Path.of("src/main/webapp/WEB-INF/jsp/email/emailCompose.jsp");
    private static final String PAGE = "/WEB-INF/jsp/test/emailSendResult.jsp";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        String source = Files.readString(COMPOSE);
        String panel = between(source, "<%-- the confirmation tags. --%>", "<script type=\"text/javascript\">");
        String closing = between(source, "// After sending email", "// Convert attachment size into kb/mb");
        server = JspRenderServer.builder(directory)
                .file(PAGE, """
                        <%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
                        <%@ taglib uri="jakarta.tags.core" prefix="c" %>
                        <%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
                        <%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
                        <%@ taglib uri="carlos" prefix="carlos" %>
                        <fmt:setBundle basename="oscarResources"/>
                        <fmt:message key="email.compose.msg.windowClosing" var="emailComposeWindowClosing"/>
                        <div><div>""" + panel + "<script>" + closing + "</script>")
                .jsp(PAGE)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static String between(String source, String start, String end) {
        int from = source.indexOf(start);
        int to = source.indexOf(end, from);
        assertThat(from).as(start).isNotNegative();
        assertThat(to).as(end).isGreaterThan(from);
        return source.substring(from, to);
    }

    private static org.jsoup.nodes.Document result(boolean noteMissing) throws Exception {
        EmailLog log = new EmailLog();
        log.setStatus(EmailLog.EmailStatus.SUCCESS);
        log.setToEmail(new String[]{"recipient@example.invalid"});
        log.setChartNoteMissing(noteMissing);
        return server.render(PAGE, request -> {
            request.setAttribute("isEmailSuccessful", true);
            request.setAttribute("emailLog", log);
        }).assertOk().document();
    }

    @Test
    @DisplayName("should say that the note is missing and keep the window open")
    void shouldWarnAndStayOpen_whenTheNoteIsMissing() throws Exception {
        var page = result(true);

        assertThat(page.select("#successMessage").text()).contains("was successfully sent");
        assertThat(page.select("#chartNoteMissingMessage[role=alert]").text())
                .contains("could not be added to the patient's chart", "Do not send the email again");
        assertThat(page.select("#windowCloseMessage")).isEmpty();
        assertThat(page.select("script").html()).doesNotContain("window.close()");
    }

    @Test
    @DisplayName("should confirm the send and close the window when the note was written")
    void shouldConfirmAndClose_whenTheNoteWasWritten() throws Exception {
        var page = result(false);

        assertThat(page.select("#successMessage").text()).contains("was successfully sent");
        assertThat(page.select("#chartNoteMissingMessage")).isEmpty();
        assertThat(page.select("#windowCloseMessage")).hasSize(1);
        assertThat(page.select("script").html()).contains("window.close()");
    }
}
