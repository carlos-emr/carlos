/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Renders the block of {@code ConsultationFormRequest.jsp} that posts the referring practitioner
 * when the form does not offer the practitioner list. The page itself is too large to render here,
 * so the block is cut out of the real file and given the page variables it reads.
 */
@Tag("integration")
@Tag("consultation")
class ConsultationReferringPractitionerJspIntegrationTest {
    private static final Path FORM = Path.of(
            "src/main/webapp/WEB-INF/jsp/encounter/oscarConsultationRequest/ConsultationFormRequest.jsp");
    private static final String PAGE = "/WEB-INF/jsp/encounter/oscarConsultationRequest/referringPractitionerBlock.jsp";
    private static final String LIST_SWITCH = "consultation_dynamic_labelling_enabled";
    private static final String EDITOR = "999998";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        String form = Files.readString(FORM);
        int field = form.indexOf("<input type=\"hidden\" name=\"providerNo\"");
        assertThat(field).as("hidden practitioner field").isPositive();
        String block = form.substring(form.lastIndexOf("<% if", field), form.indexOf("<input type=\"hidden\" name=\"demographicNo\"", field));
        server = JspRenderServer.builder(directory)
                .file(PAGE, """
                        <%@ page contentType="text/html; charset=UTF-8" import="io.github.carlos_emr.CarlosProperties" %>
                        <%
                            String providerNo = (String) session.getAttribute("user");
                            String requestId = request.getParameter("requestId");
                            boolean canFaxConsult = Boolean.parseBoolean(request.getParameter("canFax"));
                        %>
                        <form>
                        """ + block + "</form>")
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @ParameterizedTest(name = "saved request {0}, may fax {1}, list switched on {2}: posts {3}")
    @CsvSource({
            "9, false, true,",
            "9, true, false,",
            "9, false, false,",
            "9, true, true,",
            ", false, true, 999998",
            ", true, false, 999998",
            ", true, true,"})
    void shouldPostTheSignedInUser_onlyForANewRequestWithoutTheList(String requestId, boolean canFax, boolean listOn,
            String posted) throws Exception {
        CarlosProperties properties = CarlosProperties.getInstance();
        String before = (String) properties.setProperty(LIST_SWITCH, Boolean.toString(listOn));
        try {
            JspRenderServer.Request request = server.request(PAGE).parameter("canFax", Boolean.toString(canFax));
            if (requestId != null) {
                request.parameter("requestId", requestId);
            }
            List<String> values = request.render(setup -> setup.getSession().setAttribute("user", EDITOR))
                    .assertOk().document().select("input[name=providerNo]").eachAttr("value");

            assertThat(values).isEqualTo(posted == null ? List.of() : List.of(posted));
        } finally {
            if (before == null) {
                properties.remove(LIST_SWITCH);
            } else {
                properties.setProperty(LIST_SWITCH, before);
            }
        }
    }
}
