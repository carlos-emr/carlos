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

import jakarta.persistence.Tuple;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Preventions of a chart as they are stored. Their state can be missing, and then the mapped class of CARLOS cannot be
 * loaded: one such row would take all the others of the list with it. The forms of the earlier engine read them here too.
 */
@Component
public class StoredPreventionDao {
    private final ChartQueries database;
    private final Clock clock;

    @Autowired
    StoredPreventionDao(ChartQueries database) {
        this(database, Clock.systemDefaultZone());
    }

    StoredPreventionDao(ChartQueries database, Clock clock) {
        this.database = database;
        this.clock = clock;
    }

    /**
     * @param refused what became of it, or null when nothing is stored
     * @param never whether no reminder is wanted, or null when nothing is stored
     * @param extensions details that have a value
     */
    public record Stored(int id, String type, String snomedCode, Date date, Date nextDate, String provider, String refused, String never, Map<String, String> extensions) {
        private static Stored of(Tuple row) {
            Object date = row.get("prevention_date");
            Object next = row.get("next_date");
            return new Stored(row.get("id", Number.class).intValue(), ChartQueries.text(row, "prevention_type"), ChartQueries.text(row, "snomedId"),
                    date instanceof LocalDateTime time ? Timestamp.valueOf(time) : (Date) date,
                    next instanceof LocalDate day ? java.sql.Date.valueOf(day) : (Date) next,
                    ChartQueries.text(row, "provider_no"), ChartQueries.text(row, "refused"), ChartQueries.text(row, "never"), new HashMap<>());
        }
    }

    /** Those that are not deleted, in the order in which they were recorded. */
    public List<Stored> ofPatient(int demographicNo) {
        var found = new LinkedHashMap<Integer, Stored>();
        database.rows("""
                SELECT p.id, p.prevention_type, p.snomedId, p.prevention_date, p.next_date, p.provider_no, p.refused, p.never, e.keyval, e.val
                  FROM preventions p LEFT JOIN preventionsExt e ON e.prevention_id = p.id
                 WHERE p.demographic_no = :patient AND COALESCE(p.deleted, '') IN ('', '0') ORDER BY p.id, e.id""", Map.of("patient", demographicNo)).forEach(row -> {
            int id = row.get("id", Number.class).intValue();
            if (!found.containsKey(id)) found.put(id, Stored.of(row));
            var key = ChartQueries.text(row, "keyval");
            var value = Row.blankToNull(ChartQueries.text(row, "val"));
            if (key != null && value != null) found.get(id).extensions().put(key, value);
        });
        return List.copyOf(found.values());
    }

    /** Marks one as deleted and changes nothing else of it. Another reading in the same save sees it at once. */
    boolean retire(int demographicNo, int id) {
        return database.em.createNativeQuery("UPDATE preventions SET deleted = '1', lastUpdateDate = :now WHERE id = :id AND demographic_no = :patient AND COALESCE(deleted, '') IN ('', '0')")
                .setParameter("now", LocalDateTime.now(clock)).setParameter("id", id).setParameter("patient", demographicNo).executeUpdate() == 1;
    }
}
