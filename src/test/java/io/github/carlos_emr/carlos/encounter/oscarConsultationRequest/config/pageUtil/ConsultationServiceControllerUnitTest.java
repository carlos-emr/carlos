/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.ConsultationServiceDao;
import io.github.carlos_emr.carlos.commn.dao.DepartmentDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.InstitutionDao;
import io.github.carlos_emr.carlos.commn.dao.InstitutitionDepartmentDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceSpecialistsDao;
import io.github.carlos_emr.carlos.commn.model.ConsultationServices;
import io.github.carlos_emr.carlos.commn.model.ServiceSpecialists;
import io.github.carlos_emr.carlos.commn.model.ServiceSpecialistsPK;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.CarlosConsultationConfigViewModel.AddServicePage;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.CarlosConsultationConfigViewModel.DisplayServicePage;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.CarlosConsultationConfigViewModel.EnableRequestResponsePage;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.CarlosConsultationConfigViewModel.ShowAllServicesPage;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.consultation.ReferralSpecialistService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;

/** The directory holds the FAKE service 53 with the specialist 9000. */
@Tag("unit")
@Tag("consultation")
class ConsultationServiceControllerUnitTest extends CarlosUnitTestBase {

    private static final String PAGES = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/";
    private static final String ADD = "/encounter/AddService";
    private static final String REFUSED = "/WEB-INF/jsp/common/formSubmissionRefused.jsp";

    private final ConsultationServiceDao services = mock(ConsultationServiceDao.class);
    private final ServiceSpecialistsDao assignments = mock(ServiceSpecialistsDao.class);
    private final ConsultationManager consultations = mock(ConsultationManager.class);
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final ConsultationServices stored = new ConsultationServices();
    private PageServletFixture pages;

    @BeforeEach
    void setUp() {
        stored.setServiceId(53);
        stored.setServiceDesc("FAKE Cardiology");
        stored.setActive(ConsultationServiceDao.ACTIVE);
        when(services.find((Object) 53)).thenReturn(stored);
        when(services.find(53)).thenReturn(stored);
        when(services.findForUpdate(53)).thenReturn(stored);
        ServiceSpecialists assignment = new ServiceSpecialists();
        assignment.setId(new ServiceSpecialistsPK(53, 9000));
        when(assignments.findByServiceId(53)).thenReturn(List.of(assignment));
        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        InstitutionDao institutions = mock(InstitutionDao.class);
        DepartmentDao departments = mock(DepartmentDao.class);
        ProfessionalSpecialistDao specialists = mock(ProfessionalSpecialistDao.class);
        ConsultationDirectoryPersister directory = new ConsultationDirectoryPersister(services, assignments,
                specialists, mock(ReferralSpecialistService.class),
                institutions, departments,
                mock(io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao.class),
                mock(org.springframework.transaction.PlatformTransactionManager.class));
        CarlosConsultationConfigViewModelAssembler config = new CarlosConsultationConfigViewModelAssembler(
                institutions, departments, mock(InstitutitionDepartmentDao.class), services, specialists,
                assignments, mock(EFormDao.class), mock(PropertyDao.class));
        pages = PageServletFixture.with(rights, ConsultationServiceController.class,
                () -> new ConsultationServiceController(services, directory, consultations, rights, config));
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    @ParameterizedTest
    @CsvSource(value = {"NULL,ShowAllServices", "'',ShowAllServices", "53,DisplayService"}, nullValues = "NULL")
    void shouldShowTheListOrOneService_byTheNumber(String id, String page) throws Exception {
        MockHttpServletRequest request = pages.signedIn("GET", "/encounter/ShowAllServices");
        if (id != null) {
            request.setParameter("serviceId", id);
        }

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(PAGES + page + ".jsp");

        if ("53".equals(id)) {
            assertThat(request.getAttribute("page")).isInstanceOf(DisplayServicePage.class);
            assertThat(((DisplayServicePage) request.getAttribute("page")).serviceId()).isEqualTo("53");
        } else {
            assertThat(request.getAttribute("page")).isInstanceOf(ShowAllServicesPage.class);
        }
    }

    @ParameterizedTest
    @CsvSource({"FAKE,400", "99999999999,400", "54,404"})
    void shouldAnswerAnError_forAServiceThatDoesNotExist(String id, int status) throws Exception {
        MockHttpServletRequest request = pages.signedIn("GET", "/encounter/ShowAllServices");
        request.setParameter("serviceId", id);

        assertThat(pages.send(request).getStatus()).isEqualTo(status);
    }

    @Test
    void shouldReplaceTheSpecialistsOfTheService_andLeaveOtherServicesAlone() throws Exception {
        MockHttpServletRequest request = post("/encounter/UpdateServiceSpecialists", "serviceId", "53", "specialists", "9001");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(PAGES + "ShowAllServices.jsp");

        verify(assignments).findByServiceId(53);
        verify(assignments).remove(new ServiceSpecialistsPK(53, 9000));
        ArgumentCaptor<ServiceSpecialists> added = ArgumentCaptor.forClass(ServiceSpecialists.class);
        verify(assignments).persist(added.capture());
        assertThat(added.getValue().getId()).isEqualTo(new ServiceSpecialistsPK(53, 9001));
        verifyNoMoreInteractions(assignments);
    }

    @Test
    void shouldLeaveNoSpecialist_whenNoneIsTicked() throws Exception {
        pages.send(post("/encounter/UpdateServiceSpecialists", "serviceId", "53", "specialists", ""));

        verify(assignments).remove(new ServiceSpecialistsPK(53, 9000));
        verify(assignments, never()).persist(any());
    }

    /** The page always sends the field: without it the form came incomplete, and nobody asked to remove everybody. */
    @Test
    void shouldKeepTheAssignments_whenTheListIsMissing() throws Exception {
        assertThat(pages.send(post("/encounter/UpdateServiceSpecialists", "serviceId", "53")).getStatus()).isEqualTo(400);

        verifyNoInteractions(assignments);
    }

    @ParameterizedTest
    @CsvSource({"53,FAKE,400", "FAKE,9001,400", "'',9001,400", "54,9001,404"})
    void shouldKeepTheAssignments_whenTheFormCannotBeRead(String service, String specialist, int status) throws Exception {
        MockHttpServletRequest request = post("/encounter/UpdateServiceSpecialists", "serviceId", service);
        request.setParameter("specialists", "", "9000", specialist);

        assertThat(pages.send(request).getStatus()).isEqualTo(status);

        verify(assignments, never()).remove(any(Object.class));
        verify(assignments, never()).persist(any());
    }

    @Test
    void shouldStoreOneServiceInUseAndNameIt_afterAdding() throws Exception {
        MockHttpServletRequest request = post(ADD, "service", "FAKE Neurology");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(PAGES + "AddService.jsp");

        ArgumentCaptor<ConsultationServices> saved = ArgumentCaptor.forClass(ConsultationServices.class);
        verify(services).persist(saved.capture());
        assertThat(saved.getValue().getServiceDesc()).isEqualTo("FAKE Neurology");
        assertThat(saved.getValue().getActive()).isEqualTo(ConsultationServiceDao.ACTIVE);
        assertThat(addedService(request)).isEqualTo("FAKE Neurology");
        verifyNoMoreInteractions(services);
    }

    @Test
    void shouldAddTheServiceOnce_whenTheSameFormIsSentAgain() throws Exception {
        doAnswer(call -> {
            call.<ConsultationServices>getArgument(0).setServiceId(53);
            return null;
        }).when(services).persist(any());
        MockHttpServletRequest first = post(ADD, "service", "FAKE Neurology", FormSubmissionGuard.PARAMETER, token());
        MockHttpServletRequest again = again(first);

        assertThat(pages.send(first).getForwardedUrl()).isEqualTo(PAGES + "AddService.jsp");
        assertThat(pages.send(again).getForwardedUrl()).isEqualTo(PAGES + "AddService.jsp");

        verify(services).persist(any());
        assertThat(addedService(again)).as("the service that was stored").isEqualTo("FAKE Cardiology");
    }

    @Test
    void shouldRefuseTheForm_whenItIsSentAgainWithAnotherName() throws Exception {
        doAnswer(call -> {
            call.<ConsultationServices>getArgument(0).setServiceId(53);
            return null;
        }).when(services).persist(any());
        MockHttpServletRequest first = post(ADD, "service", "FAKE Neurology", FormSubmissionGuard.PARAMETER, token());
        MockHttpServletRequest corrected = again(first);
        corrected.setParameter("service", "FAKE Nephrology");

        pages.send(first);
        assertThatItIsRefused(pages.send(corrected), corrected, "global.formSubmission.unconfirmed");

        verify(services).persist(any());
    }

    /** The width is that of the column; the database would cut the rest off without a word. */
    @Test
    void shouldShowTheNameAgain_whenItIsLongerThanItsColumn() throws Exception {
        MockHttpServletRequest request = post(ADD, "service", "1".repeat(256));

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(PAGES + "AddService.jsp");

        assertThat(request.getAttribute("actionErrors")).isEqualTo(List.of("Service exceeds the maximum length of 255"
                + " characters. Your entries have been kept; shorten the field and save again."));
        assertThat(((AddServicePage) request.getAttribute("page")).service()).isEqualTo("1".repeat(256));
        assertThat(addedService(request)).isNull();
        verifyNoInteractions(services);
    }

    @Test
    void shouldRefuseTheForm_whenNobodyKnowsWhatItStoredBefore() throws Exception {
        MockHttpServletRequest first = post(ADD, "service", "FAKE Neurology", FormSubmissionGuard.PARAMETER, token());
        MockHttpServletRequest again = again(first);

        pages.send(first);
        assertThatItIsRefused(pages.send(again), again, "global.formSubmission.unconfirmed");

        verify(services).persist(any());
    }

    @Test
    void shouldRefuseTheForm_whenTheServiceItStoredIsGone() throws Exception {
        doAnswer(call -> {
            call.<ConsultationServices>getArgument(0).setServiceId(54);
            return null;
        }).when(services).persist(any());
        MockHttpServletRequest first = post(ADD, "service", "FAKE Neurology", FormSubmissionGuard.PARAMETER, token());
        MockHttpServletRequest again = again(first);

        pages.send(first);
        assertThatItIsRefused(pages.send(again), again, "global.formSubmission.unconfirmed");
    }

    @Test
    void shouldRefuseTheForm_ofAnotherSession() throws Exception {
        session = new MockHttpSession();
        String token = token();
        session = new MockHttpSession();
        MockHttpServletRequest request = post(ADD, "service", "FAKE Neurology", FormSubmissionGuard.PARAMETER, token);

        assertThatItIsRefused(pages.send(request), request, "global.formSubmission.stale");

        verifyNoInteractions(services);
    }

    private static void assertThatItIsRefused(MockHttpServletResponse response, MockHttpServletRequest request,
                                              String message) {
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getForwardedUrl()).isEqualTo(REFUSED);
        assertThat(request.getAttribute("formSubmissionMessageKey")).isEqualTo(message);
        assertThat(addedService(request)).isNull();
    }

    @Test
    void shouldTakeTheTickedServicesOutOfUse_only() throws Exception {
        MockHttpServletRequest request = post("/encounter/DelService");
        request.setParameter("service", "53", "54");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(PAGES + "DeleteServices.jsp");

        assertThat(stored.getActive()).isEqualTo(ConsultationServiceDao.INACTIVE);
        verify(services).findForUpdate(53);
        verify(services).findForUpdate(54);
        verify(services).merge(stored);
        verify(services).findActive();
        verifyNoMoreInteractions(services);
    }

    @Test
    void shouldLeaveEveryServiceInUse_whenOneNumberIsNotReadable() throws Exception {
        MockHttpServletRequest request = post("/encounter/DelService");
        request.setParameter("service", "53", "FAKE");

        assertThat(pages.send(request).getStatus()).isEqualTo(400);

        assertThat(stored.getActive()).isEqualTo(ConsultationServiceDao.ACTIVE);
    }

    @ParameterizedTest
    @CsvSource(value = {"true,true,true,true", "true,NULL,true,false", "NULL,true,false,true", "NULL,NULL,false,false"},
            nullValues = "NULL")
    void shouldSwitchRequestsAndResponses_asTicked(String request, String response, boolean requests, boolean responses)
            throws Exception {
        MockHttpServletRequest form = post("/encounter/EnableConRequestResponse");
        if (request != null) {
            form.setParameter("consultRequestEnabled", request);
        }
        if (response != null) {
            form.setParameter("consultResponseEnabled", response);
        }

        assertThat(pages.send(form).getForwardedUrl()).isEqualTo(PAGES + "EnableRequestResponse.jsp");

        verify(consultations).enableConsultRequestResponse(requests, responses);
        assertThat(((EnableRequestResponsePage) form.getAttribute("page")).updated()).isTrue();
    }

    /** The clinical right to consultations and the right to read the administration do not allow a change. */
    @ParameterizedTest
    @ValueSource(strings = {"/encounter/UpdateServiceSpecialists", ADD, "/encounter/DelService",
            "/encounter/EnableConRequestResponse"})
    void shouldRefuse_withoutTheRightToChangeTheDirectory(String address) throws Exception {
        when(rights.hasPrivilege(any(), eq("_admin"), eq("w"), any())).thenReturn(false);
        when(rights.hasPrivilege(any(), eq("_admin.consult"), eq("w"), any())).thenReturn(false);

        // The numbers are not readable: the refusal comes first.
        assertThat(pages.send(post(address, "serviceId", "FAKE", "service", "FAKE")).getStatus()).isEqualTo(403);

        verify(rights).hasPrivilege(any(), eq("_admin"), eq("w"), any());
        verify(rights).hasPrivilege(any(), eq("_admin.consult"), eq("w"), any());
        verifyNoInteractions(services, assignments, consultations);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/encounter/UpdateServiceSpecialists", ADD, "/encounter/DelService",
            "/encounter/EnableConRequestResponse"})
    void shouldTakeOnlyAPost_forAChange(String address) throws Exception {
        for (String method : List.of("GET", "HEAD", "PUT")) {
            MockHttpServletRequest request = pages.signedIn(method, address);
            request.setParameter("serviceId", "53");
            request.setParameter("service", "53");

            MockHttpServletResponse response = pages.send(request);

            assertThat(response.getStatus()).as(method).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
        }
        verifyNoInteractions(services, assignments, consultations);
    }

    @Test
    void shouldAskForTheRightToConsultations_beforeItShowsTheServices() throws Exception {
        when(rights.hasPrivilege(any(), eq("_con"), eq("r"), any())).thenReturn(false);

        assertThat(pages.send(pages.signedIn("GET", "/encounter/ShowAllServices")).getStatus()).isEqualTo(403);

        verifyNoInteractions(services, assignments);
    }

    @Test
    void shouldAskForTheRightToAdministerConsultations_beforeItShowsTheServices() throws Exception {
        when(rights.hasPrivilege(any(), eq("_admin"), eq("r"), any())).thenReturn(false);
        when(rights.hasPrivilege(any(), eq("_admin.consult"), eq("r"), any())).thenReturn(false);

        assertThat(pages.send(pages.signedIn("GET", "/encounter/ShowAllServices")).getStatus()).isEqualTo(403);

        verifyNoInteractions(services, assignments);
    }

    private MockHttpSession session = new MockHttpSession();

    private String token() {
        return FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.CONSULTATION_SERVICE_ADD, null);
    }

    private MockHttpServletRequest post(String address, String... fields) {
        MockHttpServletRequest request = pages.request("POST", address);
        PageServletFixture.signIn(session);
        request.setSession(session);
        for (int i = 0; i < fields.length; i += 2) {
            request.setParameter(fields[i], fields[i + 1]);
        }
        return request;
    }

    /** The same form, sent once more. */
    private MockHttpServletRequest again(MockHttpServletRequest first) {
        return post(first.getServletPath(), "service", first.getParameter("service"), FormSubmissionGuard.PARAMETER,
                first.getParameter(FormSubmissionGuard.PARAMETER));
    }

    private static String addedService(MockHttpServletRequest request) {
        return request.getAttribute("page") instanceof AddServicePage page ? page.added() : null;
    }
}
