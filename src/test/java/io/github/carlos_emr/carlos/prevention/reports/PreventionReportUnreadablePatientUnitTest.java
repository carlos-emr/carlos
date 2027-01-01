/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prevention.reports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Hashtable;
import java.util.List;
import java.util.Map;
import io.github.carlos_emr.carlos.prevention.dto.PreventionDateDTO;
import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.springframework.dao.DataAccessResourceFailureException;

import com.fasterxml.jackson.databind.ObjectMapper;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.CVCImmunizationDao;
import io.github.carlos_emr.carlos.commn.dao.CVCMappingDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormsDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionExtDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.demographic.data.DemographicData;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBeanHandler;
import io.github.carlos_emr.carlos.managers.CanadianVaccineCatalogueManager;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prev.reports.ReportBuilder;
import io.github.carlos_emr.carlos.webserv.rest.to.model.PreventionSearchConfigTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.PreventionSearchTo1;
import io.github.carlos_emr.carlos.prevention.PreventionData;
import io.github.carlos_emr.carlos.prevention.PreventionDisplayConfig;
import io.github.carlos_emr.carlos.prevention.dto.PreventionDatePrecisionException;
import io.github.carlos_emr.carlos.prevention.dto.PreventionSourceUnavailableException;
import io.github.carlos_emr.carlos.prevention.pageUtil.PreventionReportDisplay;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * A clinic-wide prevention report reads one chart after another. A chart whose preventions cannot
 * be read must stay in the report, marked as unreadable and counted, and every other patient must
 * still be listed: the report is neither aborted nor quietly shortened.
 */
@Tag("unit")
@DisplayName("Prevention reports with a patient whose preventions cannot be read")
class PreventionReportUnreadablePatientUnitTest extends CarlosUnitTestBase {

    private static final int UP_TO_DATE = 101;
    private static final int UNREADABLE = 102;
    private static final int NO_HISTORY = 103;

    private final LoggedInInfo user = new LoggedInInfo();
    private final PreventionDao preventionDao = mock(PreventionDao.class);
    private final PartialDateDao partialDateDao = mock(PartialDateDao.class);
    private final DemographicManager demographicManager = mock(DemographicManager.class);
    private final Demographic senior = senior();

    private MockedStatic<PreventionDisplayConfig> display;
    private Object savedPreventionDao;
    private Object savedPartialDateDao;
    private MockedConstruction<DemographicData> demographicData;
    private MockedConstruction<EctMeasurementsDataBeanHandler> followUps;

    @BeforeEach
    void setUp() throws Exception {
        // In case this test is the first to load PreventionData, which resolves its DAOs then.
        registerMock(PreventionDao.class, preventionDao);
        registerMock(PreventionExtDao.class, mock(PreventionExtDao.class));
        registerMock(PartialDateDao.class, partialDateDao);
        registerMock(DemographicManager.class, demographicManager);
        // This fixture exercises direct type reads, independent of the clinic catalogue.
        registerMock(CVCImmunizationDao.class, mock(CVCImmunizationDao.class));
        registerMock(CVCMappingDao.class, mock(CVCMappingDao.class));
        registerMock(CanadianVaccineCatalogueManager.class, mock(CanadianVaccineCatalogueManager.class));
        display = mockStatic(PreventionDisplayConfig.class);
        var config = mock(PreventionDisplayConfig.class);
        display.when(PreventionDisplayConfig::getInstance).thenReturn(config);
        savedPreventionDao = swapPreventionDataField("preventionDao", preventionDao);
        savedPartialDateDao = swapPreventionDataField("partialDateDao", partialDateDao);
        when(demographicManager.getDemographic(eq(user), any(Integer.class))).thenReturn(senior);

        demographicData = mockConstruction(DemographicData.class,
                (data, context) -> {
                    when(data.getDemographic(eq(user), anyString())).thenReturn(senior);
                    when(data.getDemographicDOB(eq(user), anyString())).thenAnswer(call -> senior.getBirthDay().getTime());
                });
        followUps = mockConstruction(EctMeasurementsDataBeanHandler.class,
                (handler, context) -> when(handler.getMeasurementsDataVector()).thenReturn(List.of()));
    }

    @AfterEach
    void restore() throws Exception {
        display.close();
        followUps.close();
        demographicData.close();
        swapPreventionDataField("preventionDao", savedPreventionDao);
        swapPreventionDataField("partialDateDao", savedPartialDateDao);
    }

    @Test
    @DisplayName("Flu report should mark and count the unreadable patient and still list the others")
    void shouldMarkAndCountTheUnreadablePatient_whileListingEveryOtherPatient() throws Exception {
        // The real readers run against a prevention table that fails for one chart only.
        Prevention shot = fluShot(9001, "2026-10-10");
        when(preventionDao.findByTypeAndDemoNo("Flu", UP_TO_DATE)).thenReturn(List.of(shot));
        when(preventionDao.findByTypeAndDemoNo("Flu", UNREADABLE))
                .thenThrow(new DataAccessResourceFailureException("synthetic source failure"));
        when(preventionDao.findByTypeAndDemoNo("Flu", NO_HISTORY)).thenReturn(List.of());

        Hashtable<String, Object> report = new FluReport().runReport(user, patients(), day("2026-11-01"));

        List<PreventionReportDisplay> rows = rows(report);
        assertThat(rows).extracting(row -> row.demographicNo)
                .containsExactlyInAnyOrder(UP_TO_DATE, UNREADABLE, NO_HISTORY);
        PreventionReportDisplay unreadable = row(rows, UNREADABLE);
        assertThat(unreadable.isUnreadable()).isTrue();
        assertThat(unreadable.state).isEqualTo(PreventionReportDisplay.STATE_UNREADABLE);
        // Nothing is known about this patient: no bonus, no bill, no recall letter.
        assertThat(unreadable.bonusStatus).isEqualTo("N");
        assertThat(unreadable.billStatus).isEqualTo("N");
        assertThat(unreadable.nextSuggestedProcedure).isEqualTo("----");
        assertThat(unreadable.lastDate).isEqualTo("------");
        // Sorted ahead of every computed state, so the row is the first thing on the page.
        assertThat(rows.get(0)).isSameAs(unreadable);

        assertThat(row(rows, UP_TO_DATE).state).isEqualTo("Up to date");
        assertThat(row(rows, UP_TO_DATE).isUnreadable()).isFalse();
        assertThat(row(rows, NO_HISTORY).state).isEqualTo("No Info");
        assertThat(row(rows, NO_HISTORY).nextSuggestedProcedure).isEqualTo("L1");

        assertThat(report)
                .containsEntry(PreventionReport.UNREADABLE_COUNT, "1")
                .containsEntry("up2date", "1")
                .containsEntry("inEligible", "0")
                // The unreadable patient stays in the denominator: counted as not up to date.
                .containsEntry("percent", "33");
    }

    @Test
    void shouldDistinguishUnknownOutcomesFromReadFailures_inTheFluReport() throws Exception {
        Prevention unknown = fluShot(9001, "2026-10-10");
        when(unknown.getRefusedRawValue()).thenReturn(-1);
        when(preventionDao.findByTypeAndDemoNo("Flu", UNREADABLE)).thenReturn(List.of(unknown));
        Prevention given = fluShot(9002, "2026-10-11");
        when(preventionDao.findByTypeAndDemoNo("Flu", UP_TO_DATE)).thenReturn(List.of(given));

        var report = new FluReport().runReport(user, patients(), day("2026-11-01"));
        var unclassified = row(rows(report), UNREADABLE);

        assertThat(unclassified.state).isEqualTo(PreventionReportDisplay.STATE_UNKNOWN_STATUS);
        assertThat(unclassified.isUnreadable()).isFalse();
        assertThat(unclassified.bonusStatus).isEqualTo("N");
        assertThat(unclassified.billStatus).isEqualTo("N");
        assertThat(unclassified.nextSuggestedProcedure).isEqualTo("----");
        assertThat(report).containsEntry(PreventionReport.UNREADABLE_COUNT, "0")
                .containsEntry("up2date", "1").containsEntry("percent", "33");
    }

    @Test
    @DisplayName("Flu report should report no unreadable patients when every chart is read")
    void shouldCountNoUnreadablePatients_whenEveryChartIsRead() throws Exception {
        when(preventionDao.findByTypeAndDemoNo(eq("Flu"), any(Integer.class))).thenReturn(List.of());

        Hashtable<String, Object> report = new FluReport().runReport(user, patients(), day("2026-11-01"));

        assertThat(report).containsEntry(PreventionReport.UNREADABLE_COUNT, "0");
        assertThat(rows(report)).hasSize(3).noneMatch(PreventionReportDisplay::isUnreadable);
    }

    @Test
    @DisplayName("Flu report should still refuse a prevention date that needs review")
    void shouldPassTheDateReviewRefusalThrough_insteadOfMarkingThePatientUnreadable() {
        when(preventionDao.findByTypeAndDemoNo(eq("Flu"), any(Integer.class)))
                .thenThrow(new PreventionDatePrecisionException());

        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> new FluReport().runReport(user, patients(), day("2026-11-01")))
                .isExactlyInstanceOf(PreventionDatePrecisionException.class);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
        "PAP,PAP",
        "Mammogram,MAM",
        "FOBT,FOBT",
        "FOBT,COLONOSCOPY",
        "ChildImmunizations,DTaP-IPV",
        "ChildImmunizations,MMR-Var"
    })
    @DisplayName("every clinic report should keep an unreadable patient, marked and counted")
    void shouldKeepTheUnreadablePatientInEveryReport_whenOneOfItsReadsFails(String reportName, String failingType)
            throws Exception {
        try (MockedStatic<PreventionData> data = mockStatic(PreventionData.class)) {
            data.when(() -> PreventionData.getExactPreventionData(eq(user), anyString(), any(Integer.class)))
                    .thenAnswer(read -> new ArrayList<Map<String, Object>>());
            data.when(() -> PreventionData.getExactPreventionData(user, failingType, UNREADABLE))
                    .thenThrow(new PreventionSourceUnavailableException(
                            new DataAccessResourceFailureException("synthetic source failure")));

            Hashtable<?, ?> report = PreventionReportFactory.getPreventionReport(reportName)
                    .runReport(user, patients(), day("2026-11-01"));

            @SuppressWarnings("unchecked")
            List<PreventionReportDisplay> rows = (List<PreventionReportDisplay>) report.get("returnReport");
            assertThat(rows).extracting(row -> row.demographicNo)
                    .containsExactlyInAnyOrder(UP_TO_DATE, UNREADABLE, NO_HISTORY);
            assertThat(row(rows, UNREADABLE).isUnreadable()).isTrue();
            assertThat(row(rows, UNREADABLE).nextSuggestedProcedure).isEqualTo("----");
            assertThat(rows.get(0)).isSameAs(row(rows, UNREADABLE));
            assertThat(row(rows, UP_TO_DATE).state).isEqualTo("No Info");
            assertThat(row(rows, NO_HISTORY).state).isEqualTo("No Info");
            assertThat(report.get(PreventionReport.UNREADABLE_COUNT)).isEqualTo("1");
        }
    }

    @ParameterizedTest
    @CsvSource({"Mammogram,MAM", "PAP,PAP", "FOBT,FOBT"})
    void shouldKeepUndatedExclusionsButIgnoreFutureOnes_whenCheckingScreeningRecall(
            String reportName, String type) throws Exception {
        try (MockedStatic<PreventionData> data = mockStatic(PreventionData.class)) {
            data.when(() -> PreventionData.getExactPreventionData(eq(user), anyString(), any(Integer.class)))
                    .thenAnswer(read -> new ArrayList<Map<String, Object>>());
            data.when(() -> PreventionData.getExactPreventionData(user, type, UNREADABLE))
                    .thenReturn(new ArrayList<>(List.of(event("Unknown", "2"))));
            data.when(() -> PreventionData.getExactPreventionData(user, type, NO_HISTORY))
                    .thenReturn(new ArrayList<>(List.of(event("2026-12-01", "2"),
                            partialEvent("2027-01-01", "YYYY", "2"), partialEvent("2026-12-01", "YYYY-MM", "2"))));
            data.when(() -> PreventionData.getExactPreventionData(user, type, UP_TO_DATE))
                    .thenReturn(new ArrayList<>(List.of(partialEvent("2026-01-01", "YYYY", "2"))));

            var report = PreventionReportFactory.getPreventionReport(reportName)
                    .runReport(user, patients(), day("2026-11-01"));
            var excluded = row(rows(report), UNREADABLE);
            assertThat(excluded.state).isEqualTo("Ineligible");
            assertThat(excluded.nextSuggestedProcedure).isEqualTo("----");
            assertThat(row(rows(report), UP_TO_DATE).state).isEqualTo("Ineligible");
            assertThat(row(rows(report), NO_HISTORY).state).isEqualTo("No Info");
        }
    }

    @ParameterizedTest
    @CsvSource({"Mammogram,MAM", "PAP,PAP", "FOBT,FOBT"})
    void shouldSuppressRecallForPartialRefusals_whenTheIntervalCouldHaveStarted(
            String reportName, String type) throws Exception {
        try (MockedStatic<PreventionData> data = mockStatic(PreventionData.class)) {
            data.when(() -> PreventionData.getExactPreventionData(eq(user), anyString(), any(Integer.class)))
                    .thenAnswer(read -> new ArrayList<Map<String, Object>>());
            data.when(() -> PreventionData.getExactPreventionData(user, type, UNREADABLE))
                    .thenReturn(new ArrayList<>(List.of(partialEvent("2026-01-01", "YYYY", "1"))));
            data.when(() -> PreventionData.getExactPreventionData(user, type, UP_TO_DATE))
                    .thenReturn(new ArrayList<>(List.of(partialEvent("2026-09-01", "YYYY-MM", "1"))));
            data.when(() -> PreventionData.getExactPreventionData(user, type, NO_HISTORY))
                    .thenReturn(new ArrayList<>(List.of(partialEvent("2027-01-01", "YYYY", "1"))));

            var report = PreventionReportFactory.getPreventionReport(reportName)
                    .runReport(user, patients(), day("2026-11-01"));
            assertThat(report).containsEntry(PreventionReport.ELIGIBILITY_REVIEW_COUNT, "0")
                    .containsKeys("percent", "percentWithGrace", "inEligible");
            for (int patient : List.of(UNREADABLE, UP_TO_DATE)) {
                var refused = row(rows(report), patient);
                assertThat(refused.state).isEqualTo("Refused");
                assertThat(refused.nextSuggestedProcedure).isEqualTo("----");
                assertThat(refused.billStatus).isEqualTo("N");
            }
            assertThat(row(rows(report), NO_HISTORY).state).isEqualTo("No Info");
        }
    }

    @Test
    void shouldIgnoreSupersededRefusal_whenALaterProcedureIsConfirmed() throws Exception {
        var refusal = partialEvent("2024-01-01", "YYYY", "1");
        var later = event("2025-03-01", "0");
        assertThat(PreventionReportUtil.uncertainScreening(UP_TO_DATE,
                List.of(refusal, later), List.of(later), day("2026-11-01"))).isNull();
    }

    @ParameterizedTest
    @CsvSource({"Mammogram,MAM", "PAP,PAP", "FOBT,FOBT"})
    void shouldOnlySupersedeRefusals_whenPartialProcedureDatesAreDefinitivelyLater(
            String reportName, String type) throws Exception {
        try (MockedStatic<PreventionData> data = mockStatic(PreventionData.class)) {
            data.when(() -> PreventionData.getExactPreventionData(eq(user), anyString(), any(Integer.class)))
                    .thenAnswer(read -> new ArrayList<Map<String, Object>>());
            var refusal = partialEvent("2024-01-01", "YYYY", "1");
            data.when(() -> PreventionData.getExactPreventionData(user, type, UP_TO_DATE))
                    .thenReturn(new ArrayList<>(List.of(refusal, partialEvent("2025-03-01", "YYYY-MM", "0"))));
            data.when(() -> PreventionData.getExactPreventionData(user, type, UNREADABLE))
                    .thenReturn(new ArrayList<>(List.of(refusal, partialEvent("2024-12-01", "YYYY-MM", "0"))));
            data.when(() -> PreventionData.getExactPreventionData(user, type, NO_HISTORY))
                    .thenReturn(new ArrayList<>(List.of(refusal, partialEvent("2027-01-01", "YYYY", "0"))));

            var report = PreventionReportFactory.getPreventionReport(reportName)
                    .runReport(user, patients(), day("2026-11-01"));
            assertThat(report).containsEntry(PreventionReport.ELIGIBILITY_REVIEW_COUNT, "1")
                    .doesNotContainKeys("percent", "percentWithGrace", "inEligible");
            var later = row(rows(report), UP_TO_DATE);
            assertThat(later.state).isEqualTo(PreventionReportDisplay.STATE_ELIGIBILITY_REVIEW);
            assertThat(later.lastDate).isEqualTo("2025-03");
            assertThat(later.nextSuggestedProcedure).isEqualTo("----");
            assertThat(later.billStatus).isEqualTo("N");
            assertThat(row(rows(report), UNREADABLE).state).isEqualTo("Refused");
            assertThat(row(rows(report), NO_HISTORY).state).isEqualTo("Refused");
        }
    }

    @ParameterizedTest
    @CsvSource({"Mammogram,MAM", "PAP,PAP", "FOBT,FOBT"})
    void shouldReviewOverlappingProcedures_untilAnExactDayFollowsEveryPartialDate(
            String reportName, String type) throws Exception {
        try (MockedStatic<PreventionData> data = mockStatic(PreventionData.class)) {
            data.when(() -> PreventionData.getExactPreventionData(eq(user), anyString(), any(Integer.class)))
                    .thenAnswer(read -> new ArrayList<Map<String, Object>>());
            var year = partialEvent("2024-01-01", "YYYY", "0");
            var month = partialEvent("2024-02-01", "YYYY-MM", "3");
            data.when(() -> PreventionData.getExactPreventionData(user, type, UNREADABLE))
                    .thenReturn(new ArrayList<>(List.of(year, event("2024-01-02", "0"))));
            data.when(() -> PreventionData.getExactPreventionData(user, type, NO_HISTORY))
                    .thenReturn(new ArrayList<>(List.of(event("2024-02-29", "0"), month)));
            data.when(() -> PreventionData.getExactPreventionData(user, type, UP_TO_DATE))
                    .thenReturn(new ArrayList<>(List.of(year, month, event("2024-03-01", "0"))));

            var report = PreventionReportFactory.getPreventionReport(reportName)
                    .runReport(user, patients(), day("2026-11-01"));
            assertThat(report).containsEntry(PreventionReport.ELIGIBILITY_REVIEW_COUNT, "3")
                    .doesNotContainKeys("percent", "percentWithGrace", "inEligible");
            for (int patient : List.of(UNREADABLE, NO_HISTORY, UP_TO_DATE)) {
                var review = row(rows(report), patient);
                assertThat(review.state).isEqualTo(PreventionReportDisplay.STATE_ELIGIBILITY_REVIEW);
                assertThat(review.nextSuggestedProcedure).isEqualTo("----");
                assertThat(review.billStatus).isEqualTo("N");
                assertThat(review.bonusStatus).isEqualTo("N");
            }
            assertThat(row(rows(report), UP_TO_DATE).numShots).isEqualTo("3");
        }
    }

    @Test
    void shouldUseAnExactProcedure_whenItFollowsEveryPartialInterval() throws Exception {
        var year = partialEvent("2024-01-01", "YYYY", "0");
        var month = partialEvent("2024-03-01", "YYYY-MM", "3");
        var following = event("2025-01-01", "0");
        var future = partialEvent("2027-01-01", "YYYY", "3");
        assertThat(PreventionReportUtil.uncertainScreening(UP_TO_DATE,
                List.of(following, year, future, month), List.of(following), day("2026-11-01"))).isNull();
    }

    @Test
    void shouldKeepTheRefusalWithoutCredit_whenAProcedureMayOverlapItsDay() throws Exception {
        var exact = event("2024-01-02", "0");
        var refusal = event("2024-06-01", "1");
        var partial = partialEvent("2024-01-01", "YYYY", "3");
        var review = PreventionReportUtil.uncertainScreening(UP_TO_DATE,
                List.of(partial, exact, refusal), List.of(exact, refusal), day("2026-11-01"));
        assertThat(review.state).isEqualTo("Refused");
        assertThat(review.lastDate).isEqualTo("2024-01-02");
        assertThat(review.nextSuggestedProcedure).isEqualTo("----");
        assertThat(review.billStatus).isEqualTo("N");
        assertThat(review.bonusStatus).isEqualTo("N");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1"})
    void shouldKeepPapRefusals_whenHpvHistoryIsAlsoPresent(String hpvOutcome) throws Exception {
        try (MockedStatic<PreventionData> data = mockStatic(PreventionData.class)) {
            data.when(() -> PreventionData.getExactPreventionData(eq(user), eq("HPV-CERVIX"), any(Integer.class)))
                    .thenAnswer(read -> new ArrayList<>(List.of(event("2026-10-01", hpvOutcome))));
            data.when(() -> PreventionData.getExactPreventionData(user, "PAP", UP_TO_DATE))
                    .thenReturn(new ArrayList<>(List.of(partialEvent("2025-01-01", "YYYY", "1"))));
            data.when(() -> PreventionData.getExactPreventionData(user, "PAP", UNREADABLE))
                    .thenReturn(new ArrayList<>(List.of(event("Unknown", "1"))));
            data.when(() -> PreventionData.getExactPreventionData(user, "PAP", NO_HISTORY))
                    .thenReturn(new ArrayList<>(List.of(event("2025-01-01", "1"))));

            Hashtable<String, Object> report = new PapReport().runReport(user, patients(), day("2026-11-01"));
            assertThat(rows(report)).hasSize(3).allSatisfy(row -> {
                assertThat(row.state).isEqualTo("Refused");
                assertThat(row.lastDate).isNotEqualTo("2026-10-01");
                assertThat(row.nextSuggestedProcedure).isEqualTo("----");
                assertThat(row.billStatus).isEqualTo("N");
            });
        }
    }

    @Test
    void shouldKeepPapAndHpvOutcomesSeparate_whenBothHistoriesArePresent() throws Exception {
        try (MockedStatic<PreventionData> data = mockStatic(PreventionData.class)) {
            data.when(() -> PreventionData.getExactPreventionData(eq(user), eq("HPV-CERVIX"), any(Integer.class)))
                    .thenAnswer(read -> new ArrayList<>(List.of(event("2026-10-01", "-1"))));
            data.when(() -> PreventionData.getExactPreventionData(user, "PAP", UNREADABLE))
                    .thenReturn(new ArrayList<>(List.of(event("2026-02-01", "-1"))));
            data.when(() -> PreventionData.getExactPreventionData(user, "PAP", NO_HISTORY))
                    .thenReturn(new ArrayList<>(List.of(event("2026-01-01", "0"), event("2026-05-01", "1"))));
            data.when(() -> PreventionData.getExactPreventionData(user, "PAP", UP_TO_DATE))
                    .thenReturn(new ArrayList<>(List.of(event("2026-01-01", "1"), event("2026-05-01", "0"))));

            Hashtable<String, Object> report = new PapReport().runReport(user, patients(), day("2026-11-01"));
            assertThat(report).containsEntry("up2date", "0");
            assertThat(row(rows(report), UNREADABLE).lastDate).isEqualTo("2026-02-01");
            assertThat(row(rows(report), NO_HISTORY).state).isEqualTo("Refused");
            assertThat(row(rows(report), NO_HISTORY).lastDate).isEqualTo("2026-01-01");
            assertThat(row(rows(report), UP_TO_DATE).state).isEqualTo(PreventionReportDisplay.STATE_UNKNOWN_STATUS);
            assertThat(row(rows(report), UP_TO_DATE).lastDate).isEqualTo("2026-10-01");
            assertThat(rows(report)).hasSize(3).allSatisfy(row -> {
                assertThat(row.billStatus).isEqualTo("N");
                assertThat(row.bonusStatus).isEqualTo("N");
                assertThat(row.nextSuggestedProcedure).isEqualTo("----");
            });
        }
    }

    @Test
    void shouldWithholdRecall_whenColonoscopyIntervalSpansTheTenYearCutoff() throws Exception {
        try (MockedStatic<PreventionData> data = mockStatic(PreventionData.class)) {
            data.when(() -> PreventionData.getExactPreventionData(eq(user), anyString(), any(Integer.class)))
                    .thenAnswer(read -> new ArrayList<Map<String, Object>>());
            data.when(() -> PreventionData.getExactPreventionData(user, "COLONOSCOPY", UNREADABLE))
                    .thenReturn(new ArrayList<>(List.of(partialEvent("2020-01-01", "YYYY", "0"))));
            data.when(() -> PreventionData.getExactPreventionData(user, "COLONOSCOPY", UP_TO_DATE))
                    .thenReturn(new ArrayList<>(List.of(partialEvent("2016-12-01", "YYYY-MM", "0"))));
            data.when(() -> PreventionData.getExactPreventionData(user, "COLONOSCOPY", NO_HISTORY))
                    .thenReturn(new ArrayList<>(List.of(partialEvent("2016-11-01", "YYYY-MM", "0"),
                            partialEvent("2027-01-01", "YYYY", "0"), partialEvent("2020-01-01", "YYYY", "1"))));

            var report = new FOBTReport().runReport(user, patients(), day("2026-11-01"));
            for (int patient : List.of(UNREADABLE, UP_TO_DATE)) {
                assertThat(row(rows(report), patient).state).isEqualTo("Ineligible");
                assertThat(row(rows(report), patient).nextSuggestedProcedure).isEqualTo("----");
            }
            var uncertain = row(rows(report), NO_HISTORY);
            assertThat(uncertain.state).isEqualTo(PreventionReportDisplay.STATE_ELIGIBILITY_REVIEW);
            assertThat(uncertain.nextSuggestedProcedure).isEqualTo("----");
            assertThat(uncertain.billStatus).isEqualTo("N");
            assertThat(report).containsEntry(PreventionReport.ELIGIBILITY_REVIEW_COUNT, "1")
                    .doesNotContainKeys("percent", "percentWithGrace", "inEligible");
        }
    }

    @Test
    void shouldUseBothColonoscopyBounds_whenAProcedureMayBeOutsideTheWindow() throws Exception {
        try (MockedStatic<PreventionData> data = mockStatic(PreventionData.class)) {
            data.when(() -> PreventionData.getExactPreventionData(eq(user), anyString(), any(Integer.class)))
                    .thenAnswer(read -> new ArrayList<Map<String, Object>>());
            data.when(() -> PreventionData.getExactPreventionData(user, "COLONOSCOPY", UNREADABLE))
                    .thenReturn(new ArrayList<>(List.of(partialEvent("2026-11-01", "YYYY-MM", "3"))));
            data.when(() -> PreventionData.getExactPreventionData(user, "COLONOSCOPY", UP_TO_DATE))
                    .thenReturn(new ArrayList<>(List.of(event("Unknown", "0"), event("2026-11-01", "3"))));
            data.when(() -> PreventionData.getExactPreventionData(user, "COLONOSCOPY", NO_HISTORY))
                    .thenReturn(new ArrayList<>(List.of(event("2016-11-01", "0"), partialEvent("2016-10-01", "YYYY-MM", "0"),
                            partialEvent("2026-12-01", "YYYY-MM", "0"), event("2026-09-01", "1"))));

            data.when(() -> PreventionData.getExactPreventionData(user, "FOBT", UNREADABLE))
                    .thenReturn(new ArrayList<>(List.of(partialEvent("2026-09-01", "YYYY-MM", "0"))));

            var report = new FOBTReport().runReport(user, patients(), day("2026-11-01"));
            assertThat(row(rows(report), UNREADABLE).state).isEqualTo(PreventionReportDisplay.STATE_ELIGIBILITY_REVIEW);
            assertThat(row(rows(report), UNREADABLE).lastDate).isEqualTo("2026-09");
            assertThat(row(rows(report), UNREADABLE).numShots).isEqualTo("1");
            assertThat(row(rows(report), UP_TO_DATE).state).isEqualTo("Ineligible");
            assertThat(row(rows(report), NO_HISTORY).state).isEqualTo("No Info");
            assertThat(row(rows(report), NO_HISTORY).nextSuggestedProcedure).isEqualTo("L1");
        }
    }

    @ParameterizedTest
    @CsvSource({"Mammogram,MAM", "PAP,PAP", "FOBT,FOBT"})
    void shouldWithholdRecallAndBilling_whenAConfirmedProcedureIsUndated(String reportName, String type) throws Exception {
        try (MockedStatic<PreventionData> data = mockStatic(PreventionData.class)) {
            data.when(() -> PreventionData.getExactPreventionData(eq(user), anyString(), any(Integer.class)))
                    .thenAnswer(read -> new ArrayList<Map<String, Object>>());
            data.when(() -> PreventionData.getExactPreventionData(user, type, UNREADABLE))
                    .thenReturn(new ArrayList<>(List.of(Map.<String, Object>of("prevention_date", "Unknown",
                            "prevention_date_info", PreventionDateDTO.from(null, null), "refused", "0"))));
            data.when(() -> PreventionData.getExactPreventionData(user, type, UP_TO_DATE))
                    .thenReturn(new ArrayList<>(List.of(event("Unknown", "3"))));
            data.when(() -> PreventionData.getExactPreventionData(user, type, NO_HISTORY))
                    .thenReturn(new ArrayList<>(List.of(event("2026-10-01", "0"), event("Unknown", "3"))));

            @SuppressWarnings("unchecked")
            Hashtable<String, Object> report = PreventionReportFactory.getPreventionReport(reportName)
                    .runReport(user, patients(), day("2026-11-01"));
            assertThat(report).containsEntry(PreventionReport.ELIGIBILITY_REVIEW_COUNT, "3")
                    .containsEntry("up2date", "0").doesNotContainKeys("percent", "percentWithGrace", "inEligible");
            assertThat(rows(report)).hasSize(3).allSatisfy(row -> {
                assertThat(row.state).isEqualTo(PreventionReportDisplay.STATE_ELIGIBILITY_REVIEW);
                assertThat(row.nextSuggestedProcedure).isEqualTo("----");
                assertThat(row.billStatus).isEqualTo("N");
                assertThat(row.bonusStatus).isEqualTo("N");
            });
            assertThat(row(rows(report), UP_TO_DATE).lastDate).isEqualTo("------");
            assertThat(row(rows(report), NO_HISTORY).lastDate).isEqualTo("2026-10-01");
            assertThat(row(rows(report), NO_HISTORY).numShots).isEqualTo("2");
        }
    }

    @Test
    void shouldPreserveOnlyTheApplicableFobtHistory_whenColonoscopyIsUndated() throws Exception {
        try (MockedStatic<PreventionData> data = mockStatic(PreventionData.class)) {
            data.when(() -> PreventionData.getExactPreventionData(eq(user), eq("COLONOSCOPY"), any(Integer.class)))
                    .thenAnswer(read -> new ArrayList<>(List.of(event("Unknown", "0"))));
            data.when(() -> PreventionData.getExactPreventionData(user, "COLONOSCOPY", UP_TO_DATE))
                    .thenReturn(new ArrayList<>(List.of(event("Unknown", "3"))));
            data.when(() -> PreventionData.getExactPreventionData(user, "FOBT", NO_HISTORY))
                    .thenReturn(new ArrayList<>());
            data.when(() -> PreventionData.getExactPreventionData(user, "FOBT", UP_TO_DATE))
                    .thenReturn(new ArrayList<>(List.of(partialEvent("2025-01-01", "YYYY", "3"),
                            event("2026-10-01", "0"), partialEvent("2026-12-01", "YYYY-MM", "0"))));
            data.when(() -> PreventionData.getExactPreventionData(user, "FOBT", UNREADABLE))
                    .thenReturn(new ArrayList<>(List.of(event("Unknown", "3"),
                            partialEvent("2026-08-01", "YYYY-MM", "0"), event("2026-10-01", "1"))));

            var report = new FOBTReport().runReport(user, patients(), day("2026-11-01"));
            assertThat(report).containsEntry(PreventionReport.ELIGIBILITY_REVIEW_COUNT, "3")
                    .containsEntry("up2date", "0").doesNotContainKeys("percent", "percentWithGrace", "inEligible");
            assertThat(rows(report)).hasSize(3).allSatisfy(row -> {
                assertThat(row.state).isEqualTo(PreventionReportDisplay.STATE_ELIGIBILITY_REVIEW);
                assertThat(row.nextSuggestedProcedure).isEqualTo("----");
                assertThat(row.billStatus).isEqualTo("N");
                assertThat(row.bonusStatus).isEqualTo("N");
            });
            assertThat(row(rows(report), NO_HISTORY).lastDate).isEqualTo("------");
            assertThat(row(rows(report), NO_HISTORY).numShots).isEqualTo("0");
            assertThat(row(rows(report), UP_TO_DATE).lastDate).isEqualTo("2026-10-01");
            assertThat(row(rows(report), UP_TO_DATE).numShots).isEqualTo("2");
            assertThat(row(rows(report), UNREADABLE).lastDate).isEqualTo("2026-08");
            assertThat(row(rows(report), UNREADABLE).numShots).isEqualTo("2");
        }
    }

    @ParameterizedTest(name = "{0} with missing {1} status")
    @CsvSource({
        "PAP,PAP",
        "PAP,HPV-CERVIX",
        "Mammogram,MAM",
        "FOBT,FOBT",
        "FOBT,COLONOSCOPY",
        "ChildImmunizations,DTaP-IPV",
        "ChildImmunizations,MMR-Var"
    })
    void shouldWithholdBillingAndRecallWithoutReportingAReadFailure_whenAnOutcomeIsUnknown(
            String reportName, String unknownType) throws Exception {
        try (MockedStatic<PreventionData> data = mockStatic(PreventionData.class)) {
            data.when(() -> PreventionData.getExactPreventionData(eq(user), anyString(), any(Integer.class)))
                    .thenAnswer(read -> new ArrayList<Map<String, Object>>());
            data.when(() -> PreventionData.getExactPreventionData(user, unknownType, UNREADABLE))
                    .thenReturn(new ArrayList<>(List.of(event("2026-09-01", "0"), event("2026-10-01", "-1"),
                            event("2026-12-01", "-1"))));
            data.when(() -> PreventionData.getExactPreventionData(user, unknownType, UP_TO_DATE))
                    .thenReturn(new ArrayList<>(List.of(event("Unknown", "-1"))));
            data.when(() -> PreventionData.getExactPreventionData(user, unknownType, NO_HISTORY))
                    .thenReturn(new ArrayList<>(List.of(event("2026-12-01", "-1"),
                            partialEvent("2027-01-01", "YYYY", "-1"), partialEvent("2026-12-01", "YYYY-MM", "-1"))));

            var report = PreventionReportFactory.getPreventionReport(reportName)
                    .runReport(user, patients(), day("2026-11-01"));

            @SuppressWarnings("unchecked")
            var rows = (List<PreventionReportDisplay>) report.get("returnReport");
            var unclassified = row(rows, UNREADABLE);
            assertThat(unclassified.state).isEqualTo(PreventionReportDisplay.STATE_UNKNOWN_STATUS);
            assertThat(unclassified.lastDate).isEqualTo("2026-10-01");
            assertThat(unclassified.numMonths).isEqualTo("1 months");
            assertThat(unclassified.numShots).isEqualTo("1");
            assertThat(row(rows, UP_TO_DATE).state).isEqualTo(PreventionReportDisplay.STATE_UNKNOWN_STATUS);
            assertThat(row(rows, UP_TO_DATE).lastDate).isEqualTo("------");
            assertThat(row(rows, UP_TO_DATE).nextSuggestedProcedure).isEqualTo("----");
            assertThat(unclassified.isUnreadable()).isFalse();
            assertThat(unclassified.bonusStatus).isEqualTo("N");
            assertThat(unclassified.billStatus).isEqualTo("N");
            assertThat(unclassified.nextSuggestedProcedure).isEqualTo("----");
            assertThat(row(rows, NO_HISTORY).state).isEqualTo("No Info");
            assertThat(report.get(PreventionReport.UNREADABLE_COUNT)).isEqualTo("0");
        }
    }

    @ParameterizedTest
    @CsvSource({"Mammogram,MAM", "PAP,PAP", "FOBT,FOBT"})
    void shouldCountReviewIndependentlyOfTheUnknownScreeningLabel_whenProcedureDatesAreUnresolved(
            String reportName, String type) throws Exception {
        try (MockedStatic<PreventionData> data = mockStatic(PreventionData.class)) {
            data.when(() -> PreventionData.getExactPreventionData(eq(user), anyString(), any(Integer.class)))
                    .thenAnswer(read -> new ArrayList<Map<String, Object>>());
            var unknown = event("2026-10-01", "-1");
            data.when(() -> PreventionData.getExactPreventionData(user, type, UP_TO_DATE))
                    .thenReturn(new ArrayList<>(List.of(event("Unknown", "3"), unknown)));
            data.when(() -> PreventionData.getExactPreventionData(user, type, UNREADABLE))
                    .thenReturn(new ArrayList<>(List.of(partialEvent("2024-01-01", "YYYY", "0"),
                            event("2024-01-02", "0"), unknown)));
            data.when(() -> PreventionData.getExactPreventionData(user, type, NO_HISTORY))
                    .thenReturn(new ArrayList<>(List.of(unknown, event("2026-12-01", "2"))));

            @SuppressWarnings("unchecked")
            Hashtable<String, Object> report = PreventionReportFactory.getPreventionReport(reportName)
                    .runReport(user, patients(), day("2026-11-01"));
            assertThat(report).containsEntry(PreventionReport.ELIGIBILITY_REVIEW_COUNT, "2")
                    .containsEntry("up2date", "0").doesNotContainKeys("percent", "percentWithGrace", "inEligible");
            assertThat(rows(report)).hasSize(3).allSatisfy(row -> {
                assertThat(row.state).isEqualTo(PreventionReportDisplay.STATE_UNKNOWN_STATUS);
                assertThat(row.billStatus).isEqualTo("N");
                assertThat(row.bonusStatus).isEqualTo("N");
                assertThat(row.nextSuggestedProcedure).isEqualTo("----");
            });
        }
    }

    @ParameterizedTest
    @CsvSource({"Mammogram,MAM", "PAP,PAP", "FOBT,FOBT"})
    void shouldRemoveOnlyConfirmedExclusionsFromTheDenominator_whenScreeningStatusIsUnknown(
            String reportName, String type) throws Exception {
        try (MockedStatic<PreventionData> data = mockStatic(PreventionData.class)) {
            data.when(() -> PreventionData.getExactPreventionData(eq(user), anyString(), any(Integer.class)))
                    .thenAnswer(read -> new ArrayList<Map<String, Object>>());
            data.when(() -> PreventionData.getExtValue("9001", "result")).thenReturn("normal");
            data.when(() -> PreventionData.getExactPreventionData(user, type, UP_TO_DATE))
                    .thenReturn(new ArrayList<>(List.of(Map.<String, Object>of("id", "9001",
                            "prevention_date", "2026-09-01", "refused", "0"))));
            var unknown = event("2026-10-01", "-1");
            data.when(() -> PreventionData.getExactPreventionData(user, type, UNREADABLE))
                    .thenReturn(new ArrayList<>(List.of(event("Unknown", "0"), unknown, event("2026-10-15", "2"))));
            data.when(() -> PreventionData.getExactPreventionData(user, type, NO_HISTORY))
                    .thenReturn(new ArrayList<>(List.of(unknown, event("2026-12-01", "2"))));

            @SuppressWarnings("unchecked")
            Hashtable<String, Object> report = PreventionReportFactory.getPreventionReport(reportName)
                    .runReport(user, patients(), day("2026-11-01"));
            assertThat(report).containsEntry(PreventionReport.ELIGIBILITY_REVIEW_COUNT, "0")
                    .containsEntry("inEligible", "1").containsEntry("up2date", "1")
                    .containsEntry("percent", "50").containsEntry("percentWithGrace", "50");
            for (int patient : List.of(UNREADABLE, NO_HISTORY)) {
                var unknownRow = row(rows(report), patient);
                assertThat(unknownRow.state).isEqualTo(PreventionReportDisplay.STATE_UNKNOWN_STATUS);
                assertThat(unknownRow.billStatus).isEqualTo("N");
                assertThat(unknownRow.nextSuggestedProcedure).isEqualTo("----");
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"Flu,Inf,Inf", "ChildImmunizations,DTaP-IPV,MMR-Var", "ChildImmunizations,MMR,Hib"})
    void shouldPreserveEligibilityReview_whenUnknownAndIneligibleVaccinationsCoexist(
            String reportName, String unknownType, String reviewType) throws Exception {
        try (MockedStatic<PreventionData> data = mockStatic(PreventionData.class)) {
            data.when(() -> PreventionData.getExactPreventionData(eq(user), anyString(), any(Integer.class)))
                    .thenAnswer(read -> {
                        String type = read.getArgument(1);
                        int patient = read.getArgument(2);
                        var events = new ArrayList<Map<String, Object>>();
                        if (unknownType.equals(type)) events.add(event("2026-10-01", "-1"));
                        if (reviewType.equals(type)) {
                            if (patient == UNREADABLE) {
                                events.add(event("2026-10-20", "2"));
                                events.add(event("2026-11-01 16:30", "2"));
                            } else if (patient == UP_TO_DATE) {
                                events.add(event("2026-11-01 16:30", "2"));
                            } else {
                                events.add(event("2026-11-02", "2"));
                            }
                        }
                        return events;
                    });
            @SuppressWarnings("unchecked")
            Hashtable<String, Object> report = PreventionReportFactory.getPreventionReport(reportName)
                    .runReport(user, patients(), day("2026-11-01"));
            assertThat(report).containsEntry(PreventionReport.ELIGIBILITY_REVIEW_COUNT, "2")
                    .containsEntry("up2date", "0").doesNotContainKeys("percent", "inEligible");
            assertThat(rows(report)).hasSize(3).allSatisfy(row -> {
                assertThat(row.state).isEqualTo(PreventionReportDisplay.STATE_UNKNOWN_STATUS);
                assertThat(row.numShots).isEqualTo("0");
                assertThat(row.nextSuggestedProcedure).isEqualTo("----");
                assertThat(row.billStatus).isEqualTo("N");
            });
        }
    }

    @Test
    void shouldKeepAgeExclusionsSeparate_whenFluHasUnknownAndIneligibleVaccinations() throws Exception {
        senior.setYearOfBirth("2000");
        try (MockedStatic<PreventionData> data = mockStatic(PreventionData.class)) {
            data.when(() -> PreventionData.getExactPreventionData(eq(user), eq("Inf"), any(Integer.class)))
                    .thenAnswer(read -> new ArrayList<>(List.of(event("2026-10-01", "-1"), event("2026-10-20", "2"))));
            var report = new FluReport().runReport(user, patients(), day("2026-11-01"));
            assertThat(report).containsEntry(PreventionReport.ELIGIBILITY_REVIEW_COUNT, "0")
                    .containsEntry("inEligible", "3").containsEntry("percent", "0");
            assertThat(rows(report)).hasSize(3).allSatisfy(row -> {
                assertThat(row.state).isEqualTo(PreventionReportDisplay.STATE_UNKNOWN_STATUS);
                assertThat(row.nextSuggestedProcedure).isEqualTo("----");
            });
        }
    }

    @Test
    void shouldWithholdFluEligibilityAndKeepConfirmedDoses_whenAHistoryContainsAnIneligibleEvent() throws Exception {
        Prevention administered = fluShot(9001, "2026-10-10");
        Prevention ineligible = fluShot(9002, "2026-10-22");
        when(ineligible.getRefusedRawValue()).thenReturn(2);
        Prevention refused = fluShot(9003, "2026-10-23");
        when(refused.getRefusedRawValue()).thenReturn(1);
        when(preventionDao.findByTypeAndDemoNo("Flu", UP_TO_DATE)).thenReturn(List.of(administered));
        when(preventionDao.findByTypeAndDemoNo("Flu", UNREADABLE)).thenReturn(List.of(administered, ineligible, refused));
        when(preventionDao.findByTypeAndDemoNo("Flu", NO_HISTORY)).thenReturn(List.of(ineligible));

        var report = new FluReport().runReport(user, patients(), day("2026-11-01"));

        assertThat(report).containsEntry("up2date", "1").containsEntry(PreventionReport.ELIGIBILITY_REVIEW_COUNT, "2")
                .doesNotContainKey("percent");
        var unaffected = row(rows(report), UP_TO_DATE);
        assertThat(unaffected.state).isEqualTo("Up to date");
        assertThat(unaffected.billStatus).isEqualTo("Y");
        var mixed = row(rows(report), UNREADABLE);
        assertThat(mixed.state).isEqualTo(PreventionReportDisplay.STATE_ELIGIBILITY_REVIEW);
        assertThat(mixed.lastDate).startsWith("2026-10-10");
        assertThat(mixed.numShots).isEqualTo("1");
        var alone = row(rows(report), NO_HISTORY);
        assertThat(alone.numShots).isEqualTo("0");
        assertThat(alone.lastDate).isEqualTo("------");
        for (var review : List.of(mixed, alone)) {
            assertThat(review.billStatus).isEqualTo("N");
            assertThat(review.bonusStatus).isEqualTo("N");
            assertThat(review.nextSuggestedProcedure).isEqualTo("----");
        }
    }

    @Test
    void shouldKeepKnownDosesForAnAgeExcludedFluPatientWithoutBillingForThem() throws Exception {
        senior.setYearOfBirth("2000");
        Prevention given = fluShot(9001, "2026-09-10");
        Prevention ineligible = fluShot(9002, "2026-10-10");
        when(ineligible.getRefusedRawValue()).thenReturn(2);
        when(preventionDao.findByTypeAndDemoNo("Flu", UP_TO_DATE)).thenReturn(List.of(given, ineligible));

        var report = new FluReport().runReport(user, patients(), day("2026-11-01"));
        var excluded = row(rows(report), UP_TO_DATE);
        assertThat(excluded.state).isEqualTo("Ineligible");
        assertThat(excluded.numShots).isEqualTo("1");
        assertThat(excluded.lastDate).startsWith("2026-09-10");
        assertThat(excluded.billStatus).isEqualTo("N");
        assertThat(excluded.bonusStatus).isEqualTo("N");
        assertThat(report).containsEntry("inEligible", "3").containsEntry("up2date", "0");
    }

    @Test
    void shouldShowOnlyTheLastDocumentedFluDoseDateWhenThePatientLaterRefuses() throws Exception {
        Prevention external = fluShot(9001, "2026-09-10");
        when(external.getRefusedRawValue()).thenReturn(3);
        Prevention refused = fluShot(9002, "2026-10-23");
        when(refused.getRefusedRawValue()).thenReturn(1);
        when(preventionDao.findByTypeAndDemoNo("Flu", UP_TO_DATE)).thenReturn(List.of(external, refused));
        when(preventionDao.findByTypeAndDemoNo("Flu", NO_HISTORY)).thenReturn(List.of(refused));

        var report = new FluReport().runReport(user, patients(), day("2026-11-01"));
        var knownDose = row(rows(report), UP_TO_DATE);
        assertThat(knownDose.state).isEqualTo("Refused");
        assertThat(knownDose.lastDate).startsWith("2026-09-10");
        assertThat(knownDose.numMonths).isEqualTo("1 months");
        var onlyRefused = row(rows(report), NO_HISTORY);
        assertThat(onlyRefused.state).isEqualTo("Refused");
        assertThat(onlyRefused.lastDate).isEqualTo("------");
        assertThat(onlyRefused.numMonths).isEqualTo("------");
        assertThat(report).containsKey("percent");
    }

    @Test
    void shouldCountOnlyRecordedChildhoodDoses_andWithholdUnconfirmedEligibility() throws Exception {
        // A refused primary-product row must not hide an actual combination dose on the same day.
        try (MockedStatic<PreventionData> data = mockStatic(PreventionData.class)) {
            data.when(() -> PreventionData.getExactPreventionData(eq(user), anyString(), any(Integer.class)))
                    .thenAnswer(call -> new ArrayList<Map<String, Object>>());
            data.when(() -> PreventionData.getExactPreventionData(user, "DTaP-IPV", UNREADABLE))
                    .thenReturn(new ArrayList<>(List.of(event("2026-09-01", "1"))));
            data.when(() -> PreventionData.getExactPreventionData(user, "DTaP-IPV-Hib", UNREADABLE))
                    .thenReturn(new ArrayList<>(List.of(event("2026-09-01", "0"), event("2026-09-21", "2"))));
            data.when(() -> PreventionData.getExactPreventionData(user, "MMR-Var", UNREADABLE))
                    .thenReturn(new ArrayList<>(List.of(event("2026-10-10", "3"), event("2026-12-01", "0"))));
            data.when(() -> PreventionData.getExactPreventionData(user, "MMR", NO_HISTORY))
                    .thenReturn(new ArrayList<>(List.of(event("2026-09-01", "2"))));
            data.when(() -> PreventionData.getExactPreventionData(user, "MMR", UP_TO_DATE))
                    .thenReturn(new ArrayList<>(List.of(event("2026-08-08", "3"), event("2026-09-01", "1"))));

            var report = new ChildImmunizationReport().runReport(user, patients(), day("2026-11-01"));
            var mixed = row(rows(report), UNREADABLE);
            assertThat(mixed.state).isEqualTo(PreventionReportDisplay.STATE_ELIGIBILITY_REVIEW);
            assertThat(mixed.numShots).isEqualTo("2");
            assertThat(mixed.lastDate).isEqualTo("2026-10-10");
            assertThat(mixed.bonusStatus).isEqualTo("N");
            assertThat(mixed.billStatus).isEqualTo("N");
            assertThat(row(rows(report), NO_HISTORY).numShots).isEqualTo("0");
            var declined = row(rows(report), UP_TO_DATE);
            assertThat(declined.state).isEqualTo("Refused");
            assertThat(declined.numShots).isEqualTo("1");
            assertThat(declined.lastDate).isEqualTo("2026-08-08");
            assertThat(report).containsEntry("up2date", "0").containsEntry(PreventionReport.ELIGIBILITY_REVIEW_COUNT, "2")
                    .doesNotContainKey("percent");
        }
    }

    @Test
    void shouldCheckChartReadAccessBeforeRosterHistory_andPropagateFailuresForPermittedCharts() throws Exception {
        var forms = mock(FormsDao.class);
        registerMock(FormsDao.class, forms);
        registerMock(ProviderDao.class, mock(ProviderDao.class));
        registerMock(OscarAppointmentDao.class, mock(OscarAppointmentDao.class));
        registerMock(BillingONCHeader1Dao.class, mock(BillingONCHeader1Dao.class));
        var permissions = mock(SecurityInfoManager.class);
        registerMock(SecurityInfoManager.class, permissions);
        when(forms.runParameterizedNativeQuery(anyString(), anyMap()))
                .thenReturn(List.of(new Object[]{UNREADABLE}, new Object[]{UP_TO_DATE}));
        when(permissions.getReadableDemographicIds(eq(user), any())).thenReturn(Set.of(UP_TO_DATE));
        when(permissions.hasPrivilegeReadOnly(user, "_prevention", "r", String.valueOf(UP_TO_DATE))).thenReturn(true);
        when(permissions.isAllowedAccessToPatientRecord(user, UP_TO_DATE)).thenReturn(true);
        when(demographicManager.getDemographic(user, UNREADABLE)).thenThrow(new SecurityException("chart denied"));
        senior.setRosterDate(day("2026-01-01"));
        senior.setRosterEnrolledTo("1001");
        var search = new PreventionSearchTo1();
        search.setRosterStat("RO");
        search.setRosterAsOf(day("2026-11-01"));

        var previousManager = ReportBuilder.demographicManager;
        try {
            ReportBuilder.demographicManager = demographicManager;
            var builder = new ReportBuilder();
            var report = builder.runReport(user, "1001", search);
            assertThat(report.getItems()).extracting(i -> i.getDemographicNo()).containsExactly(UP_TO_DATE);
            assertThat(report.getTotalPatients()).isEqualTo(1);
            verify(demographicManager, never()).getDemographic(user, UNREADABLE);

            var unavailable = new DataAccessResourceFailureException("permitted roster unavailable");
            when(demographicManager.getDemographic(user, UP_TO_DATE)).thenThrow(unavailable);
            assertThatThrownBy(() -> builder.runReport(user, "1001", search)).isSameAs(unavailable);
        } finally {
            ReportBuilder.demographicManager = previousManager;
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {PreventionSearchConfigTo1.ASOFDATE, PreventionSearchConfigTo1.BYAGE})
    void shouldKeepIneligibleRowsOutOfTheRestReportNumerator_andKeepTheirLastConfirmedDose(int dateRule) throws Exception {
        var forms = mock(FormsDao.class);
        registerMock(FormsDao.class, forms);
        registerMock(ProviderDao.class, mock(ProviderDao.class));
        registerMock(OscarAppointmentDao.class, mock(OscarAppointmentDao.class));
        var billing = mock(BillingONCHeader1Dao.class);
        registerMock(BillingONCHeader1Dao.class, billing);
        when(billing.billedBetweenTheseDays("TRACK", NO_HISTORY, null, null)).thenReturn(true);
        var permissions = mock(SecurityInfoManager.class);
        registerMock(SecurityInfoManager.class, permissions);
        when(forms.runParameterizedNativeQuery(anyString(), anyMap())).thenReturn(List.of(
                new Object[] {UP_TO_DATE}, new Object[] {UNREADABLE}, new Object[] {NO_HISTORY}));
        when(permissions.getReadableDemographicIds(eq(user), any())).thenReturn(Set.of(UP_TO_DATE, UNREADABLE, NO_HISTORY));
        when(permissions.isAllowedAccessToPatientRecord(eq(user), any(Integer.class))).thenReturn(true);
        when(permissions.hasPrivilegeReadOnly(eq(user), eq("_prevention"), eq("r"), anyString())).thenReturn(true);
        Prevention performed = new Prevention();
        performed.setPreventionType("Inf");
        performed.setPreventionDate(day("2026-10-10"));
        Prevention ineligible = new Prevention();
        ineligible.setPreventionType("Inf");
        ineligible.setIneligible(true);
        ineligible.setPreventionDate(day("2026-10-21"));
        Prevention refused = new Prevention();
        refused.setPreventionType("Inf");
        refused.setRefused(true);
        refused.setPreventionDate(day("2026-10-24"));
        Prevention future = new Prevention();
        future.setPreventionType("Inf");
        future.setIneligible(true);
        future.setPreventionDate(day("2026-11-02"));
        var search = new PreventionSearchTo1();
        search.setTrackingCodes(List.of("TRACK"));
        search.setAgeAsOf(day("2026-11-01"));
        search.setRosterAsOf(day("2026-11-01"));
        var rule = new PreventionSearchConfigTo1();
        rule.setName("Inf");
        rule.setDateCalcType(dateRule);
        if (dateRule == PreventionSearchConfigTo1.ASOFDATE) {
            rule.setAsOfDate(day("2026-11-01"));
        } else {
            rule.setByAge(2400);
        }
        rule.setCutoffTimefromAsOfDate(12);
        search.setPreventions(List.of(rule));
        var previousManager = ReportBuilder.demographicManager;
        try (MockedStatic<PreventionData> data = mockStatic(PreventionData.class)) {
            ReportBuilder.demographicManager = demographicManager;
            data.when(() -> PreventionData.getExactPrevention(user, "Inf", UP_TO_DATE)).thenReturn(List.of(performed, future));
            data.when(() -> PreventionData.getExactPrevention(user, "Inf", UNREADABLE)).thenReturn(List.of(performed, ineligible, refused));
            data.when(() -> PreventionData.getExactPrevention(user, "Inf", NO_HISTORY)).thenReturn(List.of(ineligible));
            var report = new ReportBuilder().runReport(user, "-1", search);
            var mapper = new ObjectMapper();
            var serialized = mapper.readTree(mapper.writeValueAsBytes(report));
            assertThat(serialized.has("ineligiblePatients")).isFalse();
            assertThat(serialized.get("eligibilityReviewPatients").intValue()).isEqualTo(2);
            assertThat(report.getTotalPatients()).isEqualTo(3);
            assertThat(report.getEligibilityReviewPatients()).isEqualTo(2);
            assertThat(report.getUp2date()).isEqualTo(1);
            assertThat(report.getItems()).filteredOn(i -> i.getDemographicNo() == UP_TO_DATE).singleElement()
                    .satisfies(i -> assertThat(i.getState()).isEqualTo("Up to date"));
            assertThat(report.getItems()).filteredOn(i -> i.getDemographicNo() == UNREADABLE).singleElement()
                    .satisfies(i -> {
                        assertThat(i.getState()).isEqualTo(PreventionReportDisplay.STATE_ELIGIBILITY_REVIEW);
                        assertThat(i.getLastDate()).isEqualTo(performed.getPreventionDate());
                        assertThat(i.getBonusStatus()).isEqualTo("N");
                    });
            assertThat(report.getItems()).filteredOn(i -> i.getDemographicNo() == NO_HISTORY).singleElement()
                    .satisfies(i -> {
                        assertThat(i.getLastDate()).isNull();
                        assertThat(i.getState()).isEqualTo(PreventionReportDisplay.STATE_ELIGIBILITY_REVIEW);
                    });

            var unknown = new Prevention();
            unknown.setPreventionType("Inf");
            unknown.setPreventionDate(day("2026-10-22"));
            org.springframework.test.util.ReflectionTestUtils.setField(unknown, "refused", null);
            data.when(() -> PreventionData.getExactPrevention(user, "Inf", UNREADABLE)).thenReturn(List.of(unknown));
            data.when(() -> PreventionData.getExactPrevention(user, "Inf", UP_TO_DATE)).thenReturn(List.of(performed, unknown));
            var withUnknown = new ReportBuilder().runReport(user, "-1", search);
            assertThat(withUnknown.getUp2date()).isEqualTo(1);
            assertThat(withUnknown.getItems()).filteredOn(i -> i.getDemographicNo() == UNREADABLE).singleElement()
                    .satisfies(i -> {
                        assertThat(i.getState()).isEqualTo(PreventionReportDisplay.STATE_UNKNOWN_STATUS);
                        assertThat(i.getLastDate()).isEqualTo(unknown.getPreventionDate());
                        assertThat(i.getNumMonths()).isNotBlank();
                        assertThat(i.getBonusStatus()).isEqualTo("N");
                        assertThat(i.getNextSuggestedProcedure()).isNull();
                    });
            assertThat(withUnknown.getItems()).filteredOn(i -> i.getDemographicNo() == UP_TO_DATE).singleElement()
                    .satisfies(i -> assertThat(i.getLastDate()).isEqualTo(performed.getPreventionDate()));

            data.when(() -> PreventionData.getExactPrevention(user, "Inf", UNREADABLE)).thenReturn(List.of(unknown, refused));
            assertThat(new ReportBuilder().runReport(user, "-1", search).getItems())
                    .filteredOn(i -> i.getDemographicNo() == UNREADABLE).singleElement()
                    .satisfies(i -> assertThat(i.getState()).isEqualTo("Refused"));

            var undated = new Prevention();
            undated.setPreventionType("Inf");
            org.springframework.test.util.ReflectionTestUtils.setField(undated, "refused", null);
            data.when(() -> PreventionData.getExactPrevention(user, "Inf", UNREADABLE)).thenReturn(List.of(undated));
            assertThat(new ReportBuilder().runReport(user, "-1", search).getItems())
                    .filteredOn(i -> i.getDemographicNo() == UNREADABLE).singleElement()
                    .satisfies(i -> {
                        assertThat(i.getState()).isEqualTo(PreventionReportDisplay.STATE_UNKNOWN_STATUS);
                        assertThat(i.getLastDate()).isNull();
                        assertThat(i.getNextSuggestedProcedure()).isNull();
                    });

            rule.setHowManyPreventions(0);
            data.when(() -> PreventionData.getExactPrevention(user, "Inf", UNREADABLE)).thenReturn(List.of(unknown));
            assertThat(new ReportBuilder().runReport(user, "-1", search).getItems())
                    .filteredOn(i -> i.getDemographicNo() == UNREADABLE).singleElement()
                    .satisfies(i -> assertThat(i.getState()).isEqualTo(PreventionReportDisplay.STATE_UNKNOWN_STATUS));

            search.setPreventions(List.of());
            var billingOnly = new ReportBuilder().runReport(user, "-1", search);
            assertThat(billingOnly.getUp2date()).isEqualTo(1);
            var serializedBilling = mapper.readTree(mapper.writeValueAsBytes(billingOnly));
            assertThat(serializedBilling.get("ineligiblePatients").intValue()).isZero();

            when(forms.runParameterizedNativeQuery(anyString(), anyMap()))
                    .thenThrow(new DataAccessResourceFailureException("synthetic unavailable cohort"));
            var unavailableReport = new ReportBuilder();
            assertThatThrownBy(() -> unavailableReport.runReport(user, "-1", search))
                    .isInstanceOf(DataAccessResourceFailureException.class)
                    .hasMessage("synthetic unavailable cohort");
        } finally {
            ReportBuilder.demographicManager = previousManager;
        }
        ineligible.setPreventionType("Smoking");
        assertThat(ineligible.requiresEligibilityReview()).isFalse();
        assertThat(ineligible.isComplete()).isTrue();
    }

    @Test
    void shouldRequireEachVaccineAndCountOnlyDosesByTheAgeDeadline() throws Exception {
        senior.setYearOfBirth("2024");
        var forms = mock(FormsDao.class);
        registerMock(FormsDao.class, forms);
        registerMock(ProviderDao.class, mock(ProviderDao.class));
        registerMock(OscarAppointmentDao.class, mock(OscarAppointmentDao.class));
        registerMock(BillingONCHeader1Dao.class, mock(BillingONCHeader1Dao.class));
        var permissions = mock(SecurityInfoManager.class);
        registerMock(SecurityInfoManager.class, permissions);
        when(forms.runParameterizedNativeQuery(anyString(), anyMap())).thenReturn(List.<Object[]>of(new Object[]{UP_TO_DATE}));
        when(permissions.getReadableDemographicIds(eq(user), any())).thenReturn(Set.of(UP_TO_DATE));
        when(permissions.isAllowedAccessToPatientRecord(user, UP_TO_DATE)).thenReturn(true);
        when(permissions.hasPrivilegeReadOnly(user, "_prevention", "r", String.valueOf(UP_TO_DATE))).thenReturn(true);
        var search = new PreventionSearchTo1();
        search.setAgeAsOf(day("2026-08-01"));
        var mmr = new PreventionSearchConfigTo1();
        mmr.setName("MMR");
        mmr.setDateCalcType(PreventionSearchConfigTo1.BYAGE);
        mmr.setByAge(30);
        mmr.setHowManyPreventions(2);
        var dtap = new PreventionSearchConfigTo1();
        dtap.setName("DTaP-IPV");
        search.setPreventions(List.of(mmr, dtap));
        Prevention early = new Prevention(); early.setPreventionDate(day("2025-01-01"));
        Prevention beforeCutoff = new Prevention(); beforeCutoff.setPreventionDate(day("2026-06-30"));
        Prevention afterCutoff = new Prevention(); afterCutoff.setPreventionDate(day("2026-07-02"));
        Prevention future = new Prevention(); future.setPreventionDate(day("2026-08-02"));
        var previousManager = ReportBuilder.demographicManager;
        try (MockedStatic<PreventionData> data = mockStatic(PreventionData.class)) {
            ReportBuilder.demographicManager = demographicManager;
            var builder = new ReportBuilder();
            data.when(() -> PreventionData.getExactPrevention(user, "MMR", UP_TO_DATE)).thenReturn(List.of());
            data.when(() -> PreventionData.getExactPrevention(user, "DTaP-IPV", UP_TO_DATE)).thenReturn(List.of());
            assertThat(builder.runReport(user, "-1", search).getItems().getFirst().getState()).isEqualTo("No Info");
            data.when(() -> PreventionData.getExactPrevention(user, "MMR", UP_TO_DATE)).thenReturn(List.of(early, beforeCutoff));
            assertThat(builder.runReport(user, "-1", search).getUp2date()).isZero();
            data.when(() -> PreventionData.getExactPrevention(user, "DTaP-IPV", UP_TO_DATE)).thenReturn(List.of(future));
            assertThat(builder.runReport(user, "-1", search).getUp2date()).isZero();
            data.when(() -> PreventionData.getExactPrevention(user, "DTaP-IPV", UP_TO_DATE)).thenReturn(List.of(early));
            assertThat(builder.runReport(user, "-1", search).getUp2date()).isOne();
            data.when(() -> PreventionData.getExactPrevention(user, "MMR", UP_TO_DATE)).thenReturn(List.of(early, afterCutoff));
            assertThat(builder.runReport(user, "-1", search).getUp2date()).isZero();

            senior.setMonthOfBirth(null);
            var missingBirthDate = builder.runReport(user, "-1", search);
            assertThat(missingBirthDate.getEligibilityReviewPatients()).isOne();
            var item = missingBirthDate.getItems().getFirst();
            assertThat(item.getState()).isEqualTo(PreventionReportDisplay.STATE_ELIGIBILITY_REVIEW);
            assertThat(item.getDob()).isNull();
            assertThat(item.getAge()).isNull();
        } finally {
            ReportBuilder.demographicManager = previousManager;
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldResolveOverlappingDtapProductsAndEvaluateTheFifthDoseAtTheCutoff(boolean primaryWasGiven) throws Exception {
        senior.setYearOfBirth("2024");
        String received = primaryWasGiven ? "0" : "1";
        String combined = primaryWasGiven ? "1" : "0";
        try (MockedStatic<PreventionData> data = mockStatic(PreventionData.class)) {
            data.when(() -> PreventionData.getExactPreventionData(eq(user), anyString(), any(Integer.class)))
                    .thenAnswer(call -> new ArrayList<Map<String, Object>>());
            data.when(() -> PreventionData.getExactPreventionData(user, "DTaP-IPV", UP_TO_DATE))
                    .thenAnswer(call -> new ArrayList<>(List.of(event("2024-02-01", "0"), event("2024-04-01", "0"),
                            event("2024-06-01", received))));
            data.when(() -> PreventionData.getExactPreventionData(user, "DTaP-IPV-Hib", UP_TO_DATE))
                    .thenAnswer(call -> new ArrayList<>(List.of(event("2024-06-01", combined))));
            data.when(() -> PreventionData.getExactPreventionData(user, "MMR-Var", UP_TO_DATE))
                    .thenAnswer(call -> new ArrayList<>(List.of(event("2025-01-01", "0"))));
            for (String fifth : List.of("2026-06-30", "2026-07-02")) {
                data.when(() -> PreventionData.getExactPreventionData(user, "MMR", UP_TO_DATE))
                        .thenAnswer(call -> new ArrayList<>(List.of(event(fifth, "0"))));
                var result = row(rows(new ChildImmunizationReport().runReport(user, patients(), day("2026-08-01"))), UP_TO_DATE);
                String expected = "2026-06-30".equals(fifth) ? "Y" : "N";
                assertThat(result.state).isEqualTo("Up to date");
                assertThat(result.numShots).isEqualTo("5");
                assertThat(result.bonusStatus).isEqualTo(expected);
                assertThat(result.billStatus).isEqualTo(expected);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldPreferRecordedDoseOnlyWhenMmrProductsTie(boolean mmrGiven) throws Exception {
        senior.setYearOfBirth("2024");
        String givenAt = "2025-09-01 10:00:00";
        try (MockedStatic<PreventionData> data = mockStatic(PreventionData.class)) {
            data.when(() -> PreventionData.getExactPreventionData(eq(user), anyString(), any(Integer.class)))
                    .thenAnswer(call -> new ArrayList<Map<String, Object>>());
            data.when(() -> PreventionData.getExactPreventionData(user, "DTaP-IPV", UP_TO_DATE))
                    .thenAnswer(call -> new ArrayList<>(List.of(event("2024-03-01", "0"), event("2024-05-01", "0"),
                            event("2024-07-01", "0"), event("2025-07-01", "0"))));
            data.when(() -> PreventionData.getExactPreventionData(user, mmrGiven ? "MMR" : "MMR-Var", UP_TO_DATE))
                    .thenAnswer(call -> new ArrayList<>(List.of(event(givenAt, "0"))));
            for (String refusedAt : List.of(givenAt, "2025-09-01 11:00:00")) {
                data.when(() -> PreventionData.getExactPreventionData(user, mmrGiven ? "MMR-Var" : "MMR", UP_TO_DATE))
                        .thenAnswer(call -> new ArrayList<>(List.of(event(refusedAt, "1"))));
                var report = new ChildImmunizationReport().runReport(user, patients(), day("2026-01-01"));
                var result = row(rows(report), UP_TO_DATE);
                boolean tied = givenAt.equals(refusedAt);
                assertThat(result.state).isEqualTo(tied ? "Up to date" : "Refused");
                assertThat(result.numShots).isEqualTo("5");
                assertThat(result.bonusStatus).isEqualTo(tied ? "Y" : "N");
                assertThat(result.billStatus).isEqualTo(tied ? "Y" : "N");
                assertThat(report.get("up2date")).isEqualTo(tied ? "1" : "0");
            }
        }
    }

    private static Map<String, Object> partialEvent(String date, String format, String outcome) throws Exception {
        PreventionDateDTO info = PreventionDateDTO.from(day(date), format);
        return Map.of("prevention_date", info.getOriginalValue(), "prevention_date_info", info, "refused", outcome);
    }

    private static Map<String, Object> event(String date, String outcome) {
        return Map.of("prevention_date", date, "refused", outcome);
    }

    private static ArrayList<ArrayList<String>> patients() {
        ArrayList<ArrayList<String>> patients = new ArrayList<>();
        for (int demographicNo : new int[] {UP_TO_DATE, UNREADABLE, NO_HISTORY}) {
            patients.add(new ArrayList<>(List.of(String.valueOf(demographicNo))));
        }
        return patients;
    }

    @SuppressWarnings("unchecked")
    private static List<PreventionReportDisplay> rows(Hashtable<String, Object> report) {
        return (List<PreventionReportDisplay>) report.get("returnReport");
    }

    private static PreventionReportDisplay row(List<PreventionReportDisplay> rows, int demographicNo) {
        return rows.stream().filter(row -> row.demographicNo == demographicNo).findFirst().orElseThrow();
    }

    private static Date day(String isoDate) throws Exception {
        return new SimpleDateFormat("yyyy-MM-dd").parse(isoDate);
    }

    private static Prevention fluShot(int id, String isoDate) throws Exception {
        Prevention shot = mock(Prevention.class);
        when(shot.getId()).thenReturn(id);
        when(shot.getPreventionType()).thenReturn("Flu");
        when(shot.getPreventionDate()).thenReturn(day(isoDate));
        return shot;
    }

    private static Demographic senior() {
        Demographic demographic = new Demographic();
        demographic.setYearOfBirth("1940");
        demographic.setMonthOfBirth("01");
        demographic.setDateOfBirth("01");
        return demographic;
    }

    private static Object swapPreventionDataField(String name, Object value) throws Exception {
        Field field = PreventionData.class.getDeclaredField(name);
        field.setAccessible(true);
        Object previous = field.get(null);
        field.set(null, value);
        return previous;
    }
}
