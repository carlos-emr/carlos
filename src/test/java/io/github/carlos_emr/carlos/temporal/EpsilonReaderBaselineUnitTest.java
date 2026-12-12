/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.temporal;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.ConsultDocsDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultResponseDocDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDocsDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.commn.service.FieldNoteDateRange;
import io.github.carlos_emr.carlos.demographic.data.DemographicNameAgeString;
import io.github.carlos_emr.carlos.eform.util.BrowserChartRenderer;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.MeasurementChart;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.MeasurementGraphAction22Action;
import io.github.carlos_emr.carlos.lab.ca.all.pageUtil.LabPDFCreator;
import io.github.carlos_emr.carlos.lab.ca.all.upload.handlers.EpsilonHandler;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabTestValues;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.temporal.TemporalObservationHistory.Observation;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * One synthetic report through the rehearsal and legacy readers. The differences are activation
 * blockers, including the lost offsets in print and the single service-day point in the graph.
 */
@Tag("lab")
@Tag("measurement")
class EpsilonReaderBaselineUnitTest extends CarlosUnitTestBase {
    private static final ZoneId TORONTO = ZoneId.of("America/Toronto");
    private static final String REPORT = String.join("\r\n",
            "MSH|^~\\&|Epsilon-System||||20251102080000||ORU^R01|FAKE7208|P|2.3|||ER|AL",
            "PID|1||9999999999||FAKE-READER^SAMPLE||19800102|F",
            "OBR|1||FAKE7208|CHEM^Chemistry||20251101235500|20251102010500|||||||20251102071000"
                    + "||99999^FAKE^DOC||||||20251102074500||CHEM|F",
            "OBX|1|NM|GLU^Glucose|1|4.1|mmol/L|3-7|N|||F|||20251102013000-0400",
            "OBX|2|NM|GLU^Glucose|2|5.2|mmol/L|3-7|N|||F|||20251102013000-0500",
            "OBX|3|NM|GLU^Glucose|3|6.3|mmol/L|3-7|N|||F", "");

    private Hl7TextMessageDao messages;
    private MeasurementDao measurements;

    @BeforeEach
    void setUp() {
        messages = createAndRegisterMock(Hl7TextMessageDao.class);
        measurements = createAndRegisterMock(MeasurementDao.class);
        var stored = mock(Hl7TextMessage.class);
        when(stored.getType()).thenReturn("EPSILON");
        when(stored.getBase64EncodedeMessage()).thenReturn(Base64.getEncoder().encodeToString(REPORT.getBytes(UTF_8)));
        when(stored.getCreated()).thenReturn(Timestamp.valueOf("2025-11-03 00:10:00"));
        when(messages.find(77)).thenReturn(stored);
        when(measurements.findLabNumbers(17, "GLU")).thenReturn(List.of(77));
    }

    @Test
    void shouldDistinguishBothOccurrencesAndCountTheUndatedResult_inTheComparisonView() throws Exception {
        var fragment = EpsilonEnvelope.parse(REPORT.getBytes(UTF_8)).fragments().getFirst();
        var handler = EpsilonHandler.checkedParser(fragment);
        var history = new TemporalObservationHistory(fragment.results().stream().map(result -> {
            var clock = result.clock();
            var time = clock.interpret(Optional.of(TORONTO));
            return new Observation(77, clock.order(), clock.observation(), time.status(), time.precision(),
                    time.resolvedInstant(), false);
        }).toList());

        assertThat(history.rows()).extracting(row -> handler.getOBXResult(row.order() - 1, row.observation() - 1),
                        row -> row.display(TORONTO))
                .containsExactly(tuple("5.2", "2025-11-02T01:30:00-05:00"),
                        tuple("4.1", "2025-11-02T01:30:00-04:00"), tuple("6.3", "MISSING"));
        var graph = history.graph(FieldNoteDateRange.parse("2025-11-02", "2025-11-02", TORONTO));
        assertThat(graph.plotted()).extracting(row -> row.instant().orElseThrow())
                .containsExactly(Instant.parse("2025-11-02T06:30:00Z"), Instant.parse("2025-11-02T05:30:00Z"));
        assertThat(graph.undated()).isOne();
        assertThat(history.unambiguousLatest(true)).isEmpty();
    }

    @Test
    void shouldPrintAllResultsButLoseTheOffsetDistinction_inTheLegacyLabPdf() throws Exception {
        // Hl7textResultsData initializes these beans while resolving report versions.
        createAndRegisterMock(ConsultDocsDao.class);
        createAndRegisterMock(ConsultResponseDocDao.class);
        createAndRegisterMock(Hl7TextInfoDao.class);
        createAndRegisterMock(PatientLabRoutingDao.class);
        createAndRegisterMock(EFormDocsDao.class);
        try (var pdf = Loader.loadPDF(LabPDFCreator.getPdfBytes("77", "999998"))) {
            var stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            String text = stripper.getText(pdf).replaceAll("\\s+", " ");
            // The service time wraps next to the patient's name in the other column.
            assertThat(text).containsSubsequence("Date of Service: 2025-11-01", "23:55:00",
                    "Date Received: 2025-11-03 00:10");
            String results = text.substring(text.indexOf("Glucose"), text.indexOf("END OF REPORT")).trim();
            assertThat(results).isEqualTo("Glucose 4.1 N 3-7 mmol/L 2025-11-02 01:30:00 Final "
                    + "Glucose 5.2 N 3-7 mmol/L 2025-11-02 01:30:00 Final Glucose 6.3 N 3-7 mmol/L Final");
        }
    }

    @Test
    void shouldExposeOnlyTheFirstResultOnTheServiceDay_inLegacyHistoryAndGraph() throws Exception {
        var rows = CommonLabTestValues.findValuesForTest("HL7", 17, "Glucose", "GLU");
        assertThat(rows).singleElement().satisfies(row -> assertThat(row)
                .containsEntry("result", "4.1").containsEntry("lab_no", "77")
                .containsEntry("units", "mmol/L").containsEntry("collDate", "2025-11-01 23:55:00"));

        var chart = requestGraph(true);
        var config = chart.toConfig();
        // The legacy graph places the service day at JVM-local midnight.
        var datasets = (List<?>) config.get("datasets");
        var values = (Map<?, ?>) datasets.getFirst();
        assertThat((List<?>) values.get("data")).singleElement().satisfies(point -> {
            var reading = (Map<?, ?>) point;
            assertThat(reading.get("x")).isEqualTo(Timestamp.valueOf("2025-11-01 00:00:00").getTime());
            assertThat(reading.get("y")).isEqualTo(4.1);
            assertThat(reading.get("labelDate")).isEqualTo("2025.11.01");
        });
    }

    @Test
    void shouldRejectTheGraphBeforeReadingLabHistory_whenOnlyMeasurementAccessIsGranted() {
        assertThatThrownBy(() -> requestGraph(false)).isInstanceOf(SecurityException.class);
        verifyNoInteractions(measurements, messages);
    }

    private MeasurementChart requestGraph(boolean labAccess) throws Exception {
        var login = mock(LoggedInInfo.class);
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(login, "_measurement", "r", "17")).thenReturn(true);
        when(security.hasPrivilege(login, "_lab", "r", "17")).thenReturn(labAccess);
        when(security.isAllowedAccessToPatientRecord(login, 17)).thenReturn(true);
        var request = new MockHttpServletRequest("GET", "/carlos/encounter/GraphMeasurements");
        request.getSession().setAttribute("userrole", "doctor");
        request.getSession().setAttribute("user", "999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
        request.setParameter("demographicNo", "17");
        request.setParameter("method", "actualLab");
        request.setParameter("labType", "HL7");
        request.setParameter("testName", "Glucose");
        request.setParameter("identifier", "GLU");
        var response = new MockHttpServletResponse();
        var names = mock(DemographicNameAgeString.class);
        when(names.getNameAgeString(login, 17)).thenReturn("Synthetic patient");
        try (var servlet = mockStatic(ServletActionContext.class);
             var demographics = mockStatic(DemographicNameAgeString.class);
             var renderer = mockStatic(BrowserChartRenderer.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(response);
            demographics.when(DemographicNameAgeString::getInstance).thenReturn(names);
            new MeasurementGraphAction22Action().execute();
            assertThat(response.getStatus()).isEqualTo(200);
            var chart = ArgumentCaptor.forClass(MeasurementChart.class);
            renderer.verify(() -> BrowserChartRenderer.write(any(), any(), chart.capture(), anyInt(), anyInt(), eq("png")));
            return chart.getValue();
        }
    }
}
