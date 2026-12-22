/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.forms.Rourke2009DAO;
import io.github.carlos_emr.carlos.commn.dao.forms.Rourke2020Dao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.form.engine.availability.HandlerProblem;
import io.github.carlos_emr.carlos.form.engine.availability.HandlerState;
import io.github.carlos_emr.carlos.form.engine.history.FakeForms;
import io.github.carlos_emr.carlos.form.engine.history.FormHistory;
import io.github.carlos_emr.carlos.form.engine.store.HistorySource;
import io.github.carlos_emr.carlos.form.engine.store.StorageMismatch;
import io.github.carlos_emr.carlos.form.model.FormRourke2020;
import io.github.carlos_emr.carlos.form.pdfservlet.FrmPDFServlet;
import io.github.carlos_emr.carlos.form.structured.persistence.NativeFormLedger;
import io.github.carlos_emr.carlos.form.structured.rourke.RourkeAdapter;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataRetrievalFailureException;

import java.sql.Date;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("report")
class FrmRourkeGrowthJourneyUnitTest extends CarlosUnitTestBase {
    private static final String GROWTH = EctFormData.GROWTH_FORM_TABLE;
    /** The clinic whose saved forms the real history lists. */
    private final FakeForms site = new FakeForms();
    private MeasurementDao measures;
    private Rourke2009DAO historical;
    private Rourke2020Dao edition2020;

    @BeforeEach
    void registerChart() {
        var charts = createAndRegisterMock(DemographicManager.class);
        createAndRegisterMock(DemographicExtDao.class);
        measures = createAndRegisterMock(MeasurementDao.class);
        site.register("Growth 0-36m", "../form/formgrowth0_36.jsp?demographic_no=", GROWTH, 10);
        // These journeys have no logged-in user, so the user of that clinic asks for them.
        var history = createAndRegisterMock(FormHistory.class);
        when(history.records(any(), anyInt(), anyString()))
                .thenAnswer(call -> site.history().records(site.user, call.getArgument(1), call.getArgument(2)));
        when(history.withheld(any(), anyInt(), anyString()))
                .thenAnswer(call -> site.history().withheld(site.user, call.getArgument(1), call.getArgument(2)));
        historical = createAndRegisterMock(Rourke2009DAO.class);
        edition2020 = createAndRegisterMock(Rourke2020Dao.class);
        createAndRegisterMock(NativeFormLedger.class);
        var chart = new Demographic();
        chart.setDemographicNo(7);
        chart.setYearOfBirth("2020");
        chart.setMonthOfBirth("01");
        chart.setDateOfBirth("15");
        when(charts.getDemographic(null, 7)).thenReturn(chart);
    }

    private static Measurement point(String date, String value) {
        var row = new Measurement();
        row.setDateObserved(Date.valueOf(date));
        row.setDataField(value);
        return row;
    }

    private FrmRecord recordFor(int edition) {
        return switch (edition) {
            case 2009 -> {
                when(historical.findGrowthMeasurements(7, 42)).thenReturn(Map.of("c_birthDate", "2020-01-15"));
                yield new FrmRourke2009Record();
            }
            case 2017 -> {
                var formRecord = mock(FrmRourke2017Record.class, CALLS_REAL_METHODS);
                var fields = new Properties();
                fields.setProperty("c_birthDate", "15/01/2020");
                doReturn(fields).when(formRecord).getFormRecord(null, 7, 42);
                yield formRecord;
            }
            case 2020 -> {
                var row = new FormRourke2020();
                row.setDemographicNo(7);
                row.setC_birthDate(Date.valueOf("2020-01-15"));
                when(edition2020.find(42)).thenReturn(row);
                yield new FrmRourke2020Record();
            }
            default -> throw new IllegalArgumentException("Unknown edition");
        };
    }

    @ParameterizedTest
    @ValueSource(ints = {2009, 2017, 2020})
    void plotsBothMeasurementSeriesOnTheirBirthdayPages(int edition) {
        when(measures.findByType(7, "Ht")).thenReturn(List.of(point("2022-01-15", "88"),
                point("2022-01-16", "89"), point("2039-01-15", "177"), point("2039-01-16", "178")));
        when(measures.findByType(7, "Wt")).thenReturn(List.of(point("2022-01-15", "11"),
                point("2022-01-16", "12"), point("2039-01-15", "68"), point("2039-01-16", "69")));
        try (var forms = mockStatic(EctFormData.class)) {
            forms.when(() -> EctFormData.getPatientFormsFromLocalAndRemote(null, "7", "formGrowth0_36"))
                    .thenReturn(new EctFormData.PatientForm[0]);
            var formRecord = recordFor(edition);
            formRecord.setGraphType("LENGTH");
            assertThat(formRecord.getGraph(null, 7, 42)).containsEntry("__startDate", "15/01/2022")
                    .containsEntry("xVal_0_1_0", "15/01/2022").containsEntry("yVal_0_1_0", "88")
                    .containsEntry("xVal_1_1_1", "16/01/2022").containsEntry("yVal_1_1_1", "89")
                    .containsEntry("xVal_2_1_1", "15/01/2039").containsEntry("yVal_2_1_1", "177")
                    .containsEntry("xVal_3_0_0", "15/01/2022").containsEntry("yVal_3_0_0", "11")
                    .containsEntry("xVal_4_0_1", "16/01/2022").containsEntry("yVal_4_0_1", "12")
                    .containsEntry("xVal_5_0_1", "15/01/2039").containsEntry("yVal_5_0_1", "68")
                    .doesNotContainValue("16/01/2039");
        }
    }

    @Test
    void combinesRequestedRevisionWithPriorGrowthRecordAndPairedMeasurements() throws Exception {
        when(historical.findGrowthMeasurements(7, 42)).thenReturn(Map.of("c_birthDate", "2019-01-15",
                "p4_date48m", "2023-01-15", "p4_wt48m", "20", "p4_ht48m", "108"));
        var ht = point("2020-01-15", "72");
        ht.setDateObserved(null);
        ht.setCreateDate(Date.valueOf("2020-01-15"));
        when(measures.findByType(7, "Ht")).thenReturn(List.of(ht, point("2022-01-15", "93")));
        when(measures.findByType(7, "Wt")).thenReturn(List.of(point("2020-01-15", "10"), point("2022-01-15", "14")));
        var previous = new Properties();
        previous.setProperty("date_1", "2019/09/21");
        previous.setProperty("length_1", "69");
        previous.setProperty("weight_1", "8.2");
        previous.setProperty("headCirc_1", "43");
        var prior = mock(FrmRecord.class);
        when(prior.getFormRecord(null, 7, 20)).thenReturn(previous);
        try (var forms = mockStatic(EctFormData.class);
             var _ = mockConstruction(FrmRecordFactory.class,
                     (instance, context) -> when(instance.factory("Growth0_36")).thenReturn(prior))) {
            forms.when(() -> EctFormData.getPatientFormsFromLocalAndRemote(null, "7", "formGrowth0_36"))
                    .thenReturn(new EctFormData.PatientForm[]{
                            new EctFormData.PatientForm("formGrowth0_36", "Growth0_36", 20, 7)});
            var formRecord = new FrmRourke2009Record();
            formRecord.setGraphType("LENGTH");
            assertThat(formRecord.getGraph(null, 7, 42))
                    .containsEntry("p4_date48m", "15/01/2023").containsEntry("p4_wt48m", "20")
                    .containsEntry("p4_ht48m", "108").containsEntry("c_birthDate", "15/01/2019")
                    .containsEntry("__startDate", "15/01/2021")
                    .containsEntry("xVal_0_1_0", "15/01/2020").containsEntry("yVal_0_1_0", "72")
                    .containsEntry("xVal_1_1_1", "15/01/2022").containsEntry("yVal_1_1_1", "93")
                    .containsEntry("xVal_2_0_0", "15/01/2020").containsEntry("yVal_2_0_0", "10")
                    .containsEntry("xVal_3_0_1", "15/01/2022").containsEntry("yVal_3_0_1", "14")
                    .containsEntry("date_1", "21/09/2019").containsEntry("length_1", "69")
                    .containsEntry("weight_1", "8.2").containsEntry("headCirc_1", "43");
            formRecord.setGraphType("HEAD_CIRC");
            assertThat(formRecord.getGraph(null, 7, 42))
                    .containsEntry("xVal_0_1_0", "72").containsEntry("yVal_0_1_0", "10")
                    .containsEntry("xVal_1_1_1", "93").containsEntry("yVal_1_1_1", "14");
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {2017, 2020})
    void onlyPairsMeasurementsTakenTogetherAndUsesCreationDateWhenMissing(int edition) {
        var height = point("2021-02-02", "73");
        height.setDateObserved(null);
        height.setCreateDate(Date.valueOf("2021-02-02"));
        var weight = point("2021-02-02", "9");
        weight.setDateObserved(null);
        weight.setCreateDate(Date.valueOf("2021-02-02"));
        when(measures.findByType(7, "Ht")).thenReturn(List.of(height, point("2021-05-10", "76")));
        when(measures.findByType(7, "Wt")).thenReturn(List.of(point("2021-02-01", "8"), weight));
        try (var forms = mockStatic(EctFormData.class)) {
            forms.when(() -> EctFormData.getPatientFormsFromLocalAndRemote(null, "7", "formGrowth0_36"))
                    .thenReturn(new EctFormData.PatientForm[0]);
            var formRecord = recordFor(edition);
            formRecord.setGraphType("HEAD_CIRC");
            assertThat(formRecord.getGraph(null, 7, 42))
                    .containsEntry("xVal_0_1_0", "73").containsEntry("yVal_0_1_0", "9")
                    .doesNotContainKeys("xVal_1_1_0", "yVal_1_1_0");
            formRecord.setGraphType("LENGTH");
            assertThat(formRecord.getGraph(null, 7, 42))
                    .containsEntry("xVal_0_1_0", "02/02/2021").containsEntry("xVal_3_0_0", "02/02/2021")
                    .containsEntry("yVal_3_0_0", "9");
            formRecord.setGraphType("INVALID");
            assertThatThrownBy(() -> formRecord.getGraph(null, 7, 42)).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void fallsBackOnlyForMissingBirthAndRejectsInvalidInput() {
        when(historical.findGrowthMeasurements(7, 43)).thenReturn(Map.of("p4_date48m", "2023-02-29"));
        when(historical.findGrowthMeasurements(7, 44)).thenReturn(Map.of());
        var formRecord = new FrmRourke2009Record();
        formRecord.setGraphType("LENGTH");
        assertThat(formRecord.getGraph(null, 7, 0)).isEmpty();
        assertThatThrownBy(() -> formRecord.getGraph(null, 7, 43)).isInstanceOf(IllegalStateException.class);
        try (var forms = mockStatic(EctFormData.class)) {
            forms.when(() -> EctFormData.getPatientFormsFromLocalAndRemote(null, "7", "formGrowth0_36"))
                    .thenReturn(new EctFormData.PatientForm[0]);
            assertThat(formRecord.getGraph(null, 7, 44)).containsEntry("c_birthDate", "15/01/2020")
                    .containsEntry("__startDate", "15/01/2022");
        }
        formRecord.setGraphType("UNSUPPORTED");
        assertThatThrownBy(() -> formRecord.getGraph(null, 7, 42)).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(ints = {2009, 2017, 2020})
    void shouldPlotDatedVisitsUsingTheChartBirth_whenImportedDatesAreZero(int edition) {
        var zero = "0000-00-00";
        var source = Map.of("c_birthDate", zero, "p3_date12m", zero, "p3_ht12m", "74", "p3_wt12m", "9.7",
                "p4_date48m", edition == 2009 ? "2024-01-15" : "15/01/2024", "p4_ht48m", "108");
        var saved = new Properties();
        saved.putAll(source);
        var release = mock(NativeFormRegistry.Definition.class);
        try (var adapters = mockStatic(RourkeAdapter.class)) {
            adapters.when(() -> RourkeAdapter.selected(null, 7, 42)).thenReturn(Optional.of(release));
            adapters.when(() -> RourkeAdapter.selected2020(null, 7, 42)).thenReturn(Optional.of(release));
            adapters.when(() -> RourkeAdapter.report(null, release, 7, 42)).thenReturn(saved);
            FrmRecord formRecord = switch (edition) {
                case 2009 -> {
                    when(historical.findGrowthMeasurements(7, 42)).thenReturn(source);
                    yield new FrmRourke2009Record();
                }
                case 2017 -> new FrmRourke2017Record();
                case 2020 -> new FrmRourke2020Record();
                default -> throw new IllegalArgumentException("Unknown edition");
            };
            formRecord.setGraphType("LENGTH");

            var graph = formRecord.getGraph(null, 7, 42);

            assertThat(graph).containsEntry("c_birthDate", "15/01/2020").containsEntry("__startDate", "15/01/2022")
                    .doesNotContainKey("p3_date12m").containsEntry("p3_ht12m", "74").containsEntry("p3_wt12m", "9.7")
                    .containsEntry("p4_date48m", "15/01/2024").containsEntry("p4_ht48m", "108");
            assertThat(saved).containsEntry("c_birthDate", zero).containsEntry("p3_date12m", zero);
        }
    }

    @Test
    void shouldRefuseChartFallback_whenRecordedBirthIsOnlyPartlyZero() {
        when(historical.findGrowthMeasurements(7, 42)).thenReturn(Map.of("c_birthDate", "2020-00-15"));
        var formRecord = new FrmRourke2009Record();
        formRecord.setGraphType("LENGTH");

        assertThatThrownBy(() -> formRecord.getGraph(null, 7, 42))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("A valid date is required to plot growth").hasNoCause();
    }

    @ParameterizedTest
    @ValueSource(ints = {2009, 2017, 2020})
    void stopsTheGraphIfTheListedHistoryCannotBeRead(int edition) throws Exception {
        var formRecord = recordFor(edition);
        formRecord.setGraphType("LENGTH");
        site.row(GROWTH, 20, "2021-01-15");
        var prior = mock(FrmRecord.class);
        when(prior.getFormRecord(null, 7, 20)).thenThrow(new SQLException("synthetic private data", "42000"));
        try (var _ = mockConstruction(FrmRecordFactory.class,
                (instance, context) -> when(instance.factory("Growth0_36")).thenReturn(prior))) {
            assertThatThrownBy(() -> formRecord.getGraph(null, 7, 42))
                    .isInstanceOf(IllegalStateException.class).hasMessage("Could not load prior growth history")
                    .hasNoCause();
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {2009, 2017, 2020})
    void distinguishesNoHistoryFromFailedDiscoveryAndFailedServiceRead(int edition) {
        var formRecord = recordFor(edition);
        formRecord.setGraphType("HEAD_CIRC");
        var prior = createAndRegisterMock(Growth0To36FormService.class);
        when(prior.load(null, 7, 20)).thenThrow(new DataRetrievalFailureException("synthetic read failure"));
        assertThat(formRecord.getGraph(null, 7, 42)).containsEntry("c_birthDate", "15/01/2020");
        verifyNoInteractions(prior);
        site.failures.put(GROWTH, new StorageMismatch(StorageMismatch.Reason.UNAVAILABLE, "synthetic discovery failure"));
        assertThatThrownBy(() -> formRecord.getGraph(null, 7, 42)).isInstanceOf(IllegalStateException.class)
                .hasMessage("Could not load prior growth history").hasNoCause();
        verifyNoInteractions(prior);
        site.failures.clear();
        site.row(GROWTH, 20, "2021-01-15");
        assertThatThrownBy(() -> formRecord.getGraph(null, 7, 42)).isInstanceOf(IllegalStateException.class)
                .hasMessage("Could not load prior growth history");
    }

    @Test
    void acceptsBlankSlotsAndRejectsMalformedOrForeignGrowthHistory() {
        var formRecord = new FrmRourke2009Record();
        formRecord.setGraphType("LENGTH");
        when(historical.findGrowthMeasurements(7, 42)).thenReturn(Map.of("c_birthDate", "2020-01-15"));
        var prior = createAndRegisterMock(Growth0To36FormService.class);
        var valid = new Properties();
        valid.setProperty("date_1", "");
        valid.setProperty("date_2", "2020/02/29");
        valid.setProperty("weight_2", "4.1");
        valid.setProperty("comment_2", "not a graph field");
        var malformed = new Properties();
        malformed.setProperty("date_2", "2021/02/29");
        site.row(GROWTH, 20, "2021-01-15");
        when(prior.load(null, 7, 20)).thenReturn(valid).thenReturn(malformed);
        assertThat(formRecord.getGraph(null, 7, 42)).doesNotContainKeys("date_1", "comment_2")
                .containsEntry("date_2", "29/02/2020").containsEntry("weight_2", "4.1");
        assertThatThrownBy(() -> formRecord.getGraph(null, 7, 42)).isInstanceOf(IllegalStateException.class)
                .hasMessage("A valid visit date is required to plot prior growth history").hasNoCause();
        try (var forms = mockStatic(EctFormData.class)) {
            forms.when(() -> EctFormData.getPatientFormsFromLocalAndRemote(null, "7", GROWTH))
                    .thenReturn(new EctFormData.PatientForm[]{new EctFormData.PatientForm(GROWTH, "Growth0_36", 20, 8)});
            assertThatThrownBy(() -> formRecord.getGraph(null, 7, 42)).isInstanceOf(SecurityException.class);
        }
    }

    private FrmRourke2009Record lengthGraph() {
        when(historical.findGrowthMeasurements(7, 42)).thenReturn(Map.of("c_birthDate", "2020-01-15"));
        var formRecord = new FrmRourke2009Record();
        formRecord.setGraphType("LENGTH");
        return formRecord;
    }

    private static Properties visit(String weight) {
        var visit = new Properties();
        visit.setProperty("date_1", "2020/03/15");
        visit.setProperty("weight_1", weight);
        return visit;
    }

    @Test
    void shouldPlotTheNewestRecordOfThisChart_whenSeveralAreSaved() {
        var prior = createAndRegisterMock(Growth0To36FormService.class);
        site.merged.put(7, List.of(8));
        site.row(GROWTH, 20, "2021-01-15");
        site.row(GROWTH, 21, "2021-06-15");
        site.row(8, GROWTH, 22, "2021-09-15", "101", null);
        when(prior.load(null, 7, 21)).thenReturn(visit("5.4"));

        assertThat(lengthGraph().getGraph(null, 7, 42)).containsEntry("date_1", "15/03/2020").containsEntry("weight_1", "5.4");
    }

    /** A curve without them would look complete. A form that holds nothing for this patient is not hinted at. */
    @ParameterizedTest
    @ValueSource(ints = {2009, 2017, 2020})
    void shouldTellTheChart_onlyWhenItLacksRecordsThatTheUserMayNotSee(int edition) {
        site.describe(GROWTH, new HistorySource.Access(List.of("_fakeExtra"), Set.of(), false), HistorySource.Listing.LISTED);
        var prior = createAndRegisterMock(Growth0To36FormService.class);
        when(prior.load(null, 7, 20)).thenReturn(visit("5.4"));
        var formRecord = recordFor(edition);
        formRecord.setGraphType("LENGTH");
        site.merged.put(7, List.of(8));
        site.row(8, GROWTH, 22, "2021-09-15", "101", null);
        assertThat(formRecord.getGraph(null, 7, 42)).as("records of a merged chart are never on this one").doesNotContainKey(FrmPDFServlet.WITHHELD);

        site.row(GROWTH, 20, "2021-01-15");
        assertThat(formRecord.getGraph(null, 7, 42)).containsKey(FrmPDFServlet.WITHHELD).doesNotContainKeys("date_1", "weight_1");
        verifyNoInteractions(prior);

        site.grants.add("_fakeExtra:r");
        assertThat(formRecord.getGraph(null, 7, 42)).doesNotContainKey(FrmPDFServlet.WITHHELD).containsEntry("weight_1", "5.4");
    }

    @Test
    void shouldPlotEarlierRecords_whenTheirPackageCannotBeUsed() {
        var prior = createAndRegisterMock(Growth0To36FormService.class);
        when(prior.load(null, 7, 20)).thenReturn(visit("5.4"));
        site.row(GROWTH, 20, "2021-01-15");
        site.sourceProblems.put(GROWTH, HandlerProblem.of(HandlerState.INVALID, "growth", null, "FAKE two packages claim it"));

        assertThat(lengthGraph().getGraph(null, 7, 42)).containsEntry("weight_1", "5.4");
    }

    @Test
    void shouldStopThePlot_whenTheNewestRecordIsNotARowOfTheRelation() {
        var prior = createAndRegisterMock(Growth0To36FormService.class);
        when(prior.load(null, 7, 20)).thenReturn(visit("5.4"));
        site.row(GROWTH, 20, "2021-01-15");
        site.readers.put(GROWTH, site.install("growth"));
        site.saved("growth", "m-growth", 20, "2021-06-15");
        var graph = lengthGraph();

        assertThatThrownBy(() -> graph.getGraph(null, 7, 42)).isInstanceOf(IllegalStateException.class)
                .hasMessage("Growth history unavailable");
        verifyNoInteractions(prior);
    }

    @Test
    void shouldStopThePlot_whenTheUserMayNotSeeSavedForms() {
        site.row(GROWTH, 20, "2021-01-15");
        site.grants.remove("_form:r");
        var graph = lengthGraph();

        assertThatThrownBy(() -> graph.getGraph(null, 7, 42)).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_form)");
    }

    @Test
    void plotsLegacy2020FromTheOwnedRevisionWithFallbackOnlyForMissingBirth() {
        var row = new FormRourke2020();
        row.setDemographicNo(7);
        row.setC_birthDate(Date.valueOf("2019-01-15"));
        row.setP4Date48m(Date.valueOf("2023-01-15"));
        row.setP4Wt48m("20");
        row.setP4Ht48m("108");
        when(edition2020.find(42)).thenReturn(row);
        when(measures.findByType(7, "Ht")).thenReturn(List.of(point("2021-03-15", "92")));
        var formRecord = new FrmRourke2020Record();
        formRecord.setGraphType("LENGTH");
        assertThat(formRecord.getGraph(null, 7, 42)).containsEntry("c_birthDate", "15/01/2019")
                .containsEntry("__startDate", "15/01/2021").containsEntry("p4_date48m", "15/01/2023")
                .containsEntry("p4_wt48m", "20").containsEntry("p4_ht48m", "108")
                .containsEntry("xVal_0_1_1", "15/03/2021");
        row.setC_birthDate(null);
        assertThat(formRecord.getGraph(null, 7, 42)).containsEntry("c_birthDate", "15/01/2020")
                .containsEntry("__startDate", "15/01/2022").containsEntry("xVal_0_1_0", "15/03/2021");
        row.setDemographicNo(8);
        assertThatThrownBy(() -> formRecord.getGraph(null, 7, 42)).isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> formRecord.getGraph(null, 7, 43)).isInstanceOf(SecurityException.class);
    }

    @ParameterizedTest
    @ValueSource(ints = {2017, 2020})
    void installedRevisionSuppliesBothAxesEvenWhenCurrentBirthDiffers(int edition) {
        var release = mock(NativeFormRegistry.Definition.class);
        var saved = new Properties();
        saved.setProperty("c_birthDate", "29/02/2016");
        saved.setProperty("p4_date48m", "29/02/2020");
        saved.setProperty("p4_ht48m", "106");
        saved.setProperty("p4_wt48m", "18");
        saved.setProperty("p1_immunization", "not a graph field");
        when(measures.findByType(7, "Ht")).thenReturn(List.of(point("2018-03-01", "92")));
        try (var adapters = mockStatic(RourkeAdapter.class)) {
            adapters.when(() -> RourkeAdapter.selected(null, 7, 42)).thenReturn(Optional.of(release));
            adapters.when(() -> RourkeAdapter.selected2020(null, 7, 42)).thenReturn(Optional.of(release));
            adapters.when(() -> RourkeAdapter.report(null, release, 7, 42)).thenReturn(saved);
            FrmRecord formRecord = edition == 2017 ? new FrmRourke2017Record() : new FrmRourke2020Record();
            formRecord.setGraphType("LENGTH");
            assertThat(formRecord.getGraph(null, 7, 42)).containsEntry("c_birthDate", "29/02/2016")
                    .containsEntry("__startDate", "28/02/2018").containsEntry("p4_date48m", "29/02/2020")
                    .containsEntry("p4_ht48m", "106").containsEntry("p4_wt48m", "18")
                    .containsEntry("xVal_0_1_1", "01/03/2018").doesNotContainKey("p1_immunization");
            saved.setProperty("p4_date48m", "31/02/2020");
            assertThatThrownBy(() -> formRecord.getGraph(null, 7, 42))
                    .isInstanceOf(IllegalStateException.class).hasNoCause();
        }
    }
}
