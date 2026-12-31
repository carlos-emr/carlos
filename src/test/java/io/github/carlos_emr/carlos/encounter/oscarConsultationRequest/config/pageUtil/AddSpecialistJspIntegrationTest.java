/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.ConsultationServiceDao;
import io.github.carlos_emr.carlos.commn.dao.DepartmentDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.InstitutionDao;
import io.github.carlos_emr.carlos.commn.dao.InstitutitionDepartmentDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.Department;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.consultation.ReferralSpecialistService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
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
import org.springframework.test.util.ReflectionTestUtils;

/** Renders the page that adds and edits a consultation specialist. */
@Tag("integration")
@Tag("consultation")
class AddSpecialistJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/AddSpecialist.jsp";

    private static final DepartmentDao DEPARTMENTS = mock(DepartmentDao.class);
    private static final ProfessionalSpecialistDao SPECIALISTS = mock(ProfessionalSpecialistDao.class);

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        Department unlinked = new Department();
        unlinked.setName("FAKE Unlisted Clinic");
        when(DEPARTMENTS.find(5)).thenReturn(unlinked);
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        server = JspRenderServer.builder(directory)
                .jsp(PAGE)
                .controller(ConsultationSpecialistController.class,
                        () -> new ConsultationSpecialistController(SPECIALISTS, mock(ReferralSpecialistService.class)))
                .grantRole("admin", "x", security)
                .bean(ProfessionalSpecialistDao.class, SPECIALISTS)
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
        LoggedInInfo login = new LoggedInInfo();
        login.setLoggedInProvider(new Provider("999998"));
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
    }

    /** The FAKE specialist 7, who has institution 3 and this department. */
    private static ProfessionalSpecialist stored(int department) {
        ProfessionalSpecialist specialist = new ProfessionalSpecialist();
        ReflectionTestUtils.setField(specialist, "id", 7);
        specialist.setLastName("FAKE-Stored");
        specialist.setInstitutionId(3);
        specialist.setDepartmentId(department);
        return specialist;
    }

    /** The widths are those of the professionalSpecialists columns. */
    @ParameterizedTest
    @CsvSource({"referralNo,6", "firstName,32", "lastName,32", "proLetters,20", "address,255", "website,128", "email,128"})
    void shouldLimitTyping_toTheWidthOfTheColumn(String field, String width) throws Exception {
        assertThat(page(request -> { }).getElementById(field).attr("maxlength")).isEqualTo(width);
    }

    @Test
    void shouldShowTheReason_whenTheFormIsRefused() throws Exception {
        Document html = page(request -> request.setAttribute("actionErrors", List.of("FAKE reason <b>")));

        assertThat(html.select(".action-errors li").eachText()).containsExactly("FAKE reason <b>");
    }

    /** The shipped pattern takes letters as well, so asking for a number would name the wrong mistake. */
    @Test
    void shouldAskForLettersAndDigits_whenTheReferralNumberIsRefused() throws Exception {
        assertThat(page(request -> request.setAttribute("referralNoInvalid", true)).select(".text-danger").eachText())
                .containsExactly("This referral number is invalid. Use letters and digits only");
    }

    @Test
    void shouldKeepEveryEntry_whenTheReferralNumberBelongsToSomebodyElse() throws Exception {
        when(SPECIALISTS.getByReferralNo("90001")).thenReturn(stored(5));

        Document page = server.open("/encounter/AddSpecialist").post()
                .parameter("salutation", "Dr.")
                .parameter("firstName", "FAKE \"First\"").parameter("lastName", "FAKE Last")
                .parameter("proLetters", "FAKE MD").parameter("address", "1 FAKE <Road>")
                .parameter("annotation", "FAKE note").parameter("phone", "604-555-0100").parameter("fax", "604-555-0101")
                .parameter("website", "fake.example").parameter("email", "fake@example.com")
                .parameter("privatePhoneNumber", "604-555-0102").parameter("cellPhoneNumber", "604-555-0103")
                .parameter("pagerNumber", "604-555-0104").parameter("hideFromView", "true").parameter("eformId", "0")
                .parameter("referralNo", "90001").parameter("institution", "3").parameter("department", "5")
                .render(AddSpecialistJspIntegrationTest::signIn).assertOk().document();

        assertThat(page.select(".text-danger").eachText()).hasSize(1);
        assertThat(page.select("input[name=firstName], input[name=lastName], input[name=proLetters]").eachAttr("value"))
                .containsExactly("FAKE \"First\"", "FAKE Last", "FAKE MD");
        assertThat(page.select("textarea").eachText()).containsExactly("1 FAKE <Road>", "FAKE note");
        assertThat(page.select("#phone, #fax, #website, #email, #referralNo").eachAttr("value")).containsExactly(
                "604-555-0100", "604-555-0101", "fake.example", "fake@example.com", "90001");
        assertThat(page.select("#privatePhoneNumber, #cellPhoneNumber, #pagerNumber").eachAttr("value"))
                .containsExactlyInAnyOrder("604-555-0102", "604-555-0103", "604-555-0104");
        assertThat(page.select("#hideFromView option[selected]").eachAttr("value")).containsExactly("true");
        assertThat(page.select("form script").html()).contains("department.value = '5'");
        assertThat(page.select("#salutation option[selected]").eachAttr("value")).containsExactly("Dr.");
        assertThat(page.select("form[method=post]").attr("action")).endsWith("/encounter/AddSpecialist");
        assertThat(page.select(".alert-success")).isEmpty();
    }

    @Test
    void shouldPostToTheUpdate_whenASpecialistIsOpened() throws Exception {
        when(SPECIALISTS.find(7)).thenReturn(stored(5));

        Document page = server.open("/encounter/EditSpecialists").parameter("specId", "7")
                .render(AddSpecialistJspIntegrationTest::signIn).assertOk().document();

        assertThat(page.select("form[method=post]").attr("action")).endsWith("/encounter/UpdateSpecialist");
        assertThat(page.getElementById("specId").val()).isEqualTo("7");
        assertThat(page.getElementById("lastName").val()).isEqualTo("FAKE-Stored");
        assertThat(page.title()).isEqualTo("Update Specialist");
        assertThat(page.select("input[type=submit]").val()).isEqualTo("Update Specialist");
    }

    /** Without an option of its own the stored department could be neither seen nor posted. */
    @ParameterizedTest
    @CsvSource({"5,true", "8,false", "0,false"})
    void shouldOfferTheStoredDepartment_whenTheInstitutionNoLongerListsIt(int department, boolean offered)
            throws Exception {
        when(SPECIALISTS.find(7)).thenReturn(stored(department));

        String script = server.open("/encounter/EditSpecialists").parameter("specId", "7")
                .render(AddSpecialistJspIntegrationTest::signIn).assertOk().document().select("form script").html();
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
