/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.dxresearch.service;

import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.model.Dxresearch;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.dxresearch.service.DxRegistryService.Result;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockStatic;

/**
 * A Disease Registry onset date is a date and its precision (year, year and month, or full date).
 * Both change together, only when a readable date is submitted for an active entry.
 */
@Tag("integration")
@Tag("dxresearch")
@Tag("update")
@DisplayName("Disease Registry start date")
@Transactional
class DxRegistryStartDateIntegrationTest extends CarlosTestBase {
    private static final int PATIENT = 994461;

    @Autowired
    private DxresearchDAO registry;
    @Autowired
    private PartialDateDao partialDates;
    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @ParameterizedTest(name = "{0} is stored as {1}")
    @CsvSource(value = {
            "2019-03-05, 2019-03-05, NULL", "2016-7-4, 2016-07-04, NULL", "2017/09/10, 2017-09-10, NULL",
            "2018-05, 2018-05-01, YYYY-MM", "2019/06, 2019-06-01, YYYY-MM", "2019-3, 2019-03-01, YYYY-MM",
            "2011, 2011-01-01, YYYY", "' 2011 ', 2011-01-01, YYYY", "2020-02-29, 2020-02-29, NULL"
    }, nullValues = "NULL")
    @DisplayName("should store the date and its precision as entered")
    void shouldStoreDateAndPrecision_asEntered(String typed, LocalDate stored, String precision) {
        Dxresearch entry = entry("2015-01-01", "2015");

        assertThat(change(entry, "", typed)).isEqualTo(Result.SAVED);

        assertStored(entry, stored, precision, 'A');
    }

    @ParameterizedTest
    @ValueSource(strings = {"2019-02-30", "2019-13-45", "2016-11-31", "15-06-2019", "31-12-2018", "12018-01-01",
            "2018-05-04xx", "May 2018", "15/06/2019", "07/08/2016", "0001-01-01", "0999", "2019-13", "2019-00",
            "2019-05-", "-5", "+2019-01-01", "2019-01-01 10:00"})
    @DisplayName("should refuse a date it cannot read and change nothing")
    void shouldRefuseTheDate_whenItCannotBeRead(String typed) {
        Dxresearch entry = entry("2015-03-01", "2015-03");

        assertThat(change(entry, "", typed)).isEqualTo(Result.UNREADABLE_DATE);

        assertStored(entry, LocalDate.of(2015, 3, 1), PartialDate.YEARMONTH, 'A');
    }

    /** One hidden form serves Update, Resolve and Delete; the last two always post an empty date. */
    @ParameterizedTest(name = "status {0} of an entry dated {1}")
    @CsvSource({"C, 2011", "C, 2012-07", "D, 2011", "D, 2012-07", "'', 2011", "'', 2012-07"})
    @DisplayName("should keep an approximate onset date when no date is submitted")
    void shouldKeepTheApproximateDate_whenNoDateIsSubmitted(String status, String onset) {
        Dxresearch entry = entry(onset.length() == 4 ? onset + "-01-01" : onset + "-01", onset);

        assertThat(change(entry, status, "")).isEqualTo(Result.SAVED);

        assertStored(entry, LocalDate.parse(onset.length() == 4 ? onset + "-01-01" : onset + "-01"),
                onset.length() == 4 ? PartialDate.YEARONLY : PartialDate.YEARMONTH, status.isEmpty() ? 'A' : status.charAt(0));
    }

    @Test
    @DisplayName("should not touch the onset date of an entry that is no longer active")
    void shouldKeepTheDate_whenTheEntryIsResolved() {
        Dxresearch entry = entry("2011-01-01", "2011");
        entry.setStatus('C');
        registry.merge(entry);
        entityManager.flush();

        change(entry, "", "2018-05");

        assertStored(entry, LocalDate.of(2011, 1, 1), PartialDate.YEARONLY, 'C');
    }

    private Dxresearch entry(String date, String entered) {
        Dxresearch entry = new Dxresearch();
        entry.setDemographicNo(PATIENT);
        entry.setProviderNo("999998");
        entry.setDxresearchCode("250");
        entry.setCodingSystem("icd9");
        entry.setStatus('A');
        entry.setStartDate(java.sql.Date.valueOf(date));
        entry.setUpdateDate(java.sql.Date.valueOf(date));
        registry.persist(entry);
        partialDates.setPartialDate(entered, PartialDate.DXRESEARCH, entry.getId(), PartialDate.DXRESEARCH_STARTDATE);
        return entry;
    }

    private Result change(Dxresearch entry, String status, String began) {
        try (MockedStatic<LogAction> log = mockStatic(LogAction.class)) {
            return new DxRegistryService(registry, null, partialDates)
                    .change(new LoggedInInfo(), PATIENT, entry.getId(), status, began);
        }
    }

    private void assertStored(Dxresearch entry, LocalDate date, String precision, char status) {
        hibernateTemplate.flush();
        hibernateTemplate.clear();
        Dxresearch stored = registry.find(entry.getId());
        assertThat(new java.sql.Date(stored.getStartDate().getTime()).toLocalDate()).isEqualTo(date);
        assertThat(partialDates.getFormat(PartialDate.DXRESEARCH, entry.getId(), PartialDate.DXRESEARCH_STARTDATE))
                .isEqualTo(precision);
        assertThat(stored.getStatus()).isEqualTo(status);
    }
}
