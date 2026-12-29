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
import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.one;
import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.port;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.Edit;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.FakeOperation;
import io.github.carlos_emr.carlos.form.engine.lifecycle.OpenedForm.Notice;
import io.github.carlos_emr.carlos.form.engine.operation.OperationFailure;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult.Remark;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult.State;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** An operation gives only the key of what it has to say. The clinician reads it in the language of the form, with the name that the package has for the entry. */
@Tag("unit")
class OperationWordsUnitTest {
    private static final String FORM = "fake-course";
    private static final String PACKAGE = """
            {"id": "fake-course", "messages": {"loan": "The FAKE loan of {thing}", "heading": "FAKE course"}, "french": {"loan": "Le prêt FAKE de {thing}", "heading": "FAKE cours"},
             "pages": [{"items": [{"id": "thing", "type": "string", "text": "FAKE thing"}, {"id": "state", "type": "string", "text": "FAKE state"}]}],
             "behaviour": {
               "operations": {"last": {"operation": "fake.last@1", "load": "open"}, "changeNow": {"operation": "fake.change@1", "load": "demand", "input": {"state": {"item": "state"}}}},
               "effects": [{"id": "loan", LABEL "operation": "fake.change@1", "on": ["save"], "edited": ["state"], "when": {"answered": {"item": "state"}}, "input": {"state": {"item": "state"}}}]}}
            """;
    private static final String LABEL = "\"label\": {\"text\": \"loan\", \"with\": {\"thing\": {\"item\": \"thing\"}}},";
    private final FakeClinic site = new FakeClinic();
    private FakeOperation change;
    private FakeOperation last;

    @BeforeEach
    void install() {
        change = site.writes("fake.change@1", Map.of("state", port(ValueType.TEXT, true)));
        last = site.reads("fake.last@1", (_, _) -> one("state", "FAKE lent"), Map.of()).gives(Map.of("state", ValueType.TEXT));
        site.install(PACKAGE.replace("LABEL", LABEL));
    }

    private Edit changed() throws FormRefusal {
        return edit(site.open(FORM, "new").token()).set("thing", "a cane").set("state", "FAKE returned");
    }

    private void refuse(String key, Object... arguments) {
        change.behaviour = (_, _) -> {
            throw new OperationFailure(key, arguments);
        };
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "true | en-CA | The FAKE loan of a cane was closed in the meantime. Reload the form.",
            "false | en-CA | This entry in the chart was closed in the meantime. Reload the form.",
            "true | fr-CA | Le prêt FAKE de a cane\u00a0: cette inscription a été fermée entre-temps. Rechargez le formulaire.",
            "false | fr-CA | Dossier du patient\u00a0: cette inscription a été fermée entre-temps. Rechargez le formulaire."})
    void shouldNameTheEntry_asThePackageDoes(boolean isNamed, String user, String expected) throws FormRefusal {
        site.install(PACKAGE.replace("LABEL", isNamed ? LABEL : ""));
        site.user.setLocale(Locale.forLanguageTag(user));
        refuse("entry.closed");

        FormRefusal refusal = site.refused(changed());

        assertThat(refusal.getMessage()).isEqualTo(expected);
        assertThat(refusal.issues()).singleElement().satisfies(issue -> assertThat(issue.message()).endsWith(' ' + expected));
        assertThat(site.chart()).isEmpty();
    }

    /** Only an entry has a name in the package. A sentence about something else keeps its own arguments. */
    @Test
    void shouldPlaceTheArguments_ofTheOperation() throws FormRefusal {
        refuse("measurementUnit", "FAKE weight", List.of(Remark.of("quoted", "in lbs"), Remark.of("noUnit")), Remark.of("quoted", "in kg"));
        assertThat(site.refused(changed()).getMessage()).startsWith("This clinic measures FAKE weight like this: \"in lbs\", without a measuring instruction. This form gives it like this: \"in kg\". It was not entered,");
        site.user.setLocale(Locale.CANADA_FRENCH);
        assertThat(site.refused(changed()).getMessage()).contains("«\u00a0in lbs\u00a0», sans directives de prise de mesures. Ce formulaire");
    }

    @Test
    void shouldNameTheEntry_whenTheOperationKeepsSomethingElse() throws FormRefusal {
        change.behaviour = (_, _) -> OperationResult.ok(List.of(), List.of(Remark.of("entry.stateKept"), Remark.of("dueDateUnusable", "0202-05-01")));
        assertThat(site.save(changed()).notices()).containsExactly(new Notice("warning", "The FAKE loan of a cane was changed by somebody else after the form was opened. That change was kept."
                + " The due date in the chart was not changed, because 0202-05-01 is not a usable date."));
    }

    /** A command and a query have no name for what they are about. */
    @Test
    void shouldSayANeutralWord_whereThePackageHasNoName() throws FormRefusal {
        refuse("entry.closed");
        String token = site.open(FORM, "new").token();
        var refusal = catchThrowableOfType(FormRefusal.class, () -> site.lifecycle.invoke(site.user, site.session, token, "changeNow", Map.of("state", "FAKE"), UUID.randomUUID().toString()));
        assertThat(refusal).hasMessage("This entry in the chart was closed in the meantime. Reload the form.");

        last.behaviour = (_, _) -> {
            throw new OperationFailure("entry.several");
        };
        assertThat(site.open(FORM, "new").results().get("last")).isEqualTo(new OperationResult(State.FAILED, List.of(),
                "This entry in the chart is open more than once. Close the ones that have ended, then reload the form."));
    }

    @Test
    void shouldTellWhatTheRowsDoNotSay_inTheLanguageOfTheForm() throws FormRefusal {
        last.behaviour = (_, _) -> OperationResult.ok(List.of(), List.of(Remark.of("withheld"), Remark.of("measurementOtherMore", 2)));
        assertThat(site.open(FORM, "new").results().get("last").message()).isEqualTo("Some entries of the chart are not shown, because you are not allowed to read them. More remarks of this kind: 2.");
        site.user.setLocale(Locale.CANADA_FRENCH);
        assertThat(site.open(FORM, "new").results().get("last").message()).startsWith("Certaines inscriptions au dossier ne sont pas affichées").endsWith("Nombre d'autres remarques de ce genre\u00a0: 2.");
    }

    /** The package shows the remark beside the value, so it is a text of the form. The stored text of an unknown status is none of ours. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "en-CA | This result is not offered, because the laboratory later marked it as \"wrong\". Also in the chart, but not offered: 4.1 from 2026-02-03 (the laboratory has corrected it to \"3.1\").",
            "fr-CA | Ce résultat n'est pas proposé, car le laboratoire l'a ensuite marqué comme «\u00a0erroné\u00a0». Aussi dans le dossier du patient, mais non proposé\u00a0: 4.1 du 2026-02-03 (le laboratoire l'a corrigé en «\u00a03.1\u00a0»)."})
    void shouldWordARow_inTheLanguageOfTheForm(String user, String expected) throws FormRefusal {
        site.user.setLocale(Locale.forLanguageTag(user));
        var other = Remark.of("result.leftOut", Remark.of("readingDay", "4.1", LocalDate.of(2026, 2, 3)), Remark.of("result.correctedTo", Remark.of("quoted", "3.1")));
        var remark = Remark.of("result.both", Remark.of("result.notOffered", Remark.of("result.laterMarked", Remark.of("quoted", Remark.of("status.wrong")))), Remark.of("result.others", List.of(other)));
        last.behaviour = (_, _) -> OperationResult.ok(List.of(Map.of("state", remark), Map.of("state", "FAKE status")));

        assertThat(site.open(FORM, "new").results().get("last").rows()).containsExactly(Map.of("state", expected), Map.of("state", "FAKE status"));
    }
}
