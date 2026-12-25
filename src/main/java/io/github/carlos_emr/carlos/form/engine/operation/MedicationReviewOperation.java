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
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * Confirms, while the review is being saved, that the chart still has exactly the medications (and, when they are part of
 * the review, the allergies) that the clinician saw. The saved revision is the snapshot; nothing is written to the chart.
 */
@Component
class MedicationReviewOperation extends ClinicalOperation {
    static final Contract CONTRACT = Contract.of(Kind.WRITE, "medication.review@1").needs("_rx", "r").needs("_demographic", "r")
            .needsWhen(fixed -> Boolean.TRUE.equals(fixed.get("withAllergies")) ? List.of(new Privilege("_allergy", "r")) : List.of())
            .detail(ValueType.TEXT, "listVersion", "allergyVersion").detail(ValueType.TEXTS, "versions", "products", "directions", "reasons")
            .option(ValueType.BOOLEAN, "withAllergies").gives(ValueType.TEXT, "id").gives(ValueType.DECIMAL, "medications").single();

    private final MedicationReader medications;
    private final AllergyReader allergies;

    MedicationReviewOperation(SecurityInfoManager security, MedicationReader medications, AllergyReader allergies) {
        super(CONTRACT, security);
        this.medications = medications;
        this.allergies = allergies;
    }

    @Override
    List<Map<String, Object>> run(OperationContext context, Input input) throws OperationFailure {
        var found = medications.read(context, "current").stream().sorted(MedicationReader.order("position")).toList();
        var described = medications.describe(found, false);
        medications.review(found, described);
        var rows = described.stream().map(Row::map).toList();
        // An empty list has no row that could carry its version.
        var version = rows.isEmpty() ? null : MedicationReader.version(rows);
        // Optional, because the rows prove the same: a page that read the chart again keeps older rows beside the new ones.
        var seen = input.text("listVersion");
        if (seen != null && !seen.equals(version)) throw new OperationFailure("reviewMedications");
        if (input.flag("withAllergies", false)) {
            var known = allergies.read(context, false);
            if (!Objects.equals(known.isEmpty() ? null : known.getFirst().get("listVersion"), input.text("allergyVersion"))) throw new OperationFailure("reviewAllergies");
        }
        compareRows(rows, input);
        return List.of(new Row().text("id", Objects.requireNonNullElse(version, "none")).number("medications", rows.size()).map());
    }

    /** Rows without a version are what the patient reported. Every other row must be one of the chart, with its text unchanged. */
    private static void compareRows(List<Map<String, Object>> rows, Input input) throws OperationFailure {
        var versions = input.column("versions");
        for (var row : rows) {
            int place = versions.indexOf((String) row.get("version"));
            boolean same = place >= 0 && place == versions.lastIndexOf((String) row.get("version")) && same(input, "products", place, row.get("product"))
                    && same(input, "directions", place, row.get("directions")) && same(input, "reasons", place, row.get("reason"));
            if (!same) throw new OperationFailure("reviewMedications");
        }
        if (versions.stream().map(Row::blankToNull).filter(Objects::nonNull).count() != rows.size()) throw new OperationFailure("reviewMedications");
    }

    private static boolean same(Input input, String column, int place, Object chart) {
        var reviewed = input.column(column);
        return reviewed.isEmpty() || place < reviewed.size() && Objects.equals(Row.blankToNull(reviewed.get(place)), chart);
    }
}
