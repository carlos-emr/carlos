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
package io.github.carlos_emr.carlos.form.engine.store;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.form.engine.compiler.SamplePackage;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.KeptGroup;
import io.github.carlos_emr.carlos.form.engine.store.Answer.State;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord.Undisplayed;
import java.nio.charset.StandardCharsets;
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
        var snapshot = new Snapshot(values, Map.of("medicines", List.of(row("r4", "a"), row("r2", HOSTILE))), Map.of("medicines", 5), 
                List.of(kept("c", "x", false, true, null), new KeptValue("d", "D", " ", false, false, true, KeptGroup.DETAILS, null, null),
                        new KeptValue("z", null, "0000-00-00", false, true, true, KeptGroup.ANSWERS, null, null), kept("e", null, false, false, null), kept("f", "", false, false, null),
                        kept("g", "00FF", true, true, null), kept("medicines[r4].note", "n", false, true, "r4")));

        assertThat(Snapshot.parse(snapshot.json(plan))).isEqualTo(snapshot);
        assertThat(snapshot.view(plan).undisplayed()).containsExactly(new Undisplayed("c", null, "x"), new Undisplayed("d", "D", " ", false, KeptGroup.DETAILS), new Undisplayed("z", null, "0000-00-00", true, KeptGroup.ANSWERS), new Undisplayed("g", null, "[2 bytes]"),
                new Undisplayed("medicines[r4].note", null, "n"));
    }

    @Test
    void shouldDropValueBesideAnswers_onlyWithItsRow() {
        var start = new Snapshot(Map.of(), Map.of("medicines", List.of(row("7", "a"), row("8", "b"))), Map.of(),
                List.of(kept("medicines[7].note", "x", false, true, "7"), kept("medicines[8].note", "y", false, true, "8"), kept("c", "z", false, false, null)));

        var turned = start.edited(plan, new Answers(Map.of(), Map.of("medicines", List.of(row("8", "b"), row("new-1", "c"), row("7", "a")))));
        var fewer = turned.edited(plan, new Answers(Map.of(), Map.of("medicines", List.of(row("8", "b"), row("r1", "c")))));

        assertThat(turned.retained()).isEqualTo(start.retained());
        assertThat(fewer.retained()).extracting(KeptValue::column).containsExactly("medicines[8].note", "c");
    }

    private static KeptValue kept(String column, String text, boolean binary, boolean disclosed, String row) {
        return new KeptValue(column, null, text, binary, false, disclosed, KeptGroup.ANSWERS, row == null ? null : "medicines", row);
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
        var start = new Snapshot(Map.of("remark", Answer.of("r"), "earlier", Answer.of("e")), Map.of("lines", List.of(row("r1", "a"))), Map.of("lines", 2), List.of(kept("c", "x", false, true, null)));

        assertThat(start.view(known).undisplayed()).containsExactlyInAnyOrder(new Undisplayed("earlier", null, "e"), new Undisplayed("lines[r1].medicineName", null, "a"), new Undisplayed("c", null, "x"));
        var edited = start.edited(known, new Answers(Map.of("remark", Answer.of("new")), Map.of()));

        assertThat(edited).isEqualTo(new Snapshot(Map.of("remark", Answer.of("new"), "earlier", Answer.of("e")), start.rows(), start.nextKeys(), start.retained()));
    }

    /** Such a text cannot be saved, and the clinician is told so. Until then a draft has to bring back what was entered, not a question mark. */
    @Test
    void shouldKeepHalfACharacter_inTheTextOfADraft() {
        var patch = new AnswerPatch(Map.of("a", Answer.of("\u0000 \ud83e FAKE"), "b", Answer.of("\ude7a\ud83e \ud83e\ude7a")), Map.of("medicines", List.of(row("new-1", "\ud83e"))));

        String stored = new String(AnswerJson.write(patch).toString().getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8);

        assertThat(AnswerJson.readPatch(stored)).isEqualTo(patch);
        assertThat(stored).contains("\ud83e\ude7a").doesNotContain("?");
        // MariaDB refuses the escape of a half as JSON, so it is the text of an escape.
        assertThat(stored).contains("\\\\ud83e").doesNotContainPattern("(?<!\\\\)\\\\u[dD]");
    }

    @Test
    void shouldKeepDraft_throughJson() {
        var patch = new AnswerPatch(Map.of("comments", Answer.of(HOSTILE), "comfortScore", Answer.NULL), Map.of("medicines", List.of(row("new-1", null), row("r1", "a")), "empty", List.of()));

        assertThat(AnswerJson.readPatch(AnswerJson.write(patch).toString())).isEqualTo(patch);
        assertThatThrownBy(() -> AnswerJson.readPatch("{\"answers\":{\"a\":\"FAKE secret")).isInstanceOf(StoreRefusal.class).hasMessageNotContaining("secret").hasNoCause();
    }
}
