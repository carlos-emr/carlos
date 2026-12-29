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

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.ConsultationServiceDao;
import io.github.carlos_emr.carlos.commn.dao.DepartmentDao;
import io.github.carlos_emr.carlos.commn.dao.InstitutionDao;
import io.github.carlos_emr.carlos.commn.dao.InstitutitionDepartmentDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceSpecialistsDao;
import io.github.carlos_emr.carlos.commn.model.ConsultationServices;
import io.github.carlos_emr.carlos.commn.model.Department;
import io.github.carlos_emr.carlos.commn.model.Institution;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.commn.model.ServiceSpecialists;
import io.github.carlos_emr.carlos.commn.model.ServiceSpecialistsPK;
import io.github.carlos_emr.carlos.managers.ProfessionalSpecialistsManager;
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
import org.springframework.ui.ExtendedModelMap;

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
            EctConAddServiceForm form = new EctConAddServiceForm();
            form.setService("Cardiology FAKE");

            assertThat(action.execute(request, response, form)).isEqualTo(PageSupport.SUCCESS);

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
            EctConAddServiceForm form = new EctConAddServiceForm();
            form.setService("Cardiology FAKE");
            EctConAddServiceController repeat = newController(EctConAddServiceController.class);
            EctConAddServiceForm repeatForm = new EctConAddServiceForm();
            // The repeat carries an edited name; the confirmation still names what was saved.
            repeatForm.setService("Cardiology EDITED");

            assertThat(first.execute(request, response, form)).isEqualTo(PageSupport.SUCCESS);
            request.removeAttribute("SERVADD");
            assertThat(repeat.execute(request, response, repeatForm)).isEqualTo(PageSupport.SUCCESS);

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
            EctConAddServiceForm form = new EctConAddServiceForm();
            form.setService("Cardiology FAKE");
            EctConAddServiceController repeat = newController(EctConAddServiceController.class);
            EctConAddServiceForm repeatForm = new EctConAddServiceForm();
            repeatForm.setService("Cardiology EDITED");

            assertThat(first.execute(request, response, form)).isEqualTo(PageSupport.SUCCESS);
            request.removeAttribute("SERVADD");
            assertThat(repeat.execute(request, response, repeatForm)).isEqualTo(FormSubmissionGuard.REFUSED_RESULT);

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
            EctConAddServiceForm form = new EctConAddServiceForm();
            form.setService("Cardiology FAKE");

            assertThat(action.execute(request, response, form)).isEqualTo(FormSubmissionGuard.REFUSED_RESULT);

            assertThat(response.getStatus()).isEqualTo(409);
            verifyNoMoreInteractions(services);
        }

        @Test
        @DisplayName("Add Service refuses GET and HEAD and adds nothing")
        void shouldRefuseReadMethods_withoutAdding() throws Exception {
            ConsultationServiceDao services = createAndRegisterMock(ConsultationServiceDao.class);
            for (String method : List.of("GET", "HEAD")) {
                request.setMethod(method);
                EctConAddServiceController action = newController(EctConAddServiceController.class);
                EctConAddServiceForm form = new EctConAddServiceForm();
                form.setService("Cardiology FAKE");

                assertThat(action.execute(request, response, form)).isEqualTo(PageSupport.NONE);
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

            assertThat(action.execute(request, response, form)).isEqualTo(PageSupport.SUCCESS);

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

            assertThat(action.execute(request, response, form)).isEqualTo(PageSupport.SUCCESS);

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

            assertThat(action.execute(request, response, form)).isEqualTo(PageSupport.SUCCESS);

            verify(links).findByInstitutionId(12);
            verify(links).persist(any());
            verifyNoMoreInteractions(links);
        }
    }

    @Nested
    @DisplayName("consultant editor")
    class ConsultantEditor {
        /** The form of the controller that was made last. */
        private EctConAddSpecialistForm lastForm;


        private EctConAddSpecialistController newForm() {
            var form = newController(EctConAddSpecialistController.class);
            lastForm = new EctConAddSpecialistForm();
            lastForm.setWhichType(1);
            lastForm.setLastName("FAKE-Last");
            lastForm.setInstitution("0");
            lastForm.setDepartment("0");
            lastForm.setHideFromView(false);
            return form;
        }

        @org.junit.jupiter.params.ParameterizedTest
        @org.junit.jupiter.params.provider.CsvSource({"6045550100,+16045550100", "(604) 555-0100,+16045550100", "1-604-555-0100 x22,+16045550100;ext=22"})
        void shouldSaveTheStoredForm_forEachUsualStyle(String posted, String stored) throws Exception {
            createAndRegisterMock(ProfessionalSpecialistDao.class);
            var manager = createAndRegisterMock(ProfessionalSpecialistsManager.class);
            request.setParameter("phone", posted);
            var action = newForm();
            lastForm.setPhone(posted);
            assertThat(action.execute(request, response, lastForm, new ExtendedModelMap(), PageRequests.messages())).isEqualTo(PageSupport.SUCCESS);
            var specialist = ArgumentCaptor.forClass(ProfessionalSpecialist.class);
            verify(manager).saveProfessionalSpecialist(any(), specialist.capture());
            assertThat(specialist.getValue().phoneNumberAsNumber().stored()).isEqualTo(stored);
        }

        @Test
        void shouldRefuseAndSaveNothing_whenAChangedValueIsNotANumber() throws Exception {
            var dao = createAndRegisterMock(ProfessionalSpecialistDao.class);
            var manager = createAndRegisterMock(ProfessionalSpecialistsManager.class);
            var action = newForm();
            request.setParameter("fax", "604-555-0100 (mom)");
            request.setParameter("firstName", "FAKE-Posted");
            lastForm.setFax(request.getParameter("fax"));
            assertThat(action.execute(request, response, lastForm, new ExtendedModelMap(), PageRequests.messages())).isEqualTo("phoneError");
            assertThat(request.getAttribute("phoneFormErrors").toString()).contains("fax");
            assertThat(request.getParameter("firstName")).isEqualTo("FAKE-Posted");
            org.mockito.Mockito.verifyNoInteractions(manager, dao);
        }

        /** The widths are those of the professionalSpecialists columns. */
        @org.junit.jupiter.params.ParameterizedTest
        @org.junit.jupiter.params.provider.CsvSource({"referralNo,6,Billing No. (OHIP/MSP)", "firstName,32,First Name",
                "lastName,32,Last Name", "proLetters,20,Professional Letters", "address,255,Address",
                "website,128,Website", "email,128,Email"})
        void shouldRefuseAndKeepTheEntries_whenAValueIsLongerThanItsColumn(String field, int width, String label)
                throws Exception {
            var dao = createAndRegisterMock(ProfessionalSpecialistDao.class);
            var manager = createAndRegisterMock(ProfessionalSpecialistsManager.class);
            when(dao.find(Integer.valueOf(7))).thenReturn(new ProfessionalSpecialist());
            for (int whichType : new int[]{1, 2}) {
                var action = newForm();
                PageMessages messages = PageRequests.messages();
                lastForm.setWhichType(whichType);
                lastForm.setSpecId(whichType == 2 ? "7" : "");
                lastForm.setFirstName("FAKE-First");
                lastForm.setLastName("FAKE-Last");
                var entry = new org.springframework.beans.BeanWrapperImpl(lastForm);
                entry.setPropertyValue(field, "1".repeat(width + 1));

                assertThat(action.execute(request, response, lastForm, new ExtendedModelMap(), messages)).isEqualTo(PageSupport.SUCCESS);

                assertThat(messages.errors()).isEqualTo(List.of(label + " exceeds the maximum length of " + width
                        + " characters. Your entries have been kept; shorten the field and save again."));
                assertThat(request.getAttribute("Added")).isNull();
                org.mockito.Mockito.verifyNoInteractions(manager);
                // AddSpecialist.jsp fills its two name boxes from these, everything else from the action itself.
                assertThat(request.getAttribute("fName")).isEqualTo(entry.getPropertyValue("firstName"));
                assertThat(request.getAttribute("lName")).isEqualTo(entry.getPropertyValue("lastName"));
                assertThat(entry.getPropertyValue(field)).isEqualTo("1".repeat(width + 1));
            }
        }

        /** The page fills its two name boxes from these request attributes and would otherwise post them back empty. */
        @org.junit.jupiter.params.ParameterizedTest
        @org.junit.jupiter.params.provider.CsvSource({"1,12-34,refnoinvalid", "2,12-34,refnoinvalid",
                "1,123456,refnoinuse", "2,123456,refnoinuse"})
        void shouldKeepTheNames_whenTheReferralNumberIsRefused(int whichType, String referralNo, String reason)
                throws Exception {
            var otherSpecialist = new ProfessionalSpecialist();
            org.springframework.test.util.ReflectionTestUtils.setField(otherSpecialist, "id", 8);
            var dao = createAndRegisterMock(ProfessionalSpecialistDao.class);
            var manager = createAndRegisterMock(ProfessionalSpecialistsManager.class);
            when(dao.find(Integer.valueOf(7))).thenReturn(new ProfessionalSpecialist());
            when(dao.getByReferralNo("123456")).thenReturn(otherSpecialist);
            var action = newForm();
            lastForm.setWhichType(whichType);
            lastForm.setSpecId(whichType == 2 ? "7" : "");
            lastForm.setFirstName("FAKE-First");
            lastForm.setReferralNo(referralNo);

            assertThat(action.execute(request, response, lastForm, new ExtendedModelMap(), PageRequests.messages())).isEqualTo(PageSupport.SUCCESS);

            assertThat(request.getAttribute(reason)).isEqualTo(true);
            assertThat(request.getAttribute("fName")).isEqualTo("FAKE-First");
            assertThat(request.getAttribute("lName")).isEqualTo("FAKE-Last");
            assertThat(lastForm.getSpecId()).isEqualTo(whichType == 2 ? "7" : "");
            org.mockito.Mockito.verifyNoInteractions(manager);
        }

        /** The lists show a specialist by the last name, so one without it cannot be found or opened again. */
        @org.junit.jupiter.params.ParameterizedTest
        @org.junit.jupiter.params.provider.CsvSource(value = {"1,NULL", "1,''", "1,'  '", "2,NULL", "2,''", "2,'  '"},
                nullValues = "NULL")
        void shouldRefuseAndKeepTheEntries_whenTheLastNameIsBlank(int whichType, String lastName) throws Exception {
            var stored = new ProfessionalSpecialist();
            stored.setLastName("FAKE-Stored");
            var dao = createAndRegisterMock(ProfessionalSpecialistDao.class);
            var manager = createAndRegisterMock(ProfessionalSpecialistsManager.class);
            when(dao.find(Integer.valueOf(7))).thenReturn(stored);
            var action = newForm();
            PageMessages messages = PageRequests.messages();
            lastForm.setWhichType(whichType);
            lastForm.setSpecId(whichType == 2 ? "7" : "");
            lastForm.setFirstName("FAKE-First");
            lastForm.setLastName(lastName);

            assertThat(action.execute(request, response, lastForm, new ExtendedModelMap(), messages)).isEqualTo(PageSupport.SUCCESS);

            assertThat(messages.errors())
                    .isEqualTo(List.of("Please enter a last name. Nothing was saved."));
            assertThat(request.getAttribute("fName")).isEqualTo("FAKE-First");
            assertThat(request.getAttribute("Added")).isNull();
            org.mockito.Mockito.verifyNoInteractions(manager);
        }

        /** A list that has no option for the stored value posts nothing at all. */
        @org.junit.jupiter.params.ParameterizedTest
        @org.junit.jupiter.params.provider.CsvSource({",,3,5", "3,,3,5", "4,0,4,0", "0,0,0,0", "3,6,3,6"})
        void shouldKeepTheStoredInstitutionAndDepartment_whenTheListsPostNone(String institution, String department,
                Integer savedInstitution, Integer savedDepartment) throws Exception {
            var stored = new ProfessionalSpecialist();
            stored.setInstitutionId(3);
            stored.setDepartmentId(5);
            var dao = createAndRegisterMock(ProfessionalSpecialistDao.class);
            var manager = createAndRegisterMock(ProfessionalSpecialistsManager.class);
            when(dao.find(Integer.valueOf(7))).thenReturn(stored);
            var action = newForm();
            lastForm.setWhichType(2);
            lastForm.setSpecId("7");
            lastForm.setInstitution(institution);
            lastForm.setDepartment(department);

            assertThat(action.execute(request, response, lastForm, new ExtendedModelMap(), PageRequests.messages())).isEqualTo("edited");

            var saved = ArgumentCaptor.forClass(ProfessionalSpecialist.class);
            verify(manager).saveProfessionalSpecialist(any(), saved.capture());
            assertThat(saved.getValue().getInstitutionId()).isEqualTo(savedInstitution);
            assertThat(saved.getValue().getDepartmentId()).isEqualTo(savedDepartment);
        }

        @org.junit.jupiter.params.ParameterizedTest
        @org.junit.jupiter.params.provider.CsvSource({"referralNo,6", "firstName,32", "lastName,32", "proLetters,20",
                "address,255", "website,128", "email,128"})
        void shouldSaveAndSayNothingElse_whenAValueJustFitsItsColumn(String field, int width) throws Exception {
            createAndRegisterMock(ProfessionalSpecialistDao.class);
            var manager = createAndRegisterMock(ProfessionalSpecialistsManager.class);
            var action = newForm();
            PageMessages messages = PageRequests.messages();
            // Blanks around a value are not stored.
            new org.springframework.beans.BeanWrapperImpl(lastForm)
                    .setPropertyValue(field, "referralNo".equals(field) ? "1".repeat(width) : " " + "1".repeat(width) + " ");

            assertThat(action.execute(request, response, lastForm, new ExtendedModelMap(), messages)).isEqualTo(PageSupport.SUCCESS);

            assertThat(messages.errors()).isEmpty();
            verify(manager).saveProfessionalSpecialist(any(), any());
        }

        @Test
        void shouldWriteNoContactField_whenNoneWasChanged() throws Exception {
            var dao = createAndRegisterMock(ProfessionalSpecialistDao.class);
            createAndRegisterMock(ProfessionalSpecialistsManager.class);
            var existing = org.mockito.Mockito.spy(new ProfessionalSpecialist());
            org.springframework.test.util.ReflectionTestUtils.setField(existing, "phoneNumber", "legacy");
            when(dao.find(Integer.valueOf(7))).thenReturn(existing);
            request.setParameter("phone", "legacy");
            request.setParameter("fax", "");
            var action = newForm();
            lastForm.setPhone("legacy");
            lastForm.setWhichType(2);
            lastForm.setSpecId("7");
            assertThat(action.execute(request, response, lastForm, new ExtendedModelMap(), PageRequests.messages())).isEqualTo("edited");
            assertThat(request.getAttribute("Added")).isEqualTo("FAKE-Last");
            assertThat(existing.getFaxNumber()).isNull();
            verify(existing, never()).setPhoneNumber(any());
            verify(existing, never()).setFaxNumber(any());
        }

        @Test
        @DisplayName("opening a consultant only reads it and attempts no script file")
        void shouldOnlyReadTheConsultant_whenOpenedForEditing() throws Exception {
            ProfessionalSpecialistDao specialists = createAndRegisterMock(ProfessionalSpecialistDao.class);
            ProfessionalSpecialist consultant = new ProfessionalSpecialist();
            consultant.setFirstName("Ann");
            consultant.setLastName("FAKE-Consultant");
            consultant.setPhoneNumber("555-0150");
            when(specialists.find(7)).thenReturn(consultant);
            EctConEditSpecialistsController action = newController(EctConEditSpecialistsController.class);
            EctConEditSpecialistsForm form = new EctConEditSpecialistsForm();
            form.setSpecId("7");

            assertThat(executeWithoutFileWrites(action, form)).isEqualTo(PageSupport.SUCCESS);

            assertThat(request.getAttribute("lName")).isEqualTo("FAKE-Consultant");
            assertThat(request.getAttribute("phone")).isEqualTo("555-0150");
            assertThat(request.getAttribute("specId")).isEqualTo("7");
            assertThat(request.getAttribute("upd")).isEqualTo(0);
            // "verd" carried makeFile()'s result, which no page read; the write itself is ruled out above.
            assertThat(request.getAttribute("verd")).isNull();
            verify(specialists).find(7);
            verifyNoMoreInteractions(specialists);
        }

        @Test
        @DisplayName("deleting consultants soft-deletes each checked one and nothing else")
        void shouldSoftDeleteCheckedConsultants_withoutAnyServiceLookup() throws Exception {
            ProfessionalSpecialistDao specialists = createAndRegisterMock(ProfessionalSpecialistDao.class);
            ProfessionalSpecialist consultant = new ProfessionalSpecialist();
            when(specialists.find(7)).thenReturn(consultant);
            EctConEditSpecialistsController action = newController(EctConEditSpecialistsController.class);
            EctConEditSpecialistsForm form = new EctConEditSpecialistsForm();
            form.setDelete("Delete");
            form.setSpecialists(new String[] {"7"});

            assertThat(executeWithoutFileWrites(action, form)).isEqualTo("delete");

            assertThat(consultant.isDeleted()).isTrue();
            verify(specialists).find(7);
            verify(specialists).merge(consultant);
            verifyNoMoreInteractions(specialists);
        }

        @Test
        @DisplayName("saving an edited consultant goes through the manager and loads no service list")
        void shouldSaveEditedConsultant_withoutLoadingTheServiceList() throws Exception {
            ProfessionalSpecialistDao specialists = createAndRegisterMock(ProfessionalSpecialistDao.class);
            ProfessionalSpecialistsManager manager = createAndRegisterMock(ProfessionalSpecialistsManager.class);
            ProfessionalSpecialist consultant = new ProfessionalSpecialist();
            when(specialists.find(Integer.valueOf(7))).thenReturn(consultant);
            EctConAddSpecialistController action = newController(EctConAddSpecialistController.class);
            EctConAddSpecialistForm form = new EctConAddSpecialistForm();
            form.setWhichType(2);
            form.setSpecId("7");
            form.setFirstName("Ann");
            form.setLastName("FAKE-Consultant");
            request.setParameter("phone", "604-555-0152");
            form.setPhone("604-555-0152");
            form.setInstitution("0");
            form.setDepartment("0");
            // AddSpecialist.jsp always posts these selects; the action unboxes hideFromView.
            form.setHideFromView(Boolean.FALSE);

            // An emptied form that no longer names the consultant would fail on the next Update.
            assertThat(action.execute(request, response, form, new ExtendedModelMap(), PageRequests.messages())).isEqualTo("edited");

            verify(specialists).find(Integer.valueOf(7));
            verify(specialists).detach(consultant);
            verify(manager).saveProfessionalSpecialist(any(LoggedInInfo.class), eq(consultant));
            verifyNoMoreInteractions(specialists, manager);
            assertThat(consultant.getPhoneNumber()).isEqualTo("604-555-0152");
            assertThat(request.getAttribute("Added")).isEqualTo("Ann FAKE-Consultant");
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
