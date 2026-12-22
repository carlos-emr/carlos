/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.eform.util;

import java.lang.reflect.Field;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.Properties;

import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormGrowth0To36Dao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.form.Growth0To36FormService;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the growth-graph data {@link EFormPrintPDFUtil} gathers for the Rourke
 * eForm's printed chart.
 *
 * @since 2026-12-09
 */
@DisplayName("EFormPrintPDFUtil growth graph data")
@Tag("unit")
@Tag("fast")
@Tag("eform")
class EFormPrintPDFUtilUnitTest extends CarlosUnitTestBase {

    private static final int PATIENT = 123;

    private FormGrowth0To36Dao growthDao;
    private Growth0To36FormService growthService;
    private DemographicManager demographicManager;
    private LoggedInInfo actor;
    private Field demographicManagerField;
    private Object originalDemographicManager;

    @BeforeEach
    void setUp() throws ReflectiveOperationException {
        growthDao = createAndRegisterMock(FormGrowth0To36Dao.class);
        growthService = createAndRegisterMock(Growth0To36FormService.class);
        demographicManager = createAndRegisterMock(DemographicManager.class);
        MeasurementDao measurementDao = createAndRegisterMock(MeasurementDao.class);
        // The FrmRecord base constructor fetches it; the Growth 0-36 router never uses it.
        createAndRegisterMock(DemographicExtDao.class);
        when(measurementDao.findByType(eq(PATIENT), anyString())).thenReturn(List.of());

        actor = new LoggedInInfo();
        Demographic patient = new Demographic();
        patient.setBirthDay(new GregorianCalendar(2026, Calendar.JANUARY, 1));
        when(demographicManager.getDemographic(actor, Integer.valueOf(PATIENT))).thenReturn(patient);

        // The utility keeps the manager in a static field filled when the class first loads, so
        // another test in the same JVM may have loaded it with a different bean. Swap it for this
        // test's mock and put the original back afterwards.
        demographicManagerField = EFormPrintPDFUtil.class.getDeclaredField("demographicManager");
        demographicManagerField.setAccessible(true);
        originalDemographicManager = demographicManagerField.get(null);
        demographicManagerField.set(null, demographicManager);
    }

    @AfterEach
    void restoreDemographicManager() throws IllegalAccessException {
        demographicManagerField.set(null, originalDemographicManager);
    }

    @Test
    @DisplayName("should plot the latest edited Growth 0-36 version, not the newest created form")
    void shouldPlotLatestEditedGrowthVersion_whenOlderFormWasEditedSince() {
        // Form A was created in February and last saved in June (rows 1 and 3, which share the
        // form's creation date). Form B was created and saved once in March (row 2). Ordering by
        // creation date picks row 2 and plots values the clinician has since replaced in row 3;
        // the form's own "latest" shortcut opens row 3.
        when(growthDao.findHistory(PATIENT)).thenReturn(List.of(
                new FormGrowth0To36Dao.Version(3, PATIENT, date(2026, Calendar.FEBRUARY, 1), date(2026, Calendar.JUNE, 1)),
                new FormGrowth0To36Dao.Version(2, PATIENT, date(2026, Calendar.MARCH, 1), date(2026, Calendar.MARCH, 1)),
                new FormGrowth0To36Dao.Version(1, PATIENT, date(2026, Calendar.FEBRUARY, 1), date(2026, Calendar.FEBRUARY, 1))));
        Properties saved = new Properties();
        saved.setProperty("date_1", "2026/06/01");
        saved.setProperty("weight_1", "7.2");
        saved.setProperty("length_1", "66.0");
        saved.setProperty("headCirc_1", "43.1");
        saved.setProperty("comments", "not plotted");
        when(growthService.load(actor, PATIENT, 3)).thenReturn(saved);

        Properties graph = EFormPrintPDFUtil.getFrmRourkeGraph(actor, graphRequest());

        verify(growthService).load(actor, PATIENT, 3);
        verifyNoMoreInteractions(growthService);
        assertThat(graph.getProperty("date_1")).isEqualTo("2026-06-01");
        assertThat(graph.getProperty("weight_1")).isEqualTo("7.2");
        assertThat(graph.getProperty("length_1")).isEqualTo("66.0");
        assertThat(graph.getProperty("headCirc_1")).isEqualTo("43.1");
        assertThat(graph.getProperty("comments")).isNull();
    }

    @Test
    @DisplayName("should not load a Growth 0-36 record when the patient has none")
    void shouldSkipGrowthRecord_whenPatientHasNoSavedGrowthForm() {
        when(growthDao.findHistory(PATIENT)).thenReturn(List.of());

        Properties graph = EFormPrintPDFUtil.getFrmRourkeGraph(actor, graphRequest());

        verifyNoInteractions(growthService);
        assertThat(graph.getProperty("__startDate")).isEqualTo("2028-01-01");
        assertThat(graph.stringPropertyNames()).noneMatch(name -> name.startsWith("weight_"));
    }

    @Test
    @DisplayName("should refuse a graph type CARLOS does not draw before anything is loaded")
    void shouldRefuseGraph_whenGraphTypeIsNotOneCarlosDraws() {
        for (String graphType : new String[] {null, "", "WEIGHT_FOR_LENGTH"}) {
            Properties request = graphRequest();
            if (graphType == null) {
                request.remove("__graphType");
            } else {
                request.setProperty("__graphType", graphType);
            }

            assertThatThrownBy(() -> EFormPrintPDFUtil.getFrmRourkeGraph(actor, request))
                    .as("graph type %s", graphType)
                    .isInstanceOfSatisfying(GrowthGraphUnavailableException.class, refusal -> {
                        assertThat(refusal.getStatus()).isEqualTo(400);
                        assertThat(refusal.getMessageKey()).isEqualTo("eform.growthChart.unknownType");
                        assertThat(refusal.getAdviceKey()).isNull();
                    });
        }
        verifyNoInteractions(demographicManager, growthDao);
    }

    @Test
    @DisplayName("should draw the head circumference graph's data for a known patient")
    void shouldCollectGraphData_whenGraphTypeIsHeadCircumference() {
        when(growthDao.findHistory(PATIENT)).thenReturn(List.of());
        Properties request = graphRequest();
        request.setProperty("__graphType", "HEAD_CIRC");
        // A chart the form could choose: the name carries "Boys" or "Girls".
        request.setProperty("__template", "GrowthChartRourke2009Girlspg2");
        request.setProperty("headcirc_2m", "39.5");

        Properties graph = EFormPrintPDFUtil.getFrmRourkeGraph(actor, request);

        assertThat(graph.getProperty("headcirc_2m")).isEqualTo("39.5");
        assertThat(graph.getProperty("c_Age")).matches("-?\\d+");
    }

    @Test
    @DisplayName("should say the patient is not on file instead of failing")
    void shouldRefuseGraph_whenPatientIsNotOnFile() {
        when(demographicManager.getDemographic(actor, Integer.valueOf(PATIENT))).thenReturn(null);

        assertThatThrownBy(() -> EFormPrintPDFUtil.getFrmRourkeGraph(actor, graphRequest()))
                .isInstanceOfSatisfying(GrowthGraphUnavailableException.class, refusal -> {
                    assertThat(refusal.getStatus()).isEqualTo(404);
                    assertThat(refusal.getMessageKey()).isEqualTo("eform.growthChart.noPatient");
                });
        verifyNoInteractions(growthDao);
    }

    @Test
    @DisplayName("should ask for a date of birth when the record has none or an incomplete one")
    void shouldRefuseGraph_whenRecordHasNoCompleteBirthDate() {
        Demographic noBirthDate = new Demographic();
        // The entity's setters store a blank part as no part at all.
        Demographic blankBirthDate = new Demographic();
        blankBirthDate.setYearOfBirth("2026");
        blankBirthDate.setMonthOfBirth("");
        blankBirthDate.setDateOfBirth("");
        // A part that is not a number, as legacy and imported rows can hold, is reported by
        // Demographic.getBirthDay() as a NumberFormatException: the 500 this graph used to end in.
        Demographic unreadableBirthDate = new Demographic();
        unreadableBirthDate.setYearOfBirth("2026");
        unreadableBirthDate.setMonthOfBirth("??");
        unreadableBirthDate.setDateOfBirth("01");

        for (Demographic patient : List.of(noBirthDate, blankBirthDate, unreadableBirthDate)) {
            when(demographicManager.getDemographic(actor, Integer.valueOf(PATIENT))).thenReturn(patient);

            assertThatThrownBy(() -> EFormPrintPDFUtil.getFrmRourkeGraph(actor, graphRequest()))
                    .isInstanceOfSatisfying(GrowthGraphUnavailableException.class, refusal -> {
                        assertThat(refusal.getStatus()).isEqualTo(409);
                        assertThat(refusal.getMessageKey()).isEqualTo("eform.growthChart.noBirthDate");
                        assertThat(refusal.getAdviceKey()).isEqualTo("eform.growthChart.noBirthDateAdvice");
                    });
        }
        verifyNoInteractions(growthDao);
    }

    @Test
    @DisplayName("should ask for a date of birth when the record holds the no-date placeholders or a date that does not exist")
    void shouldRefuseGraph_whenBirthDateIsAPlaceholderOrNoRealDate() {
        // DemographicEdit2Action stores 0000-00-00 for a record saved without a date of birth; the
        // calendar would roll it into a date in the year before year 1 rather than refuse it.
        List<String[]> birthDates = List.of(
                new String[] {"0000", "00", "00"},
                new String[] {"2026", "01", null},
                new String[] {"2026", "00", "15"},
                new String[] {"2026", "01", "00"},
                new String[] {"2026", "13", "01"},
                new String[] {"2026", "02", "30"});

        for (String[] parts : birthDates) {
            Demographic patient = new Demographic();
            patient.setYearOfBirth(parts[0]);
            patient.setMonthOfBirth(parts[1]);
            patient.setDateOfBirth(parts[2]);
            when(demographicManager.getDemographic(actor, Integer.valueOf(PATIENT))).thenReturn(patient);

            assertThatThrownBy(() -> EFormPrintPDFUtil.getFrmRourkeGraph(actor, graphRequest()))
                    .as("birth date %s-%s-%s", (Object[]) parts)
                    .isInstanceOfSatisfying(GrowthGraphUnavailableException.class, refusal -> {
                        assertThat(refusal.getStatus()).isEqualTo(409);
                        assertThat(refusal.getMessageKey()).isEqualTo("eform.growthChart.noBirthDate");
                    });
        }
        verifyNoInteractions(growthDao);
    }

    @Test
    @DisplayName("should explain that there is no chart when the form could not choose boys or girls")
    void shouldRefuseGraph_whenFormCouldNotChooseBoysOrGirlsChart() {
        // rbr2014.js builds the name from getBoyGirl(), which returns nothing unless the patient's
        // sex is M or F. Without this the PDF servlet asks an administrator to upload a file named
        // "GrowthChartRourke2009undefineds0_24m.pdf".
        Properties request = graphRequest();
        request.setProperty("__template", "GrowthChartRourke2009undefineds0_24m");

        assertThatThrownBy(() -> EFormPrintPDFUtil.getFrmRourkeGraph(actor, request))
                .isInstanceOfSatisfying(GrowthGraphUnavailableException.class, refusal -> {
                    assertThat(refusal.getStatus()).isEqualTo(409);
                    assertThat(refusal.getMessageKey()).isEqualTo("eform.growthChart.noChartForSex");
                    assertThat(refusal.getAdviceKey()).isEqualTo("eform.growthChart.nothingChanged");
                });
        verifyNoInteractions(demographicManager, growthDao);
    }

    private static Properties graphRequest() {
        Properties request = new Properties();
        request.setProperty("demographic_no", String.valueOf(PATIENT));
        request.setProperty("__graphType", "LENGTH");
        return request;
    }

    private static Date date(int year, int month, int day) {
        return new GregorianCalendar(year, month, day).getTime();
    }
}
