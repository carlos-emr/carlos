/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.lab.service;

import io.github.carlos_emr.carlos.commn.dao.*;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.lab.ca.all.Hl7textResultsData;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("unit")
class PatientMatchMeasurementsUnitTest extends CarlosUnitTestBase {
    private MeasurementDao measurements;
    private MockedConstruction<CommonLabResultData> versions;
    private MockedStatic<Hl7textResultsData> hl7;
    private Object previousPatientRoutingDao;

    @BeforeEach
    void setUp() {
        PatientLabRoutingDao patientRouting = createAndRegisterMock(PatientLabRoutingDao.class);
        createAndRegisterMock(ProviderLabRoutingDao.class);
        createAndRegisterMock(QueueDocumentLinkDao.class);
        createAndRegisterMock(SecurityInfoManager.class);
        createAndRegisterMock(ConsultDocsDao.class);
        createAndRegisterMock(ConsultResponseDocDao.class);
        createAndRegisterMock(Hl7TextInfoDao.class);
        var messages = createAndRegisterMock(Hl7TextMessageDao.class);
        var message = new Hl7TextMessage();
        message.setType("MDS");
        when(messages.find(556)).thenReturn(message);
        createAndRegisterMock(EFormDocsDao.class);
        measurements = createAndRegisterMock(MeasurementDao.class);
        versions = mockConstruction(CommonLabResultData.class, (mock, context) ->
                when(mock.getMatchingLabs("555", "HL7")).thenReturn("556,555"));
        hl7 = mockStatic(Hl7textResultsData.class, invocation -> {
            if ("populateMeasurementsTable".equals(invocation.getMethod().getName())) return null;
            return invocation.callRealMethod();
        });
        previousPatientRoutingDao = ReflectionTestUtils.getField(CommonLabResultData.class, "patientLabRoutingDao");
        ReflectionTestUtils.setField(CommonLabResultData.class, "patientLabRoutingDao", patientRouting);
    }

    @AfterEach
    void tearDown() {
        ReflectionTestUtils.setField(CommonLabResultData.class, "patientLabRoutingDao", previousPatientRoutingDao);
        hl7.close();
        versions.close();
    }

    @Test
    void shouldMoveImportedValuesAndKeepAnnotations_whenPatientIsCorrected() {
        var value = new Measurement();
        value.setDemographicId(12);
        value.setDataField("5.6");
        value.setComments("existing annotation");
        when(measurements.findByValue("lab_no", "556")).thenReturn(List.of(value));
        assertThat(CommonLabResultData.updatePatientLabRouting("555", "42", "HL7")).isTrue();
        assertThat(value.getDataField()).isEqualTo("5.6");
        assertThat(value.getComments()).isEqualTo("existing annotation");
        verify(measurements).reassignLabPatient(value, "556", 42);
        verify(measurements, never()).merge(any());
        hl7.verify(() -> Hl7textResultsData.populateMeasurementsTable(anyString(), anyString()), never());
    }

    @Test
    void shouldAvoidDuplicateMeasurements_whenPatientIsMatchedAgain() {
        var value = new Measurement();
        value.setDemographicId(42);
        when(measurements.findByValue("lab_no", "556")).thenReturn(List.of(value));
        assertThat(CommonLabResultData.updatePatientLabRouting("555", "42", "HL7")).isTrue();
        verify(measurements, never()).merge(any());
        verify(measurements, never()).reassignLabPatient(any(), anyString(), anyInt());
        hl7.verify(() -> Hl7textResultsData.populateMeasurementsTable(anyString(), anyString()), never());
    }

    @Test
    void shouldImportOnlyLatestVersion_whenUnmatchedLabHasNoMeasurements() {
        assertThat(CommonLabResultData.updatePatientLabRouting("555", "42", "HL7")).isTrue();
        hl7.verify(() -> Hl7textResultsData.populateMeasurementsTable("556", "42"));
        hl7.verify(() -> Hl7textResultsData.populateMeasurementsTable("555", "42"), never());
    }

    @Test
    void shouldQueueThePendingCorrection_whenOnlyTheOlderResultHasMeasurements() {
        var earlier = new Measurement();
        earlier.setDemographicId(12);
        when(measurements.findByValue("lab_no", "555")).thenReturn(List.of(earlier));

        assertThat(CommonLabResultData.updatePatientLabRouting("555", "42", "HL7")).isTrue();

        verify(measurements).reassignLabPatient(earlier, "555", 42);
        hl7.verify(() -> Hl7textResultsData.populateMeasurementsTable("556", "42"));
        hl7.verify(() -> Hl7textResultsData.populateMeasurementsTable("555", "42"), never());
    }

    @Test
    void shouldReportFailure_whenMovingMeasurementFails() {
        var value = new Measurement();
        value.setDemographicId(12);
        when(measurements.findByValue("lab_no", "556")).thenReturn(List.of(value));
        doThrow(new IllegalStateException("database failure")).when(measurements).reassignLabPatient(value, "556", 42);
        assertThat(CommonLabResultData.updatePatientLabRouting("555", "42", "HL7")).isFalse();
        verify(measurements).reassignLabPatient(value, "556", 42);
    }
}
