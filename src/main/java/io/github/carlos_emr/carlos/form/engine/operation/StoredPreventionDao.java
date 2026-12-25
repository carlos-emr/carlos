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

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Preventions of a chart as they are stored. Their state can be missing, and then the mapped class of CARLOS cannot be
 * loaded: one such row would take all the others of the list with it. The forms of the earlier engine read them here too.
 */
@Component
public class StoredPreventionDao {
    private final NamedParameterJdbcTemplate database;
    private final Clock clock;

    @Autowired
    public StoredPreventionDao(DataSource source) {
        this(source, Clock.systemDefaultZone());
    }

    StoredPreventionDao(DataSource source, Clock clock) {
        database = new NamedParameterJdbcTemplate(source);
        this.clock = clock;
    }

    /**
     * @param refused what became of it, or null when nothing is stored
     * @param never whether no reminder is wanted, or null when nothing is stored
     * @param extensions details that have a value
     */
    public record Stored(int id, String type, String snomedCode, Date date, Date nextDate, String provider, String refused, String never, Map<String, String> extensions) {
        private static Stored of(ResultSet row) throws SQLException {
            return new Stored(row.getInt("id"), row.getString("prevention_type"), row.getString("snomedId"), row.getTimestamp("prevention_date"), row.getDate("next_date"),
                    row.getString("provider_no"), row.getString("refused"), row.getString("never"), new HashMap<>());
        }
    }

    /** Those that are not deleted, in the order in which they were recorded. */
    public List<Stored> ofPatient(int demographicNo) {
        var found = new LinkedHashMap<Integer, Stored>();
        database.query("""
                SELECT p.id, p.prevention_type, p.snomedId, p.prevention_date, p.next_date, p.provider_no, p.refused, p.never, e.keyval, e.val
                  FROM preventions p LEFT JOIN preventionsExt e ON e.prevention_id = p.id
                 WHERE p.demographic_no = :patient AND COALESCE(p.deleted, '') IN ('', '0') ORDER BY p.id, e.id""", Map.of("patient", demographicNo), row -> {
            int id = row.getInt("id");
            if (!found.containsKey(id)) found.put(id, Stored.of(row));
            var key = row.getString("keyval");
            var value = Row.blankToNull(row.getString("val"));
            if (key != null && value != null) found.get(id).extensions().put(key, value);
        });
        return List.copyOf(found.values());
    }

    /** Marks one as deleted and changes nothing else of it. Another reading in the same save sees it at once. */
    boolean retire(int demographicNo, int id) {
        return database.update("UPDATE preventions SET deleted = '1', lastUpdateDate = :now WHERE id = :id AND demographic_no = :patient AND COALESCE(deleted, '') IN ('', '0')",
                Map.of("now", LocalDateTime.now(clock), "id", id, "patient", demographicNo)) == 1;
    }
}
