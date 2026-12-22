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

import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** Names, instructions and limits that the clinic configured for measurement types, so that a form shows the clinic's own wording. */
@Component
class MeasurementTypeOperation extends ClinicalOperation {
    static final Contract CONTRACT = Contract.of(Kind.LOOKUP, "measurement.type@1").needs("_measurement", "r")
            .required(ValueType.TEXTS, "types", MeasurementRead.INSTRUCTIONS).option(ValueType.ROWS, MeasurementRead.WORDINGS).agreeing(MeasurementRead::requireInstructions)
            .explaining(fixed -> MeasurementRead.leavesUnitOpen(fixed) ? Map.of("least", "instruction", "most", "instruction") : Map.of())
            .givesNumber(ValueType.TEXT, "type").gives(ValueType.TEXT, "name", "description", "instruction", "rule").gives(ValueType.DECIMAL, "least", "most", "longest")
            .gives(ValueType.BOOLEAN, "numeric").rows();

    private final MeasurementTypeDao types;
    private final ValidationsDao rules;

    MeasurementTypeOperation(SecurityInfoManager security, MeasurementTypeDao types, ValidationsDao rules) {
        super(CONTRACT, security);
        this.types = types;
        this.rules = rules;
    }

    /** Both tables are short site configuration, so one read of each serves any number of types. */
    @Override
    List<Map<String, Object>> run(OperationContext context, Input input) {
        var wanted = input.column("types");
        var instructions = input.column(MeasurementRead.INSTRUCTIONS);
        var configured = types.findAll().stream().filter(type -> type.getType() != null).toList();
        var byId = rules.findAll().stream().collect(Collectors.toMap(rule -> rule.getId().toString(), rule -> rule));
        var rows = new ArrayList<Map<String, Object>>();
        for (int i = 0; i < wanted.size(); i++) {
            var type = Objects.requireNonNullElse(Row.blankToNull(wanted.get(i)), "");
            var asked = MeasurementRead.Wanted.of(type, instructions.get(i), input);
            configured.stream().filter(each -> MeasurementRead.isSameType(type, each.getType()) && asked.fits(each.getMeasuringInstruction()))
                    .map(each -> describe(type, each, byId.get(Row.blankToNull(each.getValidation())))).distinct().forEach(rows::add);
        }
        return rows;
    }

    private static Map<String, Object> describe(String asked, MeasurementType type, Validations rule) {
        var row = new Row().text("type", asked).text("name", type.getTypeDisplayName()).text("description", type.getTypeDescription())
                .text("instruction", type.getMeasuringInstruction());
        if (rule == null) return row.map();
        return row.text("rule", rule.getName()).put("least", MeasurementRules.least(rule)).put("most", MeasurementRules.most(rule))
                .number("longest", rule.getMaxLength() == null || rule.getMaxLength() == 0 ? null : rule.getMaxLength())
                .put("numeric", Boolean.TRUE.equals(rule.isNumeric())).map();
    }
}
