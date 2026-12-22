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
package io.github.carlos_emr.carlos.form.engine.operation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.WorkFlowDao;
import io.github.carlos_emr.carlos.commn.model.WorkFlow;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

@Tag("unit")
@DisplayName("Episode operations")
class EpisodeOperationsTest {
    private static final String PATIENT = Integer.toString(OperationFixture.PATIENT);

    private final OperationFixture fixture = new OperationFixture();
    private final WorkFlowDao episodes = mock(WorkFlowDao.class);
    private final FormOperation current = new EpisodeCurrentOperation(fixture.security, episodes);
    private final FormOperation list = new EpisodeListOperation(fixture.security, episodes);
    private final FormOperation advance = new EpisodeAdvanceOperation(fixture.security, episodes);

    private WorkFlow episode(int id, String type, String patient, String state) {
        var episode = new WorkFlow();
        ReflectionTestUtils.setField(episode, "id", id);
        episode.setWorkflowType(type);
        episode.setDemographicNo(patient);
        episode.setCurrentState(state);
        episode.setProviderNo("202");
        episode.setCompletionDate(Row.stored(LocalDate.of(2026, 9, 1)));
        episode.setCreateDateTime(Row.stored(LocalDate.of(2026, 1, 1)));
        when(episodes.find(Integer.valueOf(id))).thenReturn(episode);
        when(episodes.findFreshForUpdate(id)).thenReturn(episode);
        return episode;
    }

    @Test
    void shouldReadOpenEpisode_ofItsType() throws Exception {
        var open = episode(3, "RH", PATIENT, "2");
        when(episodes.findActiveByWorkflowTypeAndDemographicNo("RH", PATIENT)).thenReturn(List.of(open));

        assertThat(current.execute(fixture.reading(), Map.of("type", "RH")).rows()).containsExactly(Map.of("id", "3", "state", "2", "closed", false,
                "providerNumber", "202", "startDate", LocalDate.of(2026, 1, 1), "dueDate", LocalDate.of(2026, 9, 1)));
        assertThat(current.execute(fixture.reading(), Map.of("type", "FAKE-rehab")).rows()).isEmpty();
    }

    @Test
    void shouldReadEndedEpisode_onlyByIdentifier() throws Exception {
        episode(4, "RH", PATIENT, "C");
        episode(5, "RH", "1", "1");
        assertThat(current.execute(fixture.reading(), Map.of("type", "RH", "id", "4")).rows()).extracting(row -> row.get("closed")).containsExactly(true);
        for (var id : List.of("5", "6", "x")) {
            assertThatThrownBy(() -> current.execute(fixture.reading(), Map.of("type", "RH", "id", id))).isInstanceOf(OperationFailure.class);
        }
        assertThatThrownBy(() -> current.execute(fixture.reading(), Map.of("type", "FAKE-rehab", "id", "4"))).isInstanceOf(OperationFailure.class);
    }

    @Test
    void shouldNotSayOpen_whenNoStateIsStored() throws Exception {
        episode(4, "FAKE-rehab", PATIENT, " ");
        assertThat(current.execute(fixture.reading(), Map.of("type", "FAKE-rehab", "id", "4")).rows().getFirst()).containsKey("id").doesNotContainKeys("closed", "state");
    }

    @Test
    void shouldNotChoose_betweenTwoOpenEpisodes() {
        var both = List.of(episode(3, "RH", PATIENT, "2"), episode(4, "RH", PATIENT, "1"));
        when(episodes.findActiveByWorkflowTypeAndDemographicNo("RH", PATIENT)).thenReturn(both);
        assertThatThrownBy(() -> current.execute(fixture.reading(), Map.of("type", "RH"))).isInstanceOf(OperationFailure.class)
                .hasMessageContaining("More than one");
    }

    @ParameterizedTest
    @ValueSource(strings = {"RH", "FAKE-rehab"})
    void shouldListEveryOpenEpisode_fromTheOldest(String type) throws Exception {
        var undated = episode(1, type, PATIENT, "1");
        undated.setCreateDateTime(null);
        var latest = episode(2, type, PATIENT, "2");
        latest.setCreateDateTime(Row.stored(LocalDate.of(2026, 2, 1)));
        latest.setCompletionDate(java.sql.Date.valueOf("0001-01-01"));
        var all = List.of(undated, latest, episode(4, type, PATIENT, "3"), episode(3, type, PATIENT, "1"));
        when(episodes.findActiveByWorkflowTypeAndDemographicNo(type, PATIENT)).thenReturn(all);

        var result = list.execute(fixture.reading(), Map.of("type", type));

        assertThat(result.rows()).extracting(row -> row.get("id")).containsExactly("3", "4", "2", "1");
        assertThat(result.rows().getFirst()).isEqualTo(Map.of("id", "3", "state", "1", "providerNumber", "202", "startDate", LocalDate.of(2026, 1, 1), "dueDate", LocalDate.of(2026, 9, 1)));
        assertThat(result.rows().get(2)).isEqualTo(Map.of("id", "2", "state", "2", "providerNumber", "202", "startDate", LocalDate.of(2026, 2, 1)));
        assertThat(list.execute(fixture.reading(), Map.of("type", "OTHER"))).isEqualTo(OperationResult.ok(List.of()));
        fixture.deny("_form", "r");
        assertThat(list.execute(fixture.reading(), Map.of("type", type)).state()).isEqualTo(OperationResult.State.DENIED);
    }

    @Test
    void shouldOpenRehabilitation_whenThereIsNone() throws Exception {
        doAnswer(OperationFixture.stores(12)).when(episodes).persist(any());

        var result = fixture.write(advance, Map.of("type", "FAKE-rehab", "states", List.of("start", "C"), "state", "start", "dueDate", LocalDate.of(2026, 6, 1)));

        assertThat(result.rows()).containsExactly(Map.of("id", "12", "state", "start"));
        var opened = ArgumentCaptor.forClass(WorkFlow.class);
        verify(episodes).persist(opened.capture());
        assertThat(opened.getValue()).returns("FAKE-rehab", WorkFlow::getWorkflowType).returns(PATIENT, WorkFlow::getDemographicNo)
                .returns(OperationFixture.USER, WorkFlow::getProviderNo).returns("start", WorkFlow::getCurrentState)
                .returns(LocalDate.of(2026, 6, 1), found -> Row.day(found.getCompletionDate()));
        assertThat(opened.getValue().getCreateDateTime()).isNotNull();
    }

    @Test
    void shouldAdvancePregnancy_withoutTouchingItsDueDate() throws Exception {
        var open = episode(3, "RH", PATIENT, "2");
        var input = new HashMap<String, Object>(Map.of("type", "RH", "states", List.of("1", "2", "3", "C"), "state", "3", "id", "3", "dueDate", LocalDate.of(2026, 10, 1)));
        fixture.write(advance, input);
        assertThat(open.getCurrentState()).isEqualTo("3");
        assertThat(Row.day(open.getCompletionDate())).isEqualTo(LocalDate.of(2026, 9, 1));

        input.put("setsDueDate", true);
        fixture.write(advance, input);
        assertThat(Row.day(open.getCompletionDate())).isEqualTo(LocalDate.of(2026, 10, 1));

        input.put("dueDate", null);
        fixture.write(advance, input);
        assertThat(open.getCompletionDate()).isNull();

        input.remove("dueDate");
        input.put("state", "C");
        fixture.write(advance, input);
        assertThat(open.getCompletionDate()).isNull();
        assertThatThrownBy(() -> fixture.write(advance, input)).isInstanceOf(OperationFailure.class).hasMessageContaining("closed");
    }

    /** What the page read, what it sends, what somebody else stored meanwhile, and what the episode has afterwards. */
    @ParameterizedTest
    @CsvSource(nullValues = "none", value = {"RH, 2, 3, 2, 3, false", "RH, 2, 2, 2, 2, false", "RH, 2, 2, 4, 4, true", "RH, 2, 4, 4, 4, false", "RH, absent, 2, 4, 2, false", "RH, none, 2, none, 2, false",
            "FAKE-rehab, 2, 2, 4, 4, true"})
    void shouldNeverOverwriteNewerState_ofAnotherScreen(String type, String read, String sent, String found, String after, boolean told) throws Exception {
        var open = episode(3, type, PATIENT, found);
        var input = new HashMap<String, Object>(Map.of("type", type, "states", List.of("2", "3", "4"), "state", sent, "id", "3"));
        if (!"absent".equals(read)) input.put("readState", read);
        var result = fixture.write(advance, input);
        assertThat(open.getCurrentState()).isEqualTo(after);
        assertThat(result.rows()).containsExactly(Map.of("id", "3", "state", after));
        assertThat(result.remark()).isEqualTo(told ? new OperationResult.Remark("episodeStateKept", List.of()) : null);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "none", value = {"2", "none"})
    void shouldRefuseSave_whenBothChangedTheState(String read) {
        var open = episode(3, "RH", PATIENT, "4");
        var input = new HashMap<String, Object>(Map.of("type", "RH", "states", List.of("2", "3", "4"), "state", "3", "id", "3"));
        input.put("readState", read);
        assertThatThrownBy(() -> fixture.write(advance, input)).isInstanceOf(OperationFailure.class).hasMessageContaining("Reload");
        assertThat(open.getCurrentState()).isEqualTo("4");
        verify(episodes, never()).merge(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0202-05-01", "1899-12-31", "+10000-01-01"})
    void shouldAdvanceEpisode_whateverYearItDoesNotStore(String due) throws Exception {
        var open = episode(3, "RH", PATIENT, "2");
        var input = new HashMap<String, Object>(Map.of("type", "RH", "states", List.of("2", "3"), "state", "3", "id", "3", "dueDate", LocalDate.parse(due), "setsDueDate", false));
        assertThat(fixture.write(advance, input)).isEqualTo(OperationResult.ok(List.of(Map.of("id", "3", "state", "3"))));
        assertThat(open.getCurrentState()).isEqualTo("3");
        assertThat(Row.day(open.getCompletionDate())).isEqualTo(LocalDate.of(2026, 9, 1));

        // Also when the clinician has just entered it. Then the clinician is told.
        input.put("setsDueDate", true);
        assertThat(fixture.write(advance, input).remark()).isEqualTo(new OperationResult.Remark("dueDateUnusable", List.of(due)));
        assertThat(Row.day(open.getCompletionDate())).isEqualTo(LocalDate.of(2026, 9, 1));
    }

    @Test
    void shouldStoreNoDueDate_whenItsYearCannotBeMeant() throws Exception {
        doAnswer(OperationFixture.stores(12)).when(episodes).persist(any());
        var input = new HashMap<String, Object>(Map.of("type", "FAKE-rehab", "states", List.of("start"), "state", "start", "dueDate", LocalDate.of(202, 5, 1)));
        assertThat(fixture.write(advance, input).remark()).isEqualTo(new OperationResult.Remark("dueDateUnusable", List.of("0202-05-01")));
        var opened = ArgumentCaptor.forClass(WorkFlow.class);
        verify(episodes).persist(opened.capture());
        assertThat(opened.getValue().getCompletionDate()).isNull();

        var open = episode(3, "FAKE-rehab", PATIENT, "start");
        input.putAll(Map.of("id", "3", "setsDueDate", true));
        for (var day : List.of(LocalDate.of(1900, 1, 1), LocalDate.of(9999, 12, 31))) {
            input.put("dueDate", day);
            assertThat(fixture.write(advance, input).remark()).isNull();
            assertThat(Row.day(open.getCompletionDate())).isEqualTo(day);
        }
    }

    /** The database driver reads a zero date as the first day of the year 1. */
    @Test
    void shouldReadAndKeepZeroDate_asNoDate() throws Exception {
        var open = episode(3, "RH", PATIENT, "2");
        open.setCompletionDate(java.sql.Date.valueOf("0001-01-01"));
        open.setCreateDateTime(java.sql.Timestamp.valueOf("0001-01-01 00:00:00"));
        assertThat(current.execute(fixture.reading(), Map.of("type", "RH", "id", "3")).rows())
                .containsExactly(Map.of("id", "3", "state", "2", "closed", false, "providerNumber", "202"));

        fixture.write(advance, Map.of("type", "RH", "states", List.of("3"), "state", "3", "id", "3", "dueDate", LocalDate.of(2026, 10, 1)));
        assertThat(open.getCompletionDate()).isNull();

        open.setCompletionDate(java.sql.Date.valueOf("0202-05-01"));
        assertThat(current.execute(fixture.reading(), Map.of("type", "RH", "id", "3")).rows().getFirst()).doesNotContainKey("dueDate");
        fixture.write(advance, Map.of("type", "RH", "states", List.of("3"), "state", "3", "id", "3"));
        assertThat(open.getCompletionDate()).isEqualTo(java.sql.Date.valueOf("0202-05-01"));
    }

    @Test
    void shouldRefuseAdvance_whenStateOrEpisodeIsNotAllowed() {
        var open = episode(3, "RH", PATIENT, "2");
        when(episodes.findActiveByWorkflowTypeAndDemographicNo("RH", PATIENT)).thenReturn(List.of(open));
        var states = List.of("1", "2");
        assertThatThrownBy(() -> fixture.write(advance, Map.of("type", "RH", "states", states, "state", "9", "id", "3"))).isInstanceOf(OperationFailure.class);
        assertThatThrownBy(() -> fixture.write(advance, Map.of("type", "RH", "states", states, "state", "1"))).hasMessageContaining("Reload");
        assertThatThrownBy(() -> fixture.write(advance, Map.of("type", "FAKE-rehab", "states", states, "state", "1", "id", "3"))).isInstanceOf(OperationFailure.class);
        fixture.deny("_form", "w");
        assertThatThrownBy(() -> fixture.write(advance, Map.of("type", "RH", "states", states, "state", "1", "id", "3"))).isInstanceOf(SecurityException.class);
        verify(episodes, never()).merge(any());
        verify(episodes, never()).persist(any());
    }
}
