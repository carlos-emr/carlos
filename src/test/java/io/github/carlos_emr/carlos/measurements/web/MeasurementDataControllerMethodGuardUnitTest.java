/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.measurements.web;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.text.MessageFormat;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.TimeZone;
import java.util.stream.Stream;

import jakarta.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Measurement data ({@code encounter/MeasurementData}): its two saves come only as the measurement form's POST, and
 * its reads stay open to GET. Every read refuses a caller without a session or without read access to the patient,
 * and every save one without write access, before it touches the measurement table. Each judges the patient number
 * it then reads or stores, never the parameter's spelling.
 *
 * @since 2026-10-20
 */
@Tag("unit")
@Tag("measurement")
@DisplayName("Measurement data saves accept only POST and reads require patient read access")
class MeasurementDataControllerMethodGuardUnitTest extends CarlosUnitTestBase {

    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final MeasurementDao measurements = mock(MeasurementDao.class);
    private final OscarAppointmentDao appointments = mock(OscarAppointmentDao.class);
    private final MeasurementTypeDao catalogue = mock(MeasurementTypeDao.class);
    private final ValidationsDao rules = mock(ValidationsDao.class);
    private Object previousMeasurementDao;
    private SecurityInfoManager security;
    private MockedStatic<CurrentRequest> servlet;
    private MockedStatic<LoggedInInfo> loggedIn;

    @BeforeEach
    void setUp() {
        security = createAndRegisterMock(SecurityInfoManager.class);
        registerMock(MeasurementDao.class, measurements);
        registerMock(OscarAppointmentDao.class, appointments);
        registerMock(MeasurementTypeDao.class, catalogue);
        registerMock(ValidationsDao.class, rules);
        servlet = mockStatic(CurrentRequest.class);
        servlet.when(CurrentRequest::getRequest).thenReturn(request);
        servlet.when(CurrentRequest::getResponse).thenReturn(response);
        LoggedInInfo login = mock(LoggedInInfo.class);
        when(login.getLoggedInProviderNo()).thenReturn("999998");
        loggedIn = mockStatic(LoggedInInfo.class);
        loggedIn.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class))).thenReturn(login);
        // The patient's measurements are also under the patient-scoped _measurement privilege and the chart's own
        // access restriction. Both are granted here so each test below judges the check it names; the tests that
        // deny them say so.
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_measurement"), any(String.class), any(String.class)))
                .thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), any(Integer.class))).thenReturn(true);
        // The DAO is held in a static field bound once per JVM; point it at this test's mock and put it back after.
        previousMeasurementDao = ReflectionTestUtils.getField(MeasurementDataController.class, "measurementDao");
        ReflectionTestUtils.setField(MeasurementDataController.class, "measurementDao", measurements);
    }

    @AfterEach
    void tearDown() {
        ReflectionTestUtils.setField(MeasurementDataController.class, "measurementDao", previousMeasurementDao);
        if (loggedIn != null) loggedIn.close();
        if (servlet != null) servlet.close();
    }

    private void measurement(String action) {
        request.setParameter("action", action);
        request.setParameter("demographicNo", "1373");
        request.setParameter("appointmentNo", "0");
        request.setParameter("type", "WT");
        request.setParameter("value", "70");
        request.setParameter("dateObserved", "2026-10-20");
    }

    @ParameterizedTest
    @CsvSource({"saveMeasurement,GET", "saveMeasurement,HEAD", "saveValues,GET", "saveValues,HEAD"})
    @DisplayName("should answer 405 and save nothing for a save sent other than by POST")
    void shouldSaveNothing_whenASaveIsNotPosted(String action, String method) throws Exception {
        request.setMethod(method);
        measurement(action);

        assertThat(new MeasurementDataController().execute()).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(measurements, security);
    }

    @Test
    @DisplayName("should save the measurement the form posts")
    void shouldSaveMeasurement_whenPosted() throws Exception {
        request.setMethod("POST");
        measurement("saveMeasurement");
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"), eq("1373"))).thenReturn(true);

        assertThat(new MeasurementDataController().execute()).isEqualTo(PageSupport.NONE);

        verify(measurements).persist(any(Measurement.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"2024-02-29", "2024-03-10", "2024-11-03"})
    @DisplayName("should preserve the observed calendar day in the server time zone")
    void shouldSaveTheExactObservedDay_whenPostedByEitherDialog(String observed) throws Exception {
        patientRequest("saveMeasurement", "1373");
        request.setParameter("dateObserved", observed);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"), eq("1373"))).thenReturn(true);

        assertThat(new MeasurementDataController().execute()).isEqualTo(PageSupport.NONE);

        var saved = ArgumentCaptor.forClass(Measurement.class);
        verify(measurements).persist(saved.capture());
        assertThat(saved.getValue().getDateObserved().toInstant())
                .isEqualTo(LocalDate.parse(observed).atStartOfDay(ZoneId.systemDefault()).toInstant());
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).contains("\"success\":true");
    }

    static Stream<Arguments> invalidObservationDays() {
        return Stream.of(List.<String>of(), List.of(""), List.of("2023-02-29"), List.of("2024-04-31"),
                List.of("2024-13-01"), List.of("0000-00-00"), List.of("0999-01-01"), List.of("29/02/2024"),
                List.of("2024-02-29T01:10:00Z"), List.of("2024-02-29", "2024-03-01")).map(Arguments::of);
    }

    @ParameterizedTest
    @MethodSource("invalidObservationDays")
    @DisplayName("should reject missing, invalid and ambiguous observation dates without writing or echoing input")
    void shouldRejectInvalidObservationDay_beforePersisting(List<String> dates) throws Exception {
        patientRequest("saveMeasurement", "1373");
        request.removeParameter("dateObserved");
        dates.forEach(date -> request.addParameter("dateObserved", date));
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"), eq("1373"))).thenReturn(true);

        assertThat(new MeasurementDataController().execute()).isEqualTo(PageSupport.NONE);

        verifyNoInteractions(measurements);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentType()).startsWith("application/json");
        String body = response.getContentAsString();
        assertThat(body).contains("\"success\":false", "\"invalidKeys\":[\"dateObserved\"]");
        for (String date : dates) {
            if (!date.isEmpty()) assertThat(body).doesNotContain(date);
        }
    }

    @Test
    @ResourceLock(Resources.TIME_ZONE)
    void shouldRejectAnEntireSkippedCalendarDay_withoutMovingAnObservationToTomorrow() throws Exception {
        // Apia crossed the date line on this day. No local clock reading corresponds to it.
        var original = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone(ZoneId.of("Pacific/Apia")));
            patientRequest("saveMeasurement", "1373");
            request.setParameter("dateObserved", "2011-12-30");
            when(security.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"), eq("1373"))).thenReturn(true);

            assertThat(new MeasurementDataController().execute()).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(response.getContentAsString()).contains("\"success\":false", "\"invalidKeys\":[\"dateObserved\"]");
            verifyNoInteractions(measurements);
        } finally {
            TimeZone.setDefault(original);
        }
    }

    @Test
    void shouldRefuseAnEmptyMeasurement_withoutPersistingAnAnswer() throws Exception {
        patientRequest("saveMeasurement", "1373");
        request.setParameter("value", "");
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"), eq("1373"))).thenReturn(true);

        assertThat(new MeasurementDataController().execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getContentAsString()).contains("\"success\":false");
        verifyNoInteractions(measurements);
    }

    @Test
    @DisplayName("should let a read through by GET to its own rights check")
    void shouldReachTheReadsRightsCheck_whenReadByGet() {
        request.setMethod("GET");
        request.setParameter("action", "getLatestValues");
        request.setParameter("demographicNo", "1373");

        assertThatThrownBy(() -> new MeasurementDataController().execute()).isInstanceOf(SecurityException.class);

        assertThat(response.getStatus()).isEqualTo(200);
        verify(security).hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), eq("1373"));
    }

    /**
     * Sets only the parameters the named lookup reads: getDataByType names the patient {@code demoNo} and its types
     * {@code typeList}, getMeasurementsByType {@code demographicNo} and {@code measurementType}. Setting both pairs
     * would let a lookup that read the other endpoint's parameter pass.
     */
    private void lookupByType(String action, String patient) {
        request.setMethod("GET");
        request.setParameter("action", action);
        if ("getDataByType".equals(action)) {
            request.setParameter("demoNo", patient);
            request.setParameter("typeList", "WT");
        } else {
            request.setParameter("demographicNo", patient);
            request.setParameter("measurementType", "WT");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"getDataByType", "getMeasurementsByType"})
    @DisplayName("should refuse a lookup by type without a session before any rights lookup or measurement read")
    void shouldRefuseLookupByType_whenThereIsNoSession(String action) {
        lookupByType(action, "1373");
        loggedIn.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class))).thenReturn(null);
        // A signed-in caller would be granted; the anonymous request still must not be.
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), eq("1373"))).thenReturn(true);

        assertThatThrownBy(() -> new MeasurementDataController().execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");

        // A null identity never reaches the rights manager, which would log it as an unexpected error.
        verifyNoInteractions(security, measurements);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"getDataByType", "getMeasurementsByType"})
    @DisplayName("should refuse a lookup by type for a caller who may not read the patient")
    void shouldRefuseLookupByType_whenPatientReadIsDenied(String action) {
        lookupByType(action, "1373");

        assertThatThrownBy(() -> new MeasurementDataController().execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");

        verify(security).hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), eq("1373"));
        verifyNoInteractions(measurements);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    /**
     * The lookup reads the number {@code Integer.parseInt} makes of the parameter, so the rights check must judge that
     * same number: {@code 0123} or {@code +123} has no patient-specific row of its own and would otherwise fall back
     * to the general privilege of a caller whom {@code _demographic$123} refuses.
     */
    @ParameterizedTest
    @CsvSource({"getDataByType,0123", "getDataByType,+123", "getMeasurementsByType,0123",
            "getMeasurementsByType,+123"})
    @DisplayName("should judge the patient number the lookup reads, not its spelling in the request")
    void shouldRefuseLookupByType_whenAliasNamesARestrictedPatient(String action, String alias) {
        lookupByType(action, alias);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), any(String.class)))
                .thenReturn(true);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), eq("123"))).thenReturn(false);

        assertThatThrownBy(() -> new MeasurementDataController().execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");

        verify(security).hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), eq("123"));
        verifyNoInteractions(measurements);
    }

    @ParameterizedTest
    @CsvSource(value = {"getDataByType,abc", "getDataByType,''", "getDataByType,0", "getDataByType,-5",
            "getDataByType,2147483648", "getMeasurementsByType,abc", "getMeasurementsByType,''",
            "getMeasurementsByType,0", "getMeasurementsByType,-5", "getMeasurementsByType,2147483648"})
    @DisplayName("should refuse a lookup by type that names no valid patient before any rights lookup")
    void shouldRefuseLookupByType_whenPatientNumberIsInvalid(String action, String patient) {
        lookupByType(action, patient);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), any(String.class)))
                .thenReturn(true);

        assertThatThrownBy(() -> new MeasurementDataController().execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");

        verifyNoInteractions(security, measurements);
    }

    @Test
    @DisplayName("should return the latest value of each type to a caller who may read the patient")
    void shouldReturnLatestValueByType_whenPatientReadIsGranted() throws Exception {
        lookupByType("getDataByType", "1373");
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), eq("1373"))).thenReturn(true);
        Measurement weight = new Measurement();
        weight.setDataField("70");
        when(measurements.findMeasurementByTypeAndDate(1373, "WT", null, null)).thenReturn(List.of(weight));

        assertThat(new MeasurementDataController().execute()).isNull();

        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getContentAsString()).isEqualTo("{\"WT\":\"70\"}");
    }

    @Test
    @DisplayName("should return the patient's measurements of a type to a caller who may read the patient")
    void shouldReturnMeasurementsOfType_whenPatientReadIsGranted() throws Exception {
        lookupByType("getMeasurementsByType", "1373");
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), eq("1373"))).thenReturn(true);
        Measurement weight = new Measurement(41);
        weight.setType("WT");
        weight.setDataField("70");
        weight.setDateObserved(new Date());
        when(measurements.findByType(1373, "WT")).thenReturn(List.of(weight));

        assertThat(new MeasurementDataController().execute()).isNull();

        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getContentAsString()).contains("\"41\"", "\"dataField\":\"70\"");
    }

    /** The reads and saves that name their patient {@code demographicNo}, other than the lookup by type. */
    private static final List<String> PATIENT_REQUESTS =
            List.of("getLatestValues", "getMeasurementsGroupByDate", "saveMeasurement", "saveValues");

    private static boolean isSave(String action) {
        return action.startsWith("save");
    }

    /** The saves store measurements in the patient's chart and need write access; the reads need read access. */
    private static String privilegeFor(String action) {
        return isSave(action) ? SecurityInfoManager.WRITE : SecurityInfoManager.READ;
    }

    /**
     * Sets the request the named action reads: a save comes as the form's POST, a read as GET. saveValues stores
     * every parameter other than action, demographicNo and appointmentNo as a measurement, so it gets the one type it
     * saves and nothing else. A null patient leaves the parameter out.
     */
    private void patientRequest(String action, String patient) {
        request.setMethod(isSave(action) ? "POST" : "GET");
        request.setParameter("action", action);
        if (patient != null) {
            request.setParameter("demographicNo", patient);
        }
        request.setParameter("appointmentNo", "0");
        if ("saveValues".equals(action)) {
            request.setParameter("WT", "70");
        } else if ("saveMeasurement".equals(action)) {
            request.setParameter("type", "WT");
            request.setParameter("value", "70");
            request.setParameter("dateObserved", "2026-10-20");
        } else {
            request.setParameter("types", "WT");
            request.setParameter("json", "true");
        }
    }

    /**
     * Calls the named action the way it can be reached. No route reaches getMeasurementsGroupByDate: execute() sends
     * an action it does not recognise, that name included, to getLatestValues, and the clinical package's strict
     * method invocation refuses a "!method" URL. It is still public, so its own gate is pinned by calling it directly;
     * the other three go through execute() as the mapped encounter/MeasurementData route does.
     */
    private String run(String action) throws Exception {
        MeasurementDataController dispatcher = new MeasurementDataController();
        return "getMeasurementsGroupByDate".equals(action) ? dispatcher.getMeasurementsGroupByDate()
                : dispatcher.execute();
    }

    @ParameterizedTest
    @ValueSource(strings = {"getLatestValues", "getMeasurementsGroupByDate", "saveMeasurement", "saveValues"})
    @DisplayName("should refuse a patient read or save without a session before any rights lookup")
    void shouldRefusePatientRequest_whenThereIsNoSession(String action) {
        patientRequest(action, "1373");
        loggedIn.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class))).thenReturn(null);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq(privilegeFor(action)), eq("1373")))
                .thenReturn(true);

        assertThatThrownBy(() -> run(action))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");

        verifyNoInteractions(security, measurements, appointments);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    /**
     * Each read or save works on the number {@code Integer.parseInt} makes of the parameter, so the rights check must
     * judge that same number: {@code 0123} or {@code +123} has no patient-specific row of its own and would otherwise
     * fall back to the general privilege of a caller whom {@code _demographic$123} refuses.
     */
    @ParameterizedTest
    @CsvSource({"getLatestValues,0123", "getLatestValues,+123", "getMeasurementsGroupByDate,0123",
            "getMeasurementsGroupByDate,+123", "saveMeasurement,0123", "saveMeasurement,+123", "saveValues,0123",
            "saveValues,+123"})
    @DisplayName("should judge the patient number a read or save uses, not its spelling in the request")
    void shouldRefusePatientRequest_whenAliasNamesARestrictedPatient(String action, String alias) {
        patientRequest(action, alias);
        String privilege = privilegeFor(action);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq(privilege), any(String.class)))
                .thenReturn(true);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq(privilege), eq("123")))
                .thenReturn(false);

        assertThatThrownBy(() -> run(action))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");

        verify(security).hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq(privilege), eq("123"));
        verifyNoInteractions(measurements, appointments);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    /** Every read and save the route serves, the two lookups by type included. */
    private static final List<String> EVERY_REQUEST = List.of("getLatestValues", "getMeasurementsGroupByDate",
            "getDataByType", "getMeasurementsByType", "saveMeasurement", "saveValues");

    static Stream<String> everyRequest() {
        return EVERY_REQUEST.stream();
    }

    /** Sets the request the named read or save takes, the lookups by type naming their patient their own way. */
    private void anyRequest(String action, String patient) {
        if (action.endsWith("ByType")) {
            lookupByType(action, patient);
        } else {
            patientRequest(action, patient);
        }
    }

    /**
     * A chart can be closed to a provider who otherwise has demographic access (a patient-specific restriction), and
     * the measurements are part of that chart: the same refusal as the REST measurement read and the Health Tracker
     * save, before any measurement or appointment is read or stored.
     */
    @ParameterizedTest
    @MethodSource("everyRequest")
    @DisplayName("should refuse a read or save of a chart closed to the caller although demographic access is granted")
    void shouldRefusePatientRequest_whenChartAccessIsDenied(String action) {
        anyRequest(action, "1373");
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq(privilegeFor(action)), eq("1373")))
                .thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(1373))).thenReturn(false);

        assertThatThrownBy(() -> run(action))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_measurement)");

        verify(security).isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(1373));
        verifyNoInteractions(measurements, appointments);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @ParameterizedTest
    @MethodSource("everyRequest")
    @DisplayName("should refuse a read or save to a caller without the patient's measurement privilege")
    void shouldRefusePatientRequest_whenMeasurementPrivilegeIsDenied(String action) {
        anyRequest(action, "1373");
        String privilege = privilegeFor(action);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq(privilege), eq("1373")))
                .thenReturn(true);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_measurement"), eq(privilege), eq("1373")))
                .thenReturn(false);

        assertThatThrownBy(() -> run(action))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_measurement)");

        verify(security).hasPrivilege(any(LoggedInInfo.class), eq("_measurement"), eq(privilege), eq("1373"));
        verifyNoInteractions(measurements, appointments);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    static Stream<Arguments> patientRequestsNamingNoValidPatient() {
        return PATIENT_REQUESTS.stream().flatMap(action -> Stream.of(null, "abc", "", "0", "-5", "2147483648")
                .map(patient -> Arguments.of(action, patient)));
    }

    @ParameterizedTest
    @MethodSource("patientRequestsNamingNoValidPatient")
    @DisplayName("should refuse a patient read or save that names no valid patient before any rights lookup")
    void shouldRefusePatientRequest_whenPatientNumberIsInvalid(String action, String patient) {
        patientRequest(action, patient);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq(privilegeFor(action)),
                any(String.class))).thenReturn(true);

        assertThatThrownBy(() -> run(action))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");

        verifyNoInteractions(security, measurements, appointments);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"getLatestValues", "getMeasurementsGroupByDate", "saveMeasurement", "saveValues"})
    @DisplayName("should read or store the patient whose rights were checked when the request spells the number "
            + "differently")
    void shouldUseCheckedPatientNumber_whenAliasIsGranted(String action) throws Exception {
        patientRequest(action, "0123");
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq(privilegeFor(action)), eq("123")))
                .thenReturn(true);

        run(action);

        verify(security).hasPrivilege(any(LoggedInInfo.class), eq("_measurement"), eq(privilegeFor(action)), eq("123"));
        verify(security).isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(123));
        switch (action) {
            case "getLatestValues" -> verify(measurements).getMeasurements(eq(123), any(String[].class));
            case "getMeasurementsGroupByDate" ->
                    verify(measurements).getDatesForMeasurements(eq(123), any(String[].class));
            case "saveValues" -> assertThat(savedBatch()).singleElement()
                    .extracting(Measurement::getDemographicId).isEqualTo(123);
            default -> {
                ArgumentCaptor<Measurement> saved = ArgumentCaptor.forClass(Measurement.class);
                verify(measurements).persist(saved.capture());
                assertThat(saved.getValue().getDemographicId()).isEqualTo(123);
            }
        }
    }

    @Test
    @DisplayName("should return the latest values to a caller who may read the patient")
    void shouldReturnLatestValues_whenPatientReadIsGranted() throws Exception {
        patientRequest("getLatestValues", "1373");
        request.setParameter("appointmentNo", "41");
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), eq("1373"))).thenReturn(true);
        Measurement weight = new Measurement();
        weight.setType("WT");
        weight.setDataField("70");
        weight.setAppointmentNo(41);
        weight.setCreateDate(new Date());
        weight.setDateObserved(new Date());
        HashMap<String, Measurement> latest = new HashMap<>();
        latest.put("WT", weight);
        when(measurements.getMeasurements(eq(1373), any(String[].class))).thenReturn(latest);

        assertThat(run("getLatestValues")).isNull();

        verify(appointments).getAppointmentHistory(1373);
        assertThat(response.getContentType()).startsWith("application/javascript");
        assertThat(response.getContentAsString()).contains("jQuery(\"[measurement='WT']\").val(\"70\")",
                "current_appt");
    }

    @Test
    @DisplayName("should return the measurements grouped by date to a caller who may read the patient")
    void shouldReturnMeasurementsByDate_whenPatientReadIsGranted() throws Exception {
        patientRequest("getMeasurementsGroupByDate", "1373");
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), eq("1373"))).thenReturn(true);
        Date observed = new Date(1_760_000_000_000L);
        when(measurements.getDatesForMeasurements(eq(1373), any(String[].class))).thenReturn(List.of(observed));
        Measurement weight = new Measurement(41);
        weight.setType("WT");
        weight.setDataField("70");
        HashMap<String, Measurement> prior = new HashMap<>();
        prior.put("WT", weight);
        when(measurements.getMeasurementsPriorToDate(1373, observed)).thenReturn(prior);

        assertThat(run("getMeasurementsGroupByDate")).isNull();

        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getContentAsString()).contains("\"" + observed.getTime() + "\"", "\"dataField\":\"70\"");
    }

    /** One row of the shipped measurement type catalogue, with the rule it names. */
    private void catalogueRow(int id, String type, String displayName, String instruction, int ruleId, Validations rule) {
        MeasurementType row = new MeasurementType();
        ReflectionTestUtils.setField(row, "id", id);
        row.setType(type);
        row.setTypeDisplayName(displayName);
        row.setMeasuringInstruction(instruction);
        row.setValidation(String.valueOf(ruleId));
        when(catalogue.findByType(type)).thenReturn(List.of(row));
        when(catalogue.findByTypeAndMeasuringInstruction(type, instruction)).thenReturn(List.of(row));
        when(rules.find((Object) ruleId)).thenReturn(rule);
    }

    private static Validations numberUpTo(double max) {
        Validations rule = new Validations();
        rule.setMinValue(0d);
        rule.setMaxValue(max);
        rule.setNumeric(true);
        return rule;
    }

    private void shippedCatalogue() {
        Validations bloodPressure = new Validations();
        bloodPressure.setRegularExp("[0-9]{2,3}/{1}[0-9]{2,3}");
        catalogueRow(337, "WT", "WT", "in kg", 5, numberUpTo(300));
        catalogueRow(190, "HR", "Heart Rate", "", 5, numberUpTo(300));
        catalogueRow(169, "HEAD", "Head circumference", "in cm (nnn) Range:30-70 Interval:2mo.", 4, numberUpTo(100));
        catalogueRow(42, "BP", "BP", "sitting position", 6, bloodPressure);
    }

    /** The dialog's save, answered with the English messages the page would show. */
    private String saveFromTheDialog(String type, String instruction, String value, String dateObserved) throws Exception {
        shippedCatalogue();
        request.setMethod("POST");
        measurement("saveMeasurement");
        request.setParameter("type", type);
        request.setParameter("instruction", instruction);
        request.setParameter("value", value);
        if (dateObserved == null) {
            request.removeParameter("dateObserved");
        } else {
            request.setParameter("dateObserved", dateObserved);
        }
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"), eq("1373"))).thenReturn(true);
        new MeasurementDataController() {
            @Override
            public String getText(String key, List<?> arguments) {
                return MessageFormat.format(ResourceBundle.getBundle("oscarResources", Locale.ENGLISH).getString(key),
                        arguments.toArray());
            }
        }.execute();
        return response.getContentAsString();
    }

    /** The dialog words the unit itself, so HEAD, HR and BP arrive with an instruction no catalogue row has. */
    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "WT; in kg; abc kg??; WT must be a numerical value",
            "WT; in kg; 7,7; WT must be a numerical value",
            "WT; in kg; 9999; WT is not in the range 0 through 300",
            "WT; in kg; -3; WT is not in the range 0 through 300",
            "HEAD; in cm; 350; Head circumference is not in the range 0 through 100",
            "HR; in BPMB; fast; Heart Rate must be a numerical value",
            "BP; ''; 120-80; BP is invalid"})
    @DisplayName("should refuse a value the measurement type does not allow and say why")
    void shouldRefuseMeasurement_whenValueBreaksTheRuleOfItsType(String type, String instruction, String value,
            String reason) throws Exception {
        String answer = saveFromTheDialog(type, instruction, value, "2026-10-20");

        verify(measurements, never()).persist(any(Measurement.class));
        assertThat(answer).contains("\"success\":false").contains(reason).doesNotContain("<li>");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "<li>WT is not in the range 0 through 300</li> | WT is not in the range 0 through 300",
            "<li><b>WT</b> is invalid</li>                 | WT is invalid",
            "<li>&lt;5 must be a numerical value</li>      | <5 must be a numerical value",
            "<li>5 < 7 is invalid</li>                     | 5 < 7 is invalid"})
    @DisplayName("should show a message of the validation as text, without its tags and with everything else")
    void shouldTakeOnlyTheTags_fromAMessage(String message, String text) {
        assertThat(MeasurementDataController.plainText(message)).isEqualTo(text);
    }

    @Test
    @DisplayName("should read a message with very many opening brackets at once")
    void shouldFinishAtOnce_forAMessageFullOfBrackets() {
        String brackets = "<".repeat(200_000);

        assertThat(assertTimeoutPreemptively(Duration.ofSeconds(5), () -> MeasurementDataController.plainText(brackets)))
                .isEqualTo(brackets);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "not a date", "2026-02-31"})
    @DisplayName("should refuse a missing or unreadable observation date rather than file the reading under now")
    void shouldRefuseMeasurement_whenObservationDateIsNotADate(String dateObserved) throws Exception {
        String answer = saveFromTheDialog("WT", "in kg", "7.7", dateObserved);

        verify(measurements, never()).persist(any(Measurement.class));
        assertThat(answer).contains("\"success\":false").contains("The date of WT is invalid");
    }

    @Test
    @DisplayName("should refuse a request without an observation date")
    void shouldRefuseMeasurement_whenObservationDateIsMissing() throws Exception {
        String answer = saveFromTheDialog("WT", "in kg", "7.7", null);

        verify(measurements, never()).persist(any(Measurement.class));
        assertThat(answer).contains("\"success\":false").contains("The date of WT is invalid");
    }

    @Test
    @DisplayName("should refuse an observation date that has not come yet")
    void shouldRefuseMeasurement_whenObservationDateIsInTheFuture() throws Exception {
        String answer = saveFromTheDialog("WT", "in kg", "7.7", LocalDate.now().plusYears(1).toString());

        verify(measurements, never()).persist(any(Measurement.class));
        assertThat(answer).contains("\"success\":false").contains("The date of WT is in the future");
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "WT; in kg; 7.7", "HEAD; in cm; 35.5", "HR; in BPMB; 140", "BP; ''; 90/60"})
    @DisplayName("should store an allowed value with its own date and the instruction the dialog showed")
    void shouldStoreMeasurement_whenValueFollowsTheRuleOfItsType(String type, String instruction, String value)
            throws Exception {
        String answer = saveFromTheDialog(type, instruction, value, "2026-10-20");

        assertThat(answer).isEqualTo("{\"success\":true}");
        ArgumentCaptor<Measurement> saved = ArgumentCaptor.forClass(Measurement.class);
        verify(measurements).persist(saved.capture());
        assertThat(saved.getValue().getType()).isEqualTo(type);
        assertThat(saved.getValue().getDataField()).isEqualTo(value);
        assertThat(saved.getValue().getMeasuringInstruction()).isEqualTo(instruction);
        assertThat(new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm").format(saved.getValue().getDateObserved()))
                .isEqualTo("2026-10-20 00:00");
    }

    @Test
    @DisplayName("should refuse malicious measurement type on saveMeasurement without persisting")
    void shouldRejectInvalidType_whenSavingSingleMeasurement() throws Exception {
        request.setMethod("POST");
        measurement("saveMeasurement");
        request.setParameter("type", "WT']\");alert(1);//");
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"), eq("1373"))).thenReturn(true);

        assertThat(new MeasurementDataController().execute()).isEqualTo(PageSupport.NONE);

        verifyNoInteractions(measurements);
        assertThat(response.getContentAsString()).contains("\"success\":false");
    }

    @Test
    @DisplayName("should refuse a batch with invalid measurement keys before writing any values")
    void shouldRejectInvalidTypes_whenSavingBatchValues() throws Exception {
        request.setMethod("POST");
        request.setParameter("action", "saveValues");
        request.setParameter("demographicNo", "1373");
        request.setParameter("appointmentNo", "0");
        request.setParameter("json", "true");
        request.setParameter("CSRF-TOKEN", "tok-123");
        request.setParameter("WT", "72");
        request.setParameter("O2/SAT", "99");
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"), eq("1373"))).thenReturn(true);

        assertThat(new MeasurementDataController().execute()).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).contains("\"success\":false", "\"invalidKeys\":[\"O2/SAT\"]");
        verify(measurements, never()).persist(any(Measurement.class));
        verify(measurements, never()).batchPersistAtomically(anyList());
    }

    @Test
    void shouldPersistTheFirstSuppliedValue_whenSavingABatch() throws Exception {
        request.setMethod("POST");
        request.setParameter("action", "saveValues");
        request.setParameter("demographicNo", "1373");
        request.setParameter("appointmentNo", "0");
        request.setParameter("WT", "72", "99");
        request.setParameter("HT", new String[0]);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"), eq("1373"))).thenReturn(true);

        assertThat(new MeasurementDataController().execute()).isNull();

        List<Measurement> batch = savedBatch();
        assertThat(batch).hasSize(1);
        Measurement saved = batch.get(0);
        assertThat(saved.getType()).isEqualTo("WT");
        assertThat(saved.getDataField()).isEqualTo("72");
        verify(measurements, never()).persist(any(Measurement.class));
    }

    @Test
    @DisplayName("should save a batch in one atomic call and report a failure when it is rolled back")
    void shouldSaveBatchAtomically_whenOneRowFailsToPersist() throws Exception {
        request.setMethod("POST");
        request.setParameter("action", "saveValues");
        request.setParameter("demographicNo", "1373");
        request.setParameter("appointmentNo", "0");
        request.setParameter("json", "true");
        request.setParameter("WT", "72");
        request.setParameter("HT", "180");
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"), eq("1373"))).thenReturn(true);
        doThrow(new IllegalStateException("simulated rollback")).when(measurements).batchPersistAtomically(anyList());

        new MeasurementDataController().execute();

        assertThat(savedBatch()).extracting(Measurement::getType).containsExactly("WT", "HT");
        verify(measurements, never()).persist(any(Measurement.class));
        assertThat(response.getContentAsString()).contains("\"success\":false");
    }

    @Test
    @DisplayName("should report success without opening a write when a save carries no measurement values")
    void shouldWriteNothing_whenASaveCarriesNoMeasurementValues() throws Exception {
        request.setMethod("POST");
        request.setParameter("action", "saveValues");
        request.setParameter("demographicNo", "1373");
        request.setParameter("appointmentNo", "0");
        request.setParameter("json", "true");
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"), eq("1373"))).thenReturn(true);

        new MeasurementDataController().execute();

        verify(measurements, never()).batchPersistAtomically(anyList());
        verify(measurements, never()).persist(any(Measurement.class));
        assertThat(response.getContentAsString()).contains("\"success\":true");
    }

    /** The single list saveValues handed to the atomic batch write. */
    @SuppressWarnings("unchecked")
    private List<Measurement> savedBatch() {
        ArgumentCaptor<List<Measurement>> batch = ArgumentCaptor.forClass(List.class);
        verify(measurements).batchPersistAtomically(batch.capture());
        return batch.getValue();
    }

    @Test
    @DisplayName("should skip invalid stored measurement keys and encode values in getLatestValues")
    void shouldSkipInvalidKeys_whenRenderingLatestValuesScript() throws Exception {
        patientRequest("getLatestValues", "1373");
        request.setParameter("appointmentNo", "41");
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), eq("1373"))).thenReturn(true);
        Measurement valid = new Measurement();
        valid.setType("WT");
        valid.setDataField("70\";alert(1);//");
        valid.setAppointmentNo(41);
        valid.setCreateDate(new Date());
        valid.setDateObserved(new Date());
        Measurement poisoned = new Measurement();
        poisoned.setType("x']\");alert(document.domain);//");
        poisoned.setDataField("1");
        poisoned.setAppointmentNo(41);
        poisoned.setCreateDate(new Date());
        HashMap<String, Measurement> latest = new HashMap<>();
        latest.put("WT", valid);
        latest.put("x']\");alert(document.domain);//", poisoned);
        when(measurements.getMeasurements(eq(1373), any(String[].class))).thenReturn(latest);

        assertThat(run("getLatestValues")).isNull();

        String body = response.getContentAsString();
        assertThat(body).contains("jQuery(\"[measurement='WT']\")");
        assertThat(body).doesNotContain("alert(document.domain)");
        assertThat(body).contains("70\\\";alert(1)");
    }

    @Test
    @DisplayName("should mark previous appointment measurements and apply fresh filter in getLatestValues")
    void shouldMarkPreviousAppointmentAndFilterFresh_whenRenderingLatestValuesScript() throws Exception {
        patientRequest("getLatestValues", "1373");
        request.setParameter("appointmentNo", "41");
        request.setParameter("fresh", "WT,BP");
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), eq("1373"))).thenReturn(true);
        io.github.carlos_emr.carlos.commn.model.Appointment current = new io.github.carlos_emr.carlos.commn.model.Appointment();
        current.setId(41);
        io.github.carlos_emr.carlos.commn.model.Appointment prior = new io.github.carlos_emr.carlos.commn.model.Appointment();
        prior.setId(40);
        when(appointments.getAppointmentHistory(1373)).thenReturn(List.of(current, prior));

        Measurement priorBp = new Measurement();
        priorBp.setType("BP");
        priorBp.setDataField("120/80");
        priorBp.setAppointmentNo(40);
        priorBp.setCreateDate(new Date());
        Measurement priorHr = new Measurement();
        priorHr.setType("HR");
        priorHr.setDataField("72");
        priorHr.setAppointmentNo(40);
        priorHr.setCreateDate(new Date());
        Measurement currentWt = new Measurement();
        currentWt.setType("WT");
        currentWt.setDataField("70");
        currentWt.setAppointmentNo(41);
        currentWt.setCreateDate(new Date());

        HashMap<String, Measurement> latest = new HashMap<>();
        latest.put("BP", priorBp);
        latest.put("HR", priorHr);
        latest.put("WT", currentWt);
        when(measurements.getMeasurements(eq(1373), any(String[].class))).thenReturn(latest);

        assertThat(run("getLatestValues")).isNull();

        String body = response.getContentAsString();
        assertThat(body).contains("jQuery(\"[measurement='WT']\").val(\"70\")");
        assertThat(body).contains("jQuery(\"[measurement='HR']\").attr('prev_appt','true')");
        assertThat(body).doesNotContain("measurement='BP'");
        assertThat(MeasurementDataController.isValidMeasurementType(null)).isFalse();
        assertThat(MeasurementDataController.isValidMeasurementType("   ")).isFalse();
        assertThat(MeasurementDataController.isValidMeasurementType("BP 1")).isTrue();
        assertThat(MeasurementDataController.isValidMeasurementType("A,B?")).isTrue();
        assertThat(MeasurementDataController.isValidMeasurementType("BP'];alert(1)//")).isFalse();
    }

    @Test
    @DisplayName("should handle missing and empty types parameter cleanly on getLatestValues")
    void shouldReturnEmptyScript_whenTypesParameterIsMissing() throws Exception {
        request.setMethod("GET");
        request.setParameter("action", "getLatestValues");
        request.setParameter("demographicNo", "1373");
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), eq("1373"))).thenReturn(true);

        assertThat(run("getLatestValues")).isNull();
        assertThat(response.getContentType()).startsWith("application/javascript");
        assertThat(response.getContentAsString()).isEmpty();

        request.setParameter("types", "");
        assertThat(run("getLatestValues")).isNull();
        assertThat(response.getContentAsString()).isEmpty();
    }
}
