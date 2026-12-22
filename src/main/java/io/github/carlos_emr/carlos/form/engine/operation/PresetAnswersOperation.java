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

import io.github.carlos_emr.carlos.commn.dao.FrmLabReqPreSetDao;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.springframework.stereotype.Component;

/**
 * Answers that the clinic keeps under a name, for example the tests of a yearly check-up. When the preset has two
 * different values for a question, the row has the issue {@code conflict} and no value, but {@code values}, so that
 * the form can name them and the clinician can choose.
 */
@Component
class PresetAnswersOperation extends ClinicalOperation {
    static final Contract CONTRACT = Contract.of(Kind.LOOKUP, "preset.answers@1").needsOpenForm("r").required(ValueType.TEXT, "name")
            .gives(ValueType.TEXT, "question", "issue").givesNumber(ValueType.TEXT, "value").givesNumber(ValueType.TEXTS, "values").gives(ValueType.BOOLEAN, "checked").rows();
    private static final Set<String> CHECKED = Set.of("checked", "checked='checked'", "checked=\"checked\"", "on", "1");
    private static final Set<String> NOT_CHECKED = Set.of("", "off", "0");

    private final FrmLabReqPreSetDao presets;

    PresetAnswersOperation(SecurityInfoManager security, FrmLabReqPreSetDao presets) {
        super(CONTRACT, security);
        this.presets = presets;
    }

    @Override
    List<Map<String, Object>> run(OperationContext context, Input input) throws OperationFailure {
        var answers = new TreeMap<String, Set<String>>();
        for (var one : presets.findActiveByLabType(input.needed("name"))) {
            answers.computeIfAbsent(one.getPropertyName().strip(), _ -> new LinkedHashSet<>()).add(one.getPropertyValue().strip());
        }
        return answers.entrySet().stream().map(answer -> {
            var row = new Row().text("question", answer.getKey());
            var texts = answer.getValue();
            // A tick is a tick, however the clinic has written it.
            var checked = CHECKED.containsAll(texts) ? Boolean.TRUE : NOT_CHECKED.containsAll(texts) ? Boolean.FALSE : null;
            if (texts.size() > 1 && checked == null) return row.text("issue", "conflict").put("values", List.copyOf(texts)).map();
            return row.text("value", texts.iterator().next()).put("checked", checked).map();
        }).toList();
    }
}
