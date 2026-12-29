/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.ca.all.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.PageAttributes;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.test.web.FieldNames;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import java.util.List;
import org.jsoup.Connection;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.FormElement;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/**
 * Renders the HL7 Lab Upload page, lab/CA/ALL/testUploader.jsp, and reads the form as a browser submits it.
 *
 * @since 2026-12-25
 */
@Tag("integration")
@Tag("lab")
@Tag("upload")
class InsideLabUploadPageJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/lab/CA/ALL/testUploader.jsp";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory).jsp(PAGE).grantRole("doctor", "x").start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static Document page() throws Exception {
        return server.render(PAGE, request -> {
            PageAttributes.publish(new PageSupport(), request);
            request.getSession().setAttribute("userrole", "doctor");
            request.getSession().setAttribute("user", "999998");
        }).assertOk().document();
    }

    @Test
    void shouldNameTheLabTypeFields_forAScreenReader() throws Exception {
        assertThat(FieldNames.of(page(), "#type, #otherType"))
                .containsExactly("Lab type:", "Please specify the other lab type:");
    }

    @Test
    void shouldSendTheTypedLabType_whenOtherIsChosen() throws Exception {
        Document page = page();
        page.selectFirst("select#type option[value=OTHER]").attr("selected", true);
        page.getElementById("otherType").val("PHS");

        List<Connection.KeyVal> sent = ((FormElement) page.getElementById("uploadForm")).formData();
        assertThat(sent).extracting(Connection.KeyVal::key, Connection.KeyVal::value)
                .contains(tuple("type", "OTHER"), tuple("otherType", "PHS"));
    }
}
