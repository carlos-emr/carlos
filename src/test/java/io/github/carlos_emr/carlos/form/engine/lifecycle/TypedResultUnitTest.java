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
import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.row;
import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.values;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.Edit;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A result that the clinician may type over, such as an eGFR that the laboratory reported. What the page sends for it is
 * what the clinician saw, so it is stored also when it is no difference to the opened record.
 */
@Tag("unit")
class TypedResultUnitTest {
    private static final String FORM = "fake-kidney";
    private final FakeClinic site = new FakeClinic();
    private FormPlan plan;

    @BeforeEach
    void install() {
        plan = site.install("""
                {"id": "fake-kidney", "pages": [{"items": [
                  {"id": "creatinine", "type": "decimal", "text": "FAKE creatinine"}, {"id": "rate", "type": "decimal", "text": "FAKE rate"},
                  {"id": "exact", "type": "decimal", "text": "FAKE exact rate"},
                  {"id": "tests", "type": "group", "text": "FAKE tests", "max": 5, "items": [{"id": "each", "type": "decimal"}, {"id": "eachRate", "type": "decimal"}]}]}],
                 "behaviour": {"calculations": [
                   {"item": "rate", "value": {"sub": [200, {"item": "creatinine"}]}, "override": "allowed"},
                   {"item": "exact", "value": {"sub": [200, {"item": "creatinine"}]}},
                   {"item": "eachRate", "value": {"sub": [200, {"item": "each"}]}, "override": "allowed"}]}}
                """);
    }

    private Edit openSaved() throws FormRefusal {
        var record = site.existing(plan, values("creatinine", "80", "rate", "75", "exact", "120"), Map.of("tests", List.of(row("1", "each", "80", "eachRate", "75"))));
        return edit(site.open(FORM, Integer.toString(record.id())).token());
    }

    private Answers save(Edit edit) throws FormRefusal {
        return site.save(edit).record().answers();
    }

    @Test
    void shouldStoreTheTypedResult_whenItEqualsTheRecordedOne() throws FormRefusal {
        assertThat(save(openSaved().set("creatinine", "90").set("rate", "75")).values())
                .containsEntry("creatinine", Answer.of("90")).containsEntry("rate", Answer.of("75")).containsEntry("exact", Answer.of("110"));
    }

    @Test
    void shouldStoreTheTypedResultOfARow_whenItEqualsTheRecordedOne() throws FormRefusal {
        assertThat(save(openSaved().rows("tests", row("1", "each", "90", "eachRate", "75"))).rows().get("tests").getFirst().values())
                .containsEntry("each", Answer.of("90")).containsEntry("eachRate", Answer.of("75"));
        assertThat(save(edit(site.open(FORM, "2").token()).rows("tests", row("1", "each", "95"))).rows().get("tests").getFirst().values())
                .containsEntry("eachRate", Answer.of("105"));
    }

    @Test
    void shouldLeaveTheResultEmpty_whenTheClinicianRemovedIt() throws FormRefusal {
        Answers fresh = save(edit(site.open(FORM, "new").token()).set("creatinine", "90").set("rate", "").rows("tests", row("new-1", "each", "90", "eachRate", null)));
        // Never answered, so the storage writes what it writes for a question that nobody touched.
        assertThat(fresh.values()).doesNotContainKey("rate").containsEntry("exact", Answer.of("110"));
        assertThat(fresh.rows().get("tests").getFirst().values()).doesNotContainKey("eachRate");

        assertThat(save(openSaved().set("creatinine", "90").set("rate", null)).values()).containsEntry("rate", Answer.NULL);
    }

    @Test
    void shouldCalculate_whenTheResultIsNotSent() throws FormRefusal {
        assertThat(save(openSaved().set("creatinine", "90")).values()).containsEntry("rate", Answer.of("110"));
    }

    @Test
    void shouldKeepTheTypedResult_inTheNextSaveOfTheSameWindow() throws FormRefusal {
        SaveOutcome first = site.save(openSaved().set("creatinine", "90").set("rate", "75"));

        assertThat(save(edit(first.token()).set("creatinine", "95").set("rate", "75")).values()).containsEntry("rate", Answer.of("75"));
    }
}
