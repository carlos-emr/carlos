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

import static io.github.carlos_emr.carlos.form.engine.operation.OperationFixture.assertRefused;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mockStatic;

import io.github.carlos_emr.carlos.commn.dao.WorkFlowDaoImpl;
import io.github.carlos_emr.carlos.commn.model.WorkFlow;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.MockedStatic;
import org.springframework.dao.DataAccessException;

/** Zero dates of old workflow rows, and changes by another screen while a form is saved. */
@Tag("integration")
@DisplayName("Episodes on MariaDB")
@EnabledIfSystemProperty(named = ChartLoadersIntegrationTest.PROPERTY, matches = "jdbc:mariadb:.+")
class EpisodeDatesIntegrationTest {
    private static final String EPISODE = "987654401";

    private final OperationFixture fixture = new OperationFixture();
    private MappedChart chart;
    private WorkFlowDaoImpl episodes;
    private MockedStatic<LogAction> audit;

    @BeforeEach
    void open() throws Exception {
        audit = mockStatic(LogAction.class);
        chart = new MappedChart(WorkFlow.class);
        episodes = chart.connect(new WorkFlowDaoImpl());
    }

    @AfterEach
    void rollBack() throws Exception {
        try {
            if (chart != null) chart.close();
        } finally {
            if (audit != null) audit.close();
        }
    }

    private void episode(String due) {
        chart.sql.update("INSERT INTO workflow (ID, workflow_type, provider_no, demographic_no, completion_date, current_state, create_date_time) "
                + "VALUES (?, 'FAKE-rehab', '101', ?, ?, '1', '2026-01-02 08:00:00')", EPISODE, OperationFixture.PATIENT, due);
    }

    private String storedDueDate() {
        return chart.sql.queryForObject("SELECT CAST(completion_date AS CHAR) FROM workflow WHERE ID = ?", String.class, EPISODE);
    }

    private void advance() throws Exception {
        fixture.write(new EpisodeAdvanceOperation(fixture.security, episodes), Map.of("type", "FAKE-rehab", "states", List.of("2"), "state", "2", "id", EPISODE));
        chart.entities.flush();
        assertThat(chart.sql.queryForObject("SELECT current_state FROM workflow WHERE ID = ?", String.class, EPISODE)).isEqualTo("2");
    }

    @Test
    void shouldNotTurnZeroDate_intoTheYearOne() throws Exception {
        episode("0000-00-00");
        assertThat(storedDueDate()).isEqualTo("0000-00-00");
        assertThat(Row.day(episodes.find(Integer.valueOf(EPISODE)).getCompletionDate())).isEqualTo(LocalDate.of(1, 1, 1));

        assertThat(new EpisodeCurrentOperation(fixture.security, episodes).execute(fixture.reading(), Map.of("type", "FAKE-rehab")).rows())
                .containsExactly(Map.of("id", EPISODE, "state", "1", "closed", false, "providerNumber", "101", "startDate", LocalDate.of(2026, 1, 2)));
        advance();
        assertThat(storedDueDate()).isNull();
        audit.verify(() -> LogAction.addLogStrict(eq(OperationFixture.USER), eq(LogConst.UPDATE), eq(LogConst.CON_WORKFLOW), eq(EPISODE),
                any(), eq(Integer.toString(OperationFixture.PATIENT)), isNull()));
    }

    @Test
    void shouldKeepOtherDates_asTheyAreStored() throws Exception {
        for (var due : List.of("0202-05-01", "2026-09-01")) {
            chart.sql.update("DELETE FROM workflow WHERE ID = ?", EPISODE);
            chart.entities.clear();
            episode(due);
            advance();
            assertThat(storedDueDate()).isEqualTo(due);
        }
    }

    /** The column can be empty, and nobody has closed such an episode. */
    @Test
    void shouldNotOpenASecondEpisode_besideOneWithoutAState() throws Exception {
        episode("2026-09-01");
        chart.sql.update("UPDATE workflow SET current_state = NULL WHERE ID = ?", EPISODE);
        assertThat(episodes.findActiveByWorkflowTypeAndDemographicNo("FAKE-rehab", Integer.toString(OperationFixture.PATIENT))).as("what older screens find").isEmpty();

        for (var operation : List.of(new EpisodeCurrentOperation(fixture.security, episodes), new EpisodeListOperation(fixture.security, episodes))) {
            assertThat(operation.execute(fixture.reading(), Map.of("type", "FAKE-rehab")).rows()).singleElement().satisfies(row -> assertThat(row).containsEntry("id", EPISODE).doesNotContainKeys("state", "closed"));
        }
        assertRefused(() -> fixture.write(new EpisodeAdvanceOperation(fixture.security, episodes), Map.of("type", "FAKE-rehab", "states", List.of("1"), "state", "1")), "entry.exists");
        advance();
        chart.sql.update("UPDATE workflow SET current_state = 'C' WHERE ID = ?", EPISODE);
        assertThat(episodes.findOpen("FAKE-rehab", Integer.toString(OperationFixture.PATIENT))).isEmpty();
    }

    @FunctionalInterface
    private interface Session {
        void use(MappedChart other) throws Exception;
    }

    /** The episode is committed, so that a second session can see it, and removed at the end. */
    private void withAnotherScreen(Session test) throws Exception {
        try (var other = new MappedChart(WorkFlow.class)) {
            episode("2026-09-01");
            chart.commit();
            try {
                assertThat(episodes.find(Integer.valueOf(EPISODE)).getCurrentState()).isEqualTo("1");
                test.use(other);
            } finally {
                chart.undo();
                chart.sql.update("DELETE FROM workflow WHERE ID = ?", EPISODE);
                chart.commit();
            }
        }
    }

    private static void change(MappedChart other, String state) {
        other.sql.update("UPDATE workflow SET current_state = ? WHERE ID = ?", state, EPISODE);
        other.commit();
    }

    private static String stored(MappedChart other) {
        return other.sql.queryForObject("SELECT current_state FROM workflow WHERE ID = ?", String.class, EPISODE);
    }

    /** What each kind of write does with its episode: bring it to a state, add something to it, or correct something in it. */
    private enum Change { ADVANCE, ADD, CORRECT }

    private void carryOut(Change change) throws Exception {
        switch (change) {
            case ADVANCE -> advance();
            case ADD -> EpisodeCurrentOperation.requireOpenOwner(episodes, fixture.reading(), "FAKE-rehab", EPISODE);
            case CORRECT -> EpisodeCurrentOperation.owner(episodes, fixture.reading(), "FAKE-rehab", EPISODE);
        }
    }

    /** What the form read before does not count: the other screen committed after it. */
    @Test
    void shouldRefuseChange_whenAnotherScreenClosedTheEpisodeMeanwhile() throws Exception {
        withAnotherScreen(other -> {
            change(other, "C");
            assertRefused(() -> carryOut(Change.ADVANCE), "entry.closed");
            assertRefused(() -> carryOut(Change.ADD), "ownerClosed");
            assertThatCode(() -> carryOut(Change.CORRECT)).doesNotThrowAnyException();
        });
    }

    @ParameterizedTest
    @EnumSource
    void shouldKeepEpisodeOpen_betweenCheckAndCommit(Change change) throws Exception {
        withAnotherScreen(other -> {
            carryOut(change);
            assertThatThrownBy(() -> change(other, "C")).isInstanceOf(DataAccessException.class);
            other.undo();

            chart.commit();
            change(other, "C");
            assertThat(stored(other)).isEqualTo("C");
        });
    }

    @Test
    void shouldKeepNewerState_whenTheFormDidNotChangeIt() throws Exception {
        withAnotherScreen(other -> {
            change(other, "4");
            var input = new HashMap<String, Object>(Map.of("type", "FAKE-rehab", "states", List.of("1", "2", "4"), "state", "1", "readState", "1", "id", EPISODE));
            var advance = new EpisodeAdvanceOperation(fixture.security, episodes);

            assertThat(fixture.write(advance, input).rows()).containsExactly(Map.of("id", EPISODE, "state", "4"));
            chart.commit();
            assertThat(stored(other)).isEqualTo("4");

            input.put("state", "2");
            assertRefused(() -> fixture.write(advance, input), "entry.changed");
        });
    }
}
