/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.ConsultationServiceDao;
import io.github.carlos_emr.carlos.commn.dao.DepartmentDao;
import io.github.carlos_emr.carlos.commn.dao.InstitutionDao;
import io.github.carlos_emr.carlos.commn.dao.InstitutitionDepartmentDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceSpecialistsDao;
import io.github.carlos_emr.carlos.commn.model.ConsultationServices;
import io.github.carlos_emr.carlos.commn.model.Department;
import io.github.carlos_emr.carlos.commn.model.Institution;
import io.github.carlos_emr.carlos.commn.model.ServiceSpecialists;
import io.github.carlos_emr.carlos.commn.model.ServiceSpecialistsPK;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;

import java.io.FileWriter;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * The consultation configuration 2Actions after the legacy specialists script was retired (issue #4617,
 * finding 260 of {@code docs/ui-tests/app-findings-log.md}).
 *
 * <p>Every service and consultant write, and each consultant, institution and department editor's open,
 * used to run {@code EctConConstructSpecialistsScriptsFile}: it loaded every active service
 * ({@link ConsultationServiceDao#findActive()}) and each one's consultants
 * ({@link ServiceSpecialistsDao#findSpecialists(Integer)}) to rewrite a {@code specialistsJavascript} row
 * nothing read, and the editors also tried to write {@code encounter/consult.js} relative to the working
 * directory. These tests pin each action to the work its page asks for: no action looks up a bean it does
 * not use (the unit base refuses an unregistered bean, which is how the generator's lookups would show),
 * none calls {@code findActive()}, the editors' open paths only read, and no editor path opens a
 * {@link FileWriter}.
 *
 * @since 2026-10-14
 */
@DisplayName("Consultation configuration 2Actions without the legacy specialists script")
@Tag("unit")
@Tag("fast")
@Tag("consultation")
class EctConConfigurationWritesControllerUnitTest extends CarlosUnitTestBase {

    /** A transaction manager that begins and ends nothing, for actions that open a transaction. */
    static final class NoOpTransactionManager extends AbstractPlatformTransactionManager {
        @Override protected Object doGetTransaction() { return new Object(); }
        @Override protected void doBegin(Object transaction, TransactionDefinition definition) { }
        @Override protected void doCommit(DefaultTransactionStatus status) { }
        @Override protected void doRollback(DefaultTransactionStatus status) { }
    }
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private SecurityInfoManager security;

    @BeforeEach
    void setUp() {
        security = createAndRegisterMock(SecurityInfoManager.class);
        // Add Service commits its insert in a transaction its submission guard observes (issue #4225).
        registerMock(PlatformTransactionManager.class, new NoOpTransactionManager());
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_admin,_admin.consult"), eq("w"), ArgumentMatchers.<String>isNull()))
                .thenReturn(true);

        request = new MockHttpServletRequest("POST", "/carlos/encounter");
        request.setContextPath("/carlos");
        response = new MockHttpServletResponse();

        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);
    }

    @AfterEach
    void tearDown() {
        if (loggedInInfoMock != null) loggedInInfoMock.close();
    }

    /**
     * Runs an editor action and fails if it opened a {@link FileWriter}, which is how {@code makeFile()}
     * wrote {@code encounter/consult.js}. A failed write left no other trace: it was swallowed at DEBUG and
     * {@code makeFile()} returned null, so asserting the result attribute alone could not see the attempt.
     */
    private String executeWithoutFileWrites(PageSupport action, Object form) throws Exception {
        try (MockedConstruction<FileWriter> writers = mockConstruction(FileWriter.class)) {
            String result = PageRequests.call(action, "execute", request, response, form);
            assertThat(writers.constructed())
                    .as("FileWriters opened by %s", action.getClass().getSimpleName())
                    .isEmpty();
            return result;
        }
    }

    @Nested
    @DisplayName("service writes")
    class ServiceWrites {

        @Test
        @DisplayName("Add Service persists one active service and loads no service list")
        void shouldPersistActiveService_withoutLoadingTheServiceList() throws Exception {
            ConsultationServiceDao services = createAndRegisterMock(ConsultationServiceDao.class);
            EctConAddServiceController action = newController(EctConAddServiceController.class);

            assertThat(action.execute(request, response, "Cardiology FAKE")).isEqualTo(PageSupport.SUCCESS);

            ArgumentCaptor<ConsultationServices> saved = ArgumentCaptor.forClass(ConsultationServices.class);
            verify(services).persist(saved.capture());
            assertThat(saved.getValue().getServiceDesc()).isEqualTo("Cardiology FAKE");
            assertThat(saved.getValue().getActive()).isEqualTo(ConsultationServiceDao.ACTIVE);
            assertThat(request.getAttribute("SERVADD")).isEqualTo("Cardiology FAKE");
            verify(services, never()).findActive();
            verifyNoMoreInteractions(services);
        }

        @Test
        @DisplayName("Add Service adds one service when one rendered form is submitted twice (issue #4225)")
        void shouldAddOneService_whenOneRenderingIsSubmittedTwice() throws Exception {
            ConsultationServiceDao services = createAndRegisterMock(ConsultationServiceDao.class);
            org.mockito.Mockito.doAnswer(inv -> {
                inv.<ConsultationServices>getArgument(0).setServiceId(61);
                return null;
            }).when(services).persist(any(ConsultationServices.class));
            ConsultationServices stored = new ConsultationServices();
            stored.setServiceDesc("Cardiology FAKE");
            when(services.find(Integer.valueOf(61))).thenReturn(stored);
            String token = FormSubmissionGuard.issue(request.getSession(),
                    FormSubmissionGuard.Scope.CONSULTATION_SERVICE_ADD, null);
            request.setParameter(FormSubmissionGuard.PARAMETER, token);
            EctConAddServiceController first = newController(EctConAddServiceController.class);
            EctConAddServiceController repeat = newController(EctConAddServiceController.class);
            // The repeat carries an edited name; the confirmation still names what was saved.

            assertThat(first.execute(request, response, "Cardiology FAKE")).isEqualTo(PageSupport.SUCCESS);
            request.removeAttribute("SERVADD");
            assertThat(repeat.execute(request, response, "Cardiology EDITED")).isEqualTo(PageSupport.SUCCESS);

            verify(services).persist(any(ConsultationServices.class));
            verify(services).find(Integer.valueOf(61));
            assertThat(request.getAttribute("SERVADD")).isEqualTo("Cardiology FAKE");
            verifyNoMoreInteractions(services);
        }

        @Test
        @DisplayName("A repeat of an add that recorded no id is refused as unconfirmed, not confirmed with its own entry")
        void shouldRefuseRepeatAsUnconfirmed_whenTheFirstAddRecordedNoId() throws Exception {
            ConsultationServiceDao services = createAndRegisterMock(ConsultationServiceDao.class);
            String token = FormSubmissionGuard.issue(request.getSession(),
                    FormSubmissionGuard.Scope.CONSULTATION_SERVICE_ADD, null);
            request.setParameter(FormSubmissionGuard.PARAMETER, token);
            EctConAddServiceController first = newController(EctConAddServiceController.class);
            EctConAddServiceController repeat = newController(EctConAddServiceController.class);

            assertThat(first.execute(request, response, "Cardiology FAKE")).isEqualTo(PageSupport.SUCCESS);
            request.removeAttribute("SERVADD");
            assertThat(repeat.execute(request, response, "Cardiology EDITED")).isEqualTo(FormSubmissionGuard.REFUSED_RESULT);

            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(request.getAttribute("formSubmissionMessageKey"))
                    .isEqualTo("global.formSubmission.unconfirmed");
            assertThat(request.getAttribute("SERVADD")).isNull();
            verify(services).persist(any(ConsultationServices.class));
            verifyNoMoreInteractions(services);
        }

        @Test
        @DisplayName("Add Service refuses a token this session did not issue and adds nothing")
        void shouldRefuseWithoutAdding_forATokenThisSessionDidNotIssue() throws Exception {
            ConsultationServiceDao services = createAndRegisterMock(ConsultationServiceDao.class);
            request.setParameter(FormSubmissionGuard.PARAMETER, FormSubmissionGuard.issue(
                    new org.springframework.mock.web.MockHttpSession(), FormSubmissionGuard.Scope.CONSULTATION_SERVICE_ADD, null));
            EctConAddServiceController action = newController(EctConAddServiceController.class);

            assertThat(action.execute(request, response, "Cardiology FAKE")).isEqualTo(FormSubmissionGuard.REFUSED_RESULT);

            assertThat(response.getStatus()).isEqualTo(409);
            verifyNoMoreInteractions(services);
        }

        @Test
        @DisplayName("Add Service refuses GET and HEAD and adds nothing")
        void shouldRefuseReadMethods_withoutAdding() throws Exception {
            ConsultationServiceDao services = createAndRegisterMock(ConsultationServiceDao.class);
            for (String method : List.of("GET", "HEAD")) {
                request.setMethod(method);
                response = new MockHttpServletResponse();
                EctConAddServiceController action = newController(EctConAddServiceController.class);

                DeclaredMethods.refuse(action, "execute", request, response);
                assertThat(response.getStatus()).isEqualTo(405);
                assertThat(response.getHeader("Allow")).isEqualTo("POST");
            }
            verifyNoMoreInteractions(services);
        }

        @Test
        @DisplayName("Delete Services inactivates the checked service and loads no service list")
        void shouldInactivateCheckedService_withoutLoadingTheServiceList() throws Exception {
            ConsultationServiceDao services = createAndRegisterMock(ConsultationServiceDao.class);
            ConsultationServices service = new ConsultationServices();
            service.setActive(ConsultationServiceDao.ACTIVE);
            when(services.find(Integer.valueOf(53))).thenReturn(service);
            EctConDeleteServicesController action = newController(EctConDeleteServicesController.class);
            EctConDeleteServicesForm form = new EctConDeleteServicesForm();
            form.setService(new String[] {"53"});

            assertThat(action.execute(form)).isEqualTo(PageSupport.SUCCESS);

            assertThat(service.getActive()).isEqualTo(ConsultationServiceDao.INACTIVE);
            verify(services).find(Integer.valueOf(53));
            verify(services).merge(service);
            verify(services, never()).findActive();
            verifyNoMoreInteractions(services);
        }

        @Test
        @DisplayName("Update Service Specialists replaces the service's consultants and touches no other service")
        void shouldReplaceServiceConsultants_withoutTouchingOtherServices() throws Exception {
            ServiceSpecialistsDao assignments = createAndRegisterMock(ServiceSpecialistsDao.class);
            ServiceSpecialists old = new ServiceSpecialists();
            old.setId(new ServiceSpecialistsPK(53, 9000));
            when(assignments.findByServiceId(53)).thenReturn(List.of(old));
            EctConDisplayServiceController action = newController(EctConDisplayServiceController.class);
            EctConDisplayServiceForm form = new EctConDisplayServiceForm();
            form.setServiceId("53");
            form.setSpecialists(new String[] {"9001"});

            assertThat(action.execute(form)).isEqualTo(PageSupport.SUCCESS);

            ArgumentCaptor<ServiceSpecialists> added = ArgumentCaptor.forClass(ServiceSpecialists.class);
            verify(assignments).findByServiceId(53);
            verify(assignments).remove(old.getId());
            verify(assignments).persist(added.capture());
            assertThat(added.getValue().getId().getServiceId()).isEqualTo(53);
            assertThat(added.getValue().getId().getSpecId()).isEqualTo(9001);
            verify(assignments, never()).findSpecialists(any());
        }

        @Test
        @DisplayName("Update Institution Department replaces the institution's departments only")
        void shouldReplaceInstitutionDepartments_withoutAnyServiceLookup() throws Exception {
            InstitutitionDepartmentDao links = createAndRegisterMock(InstitutitionDepartmentDao.class);
            when(links.findByInstitutionId(12)).thenReturn(List.of());
            EctConDisplayInstitutionController action = newController(EctConDisplayInstitutionController.class);
            EctConDisplayInstitutionForm form = new EctConDisplayInstitutionForm();
            form.setId("12");
            form.setSpecialists(new String[] {"4"});

            assertThat(action.execute(form)).isEqualTo(PageSupport.SUCCESS);

            verify(links).findByInstitutionId(12);
            verify(links).persist(any());
            verifyNoMoreInteractions(links);
        }
    }

    @Nested
    @DisplayName("institution and department editors")
    class DirectoryEditors {

        @Test
        @DisplayName("opening an institution only reads it and attempts no script file")
        void shouldOnlyReadTheInstitution_whenOpenedForEditing() throws Exception {
            InstitutionDao institutions = createAndRegisterMock(InstitutionDao.class);
            Institution institution = new Institution();
            institution.setName("FAKE Institution");
            when(institutions.find(12)).thenReturn(institution);
            EctConEditInstitutionsController action = newController(EctConEditInstitutionsController.class);
            EctConEditInstitutionsForm form = new EctConEditInstitutionsForm();
            form.setId("12");

            assertThat(executeWithoutFileWrites(action, form)).isEqualTo(PageSupport.SUCCESS);

            assertThat(request.getAttribute("name")).isEqualTo("FAKE Institution");
            assertThat(request.getAttribute("verd")).isNull();
            verify(institutions).find(12);
            verifyNoMoreInteractions(institutions);
        }

        @Test
        @DisplayName("deleting institutions removes each checked one and nothing else")
        void shouldRemoveCheckedInstitutions_withoutAnyServiceLookup() throws Exception {
            InstitutionDao institutions = createAndRegisterMock(InstitutionDao.class);
            EctConEditInstitutionsController action = newController(EctConEditInstitutionsController.class);
            EctConEditInstitutionsForm form = new EctConEditInstitutionsForm();
            form.setDelete("Delete");
            form.setInstitutions(new String[] {"12"});

            assertThat(executeWithoutFileWrites(action, form)).isEqualTo("delete");

            verify(institutions).remove((Object) 12);
            verifyNoMoreInteractions(institutions);
        }

        @Test
        @DisplayName("opening a department only reads it and attempts no script file")
        void shouldOnlyReadTheDepartment_whenOpenedForEditing() throws Exception {
            DepartmentDao departments = createAndRegisterMock(DepartmentDao.class);
            Department department = new Department();
            department.setName("FAKE Department");
            when(departments.find(4)).thenReturn(department);
            EctConEditDepartmentsController action = newController(EctConEditDepartmentsController.class);
            EctConEditDepartmentsForm form = new EctConEditDepartmentsForm();
            form.setId("4");

            assertThat(executeWithoutFileWrites(action, form)).isEqualTo(PageSupport.SUCCESS);

            assertThat(request.getAttribute("name")).isEqualTo("FAKE Department");
            assertThat(request.getAttribute("verd")).isNull();
            verify(departments).find(4);
            verifyNoMoreInteractions(departments);
        }

        @Test
        @DisplayName("deleting departments removes each checked one and nothing else")
        void shouldRemoveCheckedDepartments_withoutAnyServiceLookup() throws Exception {
            DepartmentDao departments = createAndRegisterMock(DepartmentDao.class);
            EctConEditDepartmentsController action = newController(EctConEditDepartmentsController.class);
            EctConEditDepartmentsForm form = new EctConEditDepartmentsForm();
            // The department editor's delete button reuses the consultant editor's label (EditDepartments.jsp).
            form.setDelete("Delete");
            form.setSpecialists(new String[] {"4"});

            assertThat(executeWithoutFileWrites(action, form)).isEqualTo("delete");

            verify(departments).remove((Object) 4);
            verifyNoMoreInteractions(departments);
        }
    }
}
