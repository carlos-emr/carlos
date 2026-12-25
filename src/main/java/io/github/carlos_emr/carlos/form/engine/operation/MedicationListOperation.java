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

import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Medications of the chart. With {@code review} each row has the texts and versions that {@code medication.review@1} asks for. */
@Component
class MedicationListOperation extends ClinicalOperation {
    static final Contract CONTRACT = Contract.of(Kind.READ, "medication.list@1").needs("_rx", "r").needs("_demographic", "r")
            .fixed(ValueType.TEXT, "scope").option(ValueType.TEXT, "order").option(ValueType.BOOLEAN, "inEffect", "capitals", "review")
            .givesNumber(ValueType.TEXT, "atc", "durationUnit").gives(ValueType.TEXT, "id", "name", "summary", "instructions", "dose", "schedule", "frequency", "route", "startText", "provider",
                    "duration", "quantity", "repeats", "product", "directions", "reason", "minimumOnly", "maximumOnly", "writtenQuantity", "chartQuantity", "writtenRepeats", "chartRepeats",
                    "version", "listVersion")
            .gives(ValueType.DATE, "startDate", "endDate").gives(ValueType.BOOLEAN, "longTerm", "prn", "noSubs", "imported", "inEffect", "unitUnconfirmed").rows();

    private final MedicationReader medications;

    MedicationListOperation(SecurityInfoManager security, MedicationReader medications) {
        super(CONTRACT, security);
        this.medications = medications;
    }

    @Override
    List<Map<String, Object>> run(OperationContext context, Input input) {
        boolean inEffect = input.flag("inEffect", false);
        var found = medications.read(context, input.choice("scope", "current", "longTerm", "all")).stream()
                .filter(drug -> !inEffect || Boolean.TRUE.equals(MedicationReader.inEffect(drug)))
                .sorted(MedicationReader.order(input.word("order", "position", "position", "positionDescending", "newest"))).toList();
        var rows = medications.describe(found, input.flag("capitals", false));
        if (!input.flag("review", false)) return rows.stream().map(Row::map).toList();
        medications.review(found, rows);
        var version = MedicationReader.version(rows.stream().map(Row::map).toList());
        return rows.stream().map(row -> row.text("listVersion", version).map()).toList();
    }
}
