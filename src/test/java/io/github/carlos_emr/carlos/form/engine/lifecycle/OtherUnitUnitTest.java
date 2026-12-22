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
package io.github.carlos_emr.carlos.form.engine.lifecycle;

import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.edit;
import static io.github.carlos_emr.carlos.form.engine.operation.FiledReadings.reading;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.form.engine.operation.FiledReadings;
import io.github.carlos_emr.carlos.form.engine.operation.FormOperation;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Every way on the server by which a reading of the chart can reach an answer. The number may arrive only in the unit of the question. */
@Tag("unit")
@DisplayName("COR-194: a reading in another unit than the question")
class OtherUnitUnitTest {
    private static final String FORM = "fake-visit";
    private static final String POUNDS = "WT: This reading is in lbs. This box is in kg.";
    private final FakeClinic site = new FakeClinic();

    /** The height is in the unit of its question and shows that nothing else is held back. */
    private void install(String weight, String value, String behaviour) {
        site.forms.grants.add("_measurement:r");
        var chart = FiledReadings.of(site.forms.security, reading(1, "WT", value, weight, "2026-02-01"), reading(2, "HT", "171", "in cm", "2026-02-01"));
        real(chart.latest());
        real(chart.history());
        site.install("""
                {"id": "fake-visit", "pages": [{"items": [{"id": "weight", "type": "decimal", "text": "FAKE weight"}, {"id": "height", "type": "decimal", "text": "FAKE height"},
                    {"id": "sum", "type": "decimal", "text": "FAKE sum"}, {"id": "note", "type": "string", "text": "FAKE note"},
                    {"id": "visits", "type": "group", "text": "FAKE visits", "items": [{"id": "weighed", "type": "string", "text": "FAKE weight"}, {"id": "shown", "type": "string", "text": "FAKE reading"}]}]}],
                 "behaviour": {
                   "operations": {"last": {"operation": "measurement.latest@1", "load": "open", "input": {"types": ["WT", "HT"], "instructions": ["any", "any"], "units": ["kg", "cm"]}},
                                  "all": {"operation": "measurement.history@1", "load": "open", "input": {"types": ["WT"], "instructions": ["any"], "units": ["kg"]}}},
                   BEHAVIOUR
                   "lifecycle": {"autosave": {"mode": "revision"}}}}
                """.replace("BEHAVIOUR", behaviour));
    }

    private void real(FormOperation operation) {
        site.reads(operation.id(), operation::execute, operation.input(), operation.privileges().toArray(FormOperation.Privilege[]::new)).lists(operation.output());
    }

    /** The value of the one row of a type, as a number. */
    private static String last(String type) {
        return """
                {"number": {"at": [{"each": [{"where": [{"result": "last"}, {"eq": [{"var": "row", "field": "type"}, "%s"]}]}, {"var": "row", "field": "value"}]}, 0]}}""".formatted(type);
    }

    private static String filledIn(String record) {
        return """
                "prefill": [{"item": "weight", "value": %s, "record": "%s"}, {"item": "height", "value": %s, "record": "%2$s"}],""".formatted(last("WT"), record, last("HT"));
    }

    @Test
    @DisplayName("is not filled in at the opening, and the clinician reads why")
    void shouldLeaveTheBoxEmpty_atTheOpening() throws FormRefusal {
        install("in lbs", "154", filledIn("new"));

        OpenedForm opened = site.open(FORM, "new");

        assertThat(opened.initial()).containsEntry("height", Answer.of("171")).doesNotContainKey("weight");
        assertThat(opened.notices()).extracting(OpenedForm.Notice::text).anySatisfy(text -> assertThat(text).contains(POUNDS));
        assertThat(site.save(edit(opened.token()).set("note", "FAKE")).record().answers().values()).containsEntry("height", Answer.of("171")).doesNotContainValue(Answer.of("154"));
    }

    @Test
    @DisplayName("is filled in as before when the reading names no unit, or the one of the question")
    void shouldFillIn_whenNoOtherUnitIsNamed() throws FormRefusal {
        for (var instruction : new String[] {"", "without shoes", "in kg", "Kilograms"}) {
            install(instruction, "70", filledIn("new"));
            OpenedForm opened = site.open(FORM, "new");
            assertThat(opened.initial()).as(instruction).containsEntry("weight", Answer.of("70"));
            assertThat(opened.notices()).as(instruction).isEmpty();
        }
    }

    @Test
    @DisplayName("leaves the recorded answer of a saved record as it is")
    void shouldKeepTheAnswer_whenASavedRecordIsOpened() throws FormRefusal {
        install("in lbs", "154", filledIn("page"));
        SaveOutcome saved = site.save(edit(site.open(FORM, "new").token()).set("weight", "69.5"));

        OpenedForm again = site.open(FORM, Integer.toString(saved.record().ref().id()));

        assertThat(again.record().answers().values()).containsEntry("weight", Answer.of("69.5"));
        assertThat(again.initial()).doesNotContainKey("weight");
    }

    @Test
    @DisplayName("is not offered as a newer value of the chart")
    void shouldNotOfferTheReading_toASavedRecord() throws FormRefusal {
        install("in lbs", "154", """
                "chartRefresh": {"mode": "offer", "items": [{"item": "weight", "value": %s}, {"item": "height", "value": %s}]},""".formatted(last("WT"), last("HT")));
        SaveOutcome saved = site.save(edit(site.open(FORM, "new").token()).set("weight", "69.5").set("height", "170"));

        assertThat(site.open(FORM, Integer.toString(saved.record().ref().id())).chartRefresh()).extracting(OpenedForm.ChartChange::item).containsExactly("height");
    }

    @Test
    @DisplayName("is in no calculation")
    void shouldNotCalculate_withTheReading() throws FormRefusal {
        String sum = """
                "calculations": [{"item": "sum", "value": {"add": [%s, 1]}}],""";
        install("in lbs", "154", sum.formatted(last("WT")));
        assertThat(site.save(edit(site.open(FORM, "new").token()).set("note", "FAKE")).record().answers().values()).doesNotContainValue(Answer.of("155"));
        install("in kg", "70", sum.formatted(last("WT")));
        assertThat(site.save(edit(site.open(FORM, "new").token()).set("note", "FAKE")).record().answers().values()).containsEntry("sum", Answer.of("71"));
    }

    @Test
    @DisplayName("comes to the page of a list or a button without its number, and as it was filed")
    void shouldGiveThePageNoNumber_whenACommandAsks() throws FormRefusal {
        install("in lbs", "154", "");
        String token = site.open(FORM, "new").token();

        OperationResult button = site.lifecycle.invoke(site.user, site.session, token, "last", Map.of(), null).result();
        assertThat(button.message()).isEqualTo(POUNDS);
        assertThat(button.rows().getFirst()).doesNotContainKey("value").containsEntry("otherUnit", "lbs").containsEntry("reading", "154 in lbs");
        OperationResult list = site.lifecycle.invoke(site.user, site.session, token, "all", Map.of(), null).result();
        assertThat(list.rows()).singleElement().satisfies(row -> assertThat(row).doesNotContainKey("value").containsEntry("otherUnit", "lbs").containsEntry("reading", "154 in lbs"));
    }
}
