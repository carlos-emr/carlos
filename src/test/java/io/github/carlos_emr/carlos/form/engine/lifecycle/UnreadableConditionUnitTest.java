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
import static org.assertj.core.api.Assertions.tuple;

import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Issue;
import io.github.carlos_emr.carlos.form.engine.lifecycle.OpenedForm.Notice;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A stored answer that its question cannot express decides whether another question belongs to the form. Nobody can tell, so
 * nothing is hidden and nothing is copied, and the clinician reads why. What the edits do is in answer-cases.json.
 */
@Tag("unit")
class UnreadableConditionUnitTest {
    private static final String FORM = "fake-condition";
    private static final Answer SEVEN = new Answer(Answer.State.UNREPRESENTED, "7");
    private static final String SHOWN = "It is not known whether %s has to be answered, because a stored answer that decides it cannot be read. Please check it yourself.";
    private final FakeClinic site = new FakeClinic();

    /** @param rule members of the behaviour, {@code second} a condition of the second page */
    private OpenedForm opened(String rule, String second, Answer smoker) throws FormRefusal {
        var plan = site.install("""
                {"id": "fake-condition", "layoutPages": [{"id": "first"}, {"id": "second"%s}], "pages": [
                   {"items": [{"id": "smoker", "type": "boolean", "text": "FAKE smoker"}, {"id": "packs", "type": "decimal", "text": "FAKE packs"},
                     {"id": "home", "type": "string", "text": "FAKE home"}, {"id": "mail", "type": "string", "text": "FAKE mail"}]},
                   {"items": [{"id": "advice", "type": "string", "text": "FAKE advice"}]}],
                 "behaviour": {%s}}
                """.formatted(second, rule));
        var stored = new LinkedHashMap<>(values("packs", "20", "home", "FAKE street", "mail", "FAKE box", "advice", "FAKE given"));
        stored.put("smoker", smoker);
        return site.open(FORM, Integer.toString(site.existing(plan, stored, Map.of()).id()));
    }

    @Test
    void shouldShowTheQuestion_withTheReason() throws FormRefusal {
        String rule = "\"dependencies\": [{\"items\": [\"packs\"], \"when\": {\"item\": \"smoker\"}, \"effect\": \"show\", \"otherwise\": \"clear\"}]";

        assertThat(opened(rule, "", SEVEN).notices()).containsExactly(new Notice("warning", SHOWN.formatted("FAKE packs")));
        assertThat(opened(rule, "", Answer.YES).notices()).isEmpty();
        assertThat(opened(rule, "", Answer.NO).notices()).extracting(Notice::text).containsExactly("This record has answers to questions that the form does not show now: FAKE packs.");
    }

    @Test
    void shouldShowThePage_withTheReason() throws FormRefusal {
        String when = ", \"when\": {\"item\": \"smoker\"}";

        assertThat(opened("", when, SEVEN).notices()).containsExactly(new Notice("warning", SHOWN.formatted("FAKE advice")));
        assertThat(opened("", when, Answer.NO).notices()).extracting(Notice::text).containsExactly("This record has answers to questions that the form does not show now: FAKE advice.");
    }

    /** The page is closed by an answer that can be read, so nothing on it is in question. */
    @Test
    void shouldSayNothing_aboutAQuestionOfAClosedPage() throws FormRefusal {
        String rule = "\"dependencies\": [{\"items\": [\"advice\"], \"when\": {\"item\": \"smoker\"}, \"effect\": \"show\"}]";

        assertThat(opened(rule, ", \"when\": {\"gt\": [{\"item\": \"packs\"}, 30]}", SEVEN).notices()).extracting(Notice::text)
                .containsExactly("This record has answers to questions that the form does not show now: FAKE advice.");
    }

    @Test
    void shouldAskForTheAnswer_withoutDemandingIt() throws FormRefusal {
        String rule = "\"dependencies\": [{\"items\": [\"packs\"], \"when\": {\"item\": \"smoker\"}, \"effect\": \"require\"}]";
        var edit = edit(opened(rule, "", SEVEN).token()).set("packs", null);

        assertThat(site.refused(edit).issues()).extracting(Issue::check, Issue::confirmable, Issue::message)
                .containsExactly(tuple("required:packs", true, SHOWN.formatted("FAKE packs")));
        assertThat(site.save(edit.accept("required:packs")).record().answers().values()).containsEntry("smoker", SEVEN).doesNotContainValue(Answer.of("20"));
    }

    @Test
    void shouldCopyNothing_withTheReason() throws FormRefusal {
        String rule = "\"copies\": [{\"from\": \"home\", \"to\": \"mail\", \"when\": {\"item\": \"smoker\"}}, "
                + "{\"from\": \"advice\", \"to\": \"mail\", \"when\": {\"gt\": [{\"item\": \"packs\"}, 5]}}]";
        OpenedForm opened = opened(rule, "", SEVEN);

        assertThat(opened.notices()).extracting(Notice::text).singleElement().asString()
                .startsWith("FAKE mail was not calculated, because a stored answer that it needs cannot be read.").doesNotContain("7", "box");
        assertThat(site.save(edit(opened.token()).set("home", "FAKE road").set("advice", "FAKE other")).record().answers().values()).containsEntry("mail", Answer.of("FAKE box"));
    }

    /** The text of the answer can be read, so a rule about the text is certain. */
    @Test
    void shouldFollowTheRule_whenItReadsTheText() throws FormRefusal {
        String rule = "\"dependencies\": [{\"items\": [\"packs\"], \"when\": {\"eq\": [{\"written\": \"smoker\"}, \"8\"]}, \"effect\": \"show\"}]";

        assertThat(opened(rule, "", SEVEN).notices()).extracting(Notice::text).containsExactly("This record has answers to questions that the form does not show now: FAKE packs.");
    }
}
