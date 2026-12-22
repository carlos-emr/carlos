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

import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import java.sql.Timestamp;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import javax.sql.DataSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Details of many chart rows in one query each. The existing DAOs read them one row at a time. The caller has already
 * checked that the rows belong to the patient.
 */
@Component
class ChartDetailLoader {
    private final NamedParameterJdbcTemplate database;

    ChartDetailLoader(DataSource source) {
        database = new NamedParameterJdbcTemplate(source);
    }

    /** How much of a stored date is known, for the rows where it is not the whole day. See {@link PartialDate}. */
    Map<Integer, String> partialDates(int table, int field, Collection<Integer> ids) {
        var formats = new HashMap<Integer, String>();
        if (ids.isEmpty()) return formats;
        database.query("SELECT table_id, format FROM partial_date WHERE table_name = :table AND field_name = :field AND table_id IN (:ids) ORDER BY id",
                Map.of("table", table, "field", field, "ids", ids), row -> {
                    // The newest entry counts, also when it says that the date became complete.
                    formats.put(row.getInt("table_id"), row.getString("format"));
                });
        return formats;
    }

    /** Whether the chart had this reading, entered by whomever, and it was removed. */
    boolean isRemoved(Measurement reading) {
        return database.query("SELECT dataField, measuringInstruction, comments FROM measurementsDeleted "
                        + "WHERE demographicNo = :patient AND type = :type AND dateObserved = :observed",
                Map.of("patient", reading.getDemographicId(), "type", reading.getType(), "observed", new Timestamp(reading.getDateObserved().getTime())),
                (row, _) -> MeasurementAppendOperation.isSame(reading, row.getString("dataField"), row.getString("measuringInstruction"), row.getString("comments")))
                .contains(true);
    }

    private record Reason(int drug, String system, String code, String comments) { }

    /** Recorded reasons of each medication, one per line, in words where the clinic's ICD-9 lists have them. */
    Map<Integer, String> medicationReasons(Collection<Integer> drugs) {
        if (drugs.isEmpty()) return Map.of();
        var reasons = database.query("SELECT drugId, codingSystem, code, comments FROM drugReason WHERE drugId IN (:drugs) AND archivedFlag = 0 ORDER BY id",
                Map.of("drugs", drugs), (row, _) -> new Reason(row.getInt("drugId"), Row.blankToNull(row.getString("codingSystem")),
                        Row.blankToNull(row.getString("code")), Row.blankToNull(row.getString("comments"))));
        var words = diagnoses(reasons.stream().filter(reason -> "icd9".equalsIgnoreCase(reason.system())).map(Reason::code).filter(Objects::nonNull).distinct().toList());
        return reasons.stream().filter(reason -> reason.code() != null || reason.comments() != null).collect(Collectors.groupingBy(Reason::drug,
                Collectors.mapping(reason -> describe(reason, words), Collectors.joining("\n"))));
    }

    private static String describe(Reason reason, Map<String, String> words) {
        String name = null;
        if (reason.code() != null) {
            name = "icd9".equalsIgnoreCase(reason.system()) ? words.get(reason.code()) : null;
            if (name == null) name = reason.system() == null ? reason.code() : reason.system() + " " + reason.code();
        }
        return name == null ? reason.comments() : reason.comments() == null ? name : name + " " + reason.comments();
    }

    /** Wording for patients where there is one, otherwise the diagnosis list. */
    private Map<String, String> diagnoses(List<String> codes) {
        var words = new HashMap<String, String>();
        if (codes.isEmpty()) return words;
        for (var sql : List.of("SELECT dxCode code, patientFriendly words FROM Icd9Synonym WHERE dxCode IN (:codes) ORDER BY id",
                "SELECT icd9 code, description words FROM icd9 WHERE icd9 IN (:codes) ORDER BY id")) {
            database.query(sql, Map.of("codes", codes), row -> {
                var text = Row.blankToNull(row.getString("words"));
                if (text != null) words.putIfAbsent(row.getString("code"), text);
            });
        }
        return words;
    }
}
