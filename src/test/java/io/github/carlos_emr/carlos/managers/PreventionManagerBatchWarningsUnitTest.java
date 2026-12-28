/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.commn.dao.CVCImmunizationDao;
import io.github.carlos_emr.carlos.commn.dao.CVCMappingDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionExtDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.prevention.PreventionDS;
import io.github.carlos_emr.carlos.prevention.PreventionData;
import io.github.carlos_emr.carlos.prevention.PreventionDisplayConfig;
import io.github.carlos_emr.carlos.prevention.PreventionItem;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.sql.Date;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("prevention")
@Isolated("PreventionData retains static DAO references")
class PreventionManagerBatchWarningsUnitTest extends CarlosUnitTestBase {
    private final PreventionDao histories = mock(PreventionDao.class);
    private final PartialDateDao dates = mock(PartialDateDao.class);
    private final PropertyDao properties = mock(PropertyDao.class);
    private final PreventionDS rules = mock(PreventionDS.class);
    private final PreventionManager manager = new PreventionManagerImpl(histories, mock(PreventionExtDao.class),
            properties, mock(ProviderLabRoutingDao.class), rules, mock(SecurityInfoManager.class));
    private MockedStatic<PreventionDisplayConfig> display;
    private Object originalDates;

    @BeforeEach
    void setUp() {
        registerMock(PreventionDao.class, histories);
        registerMock(PartialDateDao.class, dates);
        createAndRegisterMock(PreventionExtDao.class);
        createAndRegisterMock(CVCImmunizationDao.class);
        createAndRegisterMock(CVCMappingDao.class);
        createAndRegisterMock(CanadianVaccineCatalogueManager.class);
        originalDates = ReflectionTestUtils.getField(PreventionData.class, "partialDateDao");
        ReflectionTestUtils.setField(PreventionData.class, "partialDateDao", dates);
        display = mockStatic(PreventionDisplayConfig.class);
        PreventionDisplayConfig config = mock(PreventionDisplayConfig.class);
        display.when(PreventionDisplayConfig::getInstance).thenReturn(config);
        when(config.confirmedType("Generic influenza", "123")).thenReturn("Inf");
    }

    @AfterEach
    void tearDown() {
        display.close();
        ReflectionTestUtils.setField(PreventionData.class, "partialDateDao", originalDates);
    }

    @Test
    void shouldReadHistoriesAndDatesOnce_andEvaluateEvenEmptyHistories() throws Exception {
        // The most recent dose is stored under a merged chart, not its scheduled head.
        Prevention recent = record(12, 70, "Generic influenza", "2024-01-01");
        when(recent.getSnomedId()).thenReturn("123");
        when(recent.isNever()).thenReturn(true);
        Prevention older = record(11, 7, "Inf", "2020-01-01");
        Prevention exact = record(14, 8, "Inf", "2024-05-06");
        Prevention imported = record(13, 8, "Inf", "2023-01-01");
        when(imported.isCdsImported()).thenReturn(true);
        when(histories.findActiveByDemoIds(List.of(7, 8, 9))).thenReturn(
                Map.of(7, List.of(recent, older), 8, List.of(exact, imported), 9, List.of()));
        when(dates.findFormatsByTableFieldAndIds(PartialDate.PREVENTION, PartialDate.PREVENTION_PREVENTIONDATE,
                List.of(12, 11, 14, 13))).thenReturn(Map.of(13, PartialDate.YEARONLY));
        Property hidden = new Property();
        hidden.setValue("[hidden]");
        when(properties.findByName("hide_prevention_stop_signs")).thenReturn(List.of(hidden));
        when(rules.getMessages(any())).thenAnswer(call -> {
            io.github.carlos_emr.carlos.prevention.Prevention history = call.getArgument(0);
            history.addWarning("hidden", "suppressed");
            if (history.isDateReviewRequired("Inf")) {
                var items = history.getPreventionData("Inf");
                assertThat(items.size()).isEqualTo(2);
                assertThat(((PreventionItem) items.get(0)).requiresDateReview()).isTrue();
                assertThat(((PreventionItem) items.get(1)).getDatePreformed()).isEqualTo(Date.valueOf("2024-05-06"));
                history.addWarning("Inf", "Review");
            } else if (history.getNumberOfPreventionType("Inf") == 0) {
                history.addWarning("Inf", "Due");
            } else {
                assertThat(history.isPreventionNever("Inf")).isTrue();
            }
            return history;
        });

        var warnings = manager.getWarningsForPatients(Arrays.asList(
                patient(7), null, patient(8), patient(0), patient(9), patient(7)));

        assertThat(warnings).hasSize(3)
                .containsEntry(7, Optional.of(""))
                .containsEntry(8, Optional.of("[Inf=Review]\n"))
                .containsEntry(9, Optional.of("[Inf=Due]\n"));
        verify(histories).findActiveByDemoIds(List.of(7, 8, 9));
        verify(dates).findFormatsByTableFieldAndIds(PartialDate.PREVENTION, PartialDate.PREVENTION_PREVENTIONDATE,
                List.of(12, 11, 14, 13));
        verify(properties).findByName("hide_prevention_stop_signs");
        verify(rules, times(3)).getMessages(any());
        verifyNoMoreInteractions(histories, dates, properties);
    }

    @Test
    void shouldKeepReadingLaterBatches_whenOneHistoryQueryFails() throws Exception {
        var ids = IntStream.rangeClosed(1, 501).boxed().toList();
        when(histories.findActiveByDemoIds(ids.subList(0, 500))).thenThrow(new IllegalStateException());
        when(histories.findActiveByDemoIds(List.of(501))).thenReturn(Map.of(501, List.of()));

        var warnings = manager.getWarningsForPatients(ids.stream().map(PreventionManagerBatchWarningsUnitTest::patient).toList());

        assertThat(warnings).hasSize(501).containsEntry(1, Optional.empty())
                .containsEntry(500, Optional.empty()).containsEntry(501, Optional.of(""));
        verify(histories).findActiveByDemoIds(ids.subList(0, 500));
        verify(histories).findActiveByDemoIds(List.of(501));
        verifyNoMoreInteractions(histories);
        verifyNoInteractions(dates);
        verify(rules).getMessages(any());
    }

    @Test
    void shouldNotTreatAnOmittedHistoryAsAnEmptyChart_whenABatchIsIncomplete() {
        when(histories.findActiveByDemoIds(List.of(7))).thenReturn(Map.of());
        assertThat(manager.getWarningsForPatients(List.of(patient(7)))).containsEntry(7, Optional.empty());
        verifyNoInteractions(rules);
    }

    @Test
    void shouldMarkOnlyTheFailedPatientUnavailable_whenRulesThrow() throws Exception {
        when(histories.findActiveByDemoIds(List.of(7, 8))).thenReturn(Map.of(7, List.of(), 8, List.of()));
        when(rules.getMessages(any())).thenThrow(new Exception("rule failed")).thenAnswer(call -> call.getArgument(0));

        assertThat(manager.getWarningsForPatients(List.of(patient(7), patient(8))))
                .containsEntry(7, Optional.empty()).containsEntry(8, Optional.of(""));
        verify(rules, times(2)).getMessages(any());
    }

    @Test
    void shouldNotEvaluateUsingAssumedExactDates_whenTheDateReadIsUnavailable() {
        Prevention row = record(12, 7, "Inf", "2024-01-01");
        when(histories.findActiveByDemoIds(List.of(7))).thenReturn(Map.of(7, List.of(row)));
        when(dates.findFormatsByTableFieldAndIds(PartialDate.PREVENTION, PartialDate.PREVENTION_PREVENTIONDATE,
                List.of(12))).thenReturn(null);

        assertThat(manager.getWarningsForPatients(List.of(patient(7)))).containsEntry(7, Optional.empty());
        verifyNoInteractions(rules);
    }

    private static Demographic patient(int id) {
        Demographic patient = new Demographic();
        patient.setDemographicNo(id);
        return patient;
    }

    private static Prevention record(int id, int patient, String type, String date) {
        Prevention record = mock(Prevention.class);
        when(record.getId()).thenReturn(id);
        when(record.getDemographicId()).thenReturn(patient);
        when(record.getPreventionType()).thenReturn(type);
        when(record.getPreventionDate()).thenReturn(Date.valueOf(date));
        return record;
    }
}
