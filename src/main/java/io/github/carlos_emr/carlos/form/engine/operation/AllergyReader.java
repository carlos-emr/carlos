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

import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.managers.AllergyManager;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Component;

/** Active allergies of the chart as rows, by description. */
@Component
class AllergyReader {
    private final AllergyManager allergies;
    private final ChartDetailLoader details;

    AllergyReader(AllergyManager allergies, ChartDetailLoader details) {
        this.allergies = allergies;
        this.details = details;
    }

    List<Map<String, Object>> read(OperationContext context, boolean capitals) {
        var found = allergies.getActiveAllergies(context.user(), context.demographicNo());
        var partial = details.partialDates(PartialDate.ALLERGIES, PartialDate.ALLERGIES_STARTDATE, found.stream().map(Allergy::getId).toList());
        var version = Digest.of(found.stream().map(allergy -> Digest.of(allergy.getId(), allergy.getDescription(), allergy.getReaction(),
                allergy.getSeverityOfReaction(), allergy.getTypeCode(), allergy.getReactionType())).sorted().toArray());
        return found.stream().sorted(Comparator.comparing(Allergy::getDescription, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))
                .thenComparing(Allergy::getId)).map(allergy -> {
            var start = ChartDate.of(allergy.getStartDate(), partial.get(allergy.getId()));
            var severity = Row.blankToNull(allergy.getSeverityOfReaction());
            return new Row().text("id", allergy.getId().toString()).text("description", allergy.getDescription())
                    .text("type", allergy.getTypeCode() == null ? null : Allergy.getTypeDesc(allergy.getTypeCode()))
                    .text("typeCode", Objects.toString(allergy.getTypeCode(), null)).text("reaction", allergy.getReaction())
                    .text("severity", severity == null ? null : Allergy.getSeverityOfReactionDesc(severity)).text("severityCode", severity)
                    .put("startDate", start.day()).text("startText", start.text()).date("entered", allergy.getEntryDate())
                    .text("summary", summary(allergy, capitals)).text("listVersion", version).map();
        }).toList();
    }

    private static String summary(Allergy allergy, boolean capitals) {
        var name = Row.oneLine(allergy.getDescription(), capitals);
        var reaction = Row.oneLine(allergy.getReaction(), false);
        return reaction == null ? name : (name == null ? "" : name + " ") + "Reaction: " + reaction;
    }
}
