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

import io.github.carlos_emr.carlos.form.engine.operation.ResultVersions.SentTime;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.Base64;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import javax.sql.DataSource;
import org.apache.commons.lang3.StringUtils;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * What laboratories reported. The results of a British Columbia laboratory stand in the {@code hl7_*} tables, whatever their status, and
 * installations of other provinces do not have these tables. Other laboratories send messages, from which CARLOS files measurements.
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

    /** The beginning of a message is enough, because a report can be large. */
    private static final String MESSAGES = "SELECT lab_id, LEFT(message, 2000) FROM hl7TextMessage WHERE lab_id IN (:reports)";
    /** A day alone does not tell which of two reports is the later one; keep fractional seconds and explicit HL7 timezone offsets. */
    private static final Pattern TIMESTAMP = Pattern.compile("(\\d{12})(\\d{2})?(?:\\.(\\d{1,9}))?([+-]\\d{4})?");
    private static final DateTimeFormatter SECOND = DateTimeFormatter.ofPattern("uuuuMMddHHmmss", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT);
    private static final String REPORTS = "SELECT message_id, MAX(date_time_of_message) FROM hl7_msh WHERE message_id IN (:reports) GROUP BY message_id";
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

    /** When the reports that {@link #read} names were sent. One without a readable time is missing. */
    Map<String, SentTime> reports(Set<String> reports) {
        return times(REPORTS, reports, row -> {
            var time = row.getObject(2, LocalDateTime.class);
            return time == null ? null : SentTime.of(time);
        });
    }

    /** When the messages were sent from which CARLOS filed measurements. One without a readable time is missing. */
    Map<String, SentTime> messages(Set<String> reports) {
        return times(MESSAGES, reports, row -> sent(row.getString(2)));
    }

    private interface Time {
        SentTime of(ResultSet row) throws SQLException;
    }

    private Map<String, SentTime> times(String query, Set<String> reports, Time time) {
        var numbers = reports.stream().filter(report -> report.matches("\\d{1,9}")).map(Integer::valueOf).toList();
        var times = new HashMap<String, SentTime>();
        if (numbers.isEmpty()) return times;
        database.query(query, new MapSqlParameterSource("reports", numbers), row -> {
            var sent = time.of(row);
            if (sent != null && sent.year() > 1) times.put(row.getString(1), sent);
        });
        return times;
    }

    /** The seventh field of the first segment, which also names the character between the fields. */
    static SentTime sent(String stored) {
        if (stored == null) return null;
        // Some are stored in lines, and four letters belong together.
        var letters = StringUtils.deleteWhitespace(stored);
        try {
            var message = new String(Base64.getDecoder().decode(letters.substring(0, letters.length() - letters.length() % 4)), StandardCharsets.ISO_8859_1);
            int start = message.indexOf("MSH") + 3;
            if (start < 3 || start == message.length()) return null;
            var fields = message.substring(start).split(Pattern.quote(message.substring(start, start + 1)), 8);
            var raw = fields.length > 6 ? fields[6].split("[\\r\\n^]", 2)[0].strip() : "";
            var time = TIMESTAMP.matcher(raw);
            if (!time.matches()) return null;
            int nanos = time.group(3) == null ? 0 : Integer.parseInt(StringUtils.rightPad(time.group(3), 9, '0'));
            var local = LocalDateTime.parse(time.group(1) + Objects.requireNonNullElse(time.group(2), "00"), SECOND).withNano(nanos);
            return time.group(4) == null ? SentTime.of(local) : SentTime.of(OffsetDateTime.of(local, ZoneOffset.of(time.group(4))));
        } catch (IllegalArgumentException | DateTimeException _) {
            return null;
        }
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
