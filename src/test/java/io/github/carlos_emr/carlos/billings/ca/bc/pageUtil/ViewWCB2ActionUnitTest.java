/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import static jakarta.servlet.http.HttpServletResponse.SC_BAD_REQUEST;
import static jakarta.servlet.http.HttpServletResponse.SC_INTERNAL_SERVER_ERROR;
import static jakarta.servlet.http.HttpServletResponse.SC_SERVICE_UNAVAILABLE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.Date;
import java.util.Optional;

import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.dao.DataAccessResourceFailureException;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.WCBCodes;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.form.structured.controller.SpecializedForms;
import io.github.carlos_emr.carlos.form.structured.specialized.WcbFormAdapter;
import io.github.carlos_emr.carlos.form.structured.specialized.WcbProjection;
import io.github.carlos_emr.carlos.form.structured.viewmodel.NativeFormPage;
import io.github.carlos_emr.carlos.commn.dao.BillingBCDao;
import io.github.carlos_emr.carlos.commn.dao.DiagnosticCodeDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.entities.WCB;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * {@link ViewWCB2Action}: what the BC WCB form page (formwcb.jsp) is given to show.
 *
 * <p>The page reads its fields from a {@link WCBForm} request attribute named "WCBForm". The action
 * never set one, a patient without a postal code failed before the page, and an existing form failed
 * on a by-type lookup of a DAO the web context holds twice (issue #4864).</p>
 */
@Tag("unit")
@Tag("billing")
@DisplayName("ViewWCB2Action")
class ViewWCB2ActionUnitTest extends CarlosUnitTestBase {

    private static final String PATIENT = "42";
    private static final String PROVIDER = "97001";
    private static final String BILLING_CODE = "19937";

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private LoggedInInfo login;
    private MockedStatic<ServletActionContext> servlet;
    private DemographicManager demographics;
    private BillingmasterDAO billingmasterDao;
    private ProviderDao providerDao;

    @BeforeEach
    void wire() throws Exception {
        request = new MockHttpServletRequest();
        MockHttpSession session = new MockHttpSession();
        request.setSession(session);
        login = mock(LoggedInInfo.class);
        when(login.getLoggedInProviderNo()).thenReturn(PROVIDER);
        LoggedInInfo.setLoggedInInfoIntoSession(session, login);
        servlet = mockStatic(ServletActionContext.class);
        servlet.when(ServletActionContext::getRequest).thenReturn(request);
        response = new MockHttpServletResponse();
        servlet.when(ServletActionContext::getResponse).thenReturn(response);

        SecurityInfoManager security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_billing"), eq("r"), any())).thenReturn(true);
        demographics = createAndRegisterMock(DemographicManager.class);
        billingmasterDao = createAndRegisterMock(BillingmasterDAO.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.form.structured.persistence.NativeFormLedger.class);
        // The new-form branch asks BillingFormData for the Side list (empty here).
        createAndRegisterMock(DiagnosticCodeDao.class);
        createAndRegisterMock(BillingBCDao.class);

        Provider provider = new Provider();
        provider.setOhipNo("91234");
        provider.setBillingNo("81234");
        providerDao = createAndRegisterMock(ProviderDao.class);
        when(providerDao.getProvider(PROVIDER)).thenReturn(provider);
    }

    @AfterEach
    void close() {
        servlet.close();
    }

    private Demographic patient(String postal) {
        Demographic demographic = new Demographic();
        demographic.setDemographicNo(Integer.valueOf(PATIENT));
        demographic.setFirstName("Workflow");
        demographic.setLastName("FAKE-PW-test");
        demographic.setSex("F");
        demographic.setPhone("604-555-0123");
        demographic.setPostal(postal);
        demographic.setHin("9000000042");
        demographic.setYearOfBirth("1980");
        demographic.setMonthOfBirth("01");
        demographic.setDateOfBirth("02");
        demographic.setAddress("1 FAKE Street");
        demographic.setCity("Vancouver");
        when(demographics.getDemographic(any(), eq(PATIENT))).thenReturn(demographic);
        return demographic;
    }

    private void prepareRequest(String formId) {
        request.setParameter("demographic_no", PATIENT);
        request.setParameter("provNo", PROVIDER);
        request.setParameter("formId", formId);
    }

    private WCBForm open(String formId) {
        prepareRequest(formId);
        assertThat(new ViewWCB2Action().execute()).isEqualTo("success");
        Object form = request.getAttribute("WCBForm");
        assertThat(form).as("the WCBForm request attribute the page reads").isInstanceOf(WCBForm.class);
        return (WCBForm) form;
    }

    private SpecializedForms.Binding selectNewForm(MockedStatic<SpecializedForms> forms) {
        var binding = mock(SpecializedForms.Binding.class);
        forms.when(() -> SpecializedForms.select(request, login, WcbFormAdapter.VIEW, 42, 0, "open"))
                .thenReturn(Optional.of(binding));
        return binding;
    }

    private void assertNoRenderedForm() {
        assertThat(request.getAttribute("nativePage")).isNull();
        assertThat(request.getAttribute("WCBForm")).isNull();
    }

    private void assertRejected(int expectedStatus) {
        assertThat(new ViewWCB2Action().execute()).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(expectedStatus);
        assertThat(response.isCommitted()).isTrue();
        assertNoRenderedForm();
    }

    @ParameterizedTest
    @CsvSource({"042,0", "42,07", "42,invalid", "invalid,0"})
    void shouldRejectInvalidIdentifiersBeforeSelectingOrLoadingAForm(String patientNumber, String formId) {
        prepareRequest(formId);
        request.setParameter("demographic_no", patientNumber);
        try (var forms = mockStatic(SpecializedForms.class)) {
            assertRejected(SC_BAD_REQUEST);
            forms.verifyNoInteractions();
        }
        verifyNoInteractions(demographics, billingmasterDao, providerDao);
    }

    @Test
    void shouldPropagateSelectionDenialWithoutLoadingTheChart() {
        prepareRequest("0");
        var denied = new SecurityException("Denied by form policy");
        try (var forms = mockStatic(SpecializedForms.class)) {
            forms.when(() -> SpecializedForms.select(request, login, WcbFormAdapter.VIEW, 42, 0, "open"))
                    .thenThrow(denied);
            assertThatThrownBy(new ViewWCB2Action()::execute).isSameAs(denied);
        }
        verifyNoInteractions(demographics, billingmasterDao, providerDao);
        assertThat(response.isCommitted()).isFalse();
        assertNoRenderedForm();
    }

    @Test
    void shouldRejectAnUnavailablePackageWithoutFallingBackToTheLegacyPage() {
        prepareRequest("0");
        try (var forms = mockStatic(SpecializedForms.class)) {
            forms.when(() -> SpecializedForms.select(request, login, WcbFormAdapter.VIEW, 42, 0, "open"))
                    .thenThrow(new IOException("Package unavailable"));
            assertRejected(SC_SERVICE_UNAVAILABLE);
        }
        verifyNoInteractions(demographics, billingmasterDao, providerDao);
    }

    @Test
    void shouldRefuseAnInstalledFormWhenTheChartIsUnavailable() {
        prepareRequest("0");
        try (var forms = mockStatic(SpecializedForms.class);
             var views = mockStatic(WcbProjection.class)) {
            selectNewForm(forms);
            assertThatThrownBy(new ViewWCB2Action()::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("WCB chart unavailable");
            views.verifyNoInteractions();
        }
        verify(demographics).getDemographic(login, PATIENT);
        verifyNoInteractions(providerDao, billingmasterDao);
        assertNoRenderedForm();
    }

    @Test
    void shouldRefuseAnotherPatientsHistoryBeforeProjectingSavedAnswers() {
        prepareRequest("7");
        var otherPatient = new WCB();
        otherPatient.setDemographic_no(43);
        when(billingmasterDao.getWCBForm("7")).thenReturn(otherPatient);
        try (var forms = mockStatic(SpecializedForms.class);
             var views = mockStatic(WcbProjection.class)) {
            var binding = mock(SpecializedForms.Binding.class);
            forms.when(() -> SpecializedForms.select(request, login, WcbFormAdapter.VIEW, 42, 7, "open"))
                    .thenReturn(Optional.of(binding));
            assertThatThrownBy(new ViewWCB2Action()::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("WCB report unavailable for this patient");
            views.verifyNoInteractions();
        }
        verify(billingmasterDao).getWCBForm("7");
        verifyNoInteractions(demographics, providerDao);
        assertNoRenderedForm();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "  ")
    void shouldUseTheSessionProviderAndIgnoreTheHistoryOverrideForANewBillingForm(String provider) {
        patient(null);
        prepareRequest("0");
        request.removeParameter("provNo");
        if (provider != null) request.setParameter("provNo", provider);
        request.setParameter("billingcode", BILLING_CODE);
        request.setParameter("fromBilling", "true");
        var page = mock(NativeFormPage.class);
        var options = new WcbProjection.ViewOptions(true, false, false);
        try (var policy = mockStatic(WCBCodes.class);
             var forms = mockStatic(SpecializedForms.class);
             var views = mockStatic(WcbProjection.class)) {
            var binding = selectNewForm(forms);
            views.when(() -> WcbProjection.project(eq(binding), argThat(form ->
                            PROVIDER.equals(form.getProviderNo()) && "1".equals(form.getFormNeeded())),
                    eq(PROVIDER), eq(options), eq(request.getLocale()))).thenReturn(page);
            assertThat(new ViewWCB2Action().execute()).isEqualTo("specialized");
            assertThat(request.getAttribute("nativePage")).isSameAs(page);
            assertThat(request.getAttribute("WCBForm")).isNull();
            assertThat(request.getAttribute("readonly")).isNull();
            policy.verifyNoInteractions();
        }
        verify(providerDao).getProvider(PROVIDER);
        verifyNoInteractions(billingmasterDao);
    }

    @Test
    void shouldRejectAnUnavailableProviderForAnInstalledFormBeforeProjection() {
        patient(null);
        prepareRequest("0");
        when(providerDao.getProvider(PROVIDER)).thenThrow(new DataAccessResourceFailureException("Provider unavailable"));
        try (var forms = mockStatic(SpecializedForms.class);
             var views = mockStatic(WcbProjection.class)) {
            selectNewForm(forms);
            assertRejected(SC_INTERNAL_SERVER_ERROR);
            views.verifyNoInteractions();
        }
        verify(providerDao).getProvider(PROVIDER);
        verifyNoInteractions(billingmasterDao);
    }

    @Test
    void shouldPropagatePatientMismatchFromTheProjectionWithoutRenderingEitherPage() {
        patient(null);
        prepareRequest("0");
        try (var forms = mockStatic(SpecializedForms.class)) {
            when(selectNewForm(forms).patient()).thenReturn(43);
            assertThatThrownBy(new ViewWCB2Action()::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("Patient or report mismatch");
        }
        assertThat(response.isCommitted()).isFalse();
        assertNoRenderedForm();
    }

    @Test
    void shouldRejectProjectionFailureWithoutRenderingTheLegacyPage() {
        patient(null);
        prepareRequest("0");
        try (var forms = mockStatic(SpecializedForms.class);
             var views = mockStatic(WcbProjection.class)) {
            var binding = selectNewForm(forms);
            views.when(() -> WcbProjection.project(eq(binding), any(WCBForm.class), eq(PROVIDER),
                            eq(new WcbProjection.ViewOptions(false, false, false)), eq(request.getLocale())))
                    .thenThrow(new IOException("View unavailable"));
            assertRejected(SC_SERVICE_UNAVAILABLE);
        }
        verify(providerDao).getProvider(PROVIDER);
        verifyNoInteractions(billingmasterDao);
    }

    @Test
    @DisplayName("should give a new form the patient's details and the billing provider's numbers")
    void shouldPrefillNewForm_fromPatientAndProvider() {
        patient("V6B 1A1");

        WCBForm form = open("0");

        assertThat(form.getDemographic()).isEqualTo(PATIENT);
        assertThat(form.getW_fname()).isEqualTo("Workflow");
        assertThat(form.getW_lname()).isEqualTo("FAKE-PW-test");
        assertThat(form.getW_gender()).isEqualTo("F");
        assertThat(form.getW_postal()).isEqualTo("V6B1A1");
        assertThat(form.getW_phn()).isEqualTo("9000000042");
        assertThat(form.getW_dob()).isEqualTo("1980-01-02");
        assertThat(form.getW_address()).isEqualTo("1 FAKE Street");
        assertThat(form.getW_city()).isEqualTo("Vancouver");
        assertThat(form.getW_pracno()).isEqualTo("91234");
        assertThat(form.getW_payeeno()).isEqualTo("81234");
        assertThat(form.getProviderNo()).isEqualTo(PROVIDER);
        assertThat(form.getFormNeeded()).isEqualTo("1");
    }

    @Test
    void shouldPreserveShortHomeFallback_whenDigitsAreSeparatedByAHyphen() {
        patient("V6B 1A1").setPhone("1-2");
        WCBForm form = open("0");
        assertThat(form.getW_area()).isEqualTo("1-2");
        assertThat(form.getW_phone()).isEqualTo("12");
    }

    @Test
    @DisplayName("should open a new form for a patient without a postal code")
    void shouldOpenNewForm_forPatientWithoutPostalCode() {
        patient(null);

        WCBForm form = open("0");

        assertThat(form.getW_postal()).isEmpty();
        assertThat(form.getW_lname()).isEqualTo("FAKE-PW-test");
    }

    @Test
    void shouldStillRenderPatientDetails_whenProviderLookupFails() {
        patient("V6B 1A1");
        when(providerDao.getProvider(PROVIDER)).thenThrow(
                new DataAccessResourceFailureException("synthetic sensitive query detail"));
        try (LogCapture logs = LogCapture.forLogger(ViewWCB2Action.class)) {
            WCBForm form = open("0");
            assertThat(form.getW_lname()).isEqualTo("FAKE-PW-test");
            assertThat(form.getProviderNo()).isEqualTo(PROVIDER);
            assertThat(form.getW_pracno()).isNullOrEmpty();
            assertThat(form.getW_payeeno()).isNullOrEmpty();
            assertThat(logs.messages()).containsExactly("Unable to retrieve WCB provider billing details");
            assertThat(logs.events()).allSatisfy(event -> assertThat(event.getThrown()).isNull());
        }
    }

    @Test
    @DisplayName("billing controls the initial report view without replacing a saved Form Needed flag")
    void shouldExpandStoredReportOnlyForConfiguredBillingCodes() {
        WCB saved = new WCB();
        saved.setDemographic_no(Integer.parseInt(PATIENT));
        saved.setFormCreated(new Date());
        saved.setFormEdited(new Date());
        saved.setFormNeeded(0);
        when(billingmasterDao.getWCBForm("7")).thenReturn(saved);
        prepareRequest("7");
        request.setParameter("hideToBill", "true");
        var binding = mock(SpecializedForms.Binding.class);
        when(binding.source()).thenReturn(7);
        var codes = mock(WCBCodes.class);
        when(codes.isFormNeeded(BILLING_CODE)).thenReturn(true);
        try (var policy = mockStatic(WCBCodes.class);
             var forms = mockStatic(SpecializedForms.class);
             var views = mockStatic(WcbProjection.class)) {
            policy.when(WCBCodes::getInstance).thenReturn(codes);
            forms.when(() -> SpecializedForms.select(eq(request), any(), eq("viewformwcb"), eq(42), eq(7), eq("open")))
                    .thenReturn(Optional.of(binding));
            for (String code : new String[]{null, "00000", BILLING_CODE}) {
                if (code != null) request.setParameter("billingcode", code);
                assertThat(new ViewWCB2Action().execute()).isEqualTo("specialized");
                var options = new WcbProjection.ViewOptions(false, true, BILLING_CODE.equals(code));
                views.verify(() -> WcbProjection.project(eq(binding), argThat(form -> "false".equals(form.getFormNeeded())),
                        any(), eq(options), eq(request.getLocale())));
                views.clearInvocations();
                assertThat(saved.getFormNeeded()).isZero();
            }
        }
    }

    @Test
    @DisplayName("should give an existing form its saved values, read only")
    void shouldShowSavedValues_forExistingForm() {
        WCB saved = new WCB();
        saved.setDemographic_no(Integer.parseInt(PATIENT));
        saved.setW_lname("FAKE-PW-saved");
        saved.setW_reporttype("C");
        saved.setW_icd9("780");
        saved.setW_side("L");
        saved.setW_problem("FAKE problem text");
        saved.setW_duration(2);
        saved.setFormNeeded(1);
        saved.setFormCreated(new Date());
        saved.setFormEdited(new Date());
        when(billingmasterDao.getWCBForm("7")).thenReturn(saved);

        WCBForm form = open("7");

        assertThat(request.getAttribute("readonly")).isEqualTo("true");
        assertThat(form.getDemographic()).isEqualTo(PATIENT);
        assertThat(form.getW_lname()).isEqualTo("FAKE-PW-saved");
        assertThat(form.getW_reporttype()).isEqualTo("C");
        assertThat(form.getW_icd9()).isEqualTo("780");
        assertThat(form.getW_side()).isEqualTo("L");
        assertThat(form.getW_problem()).isEqualTo("FAKE problem text");
        assertThat(form.getW_duration()).isEqualTo("2");
        assertThat(form.getFormNeeded()).isEqualTo("true");
    }
}
