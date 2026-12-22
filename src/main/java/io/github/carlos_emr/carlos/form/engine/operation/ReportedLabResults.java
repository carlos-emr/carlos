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

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import javax.sql.DataSource;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Results that a British Columbia laboratory reported straight into the {@code hl7_*} tables, whatever their status.
 * Installations of other provinces do not have these tables.
 */
@Component
class ReportedLabResults {
    /** @param shared the report also belongs to another chart or names more than one patient, so nobody knows whose result it is */
    record Reported(String id, String code, LocalDateTime time, String value, String unit, String range, String abnormal, String status, String report,
                    boolean shared) {
        @Override
        public String toString() {
            return "Reported[" + id + "]";
        }
    }

    private static final String QUERY = """
            SELECT x.obx_id, p.message_id, x.observation_identifier, x.observation_date_time, x.observation_results, x.units,
                   x.reference_range, x.abnormal_flags, x.observation_result_status,
                   EXISTS (SELECT 1 FROM patientLabRouting r WHERE r.lab_type = 'BCP' AND r.lab_no = p.message_id AND r.demographic_no <> :patient)
                   OR EXISTS (SELECT 1 FROM hl7_pid other WHERE other.message_id = p.message_id AND other.pid_id <> p.pid_id) shared
            FROM hl7_pid p
            JOIN hl7_obr b ON b.pid_id = p.pid_id
            JOIN hl7_obx x ON x.obr_id = b.obr_id
            WHERE UPPER(TRIM(SUBSTRING_INDEX(SUBSTRING_INDEX(x.observation_identifier, '^', 2), '^', -1))) IN (:codes)
              AND EXISTS (SELECT 1 FROM patientLabRouting mine
                          WHERE mine.lab_type = 'BCP' AND mine.demographic_no = :patient AND mine.lab_no = p.message_id)
            ORDER BY x.observation_date_time, x.obx_id
            """;

    private final NamedParameterJdbcTemplate database;

    ReportedLabResults(DataSource source) {
        database = new NamedParameterJdbcTemplate(source);
    }

    /** @param codes name of the test: the second part of the observation identifier, or the only one */
    List<Reported> read(int demographicNo, Collection<String> codes) {
        if (codes.isEmpty() || !exists()) return List.of();
        var parameters = new MapSqlParameterSource("patient", demographicNo).addValue("codes", codes.stream().map(code -> code.toUpperCase(Locale.ROOT)).toList());
        return database.query(QUERY, parameters, (row, _) -> new Reported(row.getString("obx_id"), code(row.getString("observation_identifier")),
                row.getObject("observation_date_time", LocalDateTime.class), row.getString("observation_results"), row.getString("units"),
                row.getString("reference_range"), row.getString("abnormal_flags"), row.getString("observation_result_status"),
                row.getString("message_id"), row.getBoolean("shared")));
    }

    private boolean exists() {
        var tables = database.queryForObject("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'hl7_obx'",
                new MapSqlParameterSource(), Integer.class);
        return tables != null && tables > 0;
    }

    private static String code(String identifier) {
        var parts = identifier.split("\\^", 3);
        return parts[parts.length > 1 ? 1 : 0].strip();
    }
}
