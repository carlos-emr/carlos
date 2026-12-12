/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * Unit tests for {@link EctMeasurements2Action}.
 */
@DisplayName("EctMeasurements2Action")
@Tag("unit")
@Tag("clinical")
class EctMeasurements2ActionUnitTest extends CarlosUnitTestBase {

    private MockedStatic<ServletActionContext> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private EctMeasurements2Action action;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest("POST", "/encounter/Measurements");
        response = new MockHttpServletResponse();

        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        MeasurementTypeDao measurementTypeDao = mock(MeasurementTypeDao.class);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(MeasurementTypeDao.class, measurementTypeDao);

        when(securityInfoManager.hasPrivilege(loggedInInfo, "_measurement", "w", null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_measurement", "w", "123")).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 123)).thenReturn(true);
        when(measurementTypeDao.findByTypeAndMeasuringInstruction(any(), any())).thenReturn(List.of());

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);

        servletActionContextMock = mockStatic(ServletActionContext.class);
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);

        action = new TestableEctMeasurements2Action();
    }

    @AfterEach
    void tearDown() {
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
        }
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

        String result = action.execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getRedirectedUrl()).isNull();
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getContentAsString()).contains("errors.invalidDate");
    }

    @Test
    @DisplayName("should identify the patient in a successful AJAX response")
    void shouldIdentifyPatient_inSuccessfulAjaxResponse() throws Exception {
        request.getSession().setAttribute("user", "999998");
        request.setParameter("demographicNo", "123");
        request.setParameter("numType", "0");
        request.setParameter("ajax", "true");
        request.setParameter("skipCreateNote", "true");

        String result = action.execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getContentAsString())
                .contains("\"encounterText\":\"\"")
                .contains("\"demographicNo\":\"123\"");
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

        String result = action.execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        // One row per reading stored (the empty HR box stores nothing), named by its id.
        logActionMock.verify(() -> io.github.carlos_emr.carlos.log.LogAction.addLog("999998",
                io.github.carlos_emr.carlos.log.LogConst.ADD, io.github.carlos_emr.carlos.log.LogConst.CON_MEASUREMENT,
                "701", "192.0.2.7", "123"));
        logActionMock.verify(() -> io.github.carlos_emr.carlos.log.LogAction.addLog("999998",
                io.github.carlos_emr.carlos.log.LogConst.ADD, io.github.carlos_emr.carlos.log.LogConst.CON_MEASUREMENT,
                "702", "192.0.2.7", "123"));
        // Only that six-argument form: it has no data column for the value or the comment to land in.
        logActionMock.verifyNoMoreInteractions();
    }

    @Test
    @DisplayName("should not audit a reading when validation refuses the submission")
    void shouldNotAudit_whenTheSubmissionIsInvalid() throws Exception {
        request.setParameter("demographicNo", "123");
        request.setParameter("numType", "1");
        request.setParameter("ajax", "true");
        postReading(0, "TEST", "1", "");
        request.setParameter("date-0", "invalid-date");

        action.execute();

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

        TestableEctMeasurements2Action rangeAction = new TestableEctMeasurements2Action();
        request.setParameter("demographicNo", "123");
        request.setParameter("numType", "1");
        request.setParameter("ajax", "true");
        postReading(0, "INR", "25", "");

        assertThat(rangeAction.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(rangeAction.lastRangeArgs).containsExactly("INR", "0.25", "20");
    }

    @Test
    @DisplayName("should accept free text for a type with no rule when an earlier row's rule is numeric")
    void shouldAcceptFreeText_whenEarlierRowRuleIsNumeric() throws Exception {
        MeasurementTypeDao measurementTypeDao = io.github.carlos_emr.carlos.utility.SpringUtils.getBean(MeasurementTypeDao.class);
        io.github.carlos_emr.carlos.commn.dao.ValidationsDao validationsDao =
                mock(io.github.carlos_emr.carlos.commn.dao.ValidationsDao.class);
        registerMock(io.github.carlos_emr.carlos.commn.dao.ValidationsDao.class, validationsDao);
        var saved = mock(io.github.carlos_emr.carlos.commn.dao.MeasurementDao.class);
        registerMock(io.github.carlos_emr.carlos.commn.dao.MeasurementDao.class, saved);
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

        action.execute();

        org.mockito.Mockito.verify(saved).persist(org.mockito.ArgumentMatchers.argThat(
                (io.github.carlos_emr.carlos.commn.model.Measurement value) ->
                "ECGT".equals(value.getType()) && Integer.valueOf(123).equals(value.getDemographicId())
                        && "FAKE sinus rhythm, rate 72 bpm, no acute ST changes".equals(value.getDataField())));
        // A refused submission answers {"errors":[...]}; a saved one names the patient.
        assertThat(response.getContentAsString()).doesNotContain("errors.numeric")
                .contains("\"demographicNo\":\"123\"");
    }

    private static final class TestableEctMeasurements2Action extends EctMeasurements2Action {
        String[] lastRangeArgs;

        @Override
        public String getText(String key) {
            return key;
        }

        @Override
        public String getText(String key, String[] args) {
            if ("errors.range".equals(key)) {
                lastRangeArgs = args;
            }
            return key;
        }
    }
}
