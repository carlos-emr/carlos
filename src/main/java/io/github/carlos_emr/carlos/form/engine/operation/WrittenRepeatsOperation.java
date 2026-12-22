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
import io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Compares the repeats that are written in the text of a prescription with the recorded ones, by the rule of the prescription
 * module. For medications that a form has saved: a list of the chart has the same from {@code medication.list@1}.
 */
@Component
class WrittenRepeatsOperation extends ClinicalOperation {
    static final Contract CONTRACT = Contract.of(Kind.LOOKUP, "medication.writtenRepeats@1").needsOpenForm("r").stated(ValueType.TEXTS, "prescriptions", "repeats")
            .gives(ValueType.TEXT, "prescription", "repeats", "written").rows();

    WrittenRepeatsOperation(SecurityInfoManager security) {
        super(CONTRACT, security);
    }

    @Override
    List<Map<String, Object>> run(OperationContext context, Input input) {
        var prescriptions = input.column("prescriptions");
        var repeats = input.column("repeats");
        if (prescriptions.size() != repeats.size()) throw new IllegalArgumentException("Each prescription needs its repeats");
        var rows = new ArrayList<Map<String, Object>>();
        for (int i = 0; i < repeats.size(); i++) {
            var written = PrescriptionDispensingFooter.conflictingRepeats(prescriptions.get(i), repeats.get(i));
            // The texts as they were given, because the form finds its entry by them.
            if (written != null) rows.add(Map.of("prescription", prescriptions.get(i), "repeats", repeats.get(i), "written", written));
        }
        return rows;
    }
}
