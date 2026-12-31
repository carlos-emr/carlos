/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.measurements.web;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;
import java.util.TimeZone;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.healthtracker.HealthTrackerMeasurementPersister;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementPersister;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** What the measurement window of a form lists and files, for the FAKE patient 123. */
@Tag("unit")
@Tag("measurement")
class MeasurementDataControllerUnitTest extends CarlosUnitTestBase {

    private static final String LIST = "/encounter/MeasurementDataByType";
    private static final String SAVE = "/encounter/MeasurementDataSave";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final MeasurementDao measurements = mock(MeasurementDao.class);
    private final MeasurementTypeDao catalogue = mock(MeasurementTypeDao.class);
    private final ValidationsDao rules = mock(ValidationsDao.class);
    private PageServletFixture pages;
    private MockedStatic<LogAction> audit;

    @BeforeEach
    void setUp() {
        registerMock(ValidationsDao.class, rules);
        audit = mockStatic(LogAction.class);
        when(rights.hasPrivilege(any(), any(), any(), eq("123"))).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), eq(123))).thenReturn(true);
        pages = PageServletFixture.with(rights, MeasurementDataController.class, () -> new MeasurementDataController(
                rights, measurements, catalogue, new HealthTrackerMeasurementPersister(measurements),
                new MeasurementPersister(measurements)));
    }

    @AfterEach
    void tearDown() {
        pages.close();
        audit.close();
    }

    @ParameterizedTest
    @CsvSource({
            LIST + ",_demographic,r", LIST + ",_measurement,r",
            SAVE + ",_demographic,w", SAVE + ",_measurement,w"})
    void shouldRefuse_withoutARightForThePatient(String address, String object, String right) throws Exception {
        when(rights.hasPrivilege(any(), eq(object), eq(right), eq("123"))).thenReturn(false);

        assertThat(pages.send(weight(address)).getStatus()).isEqualTo(403);

        verifyNoInteractions(measurements);
    }

    @ParameterizedTest
    @ValueSource(strings = {LIST, SAVE})
    void shouldRefuse_whenThePatientsRecordIsClosedToTheUser(String address) throws Exception {
        when(rights.isAllowedAccessToPatientRecord(any(), eq(123))).thenReturn(false);

        assertThat(pages.send(weight(address)).getStatus()).isEqualTo(403);

        verifyNoInteractions(measurements);
    }

    @ParameterizedTest
    @CsvSource({LIST + ",abc", LIST + ",''", LIST + ",0", SAVE + ",abc", SAVE + ",''", SAVE + ",0"})
    void shouldRefuse_aNumberThatIsNoPatient(String address, String patient) throws Exception {
        MockHttpServletRequest request = weight(address);
        request.setParameter("demographicNo", patient);

        assertThat(pages.send(request).getStatus()).isEqualTo(400);

        verifyNoInteractions(measurements);
    }

    /** {@code 0123} reads patient 123, whose own restriction would not be found under the longer spelling. */
    @Test
    void shouldAskTheRightsOfThePatient_whateverTheSpellingOfTheNumber() throws Exception {
        MockHttpServletRequest request = weight(LIST);
        request.setParameter("demographicNo", "0123");

        assertThat(pages.send(request).getStatus()).isEqualTo(200);

        verify(rights).hasPrivilege(any(), eq("_measurement"), eq("r"), eq("123"));
        verify(measurements).findByType(123, "WT");
    }

    @Nested
    class ReadingsOfAType {

        @Test
        void shouldListThem_withTheirDayInTheZoneOfTheServer() throws Exception {
            Measurement reading = new Measurement(41);
            reading.setDataField("FAKE 70 é");
            reading.setMeasuringInstruction("in kg");
            reading.setDateObserved(midnight("2026-03-10"));
            when(measurements.findByType(123, "WT")).thenReturn(List.of(reading));

            JsonNode listed = answer(pages.send(weight(LIST))).path("41");

            assertThat(listed.path("dataField").asText()).isEqualTo("FAKE 70 é");
            assertThat(listed.path("measuringInstruction").asText()).isEqualTo("in kg");
            assertThat(listed.path("dateObserved").asLong()).isEqualTo(midnight("2026-03-10").getTime());
            assertThat(listed.path("dateObservedLocal").asText()).isEqualTo("2026-03-10");
        }

        @Test
        void shouldListAReading_withoutADate() throws Exception {
            when(measurements.findByType(123, "WT")).thenReturn(List.of(new Measurement(41)));

            JsonNode listed = answer(pages.send(weight(LIST))).path("41");

            assertThat(listed.get("dateObservedLocal").isNull()).isTrue();
        }

        @Test
        void shouldSaySo_whenThereAreNone() throws Exception {
            assertThat(answer(pages.send(weight(LIST))).path("-1").asText()).isEqualTo("No Results Found");
        }
    }

    @Nested
    class NewReading {

        /** The window words the unit itself: for HEAD, HR and BP the catalogue does not have the instruction. */
        @ParameterizedTest
        @CsvSource({"WT,in kg,7.7", "HEAD,in cm,35.5", "HR,in BPMB,140", "BP,'',90/60"})
        void shouldBeFiled_asTheWindowShowsIt(String type, String instruction, String value) throws Exception {
            catalogue();
            MockHttpServletRequest request = reading(type, instruction, value);
            request.setParameter("appointmentNo", "17");

            assertThat(answer(pages.send(request)).path("success").asBoolean()).isTrue();

            Measurement filed = filed();
            assertThat(filed.getDemographicId()).isEqualTo(123);
            assertThat(filed.getProviderNo()).isEqualTo("999998");
            assertThat(filed.getAppointmentNo()).isEqualTo(17);
            assertThat(filed.getType()).isEqualTo(type);
            assertThat(filed.getMeasuringInstruction()).isEqualTo(instruction);
            assertThat(filed.getDataField()).isEqualTo(value);
            assertThat(filed.getDateObserved()).isEqualTo(midnight("2026-10-20"));
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = "")
        void shouldBelongToNoAppointment_whenTheFormHasNone(String appointment) throws Exception {
            MockHttpServletRequest request = weight(SAVE);
            if (appointment != null) {
                request.setParameter("appointmentNo", appointment);
            }

            assertThat(pages.send(request).getStatus()).isEqualTo(200);

            assertThat(filed().getAppointmentNo()).isZero();
        }

        @ParameterizedTest
        @CsvSource(delimiter = ';', value = {
                "WT; in kg; abc kg??; WT must be a numerical value",
                "WT; in kg; 7,7; WT must be a numerical value",
                "WT; in kg; 9999; WT is not in the range 0 through 300",
                "WT; in kg; -3; WT is not in the range 0 through 300",
                "HEAD; in cm; 350; Head circumference is not in the range 0 through 100",
                "HR; in BPMB; fast; Heart Rate must be a numerical value",
                "BP; ''; 120-80; BP is invalid"})
        void shouldBeRefused_whenTheRuleOfItsTypeForbidsTheValue(String type, String instruction, String value,
                                                                  String reason) throws Exception {
            catalogue();

            JsonNode answer = answer(pages.send(reading(type, instruction, value)));

            assertThat(answer.path("success").asBoolean()).isFalse();
            assertThat(answer.path("errors")).extracting(JsonNode::asText).contains(reason);
            verifyNoInteractions(measurements);
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = {"", "2023-02-29", "2024-13-01", "0000-00-00", "0999-01-01", "+12026-01-01",
                "29/02/2024", "2024-02-29T01:10:00Z"})
        void shouldBeRefused_withoutADayOfTheCalendar(String day) throws Exception {
            verifyRefusedForItsDay(day);
        }

        @Test
        @ResourceLock(Resources.TIME_ZONE)
        void shouldBeRefused_onADayThatTheZoneOfTheServerSkipped() throws Exception {
            TimeZone zone = TimeZone.getDefault();
            try {
                // Samoa crossed the date line: no clock there has shown this day.
                TimeZone.setDefault(TimeZone.getTimeZone(ZoneId.of("Pacific/Apia")));
                verifyRefusedForItsDay("2011-12-30");
            } finally {
                TimeZone.setDefault(zone);
            }
        }

        private void verifyRefusedForItsDay(String day) throws Exception {
            MockHttpServletRequest request = weight(SAVE);
            request.removeParameter("dateObserved");
            if (day != null) {
                request.setParameter("dateObserved", day);
            }

            MockHttpServletResponse response = pages.send(request);

            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(answer(response).path("errors")).extracting(JsonNode::asText)
                    .containsExactly("The date of WT is invalid");
            verifyNoInteractions(measurements);
        }

        @Test
        void shouldBeRefused_onADayThatHasNotCome() throws Exception {
            MockHttpServletRequest request = weight(SAVE);
            request.setParameter("dateObserved", LocalDate.now().plusYears(1).toString());

            assertThat(answer(pages.send(request)).path("errors")).extracting(JsonNode::asText)
                    .containsExactly("The date of WT is in the future");

            verifyNoInteractions(measurements);
        }

        @Test
        void shouldBeRefused_withoutAValue() throws Exception {
            assertThat(answer(pages.send(reading("WT", "in kg", ""))).path("success").asBoolean(true)).isFalse();

            verifyNoInteractions(measurements);
        }

        @ParameterizedTest
        @CsvSource({"type,''", "type,WT<b>", "appointmentNo,none"})
        void shouldBeRefused_whenNoWindowCanHaveSentIt(String field, String value) throws Exception {
            MockHttpServletRequest request = weight(SAVE);
            request.setParameter(field, value);

            assertThat(pages.send(request).getStatus()).isEqualTo(400);

            verifyNoInteractions(measurements);
        }

        @Test
        void shouldBeInTheAuditLog_whenItIsFiled() throws Exception {
            doAnswer(call -> {
                ReflectionTestUtils.setField(call.getArgument(0), "id", 7);
                return null;
            }).when(measurements).persist(any(Measurement.class));

            assertThat(pages.send(weight(SAVE)).getStatus()).isEqualTo(200);

            audit.verify(() -> LogAction.addLogStrict(any(LoggedInInfo.class), eq("add"), eq("measurement"), eq("7"),
                    eq("123"), isNull()));
        }

        private Measurement filed() {
            ArgumentCaptor<Measurement> filed = ArgumentCaptor.forClass(Measurement.class);
            verify(measurements).persist(filed.capture());
            return filed.getValue();
        }
    }

    private MockHttpServletRequest weight(String address) {
        MockHttpServletRequest request = reading("WT", "in kg", "70");
        request.setRequestURI(PageServletFixture.CONTEXT_PATH + address);
        request.setServletPath(address);
        return request;
    }

    /** What the window sends, to either address: the list reads its type from {@code measurementType}. */
    private MockHttpServletRequest reading(String type, String instruction, String value) {
        MockHttpServletRequest request = pages.signedIn("POST", SAVE);
        request.setParameter("demographicNo", "123");
        request.setParameter("measurementType", type);
        request.setParameter("type", type);
        request.setParameter("instruction", instruction);
        request.setParameter("value", value);
        request.setParameter("dateObserved", "2026-10-20");
        return request;
    }

    private static JsonNode answer(MockHttpServletResponse response) throws Exception {
        assertThat(response.getContentType()).isEqualTo("application/json; charset=UTF-8");
        return new ObjectMapper().readTree(response.getContentAsString(StandardCharsets.UTF_8));
    }

    private static Date midnight(String day) {
        return Date.from(LocalDate.parse(day).atStartOfDay(ZoneId.systemDefault()).toInstant());
    }

    /** Rows of the shipped catalogue with the rules that they name. */
    private void catalogue() {
        Validations bloodPressure = new Validations();
        bloodPressure.setRegularExp("[0-9]{2,3}/{1}[0-9]{2,3}");
        catalogueRow("WT", "WT", "in kg", 5, numberUpTo(300));
        catalogueRow("HR", "Heart Rate", "", 5, numberUpTo(300));
        catalogueRow("HEAD", "Head circumference", "in cm (nnn) Range:30-70 Interval:2mo.", 4, numberUpTo(100));
        catalogueRow("BP", "BP", "sitting position", 6, bloodPressure);
    }

    private void catalogueRow(String type, String displayName, String instruction, int ruleId, Validations rule) {
        MeasurementType row = new MeasurementType();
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
}
