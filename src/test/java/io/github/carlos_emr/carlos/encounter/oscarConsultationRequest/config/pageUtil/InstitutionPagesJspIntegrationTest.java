/*
 * Copyright (c) 2026 CARLOS Contributors
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.util.List;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.commn.dao.ConsultationServiceDao;
import io.github.carlos_emr.carlos.commn.dao.DepartmentDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.InstitutionDao;
import io.github.carlos_emr.carlos.commn.dao.InstitutitionDepartmentDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceSpecialistsDao;
import io.github.carlos_emr.carlos.commn.model.Department;
import io.github.carlos_emr.carlos.commn.model.Institution;
import io.github.carlos_emr.carlos.commn.model.InstitutionDepartment;
import io.github.carlos_emr.carlos.commn.model.InstitutionDepartmentPK;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.demographic.NamedPatientAccess;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** The pages for the FAKE institution 12 and its FAKE department 4, which is linked to it, and 5, which is not. */
@Tag("integration")
@Tag("web")
class InstitutionPagesJspIntegrationTest {

    private static final String CONFIG = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/";
    private static final String VIEWS = "/encounter/oscarConsultationRequest/config/";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        Institution institution = new Institution();
        institution.setId(12);
        institution.setName("FAKE \"Institution\"");
        institution.setAnnotation("FAKE <note>");
        InstitutionDao institutions = mock(InstitutionDao.class);
        when(institutions.find(12)).thenReturn(institution);
        when(institutions.findAll()).thenReturn(List.of(institution));
        DepartmentDao departments = mock(DepartmentDao.class);
        List<Department> all = List.of(department(4), department(5));
        when(departments.find(4)).thenReturn(all.get(0));
        when(departments.findAll()).thenReturn(all);
        InstitutitionDepartmentDao links = mock(InstitutitionDepartmentDao.class);
        when(links.find(new InstitutionDepartmentPK(12, 4))).thenReturn(new InstitutionDepartment());
        ConsultationServiceDao services = mock(ConsultationServiceDao.class);
        ServiceSpecialistsDao serviceSpecialists = mock(ServiceSpecialistsDao.class);
        ProfessionalSpecialistDao specialists = mock(ProfessionalSpecialistDao.class);
        CarlosConsultationConfigViewModelAssembler assembler = new CarlosConsultationConfigViewModelAssembler(
                institutions, departments, links, services, specialists, serviceSpecialists,
                mock(EFormDao.class), mock(PropertyDao.class));
        server = JspRenderServer.builder(directory)
                .jsp(CONFIG + "AddInstitution.jsp", CONFIG + "EditInstitutions.jsp", CONFIG + "AddDepartment.jsp",
                        CONFIG + "EditDepartments.jsp", CONFIG + "DisplayInstitution.jsp")
                .controller(ConsultationDirectoryController.class,
                        () -> new ConsultationDirectoryController(new NamedPatientAccess(rights), assembler))
                .controller(ConsultationInstitutionController.class, () -> new ConsultationInstitutionController(
                        institutions, departments,
                        new ConsultationDirectoryPersister(services, serviceSpecialists, specialists,
                                mock(io.github.carlos_emr.carlos.consultation.ReferralSpecialistService.class),
                                institutions, departments,
                                mock(io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao.class),
                                mock(org.springframework.transaction.PlatformTransactionManager.class)),
                        mock(InstitutionDepartmentPersister.class), assembler))
                .grantRole("admin", "x", rights)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static Department department(int id) {
        Department department = new Department();
        department.setId(id);
        department.setName("FAKE Department " + id);
        department.setAnnotation("FAKE <note>");
        return department;
    }

    private static Document render(JspRenderServer.Request request) throws Exception {
        return request.render(setup -> {
            LoggedInInfo login = new LoggedInInfo();
            login.setLoggedInProvider(new Provider("999998"));
            LoggedInInfo.setLoggedInInfoIntoSession(setup.getSession(), login);
            setup.getSession().setAttribute("userrole", "admin");
            setup.getSession().setAttribute("user", "999998");
        }).assertOk().document();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Institution", "Department"})
    void shouldPostToTheAdd_whenTheFormIsOpenedForANewEntry(String entry) throws Exception {
        Document page = render(server.open(VIEWS + "ViewAdd" + entry));

        assertThat(page.title()).isEqualTo("Add " + entry);
        assertThat(page.select("form[method=post]").attr("action")).endsWith("/encounter/Add" + entry);
        assertThat(page.select("form [name=id], form [name=whichType]")).isEmpty();
        assertThat(page.select("form input[type=submit]").val()).isEqualTo("Add " + entry);
        assertThat(page.select("form [name=name]").val()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"Institution,12,FAKE \"Institution\"", "Department,4,FAKE Department 4"})
    void shouldPostToTheUpdateWithTheStoredValues_whenAnEntryIsOpened(String entry, String id, String name) throws Exception {
        Document page = render(server.open("/encounter/Edit" + entry + "s").parameter("id", id));

        assertThat(page.title()).isEqualTo("Update " + entry);
        assertThat(page.select("form[method=post]").attr("action")).endsWith("/encounter/Update" + entry);
        assertThat(page.select("form [name=id]").val()).isEqualTo(id);
        assertThat(page.select("form [name=name]").val()).isEqualTo(name);
        assertThat(page.select("form [name=annotation]").val()).isEqualTo("FAKE <note>");
        assertThat(page.select("form input[type=submit]").val()).isEqualTo("Update " + entry);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Institution", "Department"})
    void shouldKeepTheNoteForTheNextEntry_afterAnAdd(String entry) throws Exception {
        Document page = render(server.open("/encounter/Add" + entry).post().parameter("name", "FAKE New")
                .parameter("annotation", "FAKE <next>"));

        assertThat(page.select(".alert-success").text()).contains("FAKE New");
        assertThat(page.select("form [name=name]").val()).isEmpty();
        assertThat(page.select("form [name=annotation]").val()).isEqualTo("FAKE <next>");
        assertThat(page.select("form[method=post]").attr("action")).endsWith("/encounter/Add" + entry);
    }

    /** The widths are those of the columns. */
    @ParameterizedTest
    @CsvSource({"Institution,name,255", "Institution,address,255", "Institution,city,100", "Institution,province,100",
            "Institution,postal,10", "Institution,website,100", "Institution,email,50", "Department,name,255"})
    void shouldLimitTyping_toTheWidthOfTheColumn(String entry, String field, String width) throws Exception {
        Document page = render(server.open(VIEWS + "ViewAdd" + entry));

        assertThat(page.select("form [name=" + field + "]").attr("maxlength")).isEqualTo(width);
    }

    @ParameterizedTest
    @CsvSource({"Institutions,institutions,Delete Institution", "Departments,specialists,Delete Department"})
    void shouldAskBeforeItDeletes_inEveryLanguage(String list, String boxes, String label) throws Exception {
        for (String language : List.of("pl", "fr", "en")) {
            Document page = render(server.open(VIEWS + "ViewEdit" + list).header("Accept-Language", language));

            assertThat(page.select("form[method=post]").attr("action")).endsWith("/encounter/Delete" + list);
            assertThat(page.select("form input[type=checkbox][name=" + boxes + "]")).as(language).isNotEmpty();
            Element delete = page.selectFirst("form button[type=submit]");
            assertThat(delete.hasAttr("onclick")).isFalse();
            assertThat(delete.attr("data-on-click")).isEqualTo("encounter.config.confirmDelete");
            assertThat(delete.attr("data-confirm-message")).startsWith("Are you sure you want to delete ");
            assertThat(delete.text()).as(language).isNotBlank().doesNotContain("&");
            if ("en".equals(language)) {
                assertThat(delete.text()).isEqualTo(label);
            }
        }
    }

    @Test
    void shouldTickTheDepartments_ofTheInstitution() throws Exception {
        Document page = render(server.open("/encounter/ShowAllInstitutions").parameter("id", "12"));

        assertThat(page.select("form").first().previousElementSibling().text()).contains("FAKE \"Institution\"");
        assertThat(page.select("form[method=post]").attr("action")).endsWith("/encounter/UpdateInstitutionDepartment");
        assertThat(page.select("form [name=id]").val()).isEqualTo("12");
        assertThat(page.select("form [name=specialists]").eachAttr("value"))
                .as("the empty one says that no box is ticked").containsExactly("", "4", "5");
        assertThat(page.select("form [name=specialists][checked]").eachAttr("value")).containsExactly("4");
    }
}
