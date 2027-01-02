/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.stubbing.Answer;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.app.mvc.form.Forms;
import io.github.carlos_emr.carlos.carlosrx.CarlosRxFilter;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.prescript.service.AllergenSearchService;
import io.github.carlos_emr.carlos.prescript.service.RxAllergyService;
import io.github.carlos_emr.carlos.prescript.service.RxAllergyWarningService;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("The allergies of a patient")
@Tag("unit")
@Tag("rx")
class RxAllergyControllerUnitTest extends CarlosUnitTestBase {

    private static final int PATIENT = 123;

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final RxAllergyService allergies = mock(RxAllergyService.class);
    private final RxAllergyWarningService warnings = mock(RxAllergyWarningService.class);
    private final AllergenSearchService allergens = mock(AllergenSearchService.class);
    private final RxPatientData.Patient patient = mock(RxPatientData.Patient.class);
    private final RxAllergyController controller =
            new RxAllergyController(rights, allergies, warnings, allergens, new AllergyComposer(),
                    mock(io.github.carlos_emr.carlos.prescript.web.RxAllergyPageViewModelAssembler.class));

    @BeforeEach
    void setUp() {
        registerMock(SecurityInfoManager.class, rights);
        when(rights.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
        when(rights.hasPrivilege(any(), anyString(), anyString(), anyInt())).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);
        when(patient.getDemographicNo()).thenReturn(PATIENT);
    }

    /** Provider 999998 sends the request from the prescriptions of the patient. */
    private void openPrescriptions(MockHttpServletRequest request) {
        PageServletFixture.signIn(request.getSession());
        RxSessionBean bean = new RxSessionBean();
        bean.setDemographicNo(PATIENT);
        bean.setProviderNo("999998");
        RxSessionBeanResolver.register(request.getSession(), bean);
        request.setAttribute(RxSessionBeanResolver.PATIENT_REQUEST_ATTRIBUTE, patient);
        request.setParameter("demographicNo", String.valueOf(PATIENT));
        request.setRemoteAddr("192.0.2.10");
    }

    private MockHttpServletResponse send(String method, String address, Map<String, String> parameters)
            throws Exception {
        try (PageServletFixture pages = PageServletFixture.with(rights, RxAllergyController.class, () -> controller)) {
            MockHttpServletRequest request = pages.signedIn(method, address);
            openPrescriptions(request);
            parameters.forEach(request::setParameter);
            return pages.send(request);
        }
    }

    private static LoggedInInfo userOf(MockHttpServletRequest request) {
        return LoggedInInfo.getLoggedInInfoFromSession(request);
    }

    private static void assertRefused(HttpStatus status, ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOfSatisfying(ResponseStatusException.class,
                refusal -> assertThat(refusal.getStatusCode()).isEqualTo(status));
    }

    private void assertLogged(String action, String allergyId) {
        logActionMock.verify(() -> LogAction.addLog("999998", action, LogConst.CON_ALLERGY, allergyId, "192.0.2.10",
                String.valueOf(PATIENT), null));
    }

    @ParameterizedTest
    @CsvSource({"showAllergies,r,_allergy", "showAllergiesInCarlosRx,r,_allergy", "checkDrugAllergies,r,_allergy",
            "searchAllergens,r,_allergy", "searchAllergensInCarlosRx,r,_allergy",
            "inactivateAllergy,u,_allergy", "reactivateAllergy,u,_allergy", "addAllergy,w,_allergy",
            "showReactionForm,w,_allergy", "showReactionFormInCarlosRx,w,_allergy"})
    void shouldBeRefused_withoutTheRight(String handler, String level, String object) {
        when(rights.hasPrivilege(any(), eq(object), eq(level), any())).thenReturn(false);

        assertThatThrownBy(() -> DeclaredRights.check(controller, handler, rights, new MockHttpServletRequest()))
                .isInstanceOf(SecurityException.class);
    }

    @Nested
    @DisplayName("The list")
    class AllergyList {

        private final MockHttpServletRequest request = new MockHttpServletRequest();

        @BeforeEach
        void signIn() {
            PageServletFixture.signIn(request.getSession());
        }

        @ParameterizedTest
        @CsvSource({"/rx/showAllergy, /WEB-INF/jsp/rx/ShowAllergies2.jsp",
                "/carlosrx/allergies, /WEB-INF/jsp/carlosrx/ShowAllergies2.jsp"})
        void shouldShowThePage_ofItsDirectory(String address, String page) throws Exception {
            assertThat(send("GET", address, Map.of()).getForwardedUrl()).isEqualTo(page);
        }

        @Test
        void shouldOpenThePrescriptions_ofThePatient() {
            request.setParameter("demographicNo", String.valueOf(PATIENT));
            request.setAttribute(RxSessionBeanResolver.PATIENT_REQUEST_ATTRIBUTE, patient);

            controller.showAllergies(userOf(request), request);

            assertThat(RxSessionBeanResolver.find(request.getSession(), PATIENT).getProviderNo()).isEqualTo("999998");
        }

        @ParameterizedTest
        @ValueSource(strings = {"0", "-3", "abc", "1234567890123"})
        void shouldOpenNothing_forAPatientNumberThatCannotBe(String demographicNo) {
            request.setParameter("demographicNo", demographicNo);

            assertRefused(HttpStatus.BAD_REQUEST, () -> controller.showAllergies(userOf(request), request));

            assertThat(request.getSession().getAttribute(RxSessionBeanResolver.BEANS_ATTRIBUTE)).isNull();
        }

        @Test
        void shouldOpenNothing_whenTwoPatientsAreNamed() {
            request.setParameter("demographicNo", "1");
            request.setParameter("demographic_no", "2");

            assertRefused(HttpStatus.BAD_REQUEST, () -> controller.showAllergies(userOf(request), request));

            assertThat(request.getSession().getAttribute(RxSessionBeanResolver.BEANS_ATTRIBUTE)).isNull();
        }

        @Test
        void shouldShowTheErrorPage_whenNoPatientIsNamed() {
            assertThat(controller.showAllergies(userOf(request), request)).isEqualTo("error/errorpage");
        }

        @Test
        void shouldOpenNothing_whenThisPatientIsDenied() {
            when(rights.hasPrivilege(any(), eq("_allergy"), eq("r"), eq(PATIENT))).thenReturn(false);
            request.setParameter("demographicNo", String.valueOf(PATIENT));

            assertThatThrownBy(() -> controller.showAllergies(userOf(request), request))
                    .isInstanceOf(SecurityException.class);

            assertThat(request.getSession().getAttribute(RxSessionBeanResolver.BEANS_ATTRIBUTE)).isNull();
        }
    }

    @Nested
    @DisplayName("An allergy that is taken off the list or put back")
    class Status {

        private final MockHttpServletRequest request = new MockHttpServletRequest();
        private final Allergy allergy = new Allergy();

        @BeforeEach
        void openAllergy() {
            openPrescriptions(request);
            allergy.setId(42);
            allergy.setDescription("PENICILLIN");
            when(allergies.getAllergy(PATIENT, 42)).thenReturn(allergy);
        }

        private String inactivate() {
            return controller.inactivateAllergy(42, userOf(request), request);
        }

        private String reactivate() {
            return controller.reactivateAllergy(42, userOf(request), request);
        }

        @Test
        void shouldBeNamedByItsNumber_whenTheChangeIsLogged() {
            when(allergies.inactivateAllergy(PATIENT, 42)).thenReturn(true);
            when(allergies.reactivateAllergy(any(), eq(patient), eq(allergy))).thenReturn(true);

            assertThat(inactivate()).isEqualTo("rx/ShowAllergies2");
            assertThat(reactivate()).isEqualTo("rx/ShowAllergies2");

            assertLogged(LogConst.DELETE, "42");
            assertLogged("Activate", "42");
        }

        @Test
        void shouldShowTheListOfCarlosRx_whenItWasChangedThere() {
            when(allergies.inactivateAllergy(PATIENT, 42)).thenReturn(true);
            when(allergies.reactivateAllergy(any(), eq(patient), eq(allergy))).thenReturn(true);

            assertThat(controller.inactivateAllergyInCarlosRx(42, userOf(request), request))
                    .isEqualTo("carlosrx/ShowAllergies2");
            assertThat(controller.reactivateAllergyInCarlosRx(42, userOf(request), request))
                    .isEqualTo("carlosrx/ShowAllergies2");
        }

        @Test
        void shouldBeRefused_whenThePatientHasNoSuchAllergy() {
            when(allergies.getAllergy(PATIENT, 42)).thenReturn(null);

            assertRefused(HttpStatus.FORBIDDEN, this::inactivate);
            assertRefused(HttpStatus.FORBIDDEN, this::reactivate);

            verify(allergies, never()).reactivateAllergy(any(), any(), any());
            logActionMock.verifyNoInteractions();
        }

        @Test
        void shouldBeAConflict_whenTheListContradictsIt() {
            assertRefused(HttpStatus.CONFLICT, this::reactivate);

            logActionMock.verifyNoInteractions();
        }

        /** The patient opened last must not be changed by a request that names nobody. */
        @ParameterizedTest
        @CsvSource({",", "456"})
        void shouldBeRefused_whenThePrescriptionsOfTheNamedPatientAreNotOpen(String demographicNo) {
            request.removeParameter("demographicNo");
            if (demographicNo != null) {
                request.setParameter("demographicNo", demographicNo);
            }

            assertRefused(HttpStatus.FORBIDDEN, this::inactivate);
            assertRefused(HttpStatus.FORBIDDEN, this::reactivate);

            verifyNoInteractions(allergies);
        }

        @ParameterizedTest
        @ValueSource(strings = {"", " ", "abc"})
        void shouldBeABadRequest_whenItsNumberCannotBeRead(String id) throws Exception {
            assertThat(send("POST", "/rx/inactivateAllergy", Map.of("ID", id)).getStatus()).isEqualTo(400);
            assertThat(send("POST", "/carlosrx/reactivateAllergy", Map.of("ID", id)).getStatus()).isEqualTo(400);

            verifyNoInteractions(allergies);
        }
    }

    @Nested
    @DisplayName("The warning for a drug")
    class DrugCheck {

        @Test
        void shouldCarryTheNamesThatThePagesRead() throws Exception {
            var penicillins = new RxAllergyWarningService.AllergyWarning("PENICILLINS", "Hives", "Severe");
            when(warnings.check(any(), eq(PATIENT), eq("J01FA09"), eq("00012345"))).thenReturn(
                    new RxAllergyWarningService.AllergyCheck(List.of(penicillins), 2, List.of(), true, false, false));

            MockHttpServletResponse response = send("POST", "/rx/checkDrugAllergies",
                    Map.of("atcCode", "J01FA09", "din", "00012345"));

            assertThat(response.getContentType()).startsWith("application/json");
            assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
            assertThat(response.getContentAsString(StandardCharsets.UTF_8)).isEqualTo("""
                    {"results":[{"DESCRIPTION":"PENICILLINS","reaction":"Hives","severity":"Severe"}],\
                    "additionalMatches":2,"unchecked":[],"checkComplete":true,"checkFailed":false,"disabled":false}""");
        }

        @Test
        void shouldBeAboutTheNamedPatient_whileOthersAreOpen() throws Exception {
            send("POST", "/carlosrx/checkDrugAllergies", Map.of("demographicNo", "2"));

            verify(warnings).check(any(), eq(2), any(), any());
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "2invalid"})
        void shouldBeABadRequest_withoutAPatient(String demographicNo) throws Exception {
            assertThat(send("POST", "/rx/checkDrugAllergies", Map.of("demographicNo", demographicNo)).getStatus())
                    .isEqualTo(400);

            verifyNoInteractions(warnings);
        }

        @Test
        void shouldBeRefused_whenThisPatientIsDenied() throws Exception {
            when(rights.isAllowedAccessToPatientRecord(any(), eq(PATIENT))).thenReturn(false);

            assertThat(send("POST", "/rx/checkDrugAllergies", Map.of()).getStatus()).isEqualTo(403);

            verifyNoInteractions(warnings);
        }
    }

    @Nested
    @DisplayName("The search for an allergen")
    class Search {

        @ParameterizedTest
        @CsvSource({"type1, 13", "type2, 11 12", "type3, 14", "type4, 8 10", "type1 type2 type3 type4, 13 11 12 14 8 10",
                "'', ''"})
        void shouldLookOnlyAmongTheKindsThatAreTicked(String ticked, String categories) throws Exception {
            Map<String, String> sent = new HashMap<>(Map.of("searchString", "FAKE + & %"));
            for (String kind : ticked.split(" ")) {
                sent.put(kind, "true");
            }

            send("POST", "/rx/searchAllergy", sent);
            send("GET", "/carlosrx/searchAllergy", sent);

            verify(allergens, times(2)).search("FAKE + & %",
                    categories.isEmpty() ? List.of() : List.of(categories.split(" ")));
        }

        @Test
        void shouldShowThePage_ofItsDirectory() throws Exception {
            when(allergens.search(any(), any())).thenReturn(mock(AllergenSearchService.Allergens.class));

            assertThat(send("POST", "/rx/searchAllergy", Map.of("searchString", "FAKE")).getForwardedUrl())
                    .isEqualTo("/WEB-INF/jsp/rx/ChooseAllergy2.jsp");
            assertThat(send("POST", "/carlosrx/searchAllergy", Map.of("searchString", "FAKE")).getForwardedUrl())
                    .isEqualTo("/WEB-INF/jsp/carlosrx/ChooseAllergy2.jsp");
        }

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        void shouldTellThePageWhetherTheClinicWantsOneList(boolean flat) {
            CarlosProperties settings = CarlosProperties.getInstance();
            settings.setProperty("allergies.flat_results", String.valueOf(flat));
            try {
                Model model = new ExtendedModelMap();
                MockHttpServletRequest request = new MockHttpServletRequest();
                openPrescriptions(request);

                controller.searchAllergens(new RxAllergySearchForm("FAKE", false, false, false, false),
                        userOf(request), request, model, new MockHttpServletResponse());

                assertThat(model.getAttribute("flatResults")).isEqualTo(flat);
            } finally {
                settings.remove("allergies.flat_results");
            }
        }

        /** "Nothing found" would be a wrong answer: nothing was looked for. */
        @Test
        void shouldBeABadRequest_withoutAText() throws Exception {
            assertThat(send("POST", "/rx/searchAllergy", Map.of("type4", "true")).getStatus()).isEqualTo(400);

            verifyNoInteractions(allergens);
        }

        @Test
        void shouldAnswer503WithThePage_whenDrugRefCannotBeAsked() throws Exception {
            MockHttpServletResponse response = send("POST", "/carlosrx/searchAllergy", Map.of("searchString", "FAKE"));

            assertThat(response.getStatus()).isEqualTo(503);
            assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/carlosrx/ChooseAllergy2.jsp");
        }
    }

    @Nested
    @DisplayName("The reaction form")
    class ReactionForm {

        private final MockHttpServletRequest request = new MockHttpServletRequest();
        private final ExtendedModelMap model = new ExtendedModelMap();

        private void open(String atc, Integer allergyToArchive) {
            openPrescriptions(request);
            controller.showReactionForm("", 8, new RxReactionForm("PENICILLINS", atc, allergyToArchive),
                    userOf(request), request, model);
        }

        @Test
        void shouldShowWhatWasRecorded_whenAnAllergyIsAmended() {
            Allergy recorded = new Allergy();
            when(allergies.getAllergy(PATIENT, 42)).thenReturn(recorded);

            open(null, 42);

            assertThat(model.get("original")).isSameAs(recorded);
            assertThat(model.get("allergyToArchive")).isEqualTo(42);
        }

        @Test
        void shouldReadNoAllergy_whenThisPatientIsDenied() {
            when(rights.isAllowedAccessToPatientRecord(any(), eq(PATIENT))).thenReturn(false);

            open(null, 42);

            assertThat(model.get("original")).isNull();
            verifyNoInteractions(allergies);
        }

        @ParameterizedTest
        @CsvSource({"' J01C ', J01C", "'', ", "J, ", "j01c, ", "'J01C\"><script>', ", "44452, ", ", "})
        void shouldCarryAnAtcCode_onlyWhenItIsAClass(String sent, String carried) {
            open(sent, null);

            assertThat(model.get("atc")).isEqualTo(carried);
            assertThat(model.get("type")).isEqualTo(8);
            assertThat(model.get("name")).isEqualTo("PENICILLINS");
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "null", "2147483648"})
        void shouldNotOpen_whenTheKindOfAllergenCannotBeRead(String type) throws Exception {
            assertThat(send("POST", "/rx/addReaction", Map.of("type", type)).getStatus()).isEqualTo(400);
        }
    }

    @Nested
    @DisplayName("An allergy that is recorded")
    class Save {

        private static final String TOKEN = "11111111-2222-3333-4444-555555555555";

        private final MockHttpServletRequest request = new MockHttpServletRequest();
        private final MockHttpServletResponse response = new MockHttpServletResponse();
        private final Map<String, Object> entries = new HashMap<>();
        private final Allergy original = new Allergy();
        private final Answer<Boolean> stored = call -> {
            call.<Allergy>getArgument(2).setId(43);
            return true;
        };
        private int type = 14;

        @BeforeEach
        void enterAllergy() {
            openPrescriptions(request);
            entries.put("formDemographicNo", PATIENT);
            entries.put("name", "Latex");
            original.setId(42);
            when(allergies.getAllergy(PATIENT, 42)).thenReturn(original);
            when(allergies.addAllergy(any(), any(), any())).thenAnswer(stored);
            when(allergies.amendAllergy(any(), any(), any(), eq(42))).thenAnswer(stored);
        }

        private String save() {
            return controller.addAllergy("", type, Forms.of(RxAllergyForm.class, entries), userOf(request), request,
                    response);
        }

        private void assertNothingSaved() {
            verify(allergies, never()).addAllergy(any(), any(), any());
            verify(allergies, never()).amendAllergy(any(), any(), any(), anyInt());
            logActionMock.verifyNoInteractions();
        }

        @Test
        void shouldBeLoggedByItsNumber_andLeadBackToTheList() {
            assertThat(save()).isEqualTo("redirect:/rx/showAllergy?demographicNo=123&identifiersUnresolved=false");

            verify(allergies).addAllergy(any(), eq(patient), any());
            assertLogged(LogConst.ADD, "43");
        }

        @Test
        void shouldLeadBackToTheListOfCarlosRx_whenItWasEnteredThere() {
            request.setAttribute(CarlosRxFilter.class.getName(), Boolean.TRUE);

            assertThat(save()).isEqualTo("redirect:/carlosrx/allergies?demographicNo=123&identifiersUnresolved=false");
        }

        @Test
        void shouldTellTheList_whenABrandHasNoCodesToCompareWith() {
            type = 13;
            entries.put("name", "AMOXIL");

            assertThat(save()).isEqualTo("redirect:/rx/showAllergy?demographicNo=123&identifiersUnresolved=true");
        }

        @Test
        void shouldLeadBackToTheChartItCameFrom_whenAnotherWindowShowsTheSamePatient() {
            String window = openChart(PATIENT);
            assertThat(openChart(PATIENT)).isNotEqualTo(window);
            request.setParameter("chartContext", window);

            assertThat(save()).endsWith("&chartContext=" + URLEncoder.encode(window, StandardCharsets.UTF_8));
        }

        @Test
        void shouldNotBeSaved_fromTheChartOfAnotherPatient() {
            request.setParameter("chartContext", openChart(456));

            assertThatThrownBy(this::save).isInstanceOf(SecurityException.class);

            assertNothingSaved();
        }

        private String openChart(int demographicNo) {
            MockHttpServletRequest chart = new MockHttpServletRequest();
            chart.setSession(request.getSession());
            chart.setParameter("demographicNo", String.valueOf(demographicNo));
            ChartProgramContext.remember(chart, "0");
            return ChartProgramContext.token(chart);
        }

        @Test
        void shouldReplaceTheOriginal_whenItIsAmended() {
            entries.put("allergyToArchive", 42);

            assertThat(save()).startsWith("redirect:/rx/showAllergy");

            verify(allergies).amendAllergy(any(), eq(patient), any(), eq(42));
            verify(allergies, never()).addAllergy(any(), any(), any());
            assertLogged(LogConst.ADD, "43");
            assertLogged(LogConst.ARCHIVE, "42");
        }

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        void shouldBeAConflict_whenTheListNoLongerAllowsIt(boolean amended) {
            doReturn(false).when(allergies).addAllergy(any(), any(), any());
            doReturn(false).when(allergies).amendAllergy(any(), any(), any(), eq(42));
            entries.put("allergyToArchive", amended ? 42 : null);

            assertRefused(HttpStatus.CONFLICT, this::save);

            logActionMock.verifyNoInteractions();
        }

        @ParameterizedTest
        @CsvSource({",", "456"})
        void shouldNotBeSaved_whenTheFormWasDrawnForAnotherPatient(Integer formDemographicNo) {
            RxSessionBean another = new RxSessionBean();
            another.setDemographicNo(456);
            RxSessionBeanResolver.register(request.getSession(), another);
            entries.put("formDemographicNo", formDemographicNo);

            assertRefused(HttpStatus.FORBIDDEN, this::save);

            assertNothingSaved();
        }

        @Test
        void shouldNotBeSaved_whenTheRequestNamesNoPatient() {
            request.removeParameter("demographicNo");

            assertRefused(HttpStatus.FORBIDDEN, this::save);

            assertNothingSaved();
        }

        @Test
        void shouldNotBeSaved_whenThePrescriptionsOfThePatientAreNotOpen() {
            request.getSession().removeAttribute(RxSessionBeanResolver.BEANS_ATTRIBUTE);

            assertRefused(HttpStatus.FORBIDDEN, this::save);

            assertNothingSaved();
        }

        @Test
        void shouldNotBeSaved_whenTheOriginalIsAnotherPatients() {
            entries.put("allergyToArchive", 77);

            assertRefused(HttpStatus.FORBIDDEN, this::save);

            assertNothingSaved();
        }

        @ParameterizedTest
        @CsvSource({"type,", "type,null", "type,2147483648", "allergyToArchive,abc", "allergyToArchive,2147483648",
                "formDemographicNo,not-a-number"})
        void shouldBeABadRequest_whenANumberCannotBeRead(String field, String value) throws Exception {
            Map<String, String> sent = new HashMap<>(Map.of("type", "14", "formDemographicNo", "123", "name", "Latex"));
            sent.put(field, value == null ? "" : value);

            assertThat(send("POST", "/rx/addAllergy", sent).getStatus()).isEqualTo(400);

            assertNothingSaved();
        }

        @Test
        void shouldBeSavedWithTheSameToken_afterTheRefusedFieldIsCorrected() {
            entries.put("saveToken", TOKEN);
            entries.put("startDate", "2024-02-30");

            assertRefused(HttpStatus.BAD_REQUEST, this::save);

            assertThat(response.getHeader("X-Allergy-Invalid-Field")).isEqualTo("startDate");
            assertNothingSaved();
            entries.put("startDate", "2024-02-29");
            assertThat(save()).startsWith("redirect:");
        }

        /** The answer to the first attempt was lost, and the user presses the button again. */
        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        void shouldBeSavedOnce_whenTheFormIsSentAgain(boolean amended) {
            entries.put("saveToken", TOKEN);
            entries.put("allergyToArchive", amended ? 42 : null);

            String first = save();
            original.setArchived(amended);

            assertThat(save()).isEqualTo(first);
            verify(allergies, times(amended ? 0 : 1)).addAllergy(any(), any(), any());
            verify(allergies, times(amended ? 1 : 0)).amendAllergy(any(), any(), any(), eq(42));
        }

        @Test
        void shouldBeSavedByTheSecondAttempt_whenTheFirstFailed() {
            entries.put("saveToken", TOKEN);
            doThrow(new IllegalStateException("FAKE outage")).doAnswer(stored)
                    .when(allergies).addAllergy(any(), any(), any());

            assertThatThrownBy(this::save).isInstanceOf(IllegalStateException.class);

            assertThat(save()).startsWith("redirect:");
        }

        @Test
        void shouldTryAStaleAmendmentAgain_whenItIsSentAgain() {
            entries.put("saveToken", TOKEN);
            entries.put("allergyToArchive", 42);
            doReturn(false).when(allergies).amendAllergy(any(), any(), any(), eq(42));

            assertRefused(HttpStatus.CONFLICT, this::save);
            assertRefused(HttpStatus.CONFLICT, this::save);

            verify(allergies, times(2)).amendAllergy(any(), any(), any(), eq(42));
            // The dialog reads this header as "an earlier attempt may have been saved".
            assertThat(response.getHeader("X-Allergy-Save-Token")).isNull();
        }

        @ParameterizedTest
        @CsvSource({"reactionDescription, anaphylaxis", "atc, J01E"})
        void shouldBeAConflict_whenTheEntriesChangedAfterTheTokenWasUsed(String field, String value) {
            type = 8;
            entries.put("saveToken", TOKEN);
            save();
            entries.put(field, value);

            assertRefused(HttpStatus.CONFLICT, this::save);

            assertThat(response.getHeader("X-Allergy-Save-Token")).isEqualTo("conflict");
            verify(allergies).addAllergy(any(), any(), any());
        }

        @Test
        void shouldBeSavedTwice_whenItIsSentTwiceWithoutAToken() {
            save();
            save();

            verify(allergies, times(2)).addAllergy(any(), any(), any());
        }
    }
}
