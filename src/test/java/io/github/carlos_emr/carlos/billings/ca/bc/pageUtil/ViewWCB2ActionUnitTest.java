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
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import static jakarta.servlet.http.HttpServletResponse.SC_BAD_REQUEST;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Date;

import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedStatic;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.commn.dao.BillingBCDao;
import io.github.carlos_emr.carlos.commn.dao.DiagnosticCodeDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.entities.WCB;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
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

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private LoggedInInfo login;
    private SecurityInfoManager security;
    private MockedStatic<ServletActionContext> servlet;
    private DemographicManager demographics;
    private BillingmasterDAO billingmasterDao;
    private ProviderDao providerDao;

    @BeforeEach
    void wire() {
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

        security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_billing"), eq("r"), any())).thenReturn(true);
        org.mockito.Mockito.lenient().when(security.isAllowedAccessToPatientRecord(any(), eq(42))).thenReturn(true);
        demographics = createAndRegisterMock(DemographicManager.class);
        billingmasterDao = createAndRegisterMock(BillingmasterDAO.class);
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

    @ParameterizedTest
    @CsvSource({"0,0", "42,-1", "042,0", "42,07", "42,invalid", "invalid,0"})
    void shouldRejectInvalidIdentifiers_beforeLoadingAForm(String patientNumber, String formId) {
        prepareRequest(formId);
        request.setParameter("demographic_no", patientNumber);
        assertThat(new ViewWCB2Action().execute()).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(SC_BAD_REQUEST);
        assertThat(response.isCommitted()).isTrue();
        assertThat(request.getAttribute("WCBForm")).isNull();
        verifyNoInteractions(demographics, billingmasterDao, providerDao);
    }

    @Test
    void shouldNotLoadSavedReport_whenChartIsLockedDespiteBillingRead() {
        prepareRequest("7");
        when(security.isAllowedAccessToPatientRecord(any(), eq(42))).thenReturn(false);
        org.assertj.core.api.Assertions.assertThatThrownBy(new ViewWCB2Action()::execute)
                .isInstanceOf(SecurityException.class).hasMessage("Patient record access denied");
        verifyNoInteractions(demographics, billingmasterDao, providerDao);
    }

    @Test
    void shouldNotLoadTheSavedReport_whenThePatientDeniesBillingAccess() {
        prepareRequest("2147483647");
        when(security.hasPrivilege(any(), eq("_billing"), eq("r"), eq("42"))).thenReturn(false);
        org.assertj.core.api.Assertions.assertThatThrownBy(new ViewWCB2Action()::execute).isInstanceOf(SecurityException.class);
        verifyNoInteractions(billingmasterDao);
    }

    @Test
    @DisplayName("should give a new form the patient's details and the billing provider's numbers")
    void shouldPrefillNewForm_fromPatientAndProvider() {
        patient("V6B 1A1");

        WCBForm form = open("0");

        String token = (String) request.getAttribute("formSubmissionToken");
        var attempt = FormSubmissionGuard.attempt(request.getSession(), token, FormSubmissionGuard.Scope.WCB_REPORT_ADD, PATIENT, 0);
        try (var claim = attempt.claim()) {
            assertThat(claim).isNotNull();
        }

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

    @ParameterizedTest
    @org.junit.jupiter.params.provider.NullAndEmptySource
    void shouldIssueANewToken_whenPhoneAndProviderDetailsAreUnavailable(String phone) {
        patient(null).setPhone(phone);
        when(providerDao.getProvider(PROVIDER)).thenReturn(null);
        assertThat(open("0").getW_pracno()).isNullOrEmpty();
        assertThat(request.getAttribute("formSubmissionToken")).isNotNull();
    }

    @Test
    void shouldRefuseAReport_whenItsIdDoesNotBelongToThePatient() {
        prepareRequest("7");
        var other = new WCB();
        other.setId(7);
        other.setDemographic_no(43);
        when(billingmasterDao.getWCBForm("7")).thenReturn(other);
        org.assertj.core.api.Assertions.assertThatThrownBy(new ViewWCB2Action()::execute).isInstanceOf(SecurityException.class);
        assertThat(request.getAttribute("WCBForm")).isNull();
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
        assertThat(request.getAttribute("formSubmissionToken")).isNull();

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
