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

import io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.Edit;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Issue;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** A rule that reads the text of an answer follows every change of the text, also when it is no date before and after. */
@Tag("unit")
class WrittenAnswerUnitTest {
    private static final String FORM = "fake-due";
    private final FakeClinic site = new FakeClinic();
    private FormPlan plan;

    @BeforeEach
    void install() {
        plan = site.install("""
                {"id": "fake-due", "pages": [{"items": [{"id": "due", "type": "string", "text": "FAKE due"}, {"id": "note", "type": "string", "text": "FAKE note"},
                    {"id": "digits", "type": "decimal", "text": "FAKE digits"}, {"id": "left", "type": "decimal", "text": "FAKE days left"}]}],
                 "controls": {"due": {"date": {"order": "year-first", "accept": "text"}}},
                 "behaviour": {
                  "calculations": [
                    {"item": "digits", "value": {"length": {"written": "due"}}},
                    {"item": "left", "value": {"days": [{"date": [2026, 3, 1]}, {"item": "due"}]}}],
                  "checks": [{"id": "noDate", "valid": {"or": [{"missing": {"written": "due"}}, {"answered": {"item": "due"}}]}, "items": ["due"], "scope": "always",
                    "severity": "confirm", "on": ["save"], "message": "FAKE This is no date."}]}}
                """);
    }

    private Edit openSaved(Map<String, Answer> stored) throws FormRefusal {
        return edit(site.open(FORM, Integer.toString(site.existing(plan, stored, Map.of()).id())).token());
    }

    private Map<String, Answer> saved(Edit edit) throws FormRefusal {
        return site.save(edit).record().answers().values();
    }

    @Test
    void shouldFollowTheText_alsoWhereItIsNoDate() throws FormRefusal {
        Edit first = openSaved(values("due", "2020-00-1", "digits", "9")).set("due", "2020-00-15");
        assertThat(site.refused(first).issues()).extracting(Issue::check).containsExactly("noDate");
        assertThat(saved(first.accept("noDate"))).containsEntry("digits", Answer.of("10")).doesNotContainKey("left");

        assertThat(saved(edit(site.open(FORM, "2").token()).set("due", "2026-03-09"))).containsEntry("digits", Answer.of("10")).containsEntry("left", Answer.of("8"));
    }

    /** What the earlier program calculated from another text stays as long as nobody touches the text. */
    @Test
    void shouldKeepTheResult_whileTheTextStays() throws FormRefusal {
        assertThat(saved(openSaved(values("due", "2020-00-15", "digits", "3")).set("note", "FAKE").accept("noDate"))).containsEntry("digits", Answer.of("3"));
    }

    /** Only the rule that needs a date cannot use a stored answer that its question cannot express. The text can be read. */
    @Test
    void shouldReadTheText_ofAnAnswerThatTheQuestionCannotExpress() throws FormRefusal {
        Map<String, Answer> stored = Map.of("due", new Answer(Answer.State.UNREPRESENTED, "FAKE soon"), "digits", Answer.of("9"), "left", Answer.of("4"));
        assertThat(site.refused(openSaved(stored).set("note", "FAKE")).issues()).extracting(Issue::check).containsExactly("unchecked:noDate");

        assertThat(saved(openSaved(stored).set("due", null))).containsEntry("digits", Answer.NULL).containsEntry("left", Answer.NULL);
    }
}
