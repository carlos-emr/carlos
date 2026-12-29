/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.dxresearch.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.model.Dxresearch;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.text.MessageFormat;
import java.time.LocalDate;
import java.util.Locale;
import java.util.ResourceBundle;
import org.junit.jupiter.api.BeforeEach;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.registered;

/**
 * A Disease Registry onset date is a date and its precision (year, year and month, or full date).
 * Both change together, only when the user submits a readable date for an active entry.
 */
@Tag("integration")
@Tag("dxresearch")
@Tag("update")
@DisplayName("Disease Registry start date")
@Transactional
class DxResearchStartDateIntegrationTest extends CarlosWebTestBase {
    private static final int PATIENT = 994461;

    @Autowired
    private DxresearchDAO registry;
    @Autowired
    private PartialDateDao partialDates;

    @BeforeEach
    void allowTheRegistryUser() {
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), anyInt())).thenReturn(true);
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        mockRequest.setMethod("POST");
    }

    @ParameterizedTest(name = "{0} is stored as {1}")
    @CsvSource(value = {
            "2019-03-05, 2019-03-05, NULL", "2016-7-4, 2016-07-04, NULL", "2017/09/10, 2017-09-10, NULL",
            "2018-05, 2018-05-01, YYYY-MM", "2019/06, 2019-06-01, YYYY-MM", "2019-3, 2019-03-01, YYYY-MM",
            "2011, 2011-01-01, YYYY", "' 2011 ', 2011-01-01, YYYY", "2020-02-29, 2020-02-29, NULL"
    }, nullValues = "NULL")
    @DisplayName("should store the date and its precision as entered")
    void shouldStoreDateAndPrecision_asEntered(String typed, LocalDate stored, String precision) throws Exception {
        Dxresearch entry = entry("2015-01-01", "2015");

        assertThat(submit(entry, "", typed)).isEqualTo("none");

        assertStored(entry, stored, precision, 'A');
        assertThat(mockResponse.getRedirectedUrl()).contains("/oscarResearch/dxresearch/setupDxResearch?demographicNo=" + PATIENT);
    }

    @ParameterizedTest
    @ValueSource(strings = {"2019-02-30", "2019-13-45", "2016-11-31", "15-06-2019", "31-12-2018", "12018-01-01",
            "2018-05-04xx", "May 2018", "15/06/2019", "07/08/2016", "0001-01-01", "0999", "2019-13", "2019-00",
            "2019-05-", "-5", "+2019-01-01", "2019-01-01 10:00"})
    @DisplayName("should refuse a date it cannot read, say so and change nothing")
    void shouldRefuseTheDateWithAMessage_whenItCannotBeRead(String typed) throws Exception {
        Dxresearch entry = entry("2015-03-01", "2015-03");

        PageMessages messages = PageRequests.messages();
        String result = submit(entry, "", typed, messages);

        assertStored(entry, LocalDate.of(2015, 3, 1), PartialDate.YEARMONTH, 'A');
        assertThat(result).isEqualTo("failure");
        assertThat(messages.errors()).singleElement().asString()
                .contains(typed).contains("YYYY-MM-DD").doesNotContain("{0}");
        assertThat(mockRequest.getAttribute("demographicNo")).isEqualTo(Integer.toString(PATIENT));
        assertThat(mockRequest.getAttribute("allDiagnostics")).isNotNull();
        assertThat(mockResponse.getRedirectedUrl()).isNull();
    }

    /** One hidden form serves Update, Resolve and Delete; the last two always post an empty date. */
    @ParameterizedTest(name = "status {0} of an entry dated {1}")
    @CsvSource({"C, 2011", "C, 2012-07", "D, 2011", "D, 2012-07", "'', 2011", "'', 2012-07"})
    @DisplayName("should keep an approximate onset date when no date is submitted")
    void shouldKeepTheApproximateDate_whenNoDateIsSubmitted(String status, String onset) throws Exception {
        Dxresearch entry = entry(onset.length() == 4 ? onset + "-01-01" : onset + "-01", onset);

        assertThat(submit(entry, status, "")).isEqualTo("none");

        assertStored(entry, LocalDate.parse(onset.length() == 4 ? onset + "-01-01" : onset + "-01"),
                onset.length() == 4 ? PartialDate.YEARONLY : PartialDate.YEARMONTH, status.isEmpty() ? 'A' : status.charAt(0));
    }

    @Test
    @DisplayName("should not touch the onset date of an entry that is no longer active")
    void shouldKeepTheDate_whenTheEntryIsResolved() throws Exception {
        Dxresearch entry = entry("2011-01-01", "2011");
        entry.setStatus('C');
        registry.merge(entry);

        submit(entry, "", "2018-05");

        assertStored(entry, LocalDate.of(2011, 1, 1), PartialDate.YEARONLY, 'C');
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "es", "fr", "pl", "pt-BR"})
    @DisplayName("should name the refused date in every language")
    void shouldNameTheRefusedDate_inEveryLanguage(String language) {
        String message = text("oscarResearch.oscarDxResearch.dxResearch.msgStartDateNotSaved",
                Locale.forLanguageTag(language), "15-06-2019");

        assertThat(message).contains("15-06-2019").doesNotContain("{0}").doesNotContain("''");
    }

    /** Formats a text as {@code PageMessages} does: a {@link MessageFormat} of the bundle entry. */
    private static String text(String key, Locale locale, String... args) {
        ResourceBundle texts = ResourceBundle.getBundle("oscarResources", locale,
                ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES));
        return new MessageFormat(texts.getString(key), locale).format(args);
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

    private String submit(Dxresearch entry, String status, String startDate) throws Exception {
        return submit(entry, status, startDate, PageRequests.messages());
    }

    private String submit(Dxresearch entry, String status, String startDate, PageMessages messages) throws Exception {
        addRequestParameter("did", entry.getId().toString());
        addRequestParameter("demographicNo", Integer.toString(PATIENT));
        addRequestParameter("providerNo", "999998");
        addRequestParameter("status", status);
        addRequestParameter("startdate", startDate);
        try (MockedStatic<LogAction> log = mockStatic(LogAction.class)) {
            return executeAction(new DxResearchUpdateController(registered(PartialDateDao.class), registered(SecurityInfoManager.class), registered(DxresearchDAO.class)), messages);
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
