/* Copyright (c) 2026 CARLOS Contributors. GPL-3.0-or-later. */
package io.github.carlos_emr.carlos.form.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.billing.CA.model.BillingDetail;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.*;
import io.github.carlos_emr.carlos.commn.model.*;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.EctFindMeasurementTypeUtil;
import io.github.carlos_emr.carlos.encounter.data.EctProgramManager;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.context.support.StaticWebApplicationContext;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctSessionBean;
import io.github.carlos_emr.carlos.form.FrmRecordHelp;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsTemporalReadService;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.LoggerConfig;
import org.apache.logging.log4j.core.layout.PatternLayout;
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
import org.springframework.mock.web.MockServletContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.ErrorResponse;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.AdditionalMatchers.aryEq;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/** Actual form actions must keep the requesting window's patient at every persistence boundary. */
@Tag("unit")
@Tag("controller")
@DisplayName("Measurement form patient isolation across chart windows")
public class FrmFormPatientIsolationUnitTest extends CarlosUnitTestBase {
    private static final List<String> FLU_CODES = List.of("G590A", "G591A");
    private static final String FLU_WARNING = "fluShotHistoryWarning";
    private static final String DEFINITION = "<formProp><measurement><type>WT</type>"
            + "<typeDesc>Weight</typeDesc><measuringInstrc>in kg</measuringInstrc>"
            + "<validationRule><name>Weight</name><regularExp>.*</regularExp>"
            + "<maxLength>20</maxLength></validationRule></measurement>"
            + "<measurement><type>iEx</type><typeDesc>Eye</typeDesc><validationRule>"
            + "<name>Yes/No</name><regularExp>yes|no</regularExp></validationRule></measurement>"
            + "<measurement><type>WHR</type><typeDesc>Ratio</typeDesc><validationRule>"
            + "<name>Ratio</name><isNumeric>1</isNumeric><minValue>0.5</minValue><maxValue>2</maxValue>"
            + "</validationRule></measurement></formProp>";
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private LoggedInInfo user;
    private SecurityInfoManager security;
    private EncounterFormDao forms;
    private BillingDao billing;
    private MeasurementDao measurements;
    private io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementTypeImportService measurementTypeImportService;
    private DemographicManager demographics;
    private EChartDao charts;
    private CaseManagementManager caseManagement;
    private EctSessionBean lastChart;

    @BeforeEach
    void prepare() {
        MockServletContext context = new MockServletContext() {
            @Override public InputStream getResourceAsStream(String path) {
                assertThat(path).isEqualTo("/form/VTForm.xml");
                return definition();
            }
        };
        var application = new StaticWebApplicationContext();
        application.getBeanFactory().registerSingleton("ectProgramManager", mock(EctProgramManager.class));
        context.setAttribute(WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, application);
        request = new MockHttpServletRequest(context);
        request.setMethod("POST");
        request.setContextPath("/carlos");
        response = new MockHttpServletResponse();
        user = new LoggedInInfo();
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        user.setLoggedInProvider(provider);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
        lastChart = new EctSessionBean();
        lastChart.setDemographicNo("202");
        request.getSession().setAttribute("EctSessionBean", lastChart);
        security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(eq(user), anyString(), anyString(), anyString())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(user, 101)).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(user, 202)).thenReturn(true);
        forms = createAndRegisterMock(EncounterFormDao.class);
        EncounterForm registered = new EncounterForm();
        registered.setFormValue("../form/SetupForm.do?formName=VTForm&demographic_no=");
        registered.setFormTable("formVTForm");
        when(forms.findByFormTable("formVTForm")).thenReturn(List.of(registered));
        measurements = createAndRegisterMock(MeasurementDao.class);
        // The save runs the form row and the measurements in one transaction (#4674); this test's
        // persistence is mocked, so a mock transaction manager stands in for the real one.
        createAndRegisterMock(PlatformTransactionManager.class);
        createAndRegisterMock(MeasurementTypeDao.class);
        measurementTypeImportService = createAndRegisterMock(
                io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementTypeImportService.class);
        createAndRegisterMock(DemographicCustDao.class);
        billing = createAndRegisterMock(BillingDao.class);
        createAndRegisterMock(AllergyDao.class);
        createAndRegisterMock(CdsTemporalReadService.class);
        charts = createAndRegisterMock(EChartDao.class);
        caseManagement = createAndRegisterMock(CaseManagementManager.class);
        demographics = createAndRegisterMock(DemographicManager.class);
        for (String id : List.of("101", "202")) {
            Demographic patient = new Demographic();
            patient.setDemographicNo(Integer.parseInt(id));
            patient.setFirstName("Synthetic " + id);
            patient.setLastName("Owned");
            patient.setSex("F");
            patient.setYearOfBirth("1980");
            patient.setMonthOfBirth("01");
            patient.setDateOfBirth("02");
            when(demographics.getDemographic(user, id)).thenReturn(patient);
        }
        request.setParameter("formName", "VTForm");
        request.setParameter("value(formName)", "VTForm");
        request.setParameter("value(formId)", "0");
        request.setParameter("value(visitCod)", "2026-10-15");
        request.setParameter("value(WTValue)", "75");
        request.setParameter("value(WTDate)", "2026-10-15");
        request.setParameter("value(WTComments)", "Owned chart measurement");
        for (String field : List.of("diagnosisVT", "subjective", "objective", "assessment", "plan")) {
            request.setParameter("value(" + field + ")", "Synthetic " + field);
        }
        request.setParameter("submit", "save");
    }

    private static InputStream definition() {
        return new ByteArrayInputStream(DEFINITION.getBytes(StandardCharsets.UTF_8));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldWarnSeparatelyFromPrescriptions_whenFluShotLookupFails(boolean hasPrescription) throws Exception {
        when(billing.findBillings(101, FLU_CODES))
                .thenThrow(new DataAccessResourceFailureException("Synthetic database detail"));
        if (hasPrescription) {
            var medication = mock(RxPrescriptionData.Prescription.class);
            when(medication.getRxDate()).thenReturn(java.sql.Date.valueOf("2025-09-12"));
            when(medication.getRxDisplay()).thenReturn("Synthetic prescription");
            openWithPrescriptions(medication);
            assertThat(request.getAttribute("drugs")).isEqualTo(List.of("2025-09-12    Synthetic prescription"));
        } else {
            openWithPrescriptions();
            assertThat(request.getAttribute("drugs")).isNull();
        }
        assertThat(request.getAttribute(FLU_WARNING)).isEqualTo(
                "Flu shot billing history is unavailable. Check the immunization record.");
        assertThat(request.getSession().getAttribute(FLU_WARNING)).isNull();
        assertThat(((Map<?, ?>) request.getAttribute("formValues")).containsKey(FLU_WARNING)).isFalse();
        assertThat(request.getAttribute("actionErrors")).isNull();
    }

    @Test
    void shouldKeepAnEmptyHistoryDistinctFromALookupFailure() throws Exception {
        when(billing.findBillings(101, FLU_CODES)).thenReturn(List.of());
        request.setParameter(FLU_WARNING, "Client-supplied text");
        openWithPrescriptions();
        assertThat(request.getAttribute("drugs")).isNull();
        assertThat(request.getAttribute(FLU_WARNING)).isNull();
    }

    @ParameterizedTest
    @CsvSource({"2025-10-08, '2025-10-08     Flu Shot'", ", '     Flu Shot'"})
    void shouldKeepTheExistingFluShotLine_whenBillingIsFound(String date, String expected) throws Exception {
        var shot = new Billing();
        shot.setBillingDate(date == null ? null : java.sql.Date.valueOf(date));
        when(billing.findBillings(101, FLU_CODES)).thenReturn(List.<Object[]>of(new Object[]{shot, new BillingDetail()}));
        openWithPrescriptions();
        assertThat(request.getAttribute("drugs")).isEqualTo(List.of(expected));
        assertThat(request.getAttribute(FLU_WARNING)).isNull();
    }

    /** Opens the form and answers as the page servlet does: with its page, or with the status of a refusal. */
    private void open() throws Exception {
        try {
            String page = newController(FrmSetupFormController.class).show(request.getParameter("formName"), user, request);
            request.getRequestDispatcher("/WEB-INF/jsp/" + page + ".jsp").forward(request, response);
        } catch (RuntimeException refused) {
            if (!(refused instanceof ErrorResponse answer)) {
                throw refused;
            }
            response.sendError(answer.getStatusCode().value());
        }
    }

    private void openWithPrescriptions(RxPrescriptionData.Prescription... prescriptions) throws Exception {
        request.setMethod("GET");
        request.setParameter("demographic_no", "101");
        var types = EctFindMeasurementTypeUtil.loadMeasurementTypes(definition());
        var patient = mock(RxPatientData.Patient.class);
        when(patient.getPrescribedDrugsUnique()).thenReturn(prescriptions);
        when(patient.getActiveAllergies()).thenReturn(new Allergy[0]);
        when(measurementTypeImportService.checkMeasurementTypes(any(), eq("VTForm"))).thenReturn(types);
        try (var rx = mockStatic(RxPatientData.class)) {
            rx.when(() -> RxPatientData.getPatient(user, 101)).thenReturn(patient);
            open();
            verify(billing).findBillings(101, FLU_CODES);
            assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/form/formVTForm.jsp");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"year", "month", "unknown", "exact"})
    void shouldRenderImportedMedicationDatePrecisionAndSourceDose_whenPreparingActualForm(String precision) throws Exception {
        request.setMethod("GET"); request.setParameter("demographic_no", "101");
        var types = EctFindMeasurementTypeUtil.loadMeasurementTypes(definition());
        var dates = createAndRegisterMock(PartialDateDao.class);
        registerMock(CdsTemporalReadService.class, new CdsTemporalReadService(dates));
        String tag = "year".equals(precision) ? PartialDate.YEARONLY
                : "month".equals(precision) ? PartialDate.YEARMONTH : null;
        when(dates.getFormat(PartialDate.DRUGS, 7, PartialDate.DRUGS_STARTDATE)).thenReturn(tag);
        var medication = mock(RxPrescriptionData.Prescription.class);
        when(medication.getDrugId()).thenReturn(7); when(medication.getCdsCurrentness()).thenReturn("CURRENT");
        when(medication.getStartDateUnknown()).thenReturn(!"exact".equals(precision));
        when(medication.getRxDate()).thenReturn("unknown".equals(precision) ? null
                : java.sql.Date.valueOf("month".equals(precision) ? "2024-03-01" : "2024-01-01"));
        when(medication.getSpecial()).thenReturn("Source medication half a tablet nightly");
        when(medication.getRxDisplay()).thenThrow(new AssertionError("Numeric legacy dose must not replace source text"));
        var rxPatient = mock(RxPatientData.Patient.class);
        when(rxPatient.getPrescribedDrugsUnique()).thenReturn(new RxPrescriptionData.Prescription[]{medication});
        when(rxPatient.getActiveAllergies()).thenReturn(new Allergy[0]);
        when(measurementTypeImportService.checkMeasurementTypes(any(), eq("VTForm"))).thenReturn(types);
        try (var rx = mockStatic(RxPatientData.class)) {
            rx.when(() -> RxPatientData.getPatient(user, 101)).thenReturn(rxPatient);
            open();
            String expected = switch (precision) {case "year" -> "2024";case "month" -> "2024-03";case "unknown" -> "Unknown";default -> "2024-01-01";};
            assertThat((List<?>) request.getAttribute("drugs")).singleElement()
                    .asString().startsWith(expected + "    ").contains("half a tablet nightly");
            assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/form/formVTForm.jsp");
        }
    }

    @ParameterizedTest
    @CsvSource({"101,202,0", "202,101,0", "101,202,88", "202,101,88"})
    void shouldRenderRequestedPatient_whenAnotherChartWasOpenedLast(String patient, String other, String formId) throws Exception {
        request.setMethod("GET");
        request.setParameter("demographic_no", patient);
        request.setParameter("value(formId)", formId);
        lastChart.setDemographicNo(other);
        var types = EctFindMeasurementTypeUtil.loadMeasurementTypes(definition());
        RxPatientData.Patient rxPatient = mock(RxPatientData.Patient.class);
        when(rxPatient.getPrescribedDrugsUnique()).thenReturn(new RxPrescriptionData.Prescription[0]);
        when(rxPatient.getActiveAllergies()).thenReturn(new Allergy[0]);
        Map<String, String> owned = ownedForm(patient);
        Issue concerns = new Issue();
        concerns.setId(17L);
        when(caseManagement.getIssueByCode(CaseManagementManager.IssueType.CONCERNS)).thenReturn(concerns);
        CaseManagementNote currentConcern = new CaseManagementNote();
        currentConcern.setNote("Current concern for " + patient);
        when(caseManagement.getActiveNotes(eq(user), eq(patient), aryEq(new String[]{"17"})))
                .thenReturn(List.of(currentConcern));
        EChart historical = new EChart();
        historical.setOngoingConcerns("Superseded legacy concern");
        when(charts.getLatestChart(Integer.valueOf(patient))).thenReturn(historical);
        when(measurementTypeImportService.checkMeasurementTypes(any(), eq("VTForm"))).thenReturn(types);
        try (var rx = mockStatic(RxPatientData.class)) {
            when(forms.findPatientRecord("formVTForm", 88, Integer.parseInt(patient)))
                    .thenReturn(owned);
            rx.when(() -> RxPatientData.getPatient(user, Integer.parseInt(patient))).thenReturn(rxPatient);

            open();

            Map<?, ?> values = (Map<?, ?>) request.getAttribute("formValues");
            assertRenderedFormIdentity(patient, formId, values);
            // No measurement history must render as an empty cell, never JSP's literal "null"
            // (#4612). This is checked on both fresh setup and an existing form's redisplay.
            for (String type : List.of("WT", "iEx", "WHR")) {
                assertThat(request.getAttribute(type + "LastData")).isEqualTo("");
                assertThat(request.getAttribute(type + "LDDate")).isEqualTo("");
            }
            if ("88".equals(formId)) {
                assertThat(values.get("WTValue")).isEqualTo("72.5");
                assertThat(values.get("WTComments")).isEqualTo("Owned <script> text");
                assertThat(values.get("subjective")).isEqualTo("Owned subjective");
                verify(forms).findPatientRecord("formVTForm", 88, Integer.parseInt(patient));
            } else {
                assertThat(values.get("iExValue")).isEqualTo("");
                assertThat(values.get("iExDate")).isEqualTo("");
                assertThat(values.get("WHRValue")).isEqualTo("");
                assertThat(values.get("WHRDate")).isEqualTo("");
                assertThat(values.get("WTDate")).isNotNull().isNotEqualTo("");
            }
            assertThat(request.getSession().getAttribute("EctSessionBean")).isSameAs(lastChart);
            assertThat(lastChart.getDemographicNo()).isEqualTo(other);
            assertThat(request.getAttribute("ongoingConcerns")).isEqualTo("Current concern for " + patient);
            verify(caseManagement).getActiveNotes(eq(user), eq(patient), aryEq(new String[]{"17"}));
            verifyNoInteractions(charts);
            verify(demographics, never()).getDemographic(user, other);
            verify(security).hasPrivilege(user, "_demographic", "w", patient);
            verify(security).hasPrivilege(user, "_form", "r", patient);
            verify(measurements, never()).persist(any());
        }
    }

    private void assertRenderedFormIdentity(String patient, String formId, Map<?, ?> values) {
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/form/formVTForm.jsp");
        assertThat(request.getAttribute("formDemographicNo")).isEqualTo(patient);
        assertThat(((Demographic) request.getAttribute("formPatient")).getDemographicNo()).isEqualTo(Integer.valueOf(patient));
        assertThat(values.get("visitCod")).isNotNull();
        assertThat(values.get("formId")).isEqualTo(formId);
    }

    @ParameterizedTest
    @ValueSource(strings = {"_demographic", "_eChart", "_casemgmt.notes"})
    void shouldRenderFormWithUnavailableConcerns_whenUserLacksChartReadScope(String object) throws Exception {
        request.setMethod("GET");
        request.setParameter("demographic_no", "101");
        when(security.hasPrivilege(user, object, "r", "101")).thenReturn(false);
        RxPatientData.Patient rxPatient = mock(RxPatientData.Patient.class);
        when(rxPatient.getPrescribedDrugsUnique()).thenReturn(new RxPrescriptionData.Prescription[0]);
        when(rxPatient.getActiveAllergies()).thenReturn(new Allergy[0]);
        var types = EctFindMeasurementTypeUtil.loadMeasurementTypes(definition());
        when(measurementTypeImportService.checkMeasurementTypes(any(), eq("VTForm"))).thenReturn(types);
        try (var rx = mockStatic(RxPatientData.class)) {
            rx.when(() -> RxPatientData.getPatient(user, 101)).thenReturn(rxPatient);
            open();
            assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/form/formVTForm.jsp");
            assertThat(request.getAttribute("ongoingConcerns")).isEqualTo("Unavailable (chart access required)");
            verifyNoInteractions(caseManagement, charts);
        }
    }

    @ParameterizedTest
    @CsvSource({"101,202,save,0", "202,101,save,0", "101,202,exit,0", "202,101,exit,0",
            "101,202,save,88", "202,101,save,88"})
    void shouldSaveOnlyRequestedPatient_whenSessionPointsAtAnotherChart(String patient, String other, String submit, String formId) throws Exception {
        request.setParameter("demographicNo", patient);
        request.setParameter("value(formId)", formId);
        request.setParameter("submit", submit);
        request.setParameter("provider_no", "forged");
        lastChart.setDemographicNo(other);
        Map<String, String> owned = ownedForm(patient);
        try (var records = mockConstruction(FrmRecordHelp.class, (record, context) ->
                     when(record.saveFormRecord(any(), anyString(), any(Object[].class))).thenReturn(77))) {
            when(forms.findPatientRecord("formVTForm", 88, Integer.parseInt(patient)))
                    .thenReturn(owned);
            FrmFormController action = newController(FrmFormController.class);
            if ("exit".equals(submit)) {
                action.submitAndExit(request, response, PageRequests.messages());
            } else {
                action.submit(request, response, PageRequests.messages());
            }
            ArgumentCaptor<Properties> saved = ArgumentCaptor.forClass(Properties.class);
            verify(records.constructed().getFirst()).saveFormRecord(saved.capture(),
                    eq("SELECT * FROM formVTForm WHERE demographic_no=? AND ID=0"), eq(patient));
            assertThat(saved.getValue().getProperty("demographic_no")).isEqualTo(patient);
            assertThat(saved.getValue().getProperty("provider_no")).isEqualTo("999998");
            assertThat(saved.getValue().getProperty("WTValue")).isEqualTo("75");
            assertThat(saved.getValue().getProperty("givenName")).isEqualTo("Synthetic " + patient);
            assertThat(lastChart.getDemographicNo()).isEqualTo(other);
            assertThat(request.getSession().getAttribute("EctSessionBean")).isSameAs(lastChart);
            if ("exit".equals(submit)) {
                ArgumentCaptor<Measurement> measured = ArgumentCaptor.forClass(Measurement.class);
                verify(measurements).persist(measured.capture());
                assertThat(measured.getValue().getDemographicId()).isEqualTo(Integer.valueOf(patient));
                assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/form/formSaveAndExit.jsp");
                assertThat(request.getAttribute("demographicNo")).isEqualTo(patient);
                assertThat(request.getAttribute("diagnosisVT")).isEqualTo("See Vascular Tracker Template");
            } else {
                verify(measurements, never()).persist(any());
                assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/form/SetupForm?formName=VTForm&formId=77&demographic_no=" + patient);
            }
            verify(demographics, never()).getDemographic(user, other);
            verify(security).hasPrivilege(user, "_form", "w", patient);
            verify(security).hasPrivilege(user, "_demographic", "w", patient);
        }
    }

    private static Map<String, String> ownedForm(String patient) {
        return Map.of("ID", "88", "demographic_no", patient, "visitCod", "2026-10-15", "WTValue", "72.5",
                "WTDate", "2026-10-15", "WTComments", "Owned <script> text", "Subjective", "Owned subjective");
    }

    @ParameterizedTest
    @ValueSource(strings = {"save", "exit"})
    void shouldIgnoreForgedHiddenHistory_beforeValidationAndMeasurementWrites(String submit) throws Exception {
        request.setParameter("demographic_no", "101");
        request.setParameter("submit", submit);
        for (String type : List.of("iEx", "WHR")) {
            request.setParameter("value(" + type + "Value)", "forged invalid clinical result");
            request.setParameter("value(" + type + "Date)", "not a date");
            request.setParameter("value(" + type + "Comments)", "forged comment");
        }
        try (var records = mockConstruction(FrmRecordHelp.class, (record, context) ->
                when(record.saveFormRecord(any(), anyString(), any(Object[].class))).thenReturn(77))) {
            FrmFormController action = newController(FrmFormController.class);
            PageMessages messages = PageRequests.messages();
            if ("exit".equals(submit)) {
                action.submitAndExit(request, response, messages);
            } else {
                action.submit(request, response, messages);
            }
            // Validation errors remain observable even though this legacy action overwrites its
            // boolean valid flag later; checking only a successful response would miss this guard.
            assertThat(messages.errors()).isEmpty();
            ArgumentCaptor<Properties> saved = ArgumentCaptor.forClass(Properties.class);
            verify(records.constructed().getFirst()).saveFormRecord(saved.capture(), anyString(), eq("101"));
            assertThat(saved.getValue()).doesNotContainKeys("iExValue", "iExDate", "iExComments",
                    "WHRValue", "WHRDate", "WHRComments");
            if ("exit".equals(submit)) {
                ArgumentCaptor<Measurement> captured = ArgumentCaptor.forClass(Measurement.class);
                verify(measurements).persist(captured.capture());
                assertThat(captured.getValue().getType()).isEqualTo("WT");
                verify(measurements).find(any(MeasurementDaoImpl.SearchCriteria.class));
                verifyNoMoreInteractions(measurements);
            } else {
                verifyNoInteractions(measurements);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"invalid", "negative", "overflow", "conflicting aliases", "conflicting repeats"})
    void shouldRejectInvalidFormId_beforeAnyFormOrClinicalAccess(String scenario) throws Exception {
        request.setParameter("demographic_no", "101");
        switch (scenario) {
            case "invalid" -> request.setParameter("value(formId)", "bad");
            case "negative" -> request.setParameter("value(formId)", "-1");
            case "overflow" -> request.setParameter("value(formId)", "2147483648");
            case "conflicting aliases" -> request.setParameter("formId", "88");
            case "conflicting repeats" -> request.setParameter("value(formId)", "0", "88");
            default -> throw new IllegalArgumentException(scenario);
        }
        try (var records = mockConstruction(FrmRecordHelp.class)) {
            open();
            assertThat(response.getStatus()).isEqualTo(400);
            response = new MockHttpServletResponse();
            newController(FrmFormController.class).submit(request, response, PageRequests.messages());
            assertThat(response.getStatus()).isEqualTo(400);
            response = new MockHttpServletResponse();
            newController(FrmFormController.class).submitAndExit(request, response, PageRequests.messages());
            assertThat(response.getStatus()).isEqualTo(400);
            verifyNoInteractions(forms, measurements, demographics, charts, security);
            assertThat(records.constructed()).isEmpty();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "invalid", "conflicting aliases", "conflicting repeats", "overflow", "zero"})
    void shouldRejectAmbiguousPatient_beforeAnyFormOrClinicalAccess(String scenario) throws Exception {
        switch (scenario) {
            case "invalid" -> request.setParameter("demographic_no", "101x");
            case "conflicting aliases" -> {
                request.setParameter("demographic_no", "101");
                request.setParameter("demographicNo", "202");
            }
            case "conflicting repeats" -> request.setParameter("demographic_no", "101", "202");
            case "overflow" -> request.setParameter("demographic_no", "2147483648");
            case "zero" -> request.setParameter("demographic_no", "0");
            default -> { }
        }
        try (var records = mockConstruction(FrmRecordHelp.class)) {
            open();
            assertThat(response.getStatus()).isEqualTo(400);
            response = new MockHttpServletResponse();
            newController(FrmFormController.class).submit(request, response, PageRequests.messages());
            assertThat(response.getStatus()).isEqualTo(400);
            verifyNoInteractions(forms, measurements, demographics, charts, security);
            assertThat(records.constructed()).isEmpty();
            assertThat(lastChart.getDemographicNo()).isEqualTo("202");
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRejectForeignOrMissingForm_beforePrefillOrSaving(boolean setup) throws Exception {
        request.setParameter("demographic_no", "101");
        request.setParameter("value(formId)", "88");
        Map<String, String> rows = null;
        try (var records = mockConstruction(FrmRecordHelp.class)) {
            when(forms.findPatientRecord("formVTForm", 88, 101))
                    .thenReturn(rows);
            if (setup) {
                open();
            } else {
                newController(FrmFormController.class).submit(request, response, PageRequests.messages());
            }
            assertThat(response.getStatus()).isEqualTo(400);
            verify(forms).findPatientRecord("formVTForm", 88, 101);
            verifyNoInteractions(measurements, demographics, charts);
            assertThat(records.constructed()).isEmpty();
            assertThat(lastChart.getDemographicNo()).isEqualTo("202");
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldDenyUnauthorizedPatient_beforeAnyFormOrClinicalAccess(boolean setup) throws Exception {
        request.setParameter("demographic_no", "101");
        when(security.hasPrivilege(eq(user), anyString(), anyString(), eq("101"))).thenReturn(false);
        try (var records = mockConstruction(FrmRecordHelp.class)) {
            assertThatThrownBy(() -> {
                if (setup) open(); else newController(FrmFormController.class).submit(request, response, PageRequests.messages());
            }).isInstanceOf(SecurityException.class);
            verifyNoInteractions(forms, measurements, demographics, charts);
            assertThat(records.constructed()).isEmpty();
        }
    }

    @ParameterizedTest
    @CsvSource({"setup,0", "setup,88", "save,0", "save,88", "exit,0", "exit,88"})
    void shouldRefuseAnExcludedRecord_beforeReadingOrWritingTheRequestedForm(String operation, String formId)
            throws Exception {
        request.setMethod("setup".equals(operation) ? "GET" : "POST");
        request.setParameter("demographic_no", "101");
        request.setParameter("value(formId)", formId);
        request.setParameter("submit", operation);
        // Module grants remain intact, as with a separate _eChart$patient record exclusion.
        when(security.isAllowedAccessToPatientRecord(user, 101)).thenReturn(false);
        Map<String, String> owned = ownedForm("101");
        RxPatientData.Patient rxPatient = mock(RxPatientData.Patient.class);
        when(rxPatient.getPrescribedDrugsUnique()).thenReturn(new RxPrescriptionData.Prescription[0]);
        when(rxPatient.getActiveAllergies()).thenReturn(new Allergy[0]);
        var types = EctFindMeasurementTypeUtil.loadMeasurementTypes(definition());
        when(measurementTypeImportService.checkMeasurementTypes(any(), eq("VTForm"))).thenReturn(types);
        try (var rx = mockStatic(RxPatientData.class); var definitions = mockStatic(EctFindMeasurementTypeUtil.class);
             var records = mockConstruction(FrmRecordHelp.class, (record, context) ->
                     when(record.saveFormRecord(any(), anyString(), any(Object[].class))).thenReturn(77))) {
            when(forms.findPatientRecord("formVTForm", 88, 101))
                    .thenReturn(owned);
            rx.when(() -> RxPatientData.getPatient(user, 101)).thenReturn(rxPatient);
            definitions.when(() -> EctFindMeasurementTypeUtil.loadMeasurementTypes(any(InputStream.class))).thenReturn(types);
            clearInvocations(forms, measurementTypeImportService);
            rx.clearInvocations();
            definitions.clearInvocations();

            assertThatThrownBy(() -> {
                if ("setup".equals(operation)) open();
                else if ("exit".equals(operation)) newController(FrmFormController.class).submitAndExit(request, response, PageRequests.messages());
                else newController(FrmFormController.class).submit(request, response, PageRequests.messages());
            }).isInstanceOf(SecurityException.class).hasMessage("Patient record access denied");

            verifyNoInteractions(forms, measurements, demographics, charts, measurementTypeImportService);
            rx.verifyNoInteractions();
            definitions.verifyNoInteractions();
            assertThat(records.constructed()).isEmpty();
            assertThat(request.getAttribute("formPatient")).isNull();
            assertThat(request.getAttribute("formValues")).isNull();
            assertThat(response.getForwardedUrl()).isNull();
            assertThat(response.getRedirectedUrl()).isNull();
            assertThat(request.getSession().getAttribute("EctSessionBean")).isSameAs(lastChart);
            assertThat(lastChart.getDemographicNo()).isEqualTo("202");
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRetainFormOnlyAccess_withoutAChartProgramOrEchartModuleGrant(boolean setup) throws Exception {
        when(security.hasPrivilege(eq(user), anyString(), anyString(), anyString())).thenAnswer(call ->
                List.of("_form", "_demographic").contains(call.getArgument(1)));
        if (setup) {
            shouldRenderFormWithUnavailableConcerns_whenUserLacksChartReadScope("_eChart");
            // Checking whether a prefill is readable must not turn into loading that data.
            verify(security).hasPrivilege(user, "_eChart", "r", "101");
            verifyNoInteractions(caseManagement, charts);
        } else {
            shouldSaveOnlyRequestedPatient_whenSessionPointsAtAnotherChart("101", "202", "exit", "0");
            verify(security, never()).hasPrivilege(eq(user), eq("_eChart"), anyString(), anyString());
        }
        verify(security, never()).hasPrivilege(eq(user), eq("_casemgmt.notes"), anyString(), anyString());
    }

    @ParameterizedTest
    @CsvSource({"GET,save,0", "HEAD,save,0", "PUT,save,0", "GET,exit,0", "HEAD,exit,0", "PUT,exit,0",
            "GET,save,88", "HEAD,save,88", "PUT,save,88", "GET,exit,88", "HEAD,exit,88", "PUT,exit,88"})
    void shouldRefuseNonPostSubmission_beforeAnyClinicalOrFormAccess(String method, String operation, String formId)
            throws Exception {
        request.setMethod(method);
        request.setParameter("demographic_no", "101");
        request.setParameter("value(formId)", formId);
        request.setParameter("submit", operation);
        Map<String, String> owned = ownedForm("101");
        var types = EctFindMeasurementTypeUtil.loadMeasurementTypes(definition());
        try (var definitions = mockStatic(EctFindMeasurementTypeUtil.class);
             var records = mockConstruction(FrmRecordHelp.class, (record, context) ->
                     when(record.saveFormRecord(any(), anyString(), any(Object[].class))).thenReturn(77))) {
            when(forms.findPatientRecord("formVTForm", 88, 101))
                    .thenReturn(owned);
            definitions.when(() -> EctFindMeasurementTypeUtil.loadMeasurementTypes(any(InputStream.class))).thenReturn(types);
            clearInvocations(forms);
            definitions.clearInvocations();

            String handler = "exit".equals(operation) ? "submitAndExit" : "submit";
            DeclaredMethods.refuse(newController(FrmFormController.class), handler, request, response);

            assertThat(response.getStatus()).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
            verifyNoInteractions(security, forms, measurements, demographics, charts);
            definitions.verifyNoInteractions();
            assertThat(records.constructed()).isEmpty();
            assertThat(response.getForwardedUrl()).isNull();
            assertThat(response.getRedirectedUrl()).isNull();
            assertThat(lastChart.getDemographicNo()).isEqualTo("202");
        }
    }

    @Test
    void shouldReturnControlledServerError_whenOwnedRecordLookupFails() throws Exception {
        request.setParameter("demographic_no", "101");
        request.setParameter("value(formId)", "88");
        try (var records = mockConstruction(FrmRecordHelp.class)) {
            when(forms.findPatientRecord("formVTForm", 88, 101))
                    .thenThrow(new jakarta.persistence.PersistenceException("Synthetic lookup failure"));

            assertThatThrownBy(this::open).as("the general error page with an incident number")
                    .isInstanceOf(IllegalStateException.class).hasNoSuppressedExceptions();
            assertThat(response.getForwardedUrl()).isNull();
            assertThat(response.getRedirectedUrl()).isNull();
            assertThat(request.getAttribute("formPatient")).isNull();
            assertThat(request.getAttribute("formValues")).isNull();
            assertThat(records.constructed()).isEmpty();
            verifyNoInteractions(measurements, demographics, charts);
            assertThat(request.getSession().getAttribute("EctSessionBean")).isSameAs(lastChart);
            assertThat(lastChart.getDemographicNo()).isEqualTo("202");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"SetupForm.doUnexpected?formName=VTForm", "SetupFormOther?formName=VTForm", "Other?formName=VTForm"})
    void shouldRejectUnregisteredEndpoint_despiteMatchingFormTable(String route) throws Exception {
        request.setParameter("demographic_no", "101");
        EncounterForm registration = new EncounterForm();
        registration.setFormValue(route);
        when(forms.findByFormTable("formVTForm")).thenReturn(List.of(registration));
        open();
        assertThat(response.getStatus()).isEqualTo(400);
        response = new MockHttpServletResponse();
        newController(FrmFormController.class).submit(request, response, PageRequests.messages());
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(measurements, demographics, charts);
    }

    @Test
    void shouldReportFailedFormInsert_withoutRedirectingToAnotherRecord() throws Exception {
        request.setParameter("demographic_no", "101");
        try (var records = mockConstruction(FrmRecordHelp.class, (record, context) ->
                when(record.saveFormRecord(any(), anyString(), any(Object[].class))).thenThrow(new SQLException("owned failure")))) {
            newController(FrmFormController.class).submit(request, response, PageRequests.messages());
            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(response.getRedirectedUrl()).isNull();
            verify(measurements, never()).persist(any());
        }
    }

    @Test
    void shouldCoerceMissingOptionalFieldsAndNullNames_withoutNullPointerFailure() throws Exception {
        request.setParameter("demographic_no", "101");
        request.removeParameter("value(diagnosisVT)");
        request.removeParameter("value(subjective)");
        request.removeParameter("value(objective)");
        request.removeParameter("value(assessment)");
        request.removeParameter("value(plan)");
        Demographic sparsePatient = new Demographic();
        sparsePatient.setDemographicNo(101);
        sparsePatient.setFirstName(null);
        sparsePatient.setLastName(null);
        sparsePatient.setSex(null);
        when(demographics.getDemographic(user, "101")).thenReturn(sparsePatient);
        try (var records = mockConstruction(FrmRecordHelp.class, (record, context) ->
                when(record.saveFormRecord(any(), anyString(), any(Object[].class))).thenReturn(77))) {
            newController(FrmFormController.class).submit(request, response, PageRequests.messages());
            assertThat(response.getStatus()).isEqualTo(302);
            ArgumentCaptor<Properties> saved = ArgumentCaptor.forClass(Properties.class);
            verify(records.constructed().getFirst()).saveFormRecord(saved.capture(), anyString(), eq("101"));
            assertThat(saved.getValue().getProperty("surname")).isEqualTo("");
            assertThat(saved.getValue().getProperty("givenName")).isEqualTo("");
            assertThat(saved.getValue().getProperty("gender")).isEqualTo("");
            assertThat(saved.getValue().getProperty("Diagnosis")).isEqualTo("");
            assertThat(saved.getValue().getProperty("Subjective")).isEqualTo("");
            assertThat(saved.getValue().getProperty("Objective")).isEqualTo("");
            assertThat(saved.getValue().getProperty("Assessment")).isEqualTo("");
            assertThat(saved.getValue().getProperty("Plan")).isEqualTo("");
        }
    }

    @Test
    void shouldNotLogMeasurementInputValue_atDebugLevel() throws Exception {
        request.setParameter("demographic_no", "101");
        request.setParameter("value(WTValue)", "FAKE-WT-CANARY-75");
        List<String> capturedLogMessages = new CopyOnWriteArrayList<>();
        LoggerContext ctx = (LoggerContext) LogManager.getContext(false);
        Configuration cfg = ctx.getConfiguration();
        AbstractAppender appender = new AbstractAppender(
                "FrmFormPhiCapture", null, PatternLayout.createDefaultLayout(), true, null) {
            @Override
            public void append(LogEvent event) {
                capturedLogMessages.add(event.getMessage().getFormattedMessage());
            }
        };
        appender.start();
        LoggerConfig rootConfig = cfg.getRootLogger();
        Level previousLevel = rootConfig.getLevel();
        rootConfig.addAppender(appender, Level.DEBUG, null);
        rootConfig.setLevel(Level.DEBUG);
        ctx.updateLoggers();
        try (var records = mockConstruction(FrmRecordHelp.class, (record, context) ->
                when(record.saveFormRecord(any(), anyString(), any(Object[].class))).thenReturn(77))) {
            newController(FrmFormController.class).submit(request, response, PageRequests.messages());
            assertThat(response.getStatus()).isEqualTo(302);
            assertThat(capturedLogMessages).noneMatch(msg -> msg.contains("FAKE-WT-CANARY-75"));
            assertThat(capturedLogMessages).noneMatch(msg -> msg.contains("inputValue:"));
        } finally {
            rootConfig.removeAppender("FrmFormPhiCapture");
            rootConfig.setLevel(previousLevel);
            appender.stop();
            ctx.updateLoggers();
        }
    }

    @Test
    void shouldIgnoreSubmitParameter_whenCallingSaveOnlyRoute() throws Exception {
        request.setParameter("demographic_no", "101");
        request.setParameter("submit", "exit");
        try (var records = mockConstruction(FrmRecordHelp.class, (record, context) ->
                when(record.saveFormRecord(any(), anyString(), any(Object[].class))).thenReturn(77))) {
            newController(FrmFormController.class).submit(request, response, PageRequests.messages());
            assertThat(response.getStatus()).isEqualTo(302);
            assertThat(response.getRedirectedUrl())
                    .isEqualTo("/carlos/form/SetupForm?formName=VTForm&formId=77&demographic_no=101");
            verifyNoInteractions(measurements);
        }
    }
}
