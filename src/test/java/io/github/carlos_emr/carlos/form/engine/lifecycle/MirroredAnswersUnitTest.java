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
package io.github.carlos_emr.carlos.form.engine.lifecycle;

import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.edit;
import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.values;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.form.engine.store.Answer;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The compiler accepts a rule that clears all answers of a mirror. This is the proof that every save then comes to an end. */
@Tag("unit")
class MirroredAnswersUnitTest {
    @Test
    void shouldClearBothPlaces_whenTheirConditionEnds() throws FormRefusal {
        var site = new FakeClinic();
        var plan = site.install("""
                {"id": "fake-mirror", "pages": [{"items": [
                   {"id": "pain", "type": "boolean", "text": "FAKE pain"}, {"id": "note", "type": "string", "text": "FAKE note"},
                   {"id": "left", "type": "boolean", "text": "FAKE left"}, {"id": "right", "type": "boolean", "text": "FAKE right"}]}],
                 "behaviour": {"choices": [{"members": ["left", "right"], "relation": "mirror"}],
                   "dependencies": [{"items": ["left", "right"], "when": {"item": "pain"}, "effect": "show", "otherwise": "clear"}]}}
                """);
        assertThat(site.save(edit(site.open("fake-mirror", "new").token()).set("pain", "true").set("right", "true")).record().answers().values())
                .containsEntry("left", Answer.YES).containsEntry("right", Answer.YES);
        var ref = site.existing(plan, values("pain", "true", "left", "true", "right", "true"), Map.of());
        var cleared = site.save(edit(site.open("fake-mirror", Integer.toString(ref.id())).token()).set("pain", "false")).record().answers().values();
        assertThat(cleared).containsEntry("pain", Answer.NO).allSatisfy((item, answer) -> assertThat(AnswerValues.isRecorded(answer)).isEqualTo(item.equals("pain")));
        // Answers that did not apply at the opening are history: they stay as they are.
        var history = site.existing(plan, values("pain", "false", "left", "true", "right", "true"), Map.of());
        assertThat(site.save(edit(site.open("fake-mirror", Integer.toString(history.id())).token()).set("note", "FAKE")).record().answers().values())
                .containsEntry("left", Answer.YES).containsEntry("right", Answer.YES).containsEntry("note", Answer.of("FAKE"));
    }
}
