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

import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.Edit;
import io.github.carlos_emr.carlos.form.engine.operation.FormOperation;
import io.github.carlos_emr.carlos.form.engine.operation.OperationFailure;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult.State;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** A lookup that an open form repeats, with the same question or with another one. Its rows answer only what was asked. */
@Tag("unit")
class RepeatedReadUnitTest {
    private static final String FORM = "fake-lookup";
    private final FakeClinic site = new FakeClinic();
    private FormPlan plan;
    private boolean isDown;

    @BeforeEach
    void install() {
        site.reads("fake.highest@1", (_, input) -> {
            if (isDown) throw new OperationFailure("failed");
            return OperationResult.ok(List.of(Map.of("dose", new BigDecimal(input.get("drug").toString().length()))));
        }, Map.of("drug", new FormOperation.Port(ValueType.TEXT, true, false))).gives(Map.of("dose", ValueType.DECIMAL));
        plan = site.install("""
                {"id": "fake-lookup", "pages": [{"items": [
                  {"id": "drug", "type": "string", "text": "FAKE drug"}, {"id": "factor", "type": "decimal", "text": "FAKE factor"},
                  {"id": "limit", "type": "decimal", "text": "FAKE limit"}]}],
                 "behaviour": {
                  "calculations": [{"item": "limit", "value": {"mul": [{"item": "factor"}, {"result": "highest", "field": "dose"}]}}],
                  "operations": {"highest": {"operation": "fake.highest@1", "load": "open", "input": {"drug": {"item": "drug"}}}}}}
                """);
    }

    private State look(OpenedForm opened, String drug) throws FormRefusal {
        return site.lifecycle.invoke(site.user, site.session, opened.token(), "highest", drug == null ? Map.of() : Map.of("drug", drug), null).result().state();
    }

    private Map<String, Answer> save(Edit edit) throws FormRefusal {
        return site.save(edit).record().answers().values();
    }

    @Test
    void shouldKeepTheRows_whenTheSameQuestionFailsLater() throws FormRefusal {
        site.existing(plan, values("drug", "FAKE-A", "factor", "2", "limit", "12"), Map.of());
        OpenedForm opened = site.open(FORM, "1");
        assertThat(opened.results().get("highest").state()).isEqualTo(State.OK);
        isDown = true;

        assertThat(look(opened, null)).isEqualTo(State.FAILED);
        assertThat(look(opened, "FAKE-A")).isEqualTo(State.FAILED);

        assertThat(save(edit(opened.token()).set("factor", "3"))).containsEntry("limit", Answer.of("18"));
    }

    @Test
    void shouldDropTheRows_whenAnotherQuestionFails() throws FormRefusal {
        site.existing(plan, values("drug", "FAKE-A", "factor", "2", "limit", "12"), Map.of());
        OpenedForm opened = site.open(FORM, "1");
        isDown = true;
        assertThat(look(opened, "FAKE-LONGER")).isEqualTo(State.FAILED);

        // The limit of the first drug is not the limit of the second one.
        Edit edit = edit(opened.token()).set("drug", "FAKE-LONGER").set("factor", "3");
        assertThat(site.refused(edit).issues()).extracting(FormRefusal.Issue::check).containsExactly("calculation:limit");

        // Another try with the new question succeeds, and now its rows count.
        isDown = false;
        assertThat(look(opened, "FAKE-LONGER")).isEqualTo(State.OK);
        assertThat(save(edit)).containsEntry("limit", Answer.of("33"));
    }

    @Test
    void shouldUseTheLastRows_whenTheClinicianLooksAgain() throws FormRefusal {
        OpenedForm opened = site.open(FORM, "new");
        assertThat(opened.results().get("highest").state()).isEqualTo(State.FAILED);
        assertThat(look(opened, "FAKE-A")).isEqualTo(State.OK);
        assertThat(look(opened, "FAKE-BB")).isEqualTo(State.OK);
        isDown = true;
        assertThat(look(opened, "FAKE-BB")).isEqualTo(State.FAILED);

        assertThat(save(edit(opened.token()).set("drug", "FAKE-BB").set("factor", "2"))).containsEntry("limit", Answer.of("14"));
    }
}
