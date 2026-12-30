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
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.text.MessageFormat;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.web.EncounterDraftService;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetCustomizationDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.FlowSheetItem;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager;
import org.springframework.transaction.PlatformTransactionManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;


/**
 * Unit tests for {@link EctMeasurementsController}.
 */
@DisplayName("EctMeasurementsController")
@Tag("unit")
@Tag("clinical")
class EctMeasurementsControllerUnitTest extends CarlosUnitTestBase {

    private static final String DRAFT_ID_HEADER = "X-Carlos-Encounter-Draft-Id";
    private MockedStatic<LoggedInInfo> loggedInInfoMock;

    private SecurityInfoManager securityInfoManager;
    private MeasurementTypeDao measurementTypeDao;
    private EncounterDraftService encounterDrafts;
    private LoggedInInfo loggedInInfo;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private EctMeasurementsController action;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest("POST", "/encounter/Measurements");
        response = new MockHttpServletResponse();

        securityInfoManager = mock(SecurityInfoManager.class);
        measurementTypeDao = mock(MeasurementTypeDao.class);
        loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(PlatformTransactionManager.class, new RecordingTransactionManager());
        registerMock(MeasurementTypeDao.class, measurementTypeDao);
        encounterDrafts = createAndRegisterMock(EncounterDraftService.class);

        when(securityInfoManager.hasPrivilege(loggedInInfo, "_measurement", "w", null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_measurement", "w", "123")).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 123)).thenReturn(true);
        when(measurementTypeDao.findByTypeAndMeasuringInstruction(any(), any())).thenReturn(List.of());

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);

        action = newController(EctMeasurementsController.class);
    }

    @AfterEach
    void tearDown() {
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
    }

    @Test
    @DisplayName("should return validation errors as JSON for an AJAX request")
    void shouldReturnValidationErrors_asJsonForAjaxRequest() throws Exception {
        request.setParameter("demographicNo", "123");
        request.setParameter("numType", "1");
        request.setParameter("ajax", "true");
        request.setParameter("parentChanged", "false");
        request.setParameter("inputValue-0", "1");
        request.setParameter("inputType-0", "TEST");
        request.setParameter("inputTypeDisplayName-0", "Test measurement");
        request.setParameter("inputMInstrc-0", "NA");
        request.setParameter("comments-0", "");
        request.setParameter("date-0", "invalid-date");

        String result = action.execute(request, response, PageRequests.messageKeys());

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getRedirectedUrl()).isNull();
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getContentAsString()).contains("errors.invalidDate");
    }

    @Test
    @DisplayName("should report an empty measurement group as a validation failure")
    void shouldReportEmptyGroup_asValidationFailure() throws Exception {
        request.getSession().setAttribute("user", "999998");
        request.setParameter("demographicNo", "123");
        request.setParameter("numType", "0");
        request.setParameter("ajax", "true");
        request.setParameter("skipCreateNote", "true");

        String result = action.execute(request, response, PageRequests.messageKeys());

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getContentAsString())
                .contains("oscarEncounter.measurements.enterReading").doesNotContain("encounterText");
    }

    /** One valid reading posted the way the Vitals group posts it. */
    private void postReading(int index, String type, String value, String comment) {
        request.setParameter("inputValue-" + index, value);
        request.setParameter("inputType-" + index, type);
        request.setParameter("inputTypeDisplayName-" + index, type);
        request.setParameter("inputMInstrc-" + index, "NA");
        request.setParameter("comments-" + index, comment);
        request.setParameter("date-" + index, "2026-03-04");
    }

    @Test
    @DisplayName("should refuse a reading dated in the future and store nothing")
    void shouldRefuseReading_whenObservationDateIsInTheFuture() throws Exception {
        MeasurementDao measurements = createAndRegisterMock(MeasurementDao.class);
        request.getSession().setAttribute("user", "999998");
        request.setParameter("demographicNo", "123");
        request.setParameter("numType", "1");
        request.setParameter("ajax", "true");
        request.setParameter("skipCreateNote", "true");
        postReading(0, "WT", "70", "");
        request.setParameter("date-0", java.time.LocalDate.now().plusYears(1) + " 09:30:00");

        assertThat(action.execute(request, response, PageRequests.messageKeys())).isEqualTo(PageSupport.NONE);

        assertThat(response.getContentAsString()).contains("errors.futureDate");
        org.mockito.Mockito.verifyNoInteractions(measurements);
    }

    @Test
    @DisplayName("should accept a reading of today, and of the day a browser east of the server has already reached")
    void shouldStoreReading_forTodayAndTheNextCalendarDay() throws Exception {
        MeasurementDao measurements = createAndRegisterMock(MeasurementDao.class);
        request.getSession().setAttribute("user", "999998");
        request.setParameter("demographicNo", "123");
        request.setParameter("numType", "2");
        request.setParameter("ajax", "true");
        request.setParameter("skipCreateNote", "true");
        postReading(0, "WT", "70", "");
        request.setParameter("date-0", java.time.LocalDate.now() + " 23:59:59");
        postReading(1, "WT", "71", "");
        request.setParameter("date-1", java.time.LocalDate.now().plusDays(1).toString());

        assertThat(action.execute(request, response, PageRequests.messageKeys())).isEqualTo(PageSupport.NONE);

        org.mockito.Mockito.verify(measurements, org.mockito.Mockito.times(2)).persist(any(Measurement.class));
    }

    @Test
    @DisplayName("should audit each stored reading against the patient without its value or comment")
    void shouldAuditEachStoredReadingAgainstThePatient_whenReadingsAreEntered() throws Exception {
        io.github.carlos_emr.carlos.commn.dao.MeasurementDao measurements =
                mock(io.github.carlos_emr.carlos.commn.dao.MeasurementDao.class);
        registerMock(io.github.carlos_emr.carlos.commn.dao.MeasurementDao.class, measurements);
        java.util.concurrent.atomic.AtomicInteger nextId = new java.util.concurrent.atomic.AtomicInteger(700);
        org.mockito.Mockito.doAnswer(call -> {
            io.github.carlos_emr.carlos.commn.model.Measurement stored = call.getArgument(0);
            org.springframework.test.util.ReflectionTestUtils.setField(stored, "id", nextId.incrementAndGet());
            return null;
        }).when(measurements).persist(any(io.github.carlos_emr.carlos.commn.model.Measurement.class));
        request.getSession().setAttribute("user", "999998");
        request.setRemoteAddr("192.0.2.7");
        request.setParameter("demographicNo", "123");
        request.setParameter("numType", "3");
        request.setParameter("ajax", "true");
        request.setParameter("skipCreateNote", "true");
        postReading(0, "BP", "128/82", "FAKE-COMMENT after exertion");
        postReading(1, "HR", "", "");
        postReading(2, "TEMP", "37.1", "");

        String result = action.execute(request, response, PageRequests.messageKeys());

        assertThat(result).isEqualTo(PageSupport.NONE);
        // One row per reading stored (the empty HR box stores nothing), named by its id.
        logActionMock.verify(() -> io.github.carlos_emr.carlos.log.LogAction.addLogStrict("999998",
                io.github.carlos_emr.carlos.log.LogConst.ADD, io.github.carlos_emr.carlos.log.LogConst.CON_MEASUREMENT,
                "701", "192.0.2.7", "123", null));
        logActionMock.verify(() -> io.github.carlos_emr.carlos.log.LogAction.addLogStrict("999998",
                io.github.carlos_emr.carlos.log.LogConst.ADD, io.github.carlos_emr.carlos.log.LogConst.CON_MEASUREMENT,
                "702", "192.0.2.7", "123", null));
        // The clinical values are never copied into the audit data column.
        logActionMock.verifyNoMoreInteractions();
    }

    @Test
    void shouldStoreReading_forFlowsheetKnownOnlyToThePatientsChart() throws Exception {
        registerMock(MeasurementDao.class, mock(MeasurementDao.class));
        var customizations = mock(FlowSheetCustomizationDao.class);
        when(customizations.getFlowSheetCustomizations("fpat", "999998", 123)).thenReturn(List.of());
        registerMock(FlowSheetCustomizationDao.class, customizations);
        var sheet = new MeasurementFlowSheet();
        sheet.addListItem(new FlowSheetItem(new java.util.Hashtable<>(
                java.util.Map.of("measurement_type", "WT", "display_name", "Weight at home"))));
        var config = mock(MeasurementTemplateFlowSheetConfig.class);
        when(config.getFlowSheet("fpat", "999998", 123, List.of())).thenReturn(sheet);
        request.getSession().setAttribute("user", "999998");
        request.setParameter("demographicNo", "123");
        request.setParameter("numType", "2");
        request.setParameter("ajax", "true");
        request.setParameter("skipCreateNote", "true");
        request.setParameter("template", "fpat");
        postReading(0, "WT", "70", "");
        // An item removed from the flowsheet while the entry window was open.
        postReading(1, "HR", "72", "");

        try (var configLookup = mockStatic(MeasurementTemplateFlowSheetConfig.class)) {
            configLookup.when(MeasurementTemplateFlowSheetConfig::getInstance).thenReturn(config);
            assertThat(action.execute(request, response, PageRequests.messageKeys())).isEqualTo(PageSupport.NONE);
        }

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).contains("Weight at home    70").contains("HR    72");
    }

    @Test
    void shouldRetryARolledBackDraftGroup_andRejectChangesToAnAlreadyFiledForm() throws Exception {
        var transactions = new RecordingTransactionManager();
        registerMock(PlatformTransactionManager.class, transactions);
        MeasurementDao readings = createAndRegisterMock(MeasurementDao.class);
        action = newController(EctMeasurementsController.class);
        request.getSession().setAttribute("user", "999998");
        request.setParameter("demographicNo", "123");
        request.setParameter("numType", "1");
        request.setParameter("ajax", "true");
        request.setParameter("note", "Original draft.");
        request.setParameter("note_id", "0");
        request.setParameter("encounterDraftId", "41");
        request.setParameter(FormSubmissionGuard.PARAMETER, FormSubmissionGuard.issue(request.getSession(),
                FormSubmissionGuard.Scope.ENCOUNTER_MEASUREMENTS, "123"));
        postReading(0, "TEMP", "37.1", "");
        var drafts = new java.util.ArrayList<String>();
        when(encounterDrafts.authorizedDraftWriter(any(), any())).thenReturn(text -> {
            assertThat(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
            return false;
        }).thenReturn(text -> {
            response.setHeader(DRAFT_ID_HEADER, "42");
            return drafts.add(text);
        });
        action.execute(request, response, PageRequests.messageKeys());
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(transactions.rollbacks).isOne();
        org.mockito.Mockito.verifyNoInteractions(readings);

        submitAgain();
        assertThat(drafts).containsExactly("Original draft.\nTEMP    37.1 NA \n");
        assertThat(response.getHeader(DRAFT_ID_HEADER)).isEqualTo("42");
        String receipt = response.getContentAsString();
        assertThat(receipt).contains("\"draftSaved\":true");
        // A delayed reconciliation receives the original acknowledgment without re-writing
        // the draft, even if the lease holder has since saved additional material.
        String laterDraft = drafts.get(0) + "Further clinical text";
        drafts.set(0, laterDraft);
        submitAgain();
        assertThat(response.getContentAsString()).isEqualTo(receipt);
        assertThat(response.getHeader(DRAFT_ID_HEADER)).isEqualTo("42");
        submitAgain();
        assertThat(response.getContentAsString()).isEqualTo(receipt);
        assertThat(response.getHeader(DRAFT_ID_HEADER)).isEqualTo("42");
        assertThat(drafts).containsExactly(laterDraft);
        assertThat(transactions.commits).isOne();
        org.mockito.Mockito.verify(readings).persist(any(Measurement.class));

        request.setParameter("encounterDraftId", "43");
        submitAgain();
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getHeader(DRAFT_ID_HEADER)).isNull();
        request.setParameter("encounterDraftId", "41");
        postReading(0, "TEMP", "38.2", "");
        submitAgain();
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getHeader(DRAFT_ID_HEADER)).isNull();
        assertThat(response.getContentAsString()).contains("oscarEncounter.measurements.previouslySaved");
        assertThat(transactions.commits).isOne();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"0", "-1", "invalid", "2147483648"})
    void shouldReplayDigestOnlyReceipt_whenNoValidDraftIdWasReturned(String header) throws Exception {
        MeasurementDao readings = createAndRegisterMock(MeasurementDao.class);
        request.getSession().setAttribute("user", "999998");
        request.setParameter("demographicNo", "123");
        request.setParameter("numType", "1");
        request.setParameter("ajax", "true");
        request.setParameter("note", "Prior text");
        request.setParameter("note_id", "0");
        String token = FormSubmissionGuard.issue(request.getSession(), FormSubmissionGuard.Scope.ENCOUNTER_MEASUREMENTS, "123");
        request.setParameter(FormSubmissionGuard.PARAMETER, token);
        postReading(0, "TEMP", "37.1", "");
        when(encounterDrafts.authorizedDraftWriter(any(), any())).thenReturn(text -> {
            if (header != null) response.setHeader(DRAFT_ID_HEADER, header);
            return true;
        });
        action.execute(request, response, PageRequests.messageKeys());
        String receipt = response.getContentAsString();
        assertThat(receipt).contains("\"draftSaved\":true");
        var saved = FormSubmissionGuard.attempt(request.getSession(), token,
                FormSubmissionGuard.Scope.ENCOUNTER_MEASUREMENTS, "123", 0);
        assertThat(saved.result()).matches("[0-9a-f]{64}");
        submitAgain();
        assertThat(response.getContentAsString()).isEqualTo(receipt);
        assertThat(response.getHeader(DRAFT_ID_HEADER)).isNull();
        // A client explicitly starting a new draft cannot reuse this legacy submission.
        request.setParameter("encounterDraftId", "");
        submitAgain();
        assertThat(response.getStatus()).isEqualTo(409);
        org.mockito.Mockito.verify(encounterDrafts).authorizedDraftWriter(any(), any());
        org.mockito.Mockito.verify(readings).persist(any(Measurement.class));
    }

    private void submitAgain() throws Exception {
        response = new MockHttpServletResponse();
        newController(EctMeasurementsController.class).execute(request, response, PageRequests.messageKeys());
    }

    @Test
    void shouldRefuseAMissingObservationDateBeforeClaimingEitherForm() throws Exception {
        var readings = createAndRegisterMock(MeasurementDao.class);
        request.setParameter("demographicNo", "123");
        request.setParameter("numType", "1");
        request.setParameter("ajax", "true");
        postReading(0, "TEMP", "37.1", "");
        request.setParameter("date-0", " ");
        submitAgain();
        assertThat(response.getContentAsString()).contains("errors.invalidDate");
        String token = FormSubmissionGuard.issue(request.getSession(), FormSubmissionGuard.Scope.ENCOUNTER_MEASUREMENTS, "123");
        request.setParameter(FormSubmissionGuard.PARAMETER, token);
        request.setParameter("note", "Unsaved chart draft");
        request.removeParameter("date-0");
        submitAgain();
        assertThat(response.getContentAsString()).contains("errors.invalidDate");
        String replacement = new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree(response.getContentAsString()).path("replacementSubmission").asText();
        assertThat(replacement).isNotBlank().isNotEqualTo(token);
        var previous = FormSubmissionGuard.attempt(request.getSession(), token, FormSubmissionGuard.Scope.ENCOUNTER_MEASUREMENTS, "123", 0);
        assertThat(previous.verdict()).isEqualTo(FormSubmissionGuard.Verdict.STALE);
        var attempt = FormSubmissionGuard.attempt(request.getSession(), replacement, FormSubmissionGuard.Scope.ENCOUNTER_MEASUREMENTS, "123", 0);
        assertThat(attempt.verdict()).isEqualTo(FormSubmissionGuard.Verdict.PROCEED);
        attempt.claim().close();
        org.mockito.Mockito.verifyNoInteractions(readings);
    }

    @Test
    void shouldRejectOversizeComment_beforeFiling() throws Exception {
        request.setParameter("demographicNo", "123");
        request.setParameter("numType", "1");
        request.setParameter("ajax", "true");
        postReading(0, "TEMP", "37.1", "x".repeat(256));
        action.execute(request, response, PageRequests.messageKeys());
        assertThat(response.getContentAsString()).contains("oscarEncounter.measurements.commentTooLong:TEMP,255");
        logActionMock.verifyNoInteractions();
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "es", "fr", "pl", "pt-BR"})
    void shouldReturnOnePlainTextWarningPerOversizeComment_beforeFiling(String language) throws Exception {
        Locale locale = Locale.forLanguageTag(language);
        ResourceBundle messages = ResourceBundle.getBundle("oscarResources", locale);
        assertThat(messages.getLocale()).isEqualTo(locale);
        var readings = createAndRegisterMock(MeasurementDao.class);
        request.setParameter("demographicNo", "123");
        request.setParameter("numType", "3");
        request.setParameter("ajax", "true");
        postReading(0, "A1C", "6.2", "x".repeat(256));
        postReading(1, "TEMP", "37.1", "x".repeat(255));
        postReading(2, "EGFR", "90", "x".repeat(256));
        request.setParameter("inputTypeDisplayName-2", "Estimated GFR");

        action.execute(request, response, PageRequests.messages(locale));

        var errors = new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree(response.getContentAsString()).path("errors");
        assertThat(errors.size()).isEqualTo(2);
        assertThat(errors.get(0).asText()).contains("A1C", "255").doesNotContain("<", ">", "&");
        assertThat(errors.get(1).asText()).contains("Estimated GFR", "255").doesNotContain("<", ">", "&");
        var warning = new MessageFormat(messages.getString("oscarEncounter.measurements.commentTooLong"), locale);
        assertThat(errors.get(0).asText()).isEqualTo(warning.format(new Object[]{"A1C", "255"}));
        assertThat(errors.get(1).asText()).isEqualTo(warning.format(new Object[]{"Estimated GFR", "255"}));
        if (Locale.ENGLISH.equals(locale)) {
            assertThat(errors.get(0).asText()).isEqualTo("A1C cannot be more than 255 characters");
        }
        org.mockito.Mockito.verifyNoInteractions(readings);
        logActionMock.verifyNoInteractions();
    }

    @Test
    @DisplayName("should not audit a reading when validation refuses the submission")
    void shouldNotAudit_whenTheSubmissionIsInvalid() throws Exception {
        request.setParameter("demographicNo", "123");
        request.setParameter("numType", "1");
        request.setParameter("ajax", "true");
        postReading(0, "TEST", "1", "");
        request.setParameter("date-0", "invalid-date");

        action.execute(request, response, PageRequests.messageKeys());

        logActionMock.verifyNoInteractions();
    }

    @Test
    @DisplayName("should format out-of-range validation bounds without trailing .0 or scientific notation (#6406)")
    void shouldFormatRangeBoundsCleanly_whenReadingIsOutOfRange() throws Exception {
        MeasurementTypeDao measurementTypeDao = mock(MeasurementTypeDao.class);
        io.github.carlos_emr.carlos.commn.dao.ValidationsDao validationsDao =
                mock(io.github.carlos_emr.carlos.commn.dao.ValidationsDao.class);
        registerMock(MeasurementTypeDao.class, measurementTypeDao);
        registerMock(io.github.carlos_emr.carlos.commn.dao.ValidationsDao.class, validationsDao);
        registerMock(io.github.carlos_emr.carlos.commn.dao.MeasurementDao.class,
                mock(io.github.carlos_emr.carlos.commn.dao.MeasurementDao.class));

        io.github.carlos_emr.carlos.commn.model.MeasurementType measurementType =
                new io.github.carlos_emr.carlos.commn.model.MeasurementType();
        measurementType.setValidation("10");
        when(measurementTypeDao.findByTypeAndMeasuringInstruction("INR", "NA"))
                .thenReturn(List.of(measurementType));

        io.github.carlos_emr.carlos.commn.model.Validations rangeRule =
                new io.github.carlos_emr.carlos.commn.model.Validations();
        rangeRule.setMinValue(0.25d);
        rangeRule.setMaxValue(20.0d);
        rangeRule.setNumeric(true);
        when(validationsDao.find((Object) 10)).thenReturn(rangeRule);

        EctMeasurementsController rangeAction = newController(EctMeasurementsController.class);
        request.setParameter("demographicNo", "123");
        request.setParameter("numType", "1");
        request.setParameter("ajax", "true");
        postReading(0, "INR", "25", "");

        PageMessages messages = PageRequests.messageKeys();
        assertThat(rangeAction.execute(request, response, messages)).isEqualTo(PageSupport.NONE);
        assertThat(messages.errors()).containsExactly("errors.range:INR,0.25,20");
    }

    @Test
    @DisplayName("should accept free text for a type with no rule when an earlier row's rule is numeric")
    void shouldAcceptFreeText_whenEarlierRowRuleIsNumeric() throws Exception {
        MeasurementTypeDao measurementTypeDao = io.github.carlos_emr.carlos.utility.SpringUtils.getBean(MeasurementTypeDao.class);
        io.github.carlos_emr.carlos.commn.dao.ValidationsDao validationsDao =
                mock(io.github.carlos_emr.carlos.commn.dao.ValidationsDao.class);
        registerMock(io.github.carlos_emr.carlos.commn.dao.ValidationsDao.class, validationsDao);
        var saved = mock(MeasurementDao.class);
        registerMock(MeasurementDao.class, saved);
        io.github.carlos_emr.carlos.commn.model.MeasurementType numericType =
                new io.github.carlos_emr.carlos.commn.model.MeasurementType();
        numericType.setValidation("14");
        when(measurementTypeDao.findByTypeAndMeasuringInstruction("TEMP", "NA")).thenReturn(List.of(numericType));
        io.github.carlos_emr.carlos.commn.model.Validations numericRule = new io.github.carlos_emr.carlos.commn.model.Validations();
        numericRule.setNumeric(true);
        // EctValidation looks the rule up by an Integer id, so stub find(Object), not find(int).
        when(validationsDao.find((Object) Integer.valueOf(14))).thenReturn(numericRule);

        request.getSession().setAttribute("user", "999998");
        request.setParameter("demographicNo", "123");
        request.setParameter("numType", "2");
        request.setParameter("ajax", "true");
        request.setParameter("skipCreateNote", "true");
        postReading(0, "TEMP", "37.1", "");
        postReading(1, "ECGT", "FAKE sinus rhythm, rate 72 bpm, no acute ST changes", "");

        action.execute(request, response, PageRequests.messageKeys());

        verify(validationsDao).find((Object) 14);
        var readings = org.mockito.ArgumentCaptor.forClass(Measurement.class);
        verify(saved, times(2)).persist(readings.capture());
        assertThat(readings.getAllValues()).extracting(Measurement::getType, Measurement::getDemographicId,
                Measurement::getDataField).containsExactly(
                org.assertj.core.api.Assertions.tuple("TEMP", 123, "37.1"),
                org.assertj.core.api.Assertions.tuple("ECGT", 123, "FAKE sinus rhythm, rate 72 bpm, no acute ST changes"));
        // A refused submission answers {"errors":[...]}; a saved one names the patient.
        assertThat(response.getContentAsString()).doesNotContain("errors.numeric")
                .contains("\"demographicNo\":\"123\"");
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "501", "2147483647"})
    @DisplayName("should reject negative or excessive numType with HTTP 400 before looping")
    void shouldRejectOutOfBoundsNumType_whenNegativeOrAboveMaximum(String numType) throws Exception {
        MeasurementDao measurements = createAndRegisterMock(MeasurementDao.class);
        request.getSession().setAttribute("user", "999998");
        request.setParameter("demographicNo", "123");
        request.setParameter("numType", numType);
        request.setParameter("ajax", "true");

        String result = action.execute(request, response, PageRequests.messageKeys());

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(jakarta.servlet.http.HttpServletResponse.SC_BAD_REQUEST);
        org.mockito.Mockito.verifyNoInteractions(measurementTypeDao, measurements);
    }

    @ParameterizedTest
    @ValueSource(strings = {"_eChart", "_casemgmt.notes"})
    @DisplayName("should reject standalone note submission with HTTP 403 when note write privilege is missing")
    void shouldRejectStandaloneNote_whenNoteWritePrivilegeMissing(String deniedObject) throws Exception {
        MeasurementDao measurements = createAndRegisterMock(MeasurementDao.class);
        var caseManagementManager = createAndRegisterMock(CaseManagementManager.class);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_eChart", "w", "123"))
                .thenReturn(!"_eChart".equals(deniedObject));
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_casemgmt.notes", "w", "123"))
                .thenReturn(!"_casemgmt.notes".equals(deniedObject));
        request.getSession().setAttribute("user", "999998");
        request.setParameter("demographicNo", "123");
        request.setParameter("numType", "1");
        request.setParameter("ajax", "true");
        postReading(0, "TEMP", "37.1", "");

        try (var programs = org.mockito.Mockito.mockConstruction(
                io.github.carlos_emr.carlos.encounter.data.EctProgram.class,
                (mock, context) -> when(mock.getProgram("999998")).thenReturn("1001"))) {
            String result = action.execute(request, response, PageRequests.messageKeys());

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(jakarta.servlet.http.HttpServletResponse.SC_FORBIDDEN);
            org.mockito.Mockito.verifyNoInteractions(measurements, caseManagementManager);
        }
    }

    @Test
    @DisplayName("should reject standalone note submission with HTTP 403 when program is note-read-only")
    void shouldRejectStandaloneNote_whenProgramIsNoteReadOnly() throws Exception {
        MeasurementDao measurements = createAndRegisterMock(MeasurementDao.class);
        var caseManagementManager = createAndRegisterMock(CaseManagementManager.class);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_eChart", "w", "123")).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_casemgmt.notes", "w", "123")).thenReturn(true);
        when(caseManagementManager.hasAccessRight("note-read-only", "access", "999998", "123", "1001"))
                .thenReturn(true);
        request.getSession().setAttribute("user", "999998");
        request.setParameter("demographicNo", "123");
        request.setParameter("numType", "1");
        request.setParameter("ajax", "true");
        postReading(0, "TEMP", "37.1", "");

        try (var programs = org.mockito.Mockito.mockConstruction(
                io.github.carlos_emr.carlos.encounter.data.EctProgram.class,
                (mock, context) -> when(mock.getProgram("999998")).thenReturn("1001"))) {
            String result = action.execute(request, response, PageRequests.messageKeys());

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(jakarta.servlet.http.HttpServletResponse.SC_FORBIDDEN);
            org.mockito.Mockito.verifyNoInteractions(measurements);
            org.mockito.Mockito.verify(caseManagementManager, org.mockito.Mockito.never()).saveNoteSimple(any());
        }
    }

    private CaseManagementManager prepareStandaloneSubmission() {
        var caseManagementManager = createAndRegisterMock(CaseManagementManager.class);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_eChart", "w", "123")).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_casemgmt.notes", "w", "123")).thenReturn(true);
        when(caseManagementManager.hasAccessRight("note-read-only", "access", "999998", "123", "1001"))
                .thenReturn(false);
        request.getSession().setAttribute("user", "999998");
        request.setParameter("demographicNo", "123");
        request.setParameter("numType", "1");
        request.setParameter("ajax", "true");
        postReading(0, "TEMP", "37.1", "");
        return caseManagementManager;
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldLeaveBothWritesRetryable_whenDoctorRoleOrIdIsMissing(boolean missingRole) throws Exception {
        var measurements = createAndRegisterMock(MeasurementDao.class);
        var manager = prepareStandaloneSubmission();
        var roles = createAndRegisterMock(SecRoleDao.class);
        when(roles.findByName("doctor")).thenReturn(missingRole ? null : new SecRole());
        var scope = FormSubmissionGuard.Scope.ENCOUNTER_MEASUREMENTS;
        String token = FormSubmissionGuard.issue(request.getSession(), scope, "123");
        request.setParameter(FormSubmissionGuard.PARAMETER, token);

        try (var programs = org.mockito.Mockito.mockConstruction(
                io.github.carlos_emr.carlos.encounter.data.EctProgram.class,
                (mock, context) -> when(mock.getProgram("999998")).thenReturn("1001"))) {
            assertThat(action.execute(request, response, PageRequests.messageKeys())).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(500);
        }
        org.mockito.Mockito.verifyNoInteractions(measurements);
        org.mockito.Mockito.verify(manager, org.mockito.Mockito.never()).saveNoteSimple(any());
        var retry = FormSubmissionGuard.attempt(request.getSession(), token, scope, "123", 0);
        assertThat(retry.verdict()).isEqualTo(FormSubmissionGuard.Verdict.PROCEED);
        retry.claim().close();
    }

    @Test
    @DisplayName("should persist standalone note and measurement when note write access is granted")
    void shouldPersistStandaloneNote_whenNoteWriteAccessGranted() throws Exception {
        MeasurementDao measurements = createAndRegisterMock(MeasurementDao.class);
        var caseManagementManager = prepareStandaloneSubmission();
        var secRoleDao = createAndRegisterMock(SecRoleDao.class);
        var doctorRole = mock(SecRole.class);
        when(doctorRole.getId()).thenReturn(2);
        when(secRoleDao.findByName("doctor")).thenReturn(doctorRole);

        try (var programs = org.mockito.Mockito.mockConstruction(
                io.github.carlos_emr.carlos.encounter.data.EctProgram.class,
                (mock, context) -> when(mock.getProgram("999998")).thenReturn("1001"))) {
            String result = action.execute(request, response, PageRequests.messageKeys());

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(200);
            org.mockito.Mockito.verify(measurements).persist(any(Measurement.class));
            org.mockito.Mockito.verify(caseManagementManager).saveNoteSimple(
                    any(io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote.class));
        }
    }
}
