/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.InstanceOfAssertFactories.list;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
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
import org.junit.jupiter.params.provider.ValueSource;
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
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.CarlosConsultationConfigViewModel.AddSpecialistPage;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.CarlosConsultationConfigViewModel.EditSpecialistsPage;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.consultation.ReferralSpecialistService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;

/** The editor of the consultation directory, which holds the FAKE specialist 7. */
@Tag("unit")
@Tag("consultation")
class ConsultationSpecialistControllerUnitTest extends CarlosUnitTestBase {

    private static final String ADD = "/encounter/AddSpecialist";
    private static final String UPDATE = "/encounter/UpdateSpecialist";
    private static final String FORM = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/AddSpecialist.jsp";
    private static final String LIST = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/EditSpecialists.jsp";

    private static final ConsultationSpecialistForm NEXT = new ConsultationSpecialistForm(null, null, null, null, null,
            null, null, null, null, null, null, null, null, null, null, 3, 5, true, 9);

    private final ProfessionalSpecialistDao directory = mock(ProfessionalSpecialistDao.class);
    private final ReferralSpecialistService writer = mock(ReferralSpecialistService.class);
    private final ProfessionalSpecialist stored = specialist(7);
    private PageServletFixture pages;

    @BeforeEach
    void setUp() {
        when(directory.find(7)).thenReturn(stored);
        when(directory.findForUpdate(7)).thenReturn(stored);
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        ConsultationServiceDao services = mock(ConsultationServiceDao.class);
        ServiceSpecialistsDao serviceSpecialists = mock(ServiceSpecialistsDao.class);
        InstitutionDao institutions = mock(InstitutionDao.class);
        DepartmentDao departments = mock(DepartmentDao.class);
        CarlosConsultationConfigViewModelAssembler config = new CarlosConsultationConfigViewModelAssembler(
                institutions, departments, mock(InstitutitionDepartmentDao.class), services, directory,
                serviceSpecialists, mock(EFormDao.class), mock(PropertyDao.class));
        pages = PageServletFixture.with(rights, ConsultationSpecialistController.class,
                () -> new ConsultationSpecialistController(directory, new ConsultationDirectoryPersister(
                        services, serviceSpecialists, directory, writer,
                        institutions, departments,
                        mock(io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao.class),
                        mock(org.springframework.transaction.PlatformTransactionManager.class)), config));
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    @Test
    void shouldShowTheStoredValues_whenASpecialistIsOpened() throws Exception {
        stored.setPhoneNumber("555-0150");
        MockHttpServletRequest request = pages.signedIn("GET", "/encounter/EditSpecialists");
        request.setParameter("specId", "7");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(FORM);

        assertThat(shown(request, "lastName")).isEqualTo("FAKE-Last7");
        assertThat(shown(request, "phone")).isEqualTo("555-0150");
        assertThat(formPage(request).specId()).isEqualTo(7);
    }

    @ParameterizedTest
    @CsvSource({"GET,/encounter/EditSpecialists,8,404", "POST,/encounter/UpdateSpecialist,8,404",
            "GET,/encounter/EditSpecialists,FAKE,400", "POST,/encounter/UpdateSpecialist,FAKE,400"})
    void shouldAnswerAnError_forASpecialistThatDoesNotExist(String method, String address, String id, int status)
            throws Exception {
        MockHttpServletRequest request = "GET".equals(method) ? pages.signedIn(method, address) : filledIn(address);
        request.setParameter("specId", id);

        assertThat(pages.send(request).getStatus()).isEqualTo(status);

        verifyNoInteractions(writer);
    }

    /** A page from before an upgrade sends the choice of the operation as a field. */
    @Test
    void shouldAddNobody_whenTheFormChoosesTheOperation() throws Exception {
        MockHttpServletRequest request = filledIn(ADD);
        request.setParameter("whichType", "2");
        request.setParameter("specId", "7");

        assertThat(pages.send(request).getStatus()).isEqualTo(400);

        verifyNoInteractions(writer);
    }

    @Test
    void shouldNameTheSpecialistAndOfferAFormForTheNextOne_afterAdding() throws Exception {
        MockHttpServletRequest request = filledIn(ADD);
        request.setParameter("firstName", "FAKE-First");
        clinic(request);

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(FORM);

        assertThat(added(request)).isEqualTo("FAKE-First FAKE-Last");
        assertThat(formPage(request).specialist()).as("another one of the same clinic").isEqualTo(NEXT);
        assertThat(saved().getFirstName()).isEqualTo("FAKE-First");
    }

    private static void clinic(MockHttpServletRequest request) {
        request.setParameter("institution", "3");
        request.setParameter("department", "5");
        request.setParameter("hideFromView", "true");
        request.setParameter("eformId", "9");
    }

    /** A second click, or a reload of the page that the first one answered with. */
    @Test
    void shouldAddTheSpecialistOnce_whenTheSameFormIsSentAgain() throws Exception {
        MockHttpServletRequest first = firstOfTwo();
        clinic(first);
        MockHttpServletRequest again = secondOf(first);
        clinic(again);

        pages.send(first);
        assertThat(pages.send(again).getForwardedUrl()).isEqualTo(FORM);

        verify(writer, times(1)).saveProfessionalSpecialist(any(), any());
        assertThat(added(again)).as("the specialist that was stored").isEqualTo("FAKE-Last7");
        assertThat(formPage(again).specialist()).isEqualTo(NEXT);
    }

    /** Corrected and sent again before the first answer came: the page must not confirm what was never stored. */
    @ParameterizedTest
    @CsvSource({"fax,604-555-0101", "lastName,FAKE-Corrected"})
    void shouldRefuseTheForm_whenItIsSentAgainWithOtherValues(String field, String value) throws Exception {
        MockHttpServletRequest first = firstOfTwo();
        MockHttpServletRequest corrected = secondOf(first);
        corrected.setParameter(field, value);

        pages.send(first);
        MockHttpServletResponse answer = pages.send(corrected);

        assertThat(answer.getStatus()).isEqualTo(409);
        assertThat(answer.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/common/formSubmissionRefused.jsp");
        assertThat(added(corrected)).isNull();
        verify(writer, times(1)).saveProfessionalSpecialist(any(), any());
    }

    private MockHttpServletRequest firstOfTwo() {
        doAnswer(call -> {
            ReflectionTestUtils.setField(call.<ProfessionalSpecialist>getArgument(1), "id", 7);
            return null;
        }).when(writer).saveProfessionalSpecialist(any(), any());
        MockHttpServletRequest first = filledIn(ADD);
        first.setParameter(FormSubmissionGuard.PARAMETER, FormSubmissionGuard.issue(first.getSession(),
                FormSubmissionGuard.Scope.CONSULTATION_SPECIALIST_ADD, null));
        return first;
    }

    private MockHttpServletRequest secondOf(MockHttpServletRequest first) {
        MockHttpServletRequest second = filledIn(ADD);
        second.setSession(first.getSession());
        second.setParameter(FormSubmissionGuard.PARAMETER, first.getParameter(FormSubmissionGuard.PARAMETER));
        return second;
    }

    @Test
    void shouldNameTheSpecialistAndReturnToTheList_afterAnUpdate() throws Exception {
        MockHttpServletRequest request = filledIn(UPDATE);

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(LIST);

        assertThat(added(request)).isEqualTo("FAKE-Last");
        assertThat(saved()).isSameAs(stored);
    }

    @ParameterizedTest
    @CsvSource({"6045550100,+16045550100", "(604) 555-0100,+16045550100", "1-604-555-0100 x22,+16045550100;ext=22"})
    void shouldStoreOnePhoneNumber_forEveryUsualStyle(String posted, String number) throws Exception {
        MockHttpServletRequest request = filledIn(ADD);
        request.setParameter("phone", posted);

        pages.send(request);

        assertThat(saved().phoneNumberAsNumber().stored()).isEqualTo(number);
    }

    @Test
    void shouldKeepAnOldText_whenThePhoneNumberIsNotChanged() throws Exception {
        ReflectionTestUtils.setField(stored, "phoneNumber", "ask the FAKE desk");
        MockHttpServletRequest request = filledIn(UPDATE);
        request.setParameter("phone", "ask the FAKE desk");

        pages.send(request);

        assertThat(saved().getPhoneNumber()).isEqualTo("ask the FAKE desk");
        assertThat(saved().getFaxNumber()).isNull();
    }

    @Test
    void shouldSaveNothing_whenANewPhoneNumberIsNotReadable() throws Exception {
        MockHttpServletRequest request = filledIn(ADD);
        request.setParameter("fax", "604-555-0100 (mom)");

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/common/phoneFormError.jsp");
        verifyNoInteractions(writer);
    }

    /** The widths are those of the columns. */
    @ParameterizedTest
    @CsvSource({"referralNo,6,Billing No. (OHIP/MSP)", "firstName,32,First Name", "lastName,32,Last Name",
            "proLetters,20,Professional Letters", "address,255,Address", "website,128,Website", "email,128,Email"})
    void shouldShowTheEntriesAgain_whenAValueIsLongerThanItsColumn(String field, int width, String label) throws Exception {
        for (String address : List.of(ADD, UPDATE)) {
            MockHttpServletRequest request = filledIn(address);
            request.setParameter(field, "1".repeat(width + 1));

            assertThat(pages.send(request).getForwardedUrl()).isEqualTo(FORM);

            assertThat(request.getAttribute("actionErrors")).asInstanceOf(list(String.class))
                    .containsExactly(label + " exceeds the maximum length of " + width
                            + " characters. Your entries have been kept; shorten the field and save again.");
            assertThat(shown(request, field)).isEqualTo("1".repeat(width + 1));
            assertThat(added(request)).isNull();
        }
        verifyNoInteractions(writer);
    }

    @ParameterizedTest
    @CsvSource({"referralNo,6", "firstName,32", "lastName,32", "proLetters,20", "address,255", "website,128", "email,128"})
    void shouldSave_whenAValueJustFitsItsColumn(String field, int width) throws Exception {
        MockHttpServletRequest request = filledIn(ADD);
        // Blanks around a value are not stored. A referral number may have none.
        request.setParameter(field, "referralNo".equals(field) ? "1".repeat(width) : " " + "1".repeat(width) + " ");

        pages.send(request);

        assertThat(request.getAttribute("actionErrors")).isEqualTo(List.of());
        verify(writer).saveProfessionalSpecialist(any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  "})
    void shouldAskForALastName_whenItIsBlank(String lastName) throws Exception {
        for (String address : List.of(ADD, UPDATE)) {
            MockHttpServletRequest request = filledIn(address);
            request.setParameter("firstName", "FAKE-First");
            request.setParameter("lastName", lastName);

            assertThat(pages.send(request).getForwardedUrl()).isEqualTo(FORM);

            assertThat(request.getAttribute("actionErrors")).asInstanceOf(list(String.class))
                    .containsExactly("Please enter a last name. Nothing was saved.");
            assertThat(shown(request, "firstName")).isEqualTo("FAKE-First");
        }
        verifyNoInteractions(writer);
    }

    @ParameterizedTest
    @CsvSource({ADD + ",12-34,referralNoInvalid", UPDATE + ",12-34,referralNoInvalid",
            ADD + ",123456,referralNoInUse", UPDATE + ",123456,referralNoInUse"})
    void shouldShowTheEntriesAgain_whenTheReferralNumberIsRefused(String address, String number, String reason)
            throws Exception {
        when(directory.getByReferralNo("123456")).thenReturn(specialist(8));
        MockHttpServletRequest request = filledIn(address);
        request.setParameter("referralNo", number);

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(FORM);

        assertThat("referralNoInvalid".equals(reason)
                ? formPage(request).referralNoInvalid() : formPage(request).referralNoInUse()).isTrue();
        assertThat(shown(request, "lastName")).isEqualTo("FAKE-Last");
        assertThat(formPage(request).specId()).isEqualTo(address.equals(UPDATE) ? 7 : null);
        verifyNoInteractions(writer);
    }

    @Test
    void shouldAcceptTheReferralNumber_thatTheSpecialistHasAlready() throws Exception {
        when(directory.getByReferralNo("123456")).thenReturn(specialist(7));
        MockHttpServletRequest request = filledIn(UPDATE);
        request.setParameter("referralNo", "123456");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(LIST);
    }

    @Test
    void shouldRefuseTheForm_whenTheSpecialtyDoesNotExist() throws Exception {
        doThrow(new IllegalArgumentException("FAKE")).when(writer).saveProfessionalSpecialist(any(), any());

        assertThat(pages.send(filledIn(ADD)).getStatus()).isEqualTo(400);
    }

    /** A refused value would otherwise be stored with the next flush. */
    @Test
    void shouldDetachTheStoredSpecialist_beforeAnythingIsChecked() throws Exception {
        MockHttpServletRequest request = filledIn(UPDATE);
        request.setParameter("fax", "604-555-0100 (mom)");

        pages.send(request);

        verify(directory).detach(stored);
    }

    /** A list without an option for the stored value sends nothing. A chosen 0 clears the value. */
    @ParameterizedTest
    @CsvSource({",,3,5", "3,,3,5", "4,0,4,0", "0,0,0,0", "3,6,3,6"})
    void shouldKeepTheInstitutionAndTheDepartment_whenTheListsSendNone(String institution, String department,
            Integer savedInstitution, Integer savedDepartment) throws Exception {
        stored.setInstitutionId(3);
        stored.setDepartmentId(5);
        MockHttpServletRequest request = filledIn(UPDATE);
        request.removeParameter("institution");
        request.removeParameter("department");
        if (institution != null) {
            request.setParameter("institution", institution);
        }
        if (department != null) {
            request.setParameter("department", department);
        }

        pages.send(request);

        assertThat(saved().getInstitutionId()).isEqualTo(savedInstitution);
        assertThat(saved().getDepartmentId()).isEqualTo(savedDepartment);
    }

    @Test
    void shouldMarkTheTickedSpecialists_asDeleted() throws Exception {
        MockHttpServletRequest request = pages.signedIn("POST", "/encounter/DeleteSpecialists");
        request.setParameter("specialists", "7", "8");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(LIST);

        assertThat(stored.isDeleted()).isTrue();
        verify(directory).merge(same(stored));
        logActionMock.verify(() -> LogAction.addLogSynchronous(any(), eq(LogConst.DELETE), eq("specialist id=7")));
        logActionMock.verifyNoMoreInteractions();
    }

    @Test
    void shouldDeleteNobody_whenOneNumberIsNotReadable() throws Exception {
        MockHttpServletRequest request = pages.signedIn("POST", "/encounter/DeleteSpecialists");
        request.setParameter("specialists", "7", "FAKE");

        assertThat(pages.send(request).getStatus()).isEqualTo(400);

        assertThat(stored.isDeleted()).isFalse();
    }

    @Test
    void shouldShowTheListAgain_whenNobodyIsTicked() throws Exception {
        MockHttpServletRequest request = pages.signedIn("POST", "/encounter/DeleteSpecialists");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(LIST);

        verify(directory).findListRows();
        org.mockito.Mockito.verifyNoMoreInteractions(directory);
    }

    private static ProfessionalSpecialist specialist(int id) {
        ProfessionalSpecialist specialist = new ProfessionalSpecialist();
        ReflectionTestUtils.setField(specialist, "id", id);
        specialist.setLastName("FAKE-Last" + id);
        return specialist;
    }

    /** The fields that the page sends when only the last name is filled in. */
    private MockHttpServletRequest filledIn(String address) {
        MockHttpServletRequest request = pages.signedIn("POST", address);
        for (String empty : List.of("firstName", "proLetters", "address", "annotation", "phone", "fax",
                "privatePhoneNumber", "cellPhoneNumber", "pagerNumber", "salutation", "website", "email", "referralNo")) {
            request.setParameter(empty, "");
        }
        for (String nothing : List.of("specType", "institution", "department", "eformId")) {
            request.setParameter(nothing, "0");
        }
        request.setParameter("hideFromView", "false");
        request.setParameter("lastName", "FAKE-Last");
        if (UPDATE.equals(address)) {
            request.setParameter("specId", "7");
        }
        return request;
    }

    private static AddSpecialistPage formPage(MockHttpServletRequest request) {
        return (AddSpecialistPage) request.getAttribute("page");
    }

    private static String added(MockHttpServletRequest request) {
        Object page = request.getAttribute("page");
        if (page instanceof AddSpecialistPage form) {
            return form.added();
        }
        if (page instanceof EditSpecialistsPage list) {
            return list.added();
        }
        return null;
    }

    private static Object shown(MockHttpServletRequest request, String field) {
        return ReflectionTestUtils.invokeMethod(formPage(request).specialist(), field);
    }

    private ProfessionalSpecialist saved() {
        ArgumentCaptor<ProfessionalSpecialist> saved = ArgumentCaptor.forClass(ProfessionalSpecialist.class);
        verify(writer).saveProfessionalSpecialist(any(), saved.capture());
        return saved.getValue();
    }
}
