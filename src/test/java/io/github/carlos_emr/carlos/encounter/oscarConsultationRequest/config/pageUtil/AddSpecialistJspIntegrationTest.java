/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import io.github.carlos_emr.carlos.commn.dao.ConsultationServiceDao;
import io.github.carlos_emr.carlos.commn.dao.DepartmentDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.InstitutionDao;
import io.github.carlos_emr.carlos.commn.dao.InstitutitionDepartmentDao;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.file.Path;
import java.util.List;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Renders the page that adds and edits a consultation specialist. */
@Tag("integration")
@Tag("consultation")
class AddSpecialistJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/AddSpecialist.jsp";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory)
                .jsp(PAGE)
                .grantRole("admin", "x")
                .bean(InstitutionDao.class, mock(InstitutionDao.class))
                .bean(InstitutitionDepartmentDao.class, mock(InstitutitionDepartmentDao.class))
                .bean(DepartmentDao.class, mock(DepartmentDao.class))
                .bean(EFormDao.class, mock(EFormDao.class))
                .bean(ConsultationServiceDao.class, mock(ConsultationServiceDao.class))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static Document page(JspRenderServer.RequestSetup attributes) throws Exception {
        return server.render(PAGE, request -> {
            signIn(request);
            attributes.prepare(request);
        }).assertOk().document();
    }

    private static void signIn(HttpServletRequest request) {
        request.getSession().setAttribute("userrole", "admin");
        request.getSession().setAttribute("user", "999998");
    }

    /** The widths are those of the professionalSpecialists columns. */
    @ParameterizedTest
    @CsvSource({"referralNo,6", "firstName,32", "lastName,32", "proLetters,20", "address,255", "website,128", "email,128"})
    void shouldLimitTyping_toTheWidthOfTheColumn(String field, String width) throws Exception {
        assertThat(page(request -> { }).getElementById(field).attr("maxlength")).isEqualTo(width);
    }

    @Test
    void shouldShowTheReasonAndKeepTheEntries_whenTheActionRefusesALongValue() throws Exception {
        Document html = page(request -> {
            // What the action leaves: these set by it, the rest read from its getters by the Struts request.
            request.setAttribute("fName", "FAKE-First");
            request.setAttribute("lName", "FAKE-Last");
            request.setAttribute("actionErrors", List.of("FAKE reason <b>"));
            request.setAttribute("specId", "");
            request.setAttribute("referralNo", "1234567");
            request.setAttribute("hideFromView", false);
        });

        assertThat(html.select(".action-errors li").eachText()).containsExactly("FAKE reason <b>");
        assertThat(html.getElementById("firstName").val()).isEqualTo("FAKE-First");
        assertThat(html.getElementById("lastName").val()).isEqualTo("FAKE-Last");
        assertThat(html.getElementById("referralNo").val()).isEqualTo("1234567");
    }
}
