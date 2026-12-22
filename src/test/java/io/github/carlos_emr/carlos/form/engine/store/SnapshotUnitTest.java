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
package io.github.carlos_emr.carlos.form.engine.store;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.form.engine.compiler.SamplePackage;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.store.Answer.State;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord.Undisplayed;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class SnapshotUnitTest {
    private static final String HOSTILE = "\uD83D\uDE00 \"q\" \\ \u0000\u2028\r\n </script> ";
    private final FormPlan plan = SamplePackage.plan("visit-check");

    private static Answers.Row row(String key, String name) {
        return new Answers.Row(key, Map.of("medicineName", Answer.of(name)));
    }

    @Test
    void shouldGiveSameBytes_forSameAnswers() throws Exception {
        var one = new LinkedHashMap<String, Answer>();
        one.put("comments", Answer.of("c"));
        one.put("comfortScore", Answer.NULL);
        var other = new LinkedHashMap<String, Answer>();
        other.put("comfortScore", Answer.NULL);
        other.put("comments", Answer.of("c"));

        String json = Snapshot.EMPTY.edited(plan, new Answers(one, Map.of())).json(plan);

        assertThat(Snapshot.EMPTY.edited(plan, new Answers(other, Map.of())).json(plan)).isEqualTo(json);
        assertThat(new ObjectMapper().readTree(json)).isEqualTo(new ObjectMapper().readTree(("{'format':1,'form':'visit-check','manifest':'" + plan.manifest()
                + "','answers':{'comfortScore':null,'comments':'c'},'groups':{},'retained':[]}").replace('\'', '"')));
    }

    @Test
    void shouldKeepEveryState_throughJson() {
        var values = Map.of("comments", Answer.of(HOSTILE), "comfortScore", Answer.NULL, "patientName", Answer.BLANK, "visitDate", new Answer(State.UNREPRESENTED, "0000-00-00"),
                "changeNote", new Answer(State.UNREPRESENTED, ""));
        var snapshot = new Snapshot(values, Map.of("medicines", List.of(row("r4", "a"), row("r2", HOSTILE))), Map.of("medicines", 5), List.of(new Undisplayed("c", null, "x"), new Undisplayed("d", "D", " ")));

        assertThat(Snapshot.parse(snapshot.json(plan))).isEqualTo(snapshot);
    }

    @Test
    void shouldNumberNewRows_withoutReusingKeys() {
        var first = Snapshot.EMPTY.edited(plan, new Answers(Map.of(), Map.of("medicines", List.of(row("new-9", "a"), row("new-1", "b")))));
        var second = first.edited(plan, new Answers(Map.of(), Map.of("medicines", List.of())));
        var third = second.edited(plan, new Answers(Map.of(), Map.of("medicines", List.of(row("new-1", "c")))));

        assertThat(first.rows().get("medicines")).extracting(Answers.Row::key).containsExactly("r1", "r2");
        assertThat(second.rows().get("medicines")).isEmpty();
        assertThat(third.rows().get("medicines")).extracting(Answers.Row::key).containsExactly("r3");
        assertThatThrownBy(() -> first.edited(plan, new Answers(Map.of(), Map.of("medicines", List.of(row("r1", "a"), row("r1", "a")))))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldCarryRowsOfUnknownGroup_whenEdited() {
        var known = SamplePackage.plan("shape-map");
        var start = new Snapshot(Map.of("remark", Answer.of("r"), "earlier", Answer.of("e")), Map.of("lines", List.of(row("r1", "a"))), Map.of("lines", 2), List.of(new Undisplayed("c", null, "x")));

        assertThat(start.view(known).undisplayed()).containsExactlyInAnyOrder(new Undisplayed("earlier", null, "e"), new Undisplayed("lines[r1].medicineName", null, "a"), new Undisplayed("c", null, "x"));
        var edited = start.edited(known, new Answers(Map.of("remark", Answer.of("new")), Map.of()));

        assertThat(edited).isEqualTo(new Snapshot(Map.of("remark", Answer.of("new"), "earlier", Answer.of("e")), start.rows(), start.nextKeys(), start.retained()));
    }

    @Test
    void shouldKeepDraft_throughJson() {
        var patch = new AnswerPatch(Map.of("comments", Answer.of(HOSTILE), "comfortScore", Answer.NULL), Map.of("medicines", List.of(row("new-1", null), row("r1", "a")), "empty", List.of()));

        assertThat(AnswerJson.readPatch(AnswerJson.write(patch).toString())).isEqualTo(patch);
        assertThatThrownBy(() -> AnswerJson.readPatch("{\"answers\":{\"a\":\"FAKE secret")).isInstanceOf(StoreRefusal.class).hasMessageNotContaining("secret").hasNoCause();
    }
}
