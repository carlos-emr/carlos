/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.commn.model.FaxJob;
import io.github.carlos_emr.carlos.fax.core.FaxRecipient;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Renders the fax label of the consultation form, taken from {@code ConsultationFormRequest.jsp} as
 * it stands. That page needs the whole application, so only this one table cell is rendered.
 */
@Tag("integration")
@Tag("consultation")
class ConsultationSpecialistFaxStatusJspIntegrationTest {
    private static final Path FORM = Path.of(
            "src/main/webapp/WEB-INF/jsp/encounter/oscarConsultationRequest/ConsultationFormRequest.jsp");
    private static final String PAGE = "/WEB-INF/jsp/test/specialistFaxStatus.jsp";
    private static final Pattern FAX_LABEL = Pattern.compile(
            "<td class=\"consult-form-label\">\\s*<fmt:message key=\"encounter\\.oscarConsultationRequest"
                    + "\\.ConsultationFormRequest\\.formFax\"/>\\s*<c:if.*?</td>", Pattern.DOTALL);

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        Matcher cell = FAX_LABEL.matcher(Files.readString(FORM));
        assertThat(cell.find()).as("the specialist's fax label on the consultation form").isTrue();
        server = JspRenderServer.builder(directory)
                .file(PAGE, """
                        <%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
                        <%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
                        <%@ taglib uri="jakarta.tags.core" prefix="c" %>
                        <%@ taglib uri="carlos" prefix="carlos" %>
                        <fmt:setBundle basename="oscarResources"/>
                        <table><tr>""" + cell.group() + "</tr></table>")
                .jsp(PAGE)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static String label(FaxRecipient specialistFax) throws Exception {
        return server.render(PAGE, request -> request.setAttribute("consultUtil",
                        specialistFax == null ? Map.of() : Map.of("specialistFaxLog", specialistFax)))
                .assertOk().document().selectFirst("td").text();
    }

    @Test
    void shouldShowTheDateBesideTheStatus_forTheSpecialistsFax() throws Exception {
        FaxRecipient fax = new FaxRecipient();
        fax.setStatus(FaxJob.STATUS.ERROR);
        fax.setSent(Timestamp.valueOf("2026-12-23 14:05:59"));

        assertThat(label(fax)).endsWith("Status: ERROR 2026-12-23 14:05");
    }

    @Test
    void shouldShowTheStatusAlone_whenTheFaxHasNoDate() throws Exception {
        FaxRecipient fax = new FaxRecipient();
        fax.setStatus(FaxJob.STATUS.COMPLETE);

        assertThat(label(fax)).endsWith("Status: COMPLETE");
    }

    @Test
    void shouldShowNoStatus_whenTheReferralWasNeverFaxedToTheSpecialist() throws Exception {
        assertThat(label(null)).doesNotContain("Status");
    }
}
