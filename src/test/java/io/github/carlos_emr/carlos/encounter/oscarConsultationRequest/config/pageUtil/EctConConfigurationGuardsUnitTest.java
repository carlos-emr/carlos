/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil;

import io.github.carlos_emr.carlos.commn.dao.*;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.model.Department;
import io.github.carlos_emr.carlos.commn.model.Institution;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.commn.model.ConsultationServices;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.managers.ProfessionalSpecialistsManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/** Runs the real actions: an editor may be opened by GET, but every configuration write needs
 * administrator write permission and POST before parsing identifiers or touching stored data. */
@Tag("unit")
@Tag("fast")
@Tag("consultation")
class EctConConfigurationGuardsUnitTest extends CarlosUnitTestBase {
    private static final List<Class<? extends PageSupport>> ACTIONS = List.of(
            EctConAddServiceController.class, EctConDeleteServicesController.class,
            EctConDisplayServiceController.class, EctConDisplayInstitutionController.class,
            EctConEnableReqRespController.class, EctConAddSpecialistController.class,
            EctConAddInstitutionController.class, EctConAddDepartmentController.class,
            EctConEditSpecialistsController.class, EctConEditInstitutionsController.class,
            EctConEditDepartmentsController.class);
    private MockedStatic<LoggedInInfo> sessions;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private SecurityInfoManager security;
    private LoggedInInfo info;
    private ConsultationServiceDao services;
    private InstitutionDao institutions;
    private DepartmentDao departments;
    private ProfessionalSpecialistDao specialists;
    private ServiceSpecialistsDao serviceLinks;
    private InstitutitionDepartmentDao institutionLinks;
    private PropertyDao properties;
    private ProfessionalSpecialistsManager specialistManager;

    @BeforeEach
    void prepare() {
        services = createAndRegisterMock(ConsultationServiceDao.class);
        institutions = createAndRegisterMock(InstitutionDao.class);
        departments = createAndRegisterMock(DepartmentDao.class);
        specialists = createAndRegisterMock(ProfessionalSpecialistDao.class);
        serviceLinks = createAndRegisterMock(ServiceSpecialistsDao.class);
        institutionLinks = createAndRegisterMock(InstitutitionDepartmentDao.class);
        properties = createAndRegisterMock(PropertyDao.class);
        specialistManager = createAndRegisterMock(ProfessionalSpecialistsManager.class);
        security = createAndRegisterMock(SecurityInfoManager.class);
        info = mock(LoggedInInfo.class);
        when(security.hasPrivilege(info, "_admin,_admin.consult", "w", null)).thenReturn(true);
        request = new MockHttpServletRequest("POST", "/carlos/encounter");
        request.setPreferredLocales(List.of(Locale.ENGLISH));
        response = new MockHttpServletResponse();
        sessions = mockStatic(LoggedInInfo.class);
        sessions.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(info);
    }

    @AfterEach
    void restore() {
        if (sessions != null) sessions.close();
    }

    static Stream<Arguments> deniedWriters() {
        return ACTIONS.stream().flatMap(type -> Stream.of("consultation", "admin-read-only", "anonymous")
                .map(role -> Arguments.of(type, role)));
    }

    static Stream<Arguments> refusedMethods() {
        return ACTIONS.stream().flatMap(type -> Stream.of("GET", "HEAD", "PUT")
                .map(method -> Arguments.of(type, method)));
    }

    private PageSupport configuredWrite(Class<? extends PageSupport> type) throws Exception {
        PageSupport action = newController(type);
        // Deliberately unusable identifiers distinguish early guards from parse/DAO failures.
        if (action instanceof EctConDeleteServicesController a) a.setService(new String[]{"not-an-id"});
        if (action instanceof EctConDisplayServiceController a) a.setServiceId("not-an-id");
        if (action instanceof EctConDisplayInstitutionController a) a.setId("not-an-id");
        if (action instanceof EctConAddSpecialistController a) { a.setWhichType(2); a.setSpecId("not-an-id"); }
        if (action instanceof EctConAddInstitutionController a) { a.setWhichType(2); a.setId("not-an-id"); }
        if (action instanceof EctConAddDepartmentController a) { a.setWhichType(2); a.setId("not-an-id"); }
        if (action instanceof EctConEditSpecialistsController a) {
            a.setDelete("Delete"); a.setSpecialists(new String[]{"not-an-id"});
        }
        if (action instanceof EctConEditInstitutionsController a) {
            a.setDelete("Delete"); a.setInstitutions(new String[]{"not-an-id"});
        }
        if (action instanceof EctConEditDepartmentsController a) {
            a.setDelete("Delete"); a.setSpecialists(new String[]{"not-an-id"});
        }
        return action;
    }

    private void assertNoStoredDataAccess() {
        verifyNoInteractions(services, institutions, departments, specialists, serviceLinks,
                institutionLinks, properties, specialistManager);
        logActionMock.verifyNoInteractions();
    }

    @ParameterizedTest(name = "{0}: {1} cannot write configuration")
    @MethodSource("deniedWriters")
    void refusesWithoutAdminWriteBeforeParsingOrDataAccess(Class<? extends PageSupport> type,
                                                           String role) throws Exception {
        when(security.hasPrivilege(info, "_admin,_admin.consult", "w", null)).thenReturn(false);
        // Consultation clinical rights and administration read rights do not confer config write.
        when(security.hasPrivilege(eq(info), eq("_con"), anyString(), isNull())).thenReturn(true);
        when(security.hasPrivilege(info, "_admin,_admin.consult", "r", null))
                .thenReturn("admin-read-only".equals(role));
        if ("anonymous".equals(role)) {
            sessions.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(null);
        }
        PageSupport action = configuredWrite(type);
        assertThatThrownBy(() -> PageRequests.call(action, "execute", request, response)).isInstanceOf(SecurityException.class);
        assertNoStoredDataAccess();
        if ("anonymous".equals(role)) verifyNoInteractions(security);
        else verify(security).hasPrivilege(info, "_admin,_admin.consult", "w", null);
    }

    @ParameterizedTest(name = "{0}: {1} cannot perform its write")
    @MethodSource("refusedMethods")
    void refusesNonPostBeforeParsingOrDataAccess(Class<? extends PageSupport> type,
                                                 String method) throws Exception {
        when(security.hasPrivilege(eq(info), eq("_con"), anyString(), isNull())).thenReturn(true);
        request.setMethod(method);
        assertThat(PageRequests.call(configuredWrite(type), "execute", request, response)).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        assertNoStoredDataAccess();
    }

    @Test
    void getStillOpensSpecialistEditorWithoutWriting() throws Exception {
        request.setMethod("GET");
        ProfessionalSpecialist saved = new ProfessionalSpecialist();
        saved.setFirstName("Owned"); saved.setLastName("Consultant");
        when(specialists.find(41)).thenReturn(saved);
        EctConEditSpecialistsController action = newController(EctConEditSpecialistsController.class); action.setSpecId("41");
        assertThat(action.execute(request, response)).isEqualTo(PageSupport.SUCCESS);
        assertThat(request.getAttribute("lName")).isEqualTo("Consultant");
        verify(specialists).find(41); verifyNoMoreInteractions(specialists);
        verifyNoInteractions(services, serviceLinks, institutionLinks, institutions, departments, properties);
    }

    @Test
    void getStillOpensInstitutionEditorWithoutWriting() throws Exception {
        request.setMethod("GET");
        Institution saved = new Institution(); saved.setName("Owned institution");
        when(institutions.find(42)).thenReturn(saved);
        EctConEditInstitutionsController action = newController(EctConEditInstitutionsController.class); action.setId("42");
        assertThat(action.execute(request, response)).isEqualTo(PageSupport.SUCCESS);
        assertThat(request.getAttribute("name")).isEqualTo("Owned institution");
        verify(institutions).find(42); verifyNoMoreInteractions(institutions);
        verifyNoInteractions(services, serviceLinks, institutionLinks, specialists, departments, properties);
    }

    @Test
    void getStillOpensDepartmentEditorWithoutWriting() throws Exception {
        request.setMethod("GET");
        Department saved = new Department(); saved.setName("Owned department");
        when(departments.find(43)).thenReturn(saved);
        EctConEditDepartmentsController action = newController(EctConEditDepartmentsController.class); action.setId("43");
        assertThat(action.execute(request, response)).isEqualTo(PageSupport.SUCCESS);
        assertThat(request.getAttribute("name")).isEqualTo("Owned department");
        verify(departments).find(43); verifyNoMoreInteractions(departments);
        verifyNoInteractions(services, serviceLinks, institutionLinks, specialists, institutions, properties);
    }

    @Test
    void adminPostCreatesInstitution() throws Exception {
        EctConAddInstitutionController action = newController(EctConAddInstitutionController.class);
        action.setWhichType(1); action.setName("Owned institution");
        assertThat(action.execute(request, response, new ExtendedModelMap(), PageRequests.messages())).isEqualTo(PageSupport.SUCCESS);
        ArgumentCaptor<Institution> stored = ArgumentCaptor.forClass(Institution.class);
        verify(institutions).persist(stored.capture());
        assertThat(stored.getValue().getName()).isEqualTo("Owned institution");
        verifyNoMoreInteractions(institutions);
    }

    @Test
    void adminPostEditsInstitution() throws Exception {
        Institution saved = new Institution(); saved.setName("Before");
        when(institutions.find(Integer.valueOf(42))).thenReturn(saved);
        EctConAddInstitutionController action = newController(EctConAddInstitutionController.class);
        action.setWhichType(2); action.setId("42"); action.setName("After");
        // The list, not the emptied form: a second Update on that form stored its empty boxes.
        assertThat(action.execute(request, response, new ExtendedModelMap(), PageRequests.messages())).isEqualTo("edited");
        verify(institutions).find(Integer.valueOf(42)); verify(institutions).merge(saved);
        assertThat(saved.getName()).isEqualTo("After"); verifyNoMoreInteractions(institutions);
    }

    @Test
    void adminPostCreatesDepartment() throws Exception {
        EctConAddDepartmentController action = newController(EctConAddDepartmentController.class);
        action.setWhichType(1); action.setName("Owned department");
        assertThat(action.execute(request, response, new ExtendedModelMap(), PageRequests.messages())).isEqualTo(PageSupport.SUCCESS);
        ArgumentCaptor<Department> stored = ArgumentCaptor.forClass(Department.class);
        verify(departments).persist(stored.capture());
        assertThat(stored.getValue().getName()).isEqualTo("Owned department");
        verifyNoMoreInteractions(departments);
    }

    @Test
    void adminPostEditsDepartment() throws Exception {
        Department saved = new Department(); saved.setName("Before");
        when(departments.find(Integer.valueOf(43))).thenReturn(saved);
        EctConAddDepartmentController action = newController(EctConAddDepartmentController.class);
        action.setWhichType(2); action.setId("43"); action.setName("After");
        assertThat(action.execute(request, response, new ExtendedModelMap(), PageRequests.messages())).isEqualTo("edited");
        verify(departments).find(Integer.valueOf(43)); verify(departments).merge(saved);
        assertThat(saved.getName()).isEqualTo("After"); verifyNoMoreInteractions(departments);
    }

    @ParameterizedTest(name = "type {0}, name [{1}]")
    @CsvSource({"1,", "1,'  '", "2,", "2,'  '"})
    void shouldKeepWhatWasTyped_whenDepartmentHasNoName(int whichType, String name) throws Exception {
        Department saved = new Department(); saved.setName("Before");
        when(departments.find(Integer.valueOf(43))).thenReturn(saved);
        EctConAddDepartmentController action = newController(EctConAddDepartmentController.class);
        PageMessages messages = PageRequests.messages();
        action.setWhichType(whichType); action.setId("43"); action.setName(name); action.setAnnotation("Second floor");
        assertThat(action.execute(request, response, new ExtendedModelMap(), messages)).isEqualTo(PageSupport.SUCCESS);
        assertThat(messages.errors()).containsExactly("Please enter a name. Nothing was saved.");
        assertThat(action.getAnnotation()).isEqualTo("Second floor");
        assertThat(action.getId()).isEqualTo("43");
        assertThat(request.getAttribute("upd")).isEqualTo(whichType == 2 ? true : null);
        assertThat(request.getAttribute("Added")).isNull();
        assertThat(saved.getName()).isEqualTo("Before");
        verify(departments, never()).persist(any()); verify(departments, never()).merge(any());
    }

    @ParameterizedTest(name = "type {0}, name [{1}]")
    @CsvSource({"1,", "1,'  '", "2,", "2,'  '"})
    void shouldKeepWhatWasTyped_whenInstitutionHasNoName(int whichType, String name) throws Exception {
        Institution saved = new Institution(); saved.setName("Before"); saved.setCity("Test City");
        when(institutions.find(Integer.valueOf(42))).thenReturn(saved);
        EctConAddInstitutionController action = newController(EctConAddInstitutionController.class);
        PageMessages messages = PageRequests.messages();
        action.setWhichType(whichType); action.setId("42"); action.setName(name); action.setAddress("123 Synthetic Street");
        assertThat(action.execute(request, response, new ExtendedModelMap(), messages)).isEqualTo(PageSupport.SUCCESS);
        assertThat(messages.errors()).containsExactly("Please enter a name. Nothing was saved.");
        assertThat(action.getAddress()).isEqualTo("123 Synthetic Street");
        assertThat(action.getId()).isEqualTo("42");
        assertThat(request.getAttribute("upd")).isEqualTo(whichType == 2 ? true : null);
        assertThat(request.getAttribute("Added")).isNull();
        assertThat(saved.getName()).isEqualTo("Before"); assertThat(saved.getCity()).isEqualTo("Test City");
        verify(institutions, never()).persist(any()); verify(institutions, never()).merge(any());
    }

    @Test
    void shouldAnswerNotFound_whenDepartmentToEditIsGone() throws Exception {
        EctConAddDepartmentController action = newController(EctConAddDepartmentController.class);
        action.setWhichType(2); action.setId("43"); action.setName("After");
        assertThat(action.execute(request, response, new ExtendedModelMap(), PageRequests.messages())).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(404);
        verify(departments, never()).merge(any());
    }

    @Test
    void adminPostEnablesRequestResponseAndReferringDoctor() throws Exception {
        EctConEnableReqRespController action = newController(EctConEnableReqRespController.class);
        action.setConsultRequestEnabled(true); action.setConsultResponseEnabled(true);
        assertThat(action.execute(request, response)).isEqualTo(PageSupport.SUCCESS);
        ArgumentCaptor<Property> flags = ArgumentCaptor.forClass(Property.class);
        verify(properties, times(2)).merge(flags.capture());
        assertThat(flags.getAllValues()).allSatisfy(flag -> assertThat(flag.getValue()).isEqualTo("Y"));
        ArgumentCaptor<ConsultationServices> referringDoctor = ArgumentCaptor.forClass(ConsultationServices.class);
        verify(services).merge(referringDoctor.capture());
        assertThat(referringDoctor.getValue().getActive()).isEqualTo(ConsultationServiceDao.ACTIVE);
        assertThat(request.getAttribute("ENABLE_REQUEST_RESPONSE_UPDATED")).isEqualTo("updated");
    }

    @Test
    void shouldRejectNonPostWithRawDeleteParamAndPreservePostWithDeleteParam_onEditActions() throws Exception {
        for (Class<? extends PageSupport> type : List.of(
                EctConEditSpecialistsController.class,
                EctConEditInstitutionsController.class,
                EctConEditDepartmentsController.class)) {
            response.reset();
            request.removeAllParameters();
            request.setMethod("GET");
            request.setParameter("delete", "");
            assertThat(PageRequests.call(newController(type), "execute", request, response)).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
        }
        assertNoStoredDataAccess();

        ProfessionalSpecialist specialist = new ProfessionalSpecialist();
        specialist.setFirstName("Owned");
        when(specialists.find(41)).thenReturn(specialist);
        Institution inst = new Institution();
        inst.setName("OwnedInst");
        when(institutions.find(42)).thenReturn(inst);
        Department dept = new Department();
        dept.setName("KeepDept");
        when(departments.find(43)).thenReturn(dept);

        for (Class<? extends PageSupport> type : List.of(
                EctConEditSpecialistsController.class,
                EctConEditInstitutionsController.class,
                EctConEditDepartmentsController.class)) {
            response.reset();
            request.setMethod("POST");
            request.removeAllParameters();
            request.setParameter("delete", "");
            PageSupport postAction = newController(type);
            if (postAction instanceof EctConEditSpecialistsController a) {
                a.setSpecialists(new String[0]);
                a.setSpecId("41");
            }
            if (postAction instanceof EctConEditInstitutionsController a) {
                a.setInstitutions(new String[0]);
                a.setId("42");
            }
            if (postAction instanceof EctConEditDepartmentsController a) {
                a.setSpecialists(new String[0]);
                a.setId("43");
            }
            assertThat(PageRequests.call(postAction, "execute", request, response)).isEqualTo(PageSupport.SUCCESS);
        }
    }
}
