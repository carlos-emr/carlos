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

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/** Billed services of a patient from every place in which the provinces keep them. The existing queries each see one of them. */
@Component
class BilledServiceLoader {
    /** @param date null when the bill has none */
    record Billed(String code, LocalDate date) { }

    /** Relation that must exist, and its query. */
    private static final Map<String, String> QUERIES = Map.of(
            "billing_on_item", """
                    SELECT i.service_code code, CAST(COALESCE(i.service_date, h.billing_date) AS CHAR) day
                    FROM billing_on_cheader1 h JOIN billing_on_item i ON i.ch1_id = h.id
                    WHERE h.demographic_no = :patient AND i.service_code IN (:codes) AND COALESCE(h.status, '') <> 'D' AND COALESCE(i.status, '') <> 'D'
                    """,
            "billingmaster", """
                    SELECT billing_code code, service_date day
                    FROM billingmaster
                    WHERE demographic_no = :patient AND billing_code IN (:codes) AND COALESCE(billingstatus, '') <> 'D'
                    """,
            "billingdetail", """
                    SELECT d.service_code code, CAST(b.billing_date AS CHAR) day
                    FROM billing b JOIN billingdetail d ON d.billing_no = b.billing_no
                    WHERE b.demographic_no = :patient AND d.service_code IN (:codes) AND COALESCE(b.status, '') <> 'D' AND COALESCE(d.status, '') <> 'D'
                    """);
    private final NamedParameterJdbcTemplate database;

    BilledServiceLoader(DataSource source) {
        database = new NamedParameterJdbcTemplate(source);
    }

    List<Billed> read(int demographicNo, Collection<String> codes) {
        if (codes.isEmpty()) return List.of();
        var present = database.queryForList("SELECT table_name FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name IN (:names)",
                Map.of("names", QUERIES.keySet()), String.class);
        var parameters = new MapSqlParameterSource("patient", demographicNo).addValue("codes", codes);
        var found = new ArrayList<Billed>();
        for (var name : present) {
            found.addAll(database.query(QUERIES.get(name), parameters, (row, _) -> new Billed(row.getString("code").strip(), day(row.getString("day")))));
        }
        return found;
    }

    private static LocalDate day(String text) {
        if (text == null) return null;
        try {
            return LocalDate.parse(text, text.contains("-") ? DateTimeFormatter.ISO_LOCAL_DATE : DateTimeFormatter.BASIC_ISO_DATE);
        } catch (DateTimeParseException _) {
            return null;
        }
    }
}
