/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.ca.all.pageUtil;

import io.github.carlos_emr.carlos.lab.ca.all.pageUtil.InsideLabUploadController.UploadedFile;
import io.github.carlos_emr.carlos.lab.service.LabFileImportService.Outcome;
import io.github.carlos_emr.carlos.test.web.FieldNames;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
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

    private static Document page(UploadedFile... uploaded) throws Exception {
        return server.render(PAGE, request -> {
            request.setAttribute("uploadedFiles", List.of(uploaded));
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

    @Test
    void shouldListEveryUploadedFile_withItsNoteAsPlainText() throws Exception {
        Document page = page(new UploadedFile("fake.hl7", Outcome.COMPLETED, null),
                new UploadedFile("fake.hl7", Outcome.EXISTS, "First uploaded as \"CML\"</script>"));

        assertThat(page.select("#uploadForm script").stream()
                .map(script -> decoded(script.data().replaceAll("\\s+", " ").trim())))
                .containsExactly("addFileNameWithStatus(\"fake.hl7\", \"COMPLETED\", \"\");",
                        "addFileNameWithStatus(\"fake.hl7\", \"EXISTS\", \"First uploaded as \"CML\"</script>\");");
    }

    /** The text of a script as JavaScript reads it. */
    private static String decoded(String script) {
        return Pattern.compile("\\\\x([0-9a-f]{2})").matcher(script)
                .replaceAll(code -> Matcher.quoteReplacement(Character.toString(Integer.parseInt(code.group(1), 16))))
                .replace("\\/", "/");
    }
}
