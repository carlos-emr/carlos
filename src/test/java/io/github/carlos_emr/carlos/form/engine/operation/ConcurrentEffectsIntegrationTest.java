/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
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
package io.github.carlos_emr.carlos.form.engine.operation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.ValidationsDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.WorkFlowDaoImpl;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.SecObjectName;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.commn.model.WorkFlow;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.MeasurementManager;
import io.github.carlos_emr.carlos.managers.PreventionManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

/** Effects of one save that concern the same entry of the chart, and the same effect of two saves at the same moment. */
@Tag("integration")
@DisplayName("Effects that meet in the database")
class ConcurrentEffectsIntegrationTest {
    private static final String TYPE = "FAKEHR";
    private static final String INSTRUCTION = "FAKE beats in a minute";

    private enum Database {
        MEMORY, MARIADB;

        private MappedChart open(String name, Class<?>... mapped) throws Exception {
            return this == MEMORY ? MappedChart.inMemory(name, mapped) : new MappedChart(mapped);
        }
    }

    private final OperationFixture fixture = new OperationFixture();
    private final MeasurementManager measurements = mock(MeasurementManager.class);
    private final MeasurementDao readings = mock(MeasurementDao.class);
    private final ChartDetailLoader details = mock(ChartDetailLoader.class);
    private final String name = UUID.randomUUID().toString();

    private static List<Database> databases() {
        return System.getProperty(ChartLoadersIntegrationTest.PROPERTY, "").startsWith("jdbc:mariadb:") ? List.of(Database.values()) : List.of(Database.MEMORY);
    }

    @ParameterizedTest
    @MethodSource("databases")
    void shouldKeepTheChangedEpisode_whenTheNextEffectAddsAnEntryToIt(Database database) throws Exception {
        try (var chart = database.open(name, WorkFlow.class); var audit = mockStatic(LogAction.class)) {
            var episode = new WorkFlow();
            episode.setWorkflowType("FAKE-rehab");
            episode.setProviderNo(OperationFixture.USER);
            episode.setDemographicNo(Integer.toString(OperationFixture.PATIENT));
            episode.setCurrentState("1");
            episode.setCreateDateTime(new Date());
            chart.entities.persist(episode);
            var id = episode.getId().toString();
            var episodes = chart.connect(new WorkFlowDaoImpl());
            var preventions = mock(PreventionManager.class);
            doAnswer(OperationFixture.stores(77)).when(preventions).addPreventionWithExts(any(), any());
            var advance = new EpisodeAdvanceOperation(fixture.security, episodes);
            var append = new PreventionAppendOperation(fixture.security, preventions, mock(PreventionCatalogue.class), mock(ProviderDao.class), episodes, mock(PartialDateDao.class),
                    mock(io.github.carlos_emr.carlos.provider.model.PreventionManager.class), mock(io.github.carlos_emr.carlos.commn.dao.DemographicDao.class));

            OperationFixture.inTransaction(() -> {
                advance.execute(fixture.saved(), Map.of("type", "FAKE-rehab", "states", List.of("1", "2"), "state", "2", "readState", "1", "id", id,
                        "dueDate", LocalDate.of(2026, 9, 1), "setsDueDate", true));
                return append.execute(fixture.saved(), Map.of("type", "FAKE-vaccine", "unlisted", true, "status", "given", "provider", "-1", "extension.providerName", "FAKE Nurse",
                        "date", OperationFixture.TODAY, "episodeType", "FAKE-rehab", "withExtension", "episodeId", "extension.episodeId", id));
            });
            chart.entities.flush();
            chart.entities.clear();

            var stored = chart.entities.find(WorkFlow.class, episode.getId());
            assertThat(stored.getCurrentState()).isEqualTo("2");
            assertThat(Row.day(stored.getCompletionDate())).isEqualTo(LocalDate.of(2026, 9, 1));
        }
    }

    private MappedChart clinic(Database database) throws Exception {
        var chart = database.open(name, MeasurementType.class, Validations.class, SecObjectName.class);
        if (chart.entities.find(SecObjectName.class, "_measurement") == null) {
            var right = new SecObjectName();
            right.setId("_measurement");
            chart.entities.persist(right);
            chart.commit();
        }
        when(measurements.addMeasurement(any(), any())).thenReturn(new Measurement(99));
        return chart;
    }

    private OperationResult save(MappedChart chart) throws Exception {
        var types = chart.connect(new MeasurementTypeDaoImpl(null));
        var append = new MeasurementAppendOperation(fixture.security, measurements, readings, types, new MeasurementRules(types, chart.connect(new ValidationsDaoImpl()), () -> { }), details, mock(DemographicDao.class));
        return fixture.write(append, Map.of("type", TYPE, "instruction", INSTRUCTION, "value", "80", "date", OperationFixture.TODAY, "definitions",
                List.of(Map.of("type", TYPE, "instruction", INSTRUCTION, "name", "FAKE pulse", "rule", "FAKE rule", "least", new BigDecimal("40.25"), "most", new BigDecimal("180.5")))));
    }

    private static List<MeasurementType> stored(MappedChart chart) {
        chart.entities.clear();
        return chart.connect(new MeasurementTypeDaoImpl(null)).findByType(TYPE);
    }

    @ParameterizedTest
    @MethodSource("databases")
    void shouldAddTheMeasurementOnce_whenTwoSavesNeedItAtTheSameMoment(Database database) throws Exception {
        try (var first = clinic(database); var second = clinic(database); var other = Executors.newSingleThreadExecutor()) {
            try {
                assertThat(save(first).rows()).hasSize(1);
                var waiting = other.submit(() -> save(second));
                assertThatThrownBy(() -> waiting.get(300, TimeUnit.MILLISECONDS)).as("the other save looks again when this one has ended").isInstanceOf(TimeoutException.class);
                first.commit();

                assertThat(waiting.get(10, TimeUnit.SECONDS).rows()).hasSize(1);
                second.commit();
                assertThat(stored(first)).hasSize(1);
            } finally {
                first.undo();
                for (var type : stored(first)) {
                    first.entities.remove(first.entities.find(Validations.class, Integer.valueOf(type.getValidation())));
                    first.entities.remove(type);
                }
                first.commit();
            }
        }
    }

    /** What the two rows of one measurement say about its values. */
    private enum Pair { EQUAL, OTHER_NAME, OTHER_LIMIT, OTHER_LENGTH, WITHOUT_RULE }

    private static MeasurementType type(MappedChart chart, Pair pair, boolean second) {
        var rule = new Validations();
        rule.setName(second && pair == Pair.OTHER_NAME ? "FAKE other words" : "FAKE rule");
        rule.setMinValue(40.25);
        rule.setMaxValue(second && pair == Pair.OTHER_LIMIT ? 200 : 180.5);
        rule.setMaxLength(second && pair == Pair.OTHER_LENGTH ? 3 : 0);
        rule.setNumeric(true);
        chart.entities.persist(rule);
        var type = new MeasurementType();
        type.setType(TYPE);
        type.setTypeDisplayName("FAKE pulse");
        type.setTypeDescription("FAKE pulse");
        type.setMeasuringInstruction(INSTRUCTION);
        type.setValidation(rule.getId().toString());
        chart.entities.persist(type);
        if (second && pair == Pair.WITHOUT_RULE) {
            // Only a row that was not written by the entity can be without a rule.
            chart.entities.flush();
            chart.entities.createQuery("UPDATE MeasurementType t SET t.validation = '' WHERE t.id = :id").setParameter("id", type.getId()).executeUpdate();
            chart.entities.clear();
        }
        return type;
    }

    @ParameterizedTest
    @EnumSource
    void shouldAcceptTwoRowsOfOneMeasurement_onlyWhenTheyAskForTheSame(Pair pair) throws Exception {
        for (var database : databases()) {
            try (var chart = clinic(database)) {
                var both = new ArrayList<>(List.of(type(chart, pair, false), type(chart, pair, true)));
                if (pair == Pair.EQUAL || pair == Pair.OTHER_NAME) {
                    assertThat(save(chart).rows()).hasSize(1);
                } else {
                    assertThatThrownBy(() -> save(chart)).isInstanceOf(OperationFailure.class).hasMessage("measurementTwice");
                }
                assertThat(stored(chart)).hasSameSizeAs(both);
            }
        }
    }
}
