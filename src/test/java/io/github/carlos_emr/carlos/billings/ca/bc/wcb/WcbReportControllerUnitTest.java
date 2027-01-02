/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.billings.ca.bc.wcb;

import java.lang.reflect.Method;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import jakarta.servlet.http.HttpSession;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.WcbDao;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.WCBForm;
import io.github.carlos_emr.carlos.commn.dao.BillingBCDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.entities.WCB;
import io.github.carlos_emr.carlos.form.OriginalFormTable;
import io.github.carlos_emr.carlos.form.StaleFormRevisionException;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.support.ClinicSettings;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.RefusalNotice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The physician's report to WorkSafeBC, from the request to the row and back to the page. */
@Tag("unit")
@Tag("billing")
@DisplayName("WCB report")
class WcbReportControllerUnitTest {

    private static final String SAVE = "/billing/CA/BC/formwcb";
    private static final String SAVE_AND_CLOSE = "/billing/CA/BC/formwcbSaveAndClose";
    private static final String SAVE_AND_BILL = "/billing/CA/BC/formwcbSaveAndBill";
    private static final String PATIENT = "42";
    private static final String PHYSICIAN = "97001";
    /** Who is signed in, see {@link PageServletFixture}. */
    private static final String USER = "999998";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final BillingmasterDAO reports = mock(BillingmasterDAO.class);
    private final OriginalFormTable originals = mock(OriginalFormTable.class);
    private final DemographicManager patients = mock(DemographicManager.class);
    private final ProviderDao providers = mock(ProviderDao.class);
    private final ClinicSettings settings = new ClinicSettings().set("billregion", "BC");
    private PageServletFixture pages;
    private MockHttpServletRequest sent;

    @BeforeEach
    void openPages() {
        when(rights.hasPrivilege(any(), eq("_billing"), eq("w"), isNull())).thenReturn(true);
        doAnswer(saved -> {
            saved.<WCB>getArgument(0).setId(55);
            return null;
        }).when(reports).saveInTransaction(any(WCB.class));
        pages = PageServletFixture.with(rights, WcbReportController.class, () -> new WcbReportController(
                new WcbReportService(originals, reports),
                new WcbReportLoader(patients, providers, mock(WcbDao.class), mock(BillingBCDao.class))));
    }

    @AfterEach
    void closePages() {
        pages.close();
        settings.close();
    }

    private MockHttpServletResponse send(String method, String address, Map<String, String> fields) throws Exception {
        sent = pages.signedIn(method, address);
        fields.forEach(sent::setParameter);
        return pages.send(sent);
    }

    private MockHttpServletResponse send(HttpSession session, String method, String address, Map<String, String> fields)
            throws Exception {
        sent = pages.request(method, address);
        sent.setSession(session);
        fields.forEach(sent::setParameter);
        return pages.send(sent);
    }

    private String issueToken(String patientNo) throws Exception {
        patient();
        assertThat(open(patientNo, "0").getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/CA/BC/formwcb.jsp");
        return (String) sent.getAttribute("formSubmissionToken");
    }

    private MockHttpServletResponse open(String patient, String report) throws Exception {
        return send("GET", "/billing/CA/BC/viewformwcb", Map.of("demographic_no", patient, "formId", report, "provNo", PHYSICIAN));
    }

    private WCBForm shown(String report) throws Exception {
        assertThat(open(PATIENT, report).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/CA/BC/formwcb.jsp");
        return (WCBForm) sent.getAttribute("WCBForm");
    }

    private WCB stored() {
        ArgumentCaptor<WCB> stored = ArgumentCaptor.forClass(WCB.class);
        verify(reports).saveInTransaction(stored.capture());
        return stored.getValue();
    }

    private Demographic patient() {
        Demographic patient = new Demographic();
        patient.setDemographicNo(42);
        patient.setFirstName("Workflow");
        patient.setLastName("FAKE-PW-test");
        patient.setSex("F");
        patient.setPhone("604-555-0123");
        patient.setPostal("V6B 1A1");
        patient.setHin("9000000042");
        patient.setYearOfBirth("1980");
        patient.setMonthOfBirth("01");
        patient.setDateOfBirth("02");
        patient.setAddress("1 FAKE Street");
        patient.setCity("Vancouver");
        when(patients.getDemographic(any(), eq(PATIENT))).thenReturn(patient);
        return patient;
    }

    @Test
    void shouldFillInWhatTheChartKnows_forANewReport() throws Exception {
        patient();
        Provider physician = new Provider();
        physician.setOhipNo("91234");
        physician.setBillingNo("81234");
        when(providers.getProvider(PHYSICIAN)).thenReturn(physician);

        WCBForm form = shown("0");

        assertThat(sent.getAttribute("readonly")).isNull();
        assertThat(form).returns("0", WCBForm::getWcbFormId).returns("1", WCBForm::getFormNeeded)
                .returns(PATIENT, WCBForm::getDemographic).returns("Workflow", WCBForm::getW_fname)
                .returns("FAKE-PW-test", WCBForm::getW_lname).returns("F", WCBForm::getW_gender)
                .returns("604", WCBForm::getW_area).returns("5550123", WCBForm::getW_phone)
                .returns("V6B1A1", WCBForm::getW_postal).returns("9000000042", WCBForm::getW_phn)
                .returns("1980-01-02", WCBForm::getW_dob).returns("1 FAKE Street", WCBForm::getW_address)
                .returns("Vancouver", WCBForm::getW_city).returns("Vancouver", WCBForm::getW_opcity)
                .returns("91234", WCBForm::getW_pracno).returns("81234", WCBForm::getW_payeeno)
                .returns(PHYSICIAN, WCBForm::getProviderNo).returns(LocalDate.now().toString(), WCBForm::getW_servicedate);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "none", value = {"1-2, 1-2, 12", "none, '', ''", "'', '', ''"})
    void shouldOpenANewReport_forAPhoneWithoutAreaAndNoPostalCode(String phone, String area, String number) throws Exception {
        Demographic patient = patient();
        patient.setPhone(phone);
        patient.setPostal(null);

        assertThat(shown("0")).returns(area, WCBForm::getW_area).returns(number, WCBForm::getW_phone)
                .returns("", WCBForm::getW_postal).returns("FAKE-PW-test", WCBForm::getW_lname);
    }

    @Test
    void shouldShowThePatientWithoutTheNumbers_whenThePhysicianCannotBeRead() throws Exception {
        patient();
        when(providers.getProvider(PHYSICIAN)).thenThrow(new DataAccessResourceFailureException("FAKE sensitive query detail"));

        try (LogCapture logs = LogCapture.forLogger(WcbReportLoader.class)) {
            assertThat(shown("0")).returns("FAKE-PW-test", WCBForm::getW_lname).returns(PHYSICIAN, WCBForm::getProviderNo)
                    .returns("", WCBForm::getW_pracno).returns("", WCBForm::getW_payeeno);
            assertThat(logs.messages()).singleElement().asString()
                    .startsWith("Unable to retrieve WCB provider billing details").doesNotContain("sensitive");
        }
    }

    @Test
    void shouldShowASavedReport_onlyToRead() throws Exception {
        WCB saved = new WCB();
        saved.setId(7);
        saved.setDemographic_no(42);
        saved.setW_lname("FAKE-PW-saved");
        saved.setW_reporttype("C");
        saved.setW_icd9("780");
        saved.setW_side("L");
        saved.setW_problem("FAKE problem text");
        saved.setW_duration(2);
        saved.setFormNeeded(1);
        when(reports.getWCBForm("7")).thenReturn(saved);

        WCBForm form = shown("7");

        assertThat(sent.getAttribute("readonly")).isEqualTo("true");
        assertThat(form).returns("7", WCBForm::getWcbFormId).returns(PATIENT, WCBForm::getDemographic)
                .returns("FAKE-PW-saved", WCBForm::getW_lname).returns("C", WCBForm::getW_reporttype)
                .returns("780", WCBForm::getW_icd9).returns("L", WCBForm::getW_side)
                .returns("FAKE problem text", WCBForm::getW_problem).returns("2", WCBForm::getW_duration)
                .returns("true", WCBForm::getFormNeeded);
        assertThat(open("43", "7").getStatus()).as("the report of another patient").isEqualTo(403);
        assertThat(open(PATIENT, "8").getStatus()).as("no such report").isEqualTo(403);
        assertThat(open(PATIENT, "-7").getStatus()).as("no number of a report").isEqualTo(403);
    }

    @ParameterizedTest
    @CsvSource({"42, invalid", "invalid, 0", "42, ''", "'', 0"})
    void shouldReadNothing_forNumbersThatAreNone(String patient, String report) throws Exception {
        assertThat(open(patient, report).getStatus()).isEqualTo(400);

        verifyNoInteractions(patients, reports, providers);
    }

    @ParameterizedTest
    @ValueSource(strings = {SAVE, SAVE_AND_CLOSE, SAVE_AND_BILL})
    void shouldStoreNothing_forAnotherMethodOrWithoutTheRightOrForASavedReport(String address) throws Exception {
        Map<String, String> report = Map.of("demographic_no", PATIENT, "wcbFormId", "7", "w_lname", "FAKE");

        for (String method : List.of("GET", "HEAD")) {
            MockHttpServletResponse refused = send(method, address, report);
            assertThat(refused.getStatus()).isEqualTo(405);
            assertThat(refused.getHeader("Allow")).startsWith("POST");
        }
        assertThat(send("POST", address, report).getStatus()).as("a report that is saved").isEqualTo(400);
        assertThat(send("POST", address, Map.of("w_lname", "FAKE")).getStatus()).as("no patient").isEqualTo(400);
        when(rights.hasPrivilege(any(), eq("_billing"), eq("w"), isNull())).thenReturn(false);
        assertThat(send("POST", address, Map.of("demographic_no", PATIENT)).getStatus()).isEqualTo(403);
        verifyNoInteractions(reports);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", ""})
    void shouldStoreANewReportAndShowIt_afterSave(String number) throws Exception {
        MockHttpServletResponse answer = send("POST", SAVE, Map.of("demographic_no", PATIENT, "wcbFormId", number,
                "w_lname", "FAKE-PW-saved", "provider_no", "FAKE", "status", "O"));

        assertThat(answer.getRedirectedUrl()).isEqualTo("/carlos/billing/CA/BC/viewformwcb?demographic_no=42&formId=55");
        WCB stored = stored();
        assertThat(stored).returns(42, WCB::getDemographic_no).returns("FAKE-PW-saved", WCB::getW_lname)
                .returns(USER, WCB::getProvider_no).returns("W", WCB::getStatus);
        assertThat(stored.getFormCreated()).isToday();
        assertThat(stored.getFormEdited()).isToday();
        // What a sender leaves out is answered as on a new page.
        assertThat(stored).returns("F", WCB::getW_reporttype).returns("Y", WCB::getW_rphysician).returns(1, WCB::getW_duration)
                .returns("Y", WCB::getW_work).returns("Y", WCB::getW_capability).returns("0", WCB::getW_estimate)
                .returns("N", WCB::getW_rehab).returns("N", WCB::getW_tofollow).returns("N", WCB::getW_wcbadvisor)
                .returns(0, WCB::getFormNeeded);
    }

    @Test
    void shouldTellTheWindowThatOpenedIt_afterSaveAndClose() throws Exception {
        MockHttpServletResponse answer = send("POST", SAVE_AND_CLOSE, Map.of("demographic_no", PATIENT));

        assertThat(answer.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/CA/BC/wcbClose.jsp");
        assertThat(sent.getAttribute("WCBFormId")).isEqualTo(55);
        stored();
    }

    @Test
    void shouldOpenTheBillOfTheVisit_afterSaveAndBill() throws Exception {
        MockHttpServletResponse answer = send("POST", SAVE_AND_BILL, Map.of("demographic_no", PATIENT, "providerNo", PHYSICIAN,
                "w_icd9", "780", "w_feeitem", "19937", "w_extrafeeitem", " ", "w_servicedate", "2026-11-01"));

        assertThat(answer.getForwardedUrl()).isEqualTo("/billing?newWCBClaim=1&billRegion=BC&billForm=GP&appointment_no=0"
                + "&appointment_date=" + LocalDate.now() + "&bNewForm=1&status=t&user_no=" + USER
                + "&providerview=97001&apptProvider_no=97001");
        assertThat(sent.getAttribute("WCBFormId")).isEqualTo(55);
        assertThat(sent.getAttribute("icd9")).isEqualTo("780");
        assertThat(sent.getAttribute("serviceDate")).isEqualTo("2026-11-01");
        assertThat(sent.getAttribute("billingcodes")).isEqualTo(List.of("19937"));
        stored();
    }

    /** The second report would be the one that goes to billing. */
    @ParameterizedTest
    @ValueSource(strings = {SAVE, SAVE_AND_CLOSE, SAVE_AND_BILL})
    void shouldNeitherSaveNorBill_whenTheReportsBelongToAnInstalledForm(String address) throws Exception {
        doThrow(new StaleFormRevisionException()).when(originals).requireWritable("wcb");

        MockHttpServletResponse answer = send("POST", address, Map.of("demographic_no", PATIENT));

        assertThat(answer.getStatus()).isEqualTo(409);
        assertThat(sent.getAttribute(RefusalNotice.KEY_ATTRIBUTE)).isEqualTo("error.nativeForm.staleEditor");
        assertThat(sent.getAttribute("WCBFormId")).isNull();
        assertThat(sent.getAttribute("billingcodes")).isNull();
        verifyNoInteractions(reports);
    }

    /** Each text goes into one line of the claim, which sent "??" in the place of a line break. OSCAR 19 stores a blank as well. */
    @Test
    void shouldStoreOneBlank_forEachLineBreak() throws Exception {
        send("POST", SAVE, Map.of("demographic_no", PATIENT, "w_ftreatment", "FAKE a\r\nb", "w_problem", "FAKE none.\r\nOld strain.",
                "w_diagnosis", "FAKE c\nd", "w_clinicinfo", "FAKE one\r\n\r\ntwo", "w_capreason", "No lifting.\r\nNo bending."));

        assertThat(stored()).returns("FAKE a b", WCB::getW_ftreatment).returns("FAKE none. Old strain.", WCB::getW_problem)
                .returns("FAKE c d", WCB::getW_diagnosis).returns("FAKE one  two", WCB::getW_clinicinfo)
                .returns("No lifting. No bending.", WCB::getW_capreason);
    }

    @ParameterizedTest
    @CsvSource({
            SAVE + ", ''",
            SAVE + ", ' '",
            SAVE + ", abc",
            SAVE + ", 99999999999",
            SAVE_AND_CLOSE + ", ''",
            SAVE_AND_CLOSE + ", ' '",
            SAVE_AND_CLOSE + ", abc",
            SAVE_AND_CLOSE + ", 99999999999",
            SAVE_AND_BILL + ", ''",
            SAVE_AND_BILL + ", ' '",
            SAVE_AND_BILL + ", abc",
            SAVE_AND_BILL + ", 99999999999"
    })
    void shouldReturnBadRequest_whenDurationIsBlankOrInvalid(String address, String duration) throws Exception {
        MockHttpServletResponse answer = send("POST", address, Map.of("demographic_no", PATIENT, "w_duration", duration));

        assertThat(answer.getStatus()).isEqualTo(400);
        verifyNoInteractions(reports);
    }

    @Test
    void shouldStoreOneWhenDurationOmitted_andExplicitValueWhenProvided() throws Exception {
        send("POST", SAVE, Map.of("demographic_no", PATIENT));
        assertThat(stored().getW_duration()).isEqualTo(1);

        send("POST", SAVE, Map.of("demographic_no", PATIENT, "w_duration", "2"));
        ArgumentCaptor<WCB> savedReports = ArgumentCaptor.forClass(WCB.class);
        verify(reports, times(2)).saveInTransaction(savedReports.capture());
        assertThat(savedReports.getAllValues().get(1).getW_duration()).isEqualTo(2);
    }

    @Test
    void shouldIssueSubmissionToken_onlyForNewReport() throws Exception {
        patient();
        assertThat(open(PATIENT, "0").getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/CA/BC/formwcb.jsp");
        assertThat(sent.getAttribute("formSubmissionToken")).asString().isNotBlank();

        WCB saved = new WCB();
        saved.setId(7);
        saved.setDemographic_no(42);
        when(reports.getWCBForm("7")).thenReturn(saved);

        assertThat(open(PATIENT, "7").getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/CA/BC/formwcb.jsp");
        assertThat(sent.getAttribute("formSubmissionToken")).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {SAVE, SAVE_AND_CLOSE, SAVE_AND_BILL})
    void shouldSaveOnceAndReplayOutcome_whenSubmissionTokenIsRepeated(String address) throws Exception {
        String token = issueToken(PATIENT);
        HttpSession session = sent.getSession();
        Map<String, String> fields = Map.of(
                "demographic_no", PATIENT,
                "providerNo", PHYSICIAN,
                "w_icd9", "780",
                "w_feeitem", "19937",
                "w_extrafeeitem", " ",
                "w_servicedate", "2026-11-01",
                FormSubmissionGuard.PARAMETER, token);
        AtomicReference<WCB> savedRef = new AtomicReference<>();
        doAnswer(invocation -> {
            WCB report = invocation.getArgument(0);
            report.setId(55);
            savedRef.set(report);
            return null;
        }).when(reports).saveInTransaction(any(WCB.class));
        when(reports.getWCBForm("55")).thenAnswer(_ -> savedRef.get());

        MockHttpServletResponse first = send(session, "POST", address, fields);
        MockHttpServletResponse repeat = send(session, "POST", address, fields);

        verify(reports, times(1)).saveInTransaction(any(WCB.class));
        if (SAVE.equals(address)) {
            assertThat(first.getRedirectedUrl()).isEqualTo("/carlos/billing/CA/BC/viewformwcb?demographic_no=42&formId=55");
            assertThat(repeat.getRedirectedUrl()).isEqualTo(first.getRedirectedUrl());
        } else if (SAVE_AND_CLOSE.equals(address)) {
            assertThat(first.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/CA/BC/wcbClose.jsp");
            assertThat(repeat.getForwardedUrl()).isEqualTo(first.getForwardedUrl());
            assertThat(sent.getAttribute("WCBFormId")).isEqualTo(55);
        } else {
            assertThat(first.getForwardedUrl()).isEqualTo("/billing?newWCBClaim=1&billRegion=BC&billForm=GP&appointment_no=0"
                    + "&appointment_date=" + LocalDate.now() + "&bNewForm=1&status=t&user_no=" + USER
                    + "&providerview=97001&apptProvider_no=97001");
            assertThat(repeat.getForwardedUrl()).isEqualTo(first.getForwardedUrl());
            assertThat(sent.getAttribute("WCBFormId")).isEqualTo(55);
            assertThat(sent.getAttribute("icd9")).isEqualTo("780");
            assertThat(sent.getAttribute("serviceDate")).isEqualTo("2026-11-01");
            assertThat(sent.getAttribute("billingcodes")).isEqualTo(List.of("19937"));
        }
    }

    @Test
    void shouldRefuseAsUnconfirmed_whenRepeatedSaveAndBillCannotReloadReport() throws Exception {
        String token = issueToken(PATIENT);
        HttpSession session = sent.getSession();
        Map<String, String> fields = Map.of("demographic_no", PATIENT, "providerNo", PHYSICIAN,
                FormSubmissionGuard.PARAMETER, token);

        MockHttpServletResponse first = send(session, "POST", SAVE_AND_BILL, fields);
        assertThat(first.getForwardedUrl()).startsWith("/billing?");
        MockHttpServletResponse repeat = send(session, "POST", SAVE_AND_BILL, fields);

        verify(reports, times(1)).saveInTransaction(any(WCB.class));
        assertThat(repeat.getStatus()).isEqualTo(409);
        assertThat(repeat.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(repeat.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/common/formSubmissionRefused.jsp");
        assertThat(sent.getAttribute("formSubmissionMessageKey")).isEqualTo("global.formSubmission.unconfirmed");
    }

    @ParameterizedTest
    @ValueSource(strings = {SAVE, SAVE_AND_CLOSE, SAVE_AND_BILL})
    void shouldRefuseWithoutSaving_forStaleOrCrossPatientToken(String address) throws Exception {
        String token = issueToken(PATIENT);
        HttpSession session = sent.getSession();

        MockHttpServletResponse stale = send(session, "POST", address, Map.of(
                "demographic_no", PATIENT, FormSubmissionGuard.PARAMETER, "00000000-0000-0000-0000-000000000000"));
        assertThat(stale.getStatus()).isEqualTo(409);
        assertThat(stale.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(stale.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/common/formSubmissionRefused.jsp");
        assertThat(sent.getAttribute("formSubmissionMessageKey")).isEqualTo("global.formSubmission.stale");

        MockHttpServletResponse wrongPatient = send(session, "POST", address, Map.of(
                "demographic_no", "43", FormSubmissionGuard.PARAMETER, token));
        assertThat(wrongPatient.getStatus()).isEqualTo(409);
        assertThat(wrongPatient.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/common/formSubmissionRefused.jsp");
        assertThat(sent.getAttribute("formSubmissionMessageKey")).isEqualTo("global.formSubmission.stale");
        verifyNoInteractions(reports);
    }

    @ParameterizedTest
    @ValueSource(strings = {SAVE, SAVE_AND_CLOSE, SAVE_AND_BILL})
    void shouldReleaseSubmissionToken_whenOriginalFormIsReadOnly(String address) throws Exception {
        String token = issueToken(PATIENT);
        HttpSession session = sent.getSession();
        Map<String, String> fields = Map.of("demographic_no", PATIENT, "providerNo", PHYSICIAN,
                FormSubmissionGuard.PARAMETER, token);
        doThrow(new StaleFormRevisionException()).when(originals).requireWritable("wcb");

        MockHttpServletResponse refused = send(session, "POST", address, fields);
        assertThat(refused.getStatus()).isEqualTo(409);
        assertThat(sent.getAttribute(RefusalNotice.KEY_ATTRIBUTE)).isEqualTo("error.nativeForm.staleEditor");
        verifyNoInteractions(reports);

        doNothing().when(originals).requireWritable("wcb");
        MockHttpServletResponse retried = send(session, "POST", address, fields);
        assertThat(retried.getStatus()).isIn(200, 302);
        verify(reports, times(1)).saveInTransaction(any(WCB.class));
    }

    /** The question whether the report may be stored and the row belong together. */
    @Test
    void shouldSaveInOneTransaction_forEveryButton() throws Exception {
        Method add = WcbReportService.class.getMethod("add", WcbReportForm.class, String.class,
                FormSubmissionGuard.Claim.class);

        assertThat(add.getAnnotation(Transactional.class)).isNotNull().returns(false, Transactional::readOnly);
    }
}
