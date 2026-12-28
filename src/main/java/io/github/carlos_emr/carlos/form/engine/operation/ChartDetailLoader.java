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

import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import jakarta.persistence.Tuple;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Details of many chart rows in one query each. The existing DAOs read them one row at a time. The caller has already
 * checked that the rows belong to the patient.
 */
@Component
class ChartDetailLoader {
    private final ChartQueries database;

    ChartDetailLoader(ChartQueries database) {
        this.database = database;
    }

    /** How much of a stored date is known, for the rows where it is not the whole day. See {@link PartialDate}. */
    Map<Integer, String> partialDates(int table, int field, Collection<Integer> ids) {
        var formats = new HashMap<Integer, String>();
        if (ids.isEmpty()) return formats;
        database.em.createQuery("""
                select p.tableId, p.format from PartialDate p where p.tableName = :table and p.fieldName = :field
                  and p.tableId in :ids order by p.id
                """, Tuple.class).setParameter("table", table).setParameter("field", field).setParameter("ids", ids)
                .getResultList().forEach(row -> formats.put(row.get(0, Integer.class), row.get(1, String.class)));
        return formats;
    }

    /** Whether the chart had this reading, entered by whomever, and it was removed. */
    boolean isRemoved(Measurement reading) {
        return database.em.createQuery("""
                select m.dataField, m.measuringInstruction, m.comments from MeasurementsDeleted m
                 where m.demographicNo = :patient and m.type = :type and m.dateObserved = :observed
                """, Tuple.class).setParameter("patient", reading.getDemographicId()).setParameter("type", reading.getType())
                .setParameter("observed", reading.getDateObserved()).getResultList().stream()
                .anyMatch(row -> MeasurementAppendOperation.isSame(reading, row.get(0, String.class), row.get(1, String.class), row.get(2, String.class)));
    }

    private record Reason(int drug, String system, String code, String comments) { }

    /** Recorded reasons of each medication, one per line, in words where the clinic's ICD-9 lists have them. */
    Map<Integer, String> medicationReasons(Collection<Integer> drugs) {
        if (drugs.isEmpty()) return Map.of();
        var reasons = database.em.createQuery("""
                select r.drugId, r.codingSystem, r.code, r.comments from DrugReason r
                 where r.drugId in :drugs and r.archivedFlag = false order by r.id
                """, Tuple.class).setParameter("drugs", drugs).getResultList().stream()
                .map(row -> new Reason(row.get(0, Integer.class), Row.blankToNull(row.get(1, String.class)),
                        Row.blankToNull(row.get(2, String.class)), Row.blankToNull(row.get(3, String.class)))).toList();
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
            database.rows(sql, Map.of("codes", codes)).forEach(row -> {
                var text = Row.blankToNull(ChartQueries.text(row, "words"));
                if (text != null) words.putIfAbsent(ChartQueries.text(row, "code"), text);
            });
        }
        return words;
    }
}
