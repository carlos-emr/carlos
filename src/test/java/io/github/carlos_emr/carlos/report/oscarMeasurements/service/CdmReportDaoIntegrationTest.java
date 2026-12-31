/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.oscarMeasurements.service;

import java.sql.Timestamp;
import java.util.List;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormsDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.report.oscarMeasurements.service.CdmReportRow.Frequency;
import io.github.carlos_emr.carlos.report.oscarMeasurements.service.CdmReportRow.Guideline;
import io.github.carlos_emr.carlos.report.oscarMeasurements.service.CdmReportRow.Range;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The numbers of the chronic disease reports for readings that are stored, on H2 and on MariaDB. */
@Tag("integration")
@Tag("dao")
@Tag("report")
@Tag("measurement")
@DisplayName("Numbers of the chronic disease reports")
@Transactional
class CdmReportDaoIntegrationTest extends CarlosTestBase {

    /** A type of its own, so that no reading of a filled database counts. */
    private static final String TYPE = "FKNR";
    private static final String INSTRUCTION = "FAKE instruction";
    private static final int PATIENT = 7_910_001;
    private static final String FIRST_DAY = "1951-01-01";
    private static final String LAST_DAY = "1951-06-30";

    @Autowired
    private MeasurementDao measurements;
    @Autowired
    private FormsDao queries;
    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private CdmReportCalculator reports;

    @BeforeEach
    void setUp() {
        CdmReportDefinitionLoader definitions = mock(CdmReportDefinitionLoader.class);
        when(definitions.isNumeric(TYPE)).thenReturn(true);
        reports = new CdmReportCalculator(measurements, queries, definitions);
    }

    @ParameterizedTest
    @CsvSource({"1950-12-31 23:59:59, 0", "1951-01-01 00:00:00, 1", "1951-06-30 00:00:00, 1", "1951-06-30 14:30:12, 1",
            "1951-06-30 23:59:59, 1", "1951-07-01 00:00:00, 0"})
    void shouldCountAReading_onEachMomentOfThePeriod(String observed, int counted) {
        store(PATIENT, "7.2", observed, "1951-06-30 15:00:00");

        assertThat(metAbove("5")).containsExactly(new CdmReportShare(INSTRUCTION, counted, counted, false),
                new CdmReportShare("", counted, counted, false));
        assertThat(inRange("5", "9")).containsExactly(new CdmReportShare(INSTRUCTION, counted, counted, false),
                new CdmReportShare("", counted, counted, false));
        assertThat(reports.frequency(row(new Frequency(1, 0, 1))))
                .containsExactly(new CdmTestFrequency(INSTRUCTION, 1, counted, counted, 1 - counted));
    }

    private List<CdmReportShare> metAbove(String value) {
        return reports.metGuideline(row(new Guideline(Guideline.ABOVE, value)));
    }

    private List<CdmReportShare> inRange(String lower, String upper) {
        return reports.inRange(row(new Range(lower, upper)));
    }

    private static <T> CdmReportRow<T> row(T asked) {
        return new CdmReportRow<>(TYPE, List.of(INSTRUCTION), FIRST_DAY, LAST_DAY, asked);
    }

    private void store(int patient, String value, String observed, String entered) {
        Measurement reading = new Measurement();
        reading.setDemographicId(patient);
        reading.setProviderNo("999998");
        reading.setType(TYPE);
        reading.setMeasuringInstruction(INSTRUCTION);
        reading.setComments("");
        reading.setDataField(value);
        reading.setDateObserved(Timestamp.valueOf(observed));
        reading.setCreateDate(Timestamp.valueOf(entered));
        entityManager.persist(reading);
        entityManager.flush();
    }
}
