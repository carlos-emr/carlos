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
package io.github.carlos_emr.carlos.form.engine.operation;

import io.github.carlos_emr.carlos.form.engine.contract.DeclaredContracts;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Medications of the chart. With {@code review} each row has the texts and versions that {@code medication.review@1} asks for. */
@Component
class MedicationListOperation extends ClinicalOperation {

    private final MedicationReader medications;

    MedicationListOperation(SecurityInfoManager security, MedicationReader medications) {
        super(DeclaredContracts.MEDICATION_LIST, security);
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
