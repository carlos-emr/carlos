/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.ConsultationServiceDao;
import io.github.carlos_emr.carlos.commn.dao.DepartmentDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.InstitutionDao;
import io.github.carlos_emr.carlos.commn.dao.InstitutitionDepartmentDao;
import io.github.carlos_emr.carlos.commn.model.Department;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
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

    private static final DepartmentDao DEPARTMENTS = mock(DepartmentDao.class);

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        Department unlinked = new Department();
        unlinked.setName("FAKE Unlisted Clinic");
        when(DEPARTMENTS.find(5)).thenReturn(unlinked);
        server = JspRenderServer.builder(directory)
                .jsp(PAGE)
                .grantRole("admin", "x")
                .bean(InstitutionDao.class, mock(InstitutionDao.class))
                .bean(InstitutitionDepartmentDao.class, mock(InstitutitionDepartmentDao.class))
                .bean(DepartmentDao.class, DEPARTMENTS)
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

    /** The shipped pattern takes letters as well, so asking for a number would name the wrong mistake. */
    @Test
    void shouldAskForLettersAndDigits_whenTheReferralNumberIsRefused() throws Exception {
        assertThat(page(request -> request.setAttribute("refnoinvalid", true)).select(".text-danger").eachText())
                .containsExactly("This referral number is invalid. Use letters and digits only");
    }

    /** Without an option of its own the stored department could be neither seen nor posted. */
    @ParameterizedTest
    @CsvSource({"5,true", "8,false", "0,false"})
    void shouldOfferTheStoredDepartment_whenTheInstitutionNoLongerListsIt(String department, boolean offered)
            throws Exception {
        String script = page(request -> {
            request.setAttribute("specId", "7");
            request.setAttribute("hideFromView", false);
            request.setAttribute("institution", "3");
            request.setAttribute("department", department);
        }).select("form script").html();
        // The encoder writes some plain characters as codes too.
        script = Pattern.compile("\\\\x(\\p{XDigit}{2})").matcher(script)
                .replaceAll(code -> String.valueOf((char) Integer.parseInt(code.group(1), 16)));

        assertThat(script).contains("department.value = '" + department + "'");
        if (offered) {
            assertThat(script).containsSubsequence("if (department.selectedIndex < 0)",
                    "department.add(new Option('FAKE Unlisted Clinic', '5', true, true))");
        } else {
            assertThat(script).doesNotContain("new Option");
        }
    }
}
