/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.InstanceOfAssertFactories.list;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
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
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.CarlosConsultationConfigViewModel.AddDepartmentPage;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.CarlosConsultationConfigViewModel.AddInstitutionPage;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.consultation.ReferralSpecialistService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;

/** The directory holds the FAKE institution 12 and the FAKE department 4. */
@Tag("unit")
@Tag("consultation")
class ConsultationInstitutionControllerUnitTest extends CarlosUnitTestBase {

    private static final String PAGES = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/";

    private final InstitutionDao institutions = mock(InstitutionDao.class);
    private final DepartmentDao departments = mock(DepartmentDao.class);
    private final InstitutionDepartmentPersister links = mock(InstitutionDepartmentPersister.class);
    private final Institution institution = new Institution();
    private final Department department = new Department();
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private PageServletFixture pages;

    @BeforeEach
    void setUp() {
        institution.setId(12);
        institution.setName("FAKE Institution");
        department.setId(4);
        department.setName("FAKE Department");
        when(institutions.find(12)).thenReturn(institution);
        when(departments.find(4)).thenReturn(department);
        when(links.replace(eq(12), any())).thenReturn(true);
        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        ConsultationServiceDao services = mock(ConsultationServiceDao.class);
        ServiceSpecialistsDao serviceSpecialists = mock(ServiceSpecialistsDao.class);
        ProfessionalSpecialistDao specialists = mock(ProfessionalSpecialistDao.class);
        ConsultationDirectoryPersister directory = new ConsultationDirectoryPersister(services,
                serviceSpecialists, specialists,
                mock(ReferralSpecialistService.class), institutions, departments,
                mock(io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao.class),
                mock(org.springframework.transaction.PlatformTransactionManager.class));
        CarlosConsultationConfigViewModelAssembler config = new CarlosConsultationConfigViewModelAssembler(
                institutions, departments, mock(InstitutitionDepartmentDao.class), services, specialists,
                serviceSpecialists, mock(EFormDao.class), mock(PropertyDao.class));
        pages = PageServletFixture.with(rights, ConsultationInstitutionController.class,
                () -> new ConsultationInstitutionController(institutions, departments, directory, links, config));
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    @Test
    void shouldShowTheStoredValues_whenAnInstitutionIsOpened() throws Exception {
        institution.setPhone("555-0150");
        MockHttpServletRequest request = request("GET", "/encounter/EditInstitutions", "id", "12");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(PAGES + "AddInstitution.jsp");

        assertThat(shown(request, "name")).isEqualTo("FAKE Institution");
        assertThat(shown(request, "phone")).isEqualTo("555-0150");
    }

    @Test
    void shouldStoreANewInstitutionAndNameIt_afterAdding() throws Exception {
        MockHttpServletRequest request = request("POST", "/encounter/AddInstitution",
                "name", "FAKE New", "address", "1 FAKE Road", "city", "FAKE City", "province", "BC", "postal", "V0V 0V0",
                "website", "fake.example", "email", "fake@example.com", "annotation", "FAKE note", "phone", "", "fax", "");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(PAGES + "AddInstitution.jsp");

        ArgumentCaptor<Institution> stored = ArgumentCaptor.forClass(Institution.class);
        verify(institutions).persist(stored.capture());
        assertThat(stored.getValue()).extracting(Institution::getName, Institution::getAddress, Institution::getCity,
                        Institution::getProvince, Institution::getPostal, Institution::getWebsite, Institution::getEmail,
                        Institution::getAnnotation)
                .containsExactly("FAKE New", "1 FAKE Road", "FAKE City", "BC", "V0V 0V0", "fake.example",
                        "fake@example.com", "FAKE note");
        assertThat(added(request)).isEqualTo("FAKE New");
        assertThat(shown(request, "name")).isNull();
        assertThat(shown(request, "address")).isNull();
        assertThat(shown(request, "annotation")).as("ready for the next one").isEqualTo("FAKE note");
    }

    @Test
    void shouldReturnToTheListAndKeepTheCountry_afterAnUpdate() throws Exception {
        institution.setCountry("CA");
        MockHttpServletRequest request = request("POST", "/encounter/UpdateInstitution", "id", "12", "name", "FAKE After");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(PAGES + "EditInstitutions.jsp");

        verify(institutions).merge(institution);
        assertThat(institution.getName()).isEqualTo("FAKE After");
        assertThat(institution.getCountry()).as("the page does not show it").isEqualTo("CA");
    }

    @ParameterizedTest
    @CsvSource({"6045550100,+16045550100", "(604) 555-0100,+16045550100", "1-604-555-0100 x22,+16045550100;ext=22"})
    void shouldStoreOnePhoneNumber_forEveryUsualStyle(String posted, String number) throws Exception {
        pages.send(request("POST", "/encounter/UpdateInstitution", "id", "12", "name", "FAKE", "phone", posted));

        assertThat(ReflectionTestUtils.getField(institution, "phone")).isEqualTo(number);
    }

    @ParameterizedTest
    @CsvSource(value = {"ask the FAKE desk,ask the FAKE desk", "NULL,''"}, nullValues = "NULL")
    void shouldLeaveThePhoneNumberAlone_whenItIsNotChanged(String stored, String posted) throws Exception {
        ReflectionTestUtils.setField(institution, "phone", stored);

        pages.send(request("POST", "/encounter/UpdateInstitution", "id", "12", "name", "FAKE", "phone", posted));

        verify(institutions).merge(institution);
        assertThat(ReflectionTestUtils.getField(institution, "phone")).isEqualTo(stored);
    }

    @ParameterizedTest
    @CsvSource({"/encounter/AddInstitution", "/encounter/UpdateInstitution"})
    void shouldSaveNothing_whenANewPhoneNumberIsNotReadable(String address) throws Exception {
        MockHttpServletResponse response = pages.send(
                request("POST", address, "id", "12", "name", "FAKE After", "phone", "604-555-0100 (mom)"));

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/common/phoneFormError.jsp");
        assertThat(institution.getName()).isEqualTo("FAKE Institution");
        verify(institutions, never()).merge(any());
        verify(institutions, never()).persist(any());
    }

    @ParameterizedTest
    @CsvSource({"/encounter/AddInstitution,''", "/encounter/AddInstitution,'  '", "/encounter/UpdateInstitution,''"})
    void shouldAskForTheNameOfAnInstitution_whenItIsBlank(String address, String name) throws Exception {
        MockHttpServletRequest request = request("POST", address, "id", "12", "name", name, "address", "1 FAKE Road");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(PAGES + "AddInstitution.jsp");

        assertThatTheNameIsAskedFor(request);
        assertThat(shown(request, "address")).isEqualTo("1 FAKE Road");
        assertThat(entryId(request)).isEqualTo(address.endsWith("UpdateInstitution") ? 12 : null);
        assertThat(institution.getName()).isEqualTo("FAKE Institution");
        verify(institutions, never()).merge(any());
        verify(institutions, never()).persist(any());
    }

    @ParameterizedTest
    @CsvSource({"/encounter/AddDepartment,''", "/encounter/AddDepartment,'  '", "/encounter/UpdateDepartment,''"})
    void shouldAskForTheNameOfADepartment_whenItIsBlank(String address, String name) throws Exception {
        MockHttpServletRequest request = request("POST", address, "id", "4", "name", name, "annotation", "Second floor");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(PAGES + "AddDepartment.jsp");

        assertThatTheNameIsAskedFor(request);
        assertThat(departmentPage(request).annotation()).isEqualTo("Second floor");
        assertThat(entryId(request)).isEqualTo(address.endsWith("UpdateDepartment") ? 4 : null);
        assertThat(department.getName()).isEqualTo("FAKE Department");
        verify(departments, never()).merge(any());
        verify(departments, never()).persist(any());
    }

    private static void assertThatTheNameIsAskedFor(MockHttpServletRequest request) {
        assertThat(request.getAttribute("actionErrors")).asInstanceOf(list(String.class))
                .containsExactly("Please enter a name. Nothing was saved.");
        assertThat(added(request)).isNull();
    }

    @ParameterizedTest
    @CsvSource({"GET,/encounter/EditInstitutions,8,404", "POST,/encounter/UpdateInstitution,8,404",
            "GET,/encounter/EditDepartments,8,404", "POST,/encounter/UpdateDepartment,8,404",
            "GET,/encounter/EditInstitutions,FAKE,400", "GET,/encounter/EditDepartments,'',400",
            "GET,/encounter/ShowAllInstitutions,FAKE,400", "GET,/encounter/ShowAllInstitutions,-1,404",
            "GET,/encounter/ShowAllInstitutions,1234567890,404", "POST,/encounter/UpdateInstitutionDepartment,8,404"})
    void shouldAnswerAnError_forAnEntryThatDoesNotExist(String method, String address, String id, int status)
            throws Exception {
        assertThat(pages.send(request(method, address, "id", id, "name", "FAKE After", "specialists", "4")).getStatus())
                .isEqualTo(status);
    }

    @Test
    void shouldRemoveTheTickedInstitutions_andLogEach() throws Exception {
        MockHttpServletRequest request = request("POST", "/encounter/DeleteInstitutions");
        request.setParameter("institutions", "12", "13");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(PAGES + "EditInstitutions.jsp");

        for (Integer id : List.of(12, 13)) {
            verify(institutions).remove(id);
            logActionMock.verify(() -> LogAction.addLogSynchronous(any(), eq(LogConst.DELETE), eq("institution id=" + id)));
        }
    }

    @Test
    void shouldRemoveTheTickedDepartments_only() throws Exception {
        MockHttpServletRequest request = request("POST", "/encounter/DeleteDepartments", "specialists", "4");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(PAGES + "EditDepartments.jsp");

        verify(departments).remove(Integer.valueOf(4));
        logActionMock.verify(() -> LogAction.addLogSynchronous(any(), eq(LogConst.DELETE), eq("department id=4")));
        logActionMock.verifyNoMoreInteractions();
    }

    /** A second click, or a reload of the page that the first one answered with. */
    @ParameterizedTest
    @CsvSource({"/encounter/AddInstitution,CONSULTATION_INSTITUTION_ADD", "/encounter/AddDepartment,CONSULTATION_DEPARTMENT_ADD"})
    void shouldAddTheEntryOnce_whenTheSameFormIsSentAgain(String address, FormSubmissionGuard.Scope form) throws Exception {
        storeUnderTheNumbersOfTheFixture();
        MockHttpServletRequest first = request("POST", address, "name", "FAKE New", "annotation", "FAKE note");
        first.setParameter(FormSubmissionGuard.PARAMETER, FormSubmissionGuard.issue(first.getSession(), form, null));
        MockHttpServletRequest again = request("POST", address, "name", "FAKE New", "annotation", "FAKE note");
        again.setSession(first.getSession());
        again.setParameter(FormSubmissionGuard.PARAMETER, first.getParameter(FormSubmissionGuard.PARAMETER));

        String page = pages.send(first).getForwardedUrl();
        assertThat(added(first)).isEqualTo("FAKE New");
        assertThat(pages.send(again).getForwardedUrl()).isEqualTo(page);

        boolean forInstitutions = address.endsWith("Institution");
        assertThat(added(again)).as("the entry that is stored")
                .isEqualTo(forInstitutions ? "FAKE Institution" : "FAKE Department");
        assertThat(forInstitutions ? shown(again, "annotation") : departmentPage(again).annotation()).isEqualTo("FAKE note");
        verify(forInstitutions ? institutions : departments, times(1)).persist(any());
    }

    /** Corrected and sent again before the first answer came: the page must not confirm what was never stored. */
    @ParameterizedTest
    @CsvSource({"/encounter/AddInstitution,CONSULTATION_INSTITUTION_ADD", "/encounter/AddDepartment,CONSULTATION_DEPARTMENT_ADD"})
    void shouldRefuseTheForm_whenItIsSentAgainWithOtherValues(String address, FormSubmissionGuard.Scope form)
            throws Exception {
        storeUnderTheNumbersOfTheFixture();
        MockHttpServletRequest first = request("POST", address, "name", "FAKE New");
        first.setParameter(FormSubmissionGuard.PARAMETER, FormSubmissionGuard.issue(first.getSession(), form, null));
        MockHttpServletRequest corrected = request("POST", address, "name", "FAKE Corrected");
        corrected.setSession(first.getSession());
        corrected.setParameter(FormSubmissionGuard.PARAMETER, first.getParameter(FormSubmissionGuard.PARAMETER));

        pages.send(first);
        MockHttpServletResponse answer = pages.send(corrected);

        assertThat(answer.getStatus()).isEqualTo(409);
        assertThat(answer.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/common/formSubmissionRefused.jsp");
        assertThat(added(corrected)).isNull();
        verify(address.endsWith("Institution") ? institutions : departments, times(1)).persist(any());
    }

    private void storeUnderTheNumbersOfTheFixture() {
        doAnswer(call -> {
            call.<Institution>getArgument(0).setId(12);
            return null;
        }).when(institutions).persist(any());
        doAnswer(call -> {
            call.<Department>getArgument(0).setId(4);
            return null;
        }).when(departments).persist(any());
    }

    /** The widths are those of the columns; the database would cut the rest off without a word. */
    @ParameterizedTest
    @CsvSource({"name,255,Name", "address,255,Address", "city,100,City", "province,100,Province", "postal,10,Postal",
            "website,100,Website", "email,50,Email"})
    void shouldShowTheEntriesAgain_whenAValueIsLongerThanItsColumn(String field, int width, String label) throws Exception {
        for (String address : List.of("/encounter/AddInstitution", "/encounter/UpdateInstitution")) {
            MockHttpServletRequest request = request("POST", address, "id", "12", "name", "FAKE New");
            request.setParameter(field, "1".repeat(width + 1));

            assertThat(pages.send(request).getForwardedUrl()).isEqualTo(PAGES + "AddInstitution.jsp");

            assertThatItIsTooLong(request, label, width);
            assertThat(shown(request, field)).isEqualTo("1".repeat(width + 1));
        }
        verify(institutions, never()).persist(any());
        verify(institutions, never()).merge(any());
    }

    @Test
    void shouldShowTheNameOfADepartmentAgain_whenItIsLongerThanItsColumn() throws Exception {
        for (String address : List.of("/encounter/AddDepartment", "/encounter/UpdateDepartment")) {
            MockHttpServletRequest request = request("POST", address, "id", "4", "name", "1".repeat(256));

            assertThat(pages.send(request).getForwardedUrl()).isEqualTo(PAGES + "AddDepartment.jsp");

            assertThatItIsTooLong(request, "Name", 255);
            assertThat(departmentPage(request).name()).isEqualTo("1".repeat(256));
        }
        verify(departments, never()).persist(any());
        verify(departments, never()).merge(any());
    }

    private static void assertThatItIsTooLong(MockHttpServletRequest request, String label, int width) {
        assertThat(request.getAttribute("actionErrors")).asInstanceOf(list(String.class))
                .containsExactly(label + " exceeds the maximum length of " + width
                        + " characters. Your entries have been kept; shorten the field and save again.");
        assertThat(added(request)).isNull();
    }

    @ParameterizedTest
    @CsvSource({"/encounter/AddInstitution,CONSULTATION_INSTITUTION_ADD", "/encounter/AddDepartment,CONSULTATION_DEPARTMENT_ADD"})
    void shouldTakeTheFormAgain_whenTheNameWasMissing(String address, FormSubmissionGuard.Scope form) throws Exception {
        MockHttpServletRequest first = request("POST", address, "name", "");
        first.setParameter(FormSubmissionGuard.PARAMETER, FormSubmissionGuard.issue(first.getSession(), form, null));
        MockHttpServletRequest again = request("POST", address, "name", "FAKE New");
        again.setSession(first.getSession());
        again.setParameter(FormSubmissionGuard.PARAMETER, first.getParameter(FormSubmissionGuard.PARAMETER));

        pages.send(first);
        pages.send(again);

        assertThat(added(again)).isEqualTo("FAKE New");
    }

    @Test
    void shouldRemoveNothing_whenOneNumberIsNotReadable() throws Exception {
        MockHttpServletRequest request = request("POST", "/encounter/DeleteInstitutions");
        request.setParameter("institutions", "12", "FAKE");

        assertThat(pages.send(request).getStatus()).isEqualTo(400);

        verify(institutions, never()).remove(any(Object.class));
    }

    @Test
    void shouldStoreANewDepartmentAndNameIt_afterAdding() throws Exception {
        MockHttpServletRequest request = request("POST", "/encounter/AddDepartment", "name", "FAKE New", "annotation", "FAKE note");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(PAGES + "AddDepartment.jsp");

        ArgumentCaptor<Department> stored = ArgumentCaptor.forClass(Department.class);
        verify(departments).persist(stored.capture());
        assertThat(stored.getValue().getName()).isEqualTo("FAKE New");
        assertThat(stored.getValue().getAnnotation()).isEqualTo("FAKE note");
        assertThat(added(request)).isEqualTo("FAKE New");
        assertThat(departmentPage(request).name()).isNull();
        assertThat(departmentPage(request).annotation()).as("ready for the next one").isEqualTo("FAKE note");
    }

    @Test
    void shouldReturnToTheList_afterTheUpdateOfADepartment() throws Exception {
        MockHttpServletRequest request = request("POST", "/encounter/UpdateDepartment", "id", "4", "name", "FAKE After",
                "annotation", "FAKE note");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(PAGES + "EditDepartments.jsp");

        verify(departments).merge(department);
        assertThat(department.getName()).isEqualTo("FAKE After");
        assertThat(department.getAnnotation()).isEqualTo("FAKE note");
    }

    @Test
    void shouldLinkTheTickedDepartments_toTheInstitution() throws Exception {
        MockHttpServletRequest request = request("POST", "/encounter/UpdateInstitutionDepartment", "id", "12");
        request.setParameter("specialists", "", "4", "5");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(PAGES + "ShowAllInstitutions.jsp");

        verify(links).replace(12, List.of(4, 5));
    }

    @Test
    void shouldLinkNoDepartment_whenNoneIsTicked() throws Exception {
        pages.send(request("POST", "/encounter/UpdateInstitutionDepartment", "id", "12", "specialists", ""));

        verify(links).replace(12, List.of());
    }

    /** The page always sends the field: without it the form came incomplete, and nobody asked to remove every link. */
    @Test
    void shouldKeepTheDepartments_whenTheListIsMissing() throws Exception {
        MockHttpServletRequest request = request("POST", "/encounter/UpdateInstitutionDepartment", "id", "12");

        assertThat(pages.send(request).getStatus()).isEqualTo(400);

        verifyNoInteractions(links);
    }

    @ParameterizedTest
    @CsvSource({"GET,/encounter/ShowAllInstitutions,r", "POST,/encounter/UpdateInstitutionDepartment,w",
            "GET,/encounter/EditInstitutions,w", "POST,/encounter/AddInstitution,w", "POST,/encounter/UpdateInstitution,w",
            "POST,/encounter/DeleteInstitutions,w", "GET,/encounter/EditDepartments,w", "POST,/encounter/AddDepartment,w",
            "POST,/encounter/UpdateDepartment,w", "POST,/encounter/DeleteDepartments,w"})
    void shouldRefuse_withoutTheRightToTheDirectory(String method, String address, String level) throws Exception {
        when(rights.hasPrivilege(any(), startsWith("_admin"), eq(level), any())).thenReturn(false);

        assertThat(pages.send(request(method, address, "id", "12", "name", "FAKE After", "institutions", "12",
                "specialists", "4")).getStatus()).isEqualTo(403);

        verifyNoInteractions(institutions, departments, links);
    }

    /** A window that was opened before an update of the program still names its operation in a field. */
    @ParameterizedTest
    @CsvSource({"POST,/encounter/AddInstitution,whichType,2", "POST,/encounter/AddDepartment,whichType,2",
            "GET,/encounter/EditInstitutions,delete,Delete", "GET,/encounter/EditDepartments,delete,Delete"})
    void shouldChangeNothing_whenAFieldChoosesTheOperation(String method, String address, String field, String value)
            throws Exception {
        assertThat(pages.send(request(method, address, "id", "12", "name", "FAKE After", field, value)).getStatus())
                .isEqualTo(400);

        verifyNoInteractions(institutions, departments, links);
    }

    private MockHttpServletRequest request(String method, String address, String... fields) {
        MockHttpServletRequest request = pages.signedIn(method, address);
        for (int i = 0; i < fields.length; i += 2) {
            request.setParameter(fields[i], fields[i + 1]);
        }
        return request;
    }

    private static AddInstitutionPage institutionPage(MockHttpServletRequest request) {
        return (AddInstitutionPage) request.getAttribute("page");
    }

    private static AddDepartmentPage departmentPage(MockHttpServletRequest request) {
        return (AddDepartmentPage) request.getAttribute("page");
    }

    private static String added(MockHttpServletRequest request) {
        Object page = request.getAttribute("page");
        if (page instanceof AddInstitutionPage inst) {
            return inst.added();
        }
        if (page instanceof AddDepartmentPage dept) {
            return dept.added();
        }
        return null;
    }

    private static Integer entryId(MockHttpServletRequest request) {
        Object page = request.getAttribute("page");
        if (page instanceof AddInstitutionPage inst) {
            return inst.id();
        }
        if (page instanceof AddDepartmentPage dept) {
            return dept.id();
        }
        return null;
    }

    private static Object shown(MockHttpServletRequest request, String field) {
        return ReflectionTestUtils.invokeMethod(institutionPage(request).institution(), field);
    }
}
