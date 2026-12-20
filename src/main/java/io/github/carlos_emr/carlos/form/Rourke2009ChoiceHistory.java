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
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.form.model.FormRourke2009;
import io.github.carlos_emr.carlos.form.structured.service.RehabSubmission;
import jakarta.persistence.Column;

import java.beans.Introspector;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

/** Carry untouched physical flags forward in the legacy, full-post 2009 editor. */
final class Rourke2009ChoiceHistory {
    private static final Set<String> CONTROLS = formControls();
    private static final Map<String, String> OLD_BINDINGS = Map.of(
            "p3_introCowMilk9mOk", "p3_cereal9mOk",
            "p3_introCowMilk9mOkConcerns", "p3_cereal9mOkConcerns");

    private Rourke2009ChoiceHistory() {}

    // Reuse the legacy entity's physical names without materializing nullable values as primitives.
    // The BC-only flags and three columns with no editor must never be supplied by the browser.
    private static Set<String> formControls() {
        var result = new HashSet<String>();
        for (var method : FormRourke2009.class.getDeclaredMethods()) {
            if (method.getReturnType() != byte.class || !method.getName().startsWith("get")) continue;
            var column = method.getAnnotation(Column.class);
            result.add(column == null ? Introspector.decapitalize(method.getName().substring(3)) : column.name());
        }
        result.removeAll(Set.of("p2_liquids6mNo", "p3_reachesNo", "p3_reachesOk"));
        return Set.copyOf(result);
    }

    /** Only the exact current revision on the authorized chart can supply missing form controls. */
    static Map<String, Integer> retained(Connection connection, Properties posted) throws SQLException {
        int patient = identifier(posted.getProperty("demographic_no"));
        String id = posted.getProperty("ID");
        String selected = posted.getProperty("formId");
        int source = identifier(selected == null || selected.isEmpty() ? id : selected);
        if (patient == 0 || id != null && identifier(id) != source) throw new RehabSubmission.Stale();
        if (source == 0) return Map.of();

        try (var query = connection.prepareStatement("""
                SELECT * FROM formRourke2009
                WHERE demographic_no = ? AND ID = ?
                  AND ID = (SELECT MAX(ID) FROM formRourke2009 WHERE demographic_no = ?)
                """)) {
            query.setInt(1, patient);
            query.setInt(2, source);
            query.setInt(3, patient);
            try (var row = query.executeQuery()) {
                if (!row.next()) throw new RehabSubmission.Stale();
                return preservedValues(row, posted);
            }
        }
    }

    private static int identifier(String raw) {
        if ("-1".equals(raw) || "0".equals(raw)) return 0;
        if (raw == null || !raw.matches("[1-9][0-9]{0,9}")) throw new RehabSubmission.Stale();
        long value = Long.parseLong(raw);
        if (value > Integer.MAX_VALUE) throw new RehabSubmission.Stale();
        return (int) value;
    }

    private static Map<String, Integer> preservedValues(ResultSet row, Properties posted) throws SQLException {
        String marker = posted.getProperty("__clearedChoices");
        var cleared = new HashSet<String>();
        if (marker != null && !marker.isEmpty()) cleared.addAll(Arrays.asList(marker.split(" ", -1)));
        var submitted = new HashSet<>(posted.stringPropertyNames());
        submitted.retainAll(CONTROLS);
        var retained = new HashMap<String, Integer>();
        var metadata = row.getMetaData();
        for (int i = 1; i <= metadata.getColumnCount(); i++) {
            if (!FrmRecordHelp.isBooleanColumnType(metadata.getColumnTypeName(i))) continue;
            String key = metadata.getColumnName(i);
            int value = row.getInt(i);
            Integer raw = row.wasNull() ? null : value;
            String answer = posted.getProperty(key);
            submitted.remove(key);
            if (marker == null) checkOriginalBinding(row, key, raw, answer != null);
            if (keep(key, raw, answer, cleared.remove(key), marker == null)) {
                retained.put(key, raw);
            }
        }
        if (!cleared.isEmpty() || !submitted.isEmpty()) throw new RehabSubmission.Stale();
        return retained;
    }

    // Older Guide III windows displayed the cereal answers in two milk controls. A changed answer
    // matching that display is ambiguous. An edit away from it is an intentional change.
    private static void checkOriginalBinding(ResultSet row, String key, Integer raw, boolean checked) throws SQLException {
        var displayed = OLD_BINDINGS.get(key);
        if (displayed != null && checked != Integer.valueOf(1).equals(raw) && checked == (row.getInt(displayed) == 1)) {
            throw new RehabSubmission.Stale();
        }
    }

    private static boolean keep(String key, Integer raw, String posted, boolean cleared, boolean oldWindow) {
        boolean selected = Integer.valueOf(1).equals(raw);
        boolean unknown = raw != null && !selected && raw != 0;
        if (!CONTROLS.contains(key) || unknown) {
            refuseIf(cleared || posted != null);
            return true;
        }
        if (cleared) {
            refuseIf(!selected || posted != null);
            return false;
        }
        if (posted == null) return !oldWindow || !selected;
        refuseIf(!"on".equals(posted) && !"checked='checked'".equals(posted));
        // A pre-upgrade window cannot distinguish a displayed hint from a deliberate new selection.
        refuseIf(oldWindow && !selected && key.endsWith("NotDiscussed"));
        return false;
    }

    private static void refuseIf(boolean ambiguous) {
        if (ambiguous) throw new RehabSubmission.Stale();
    }
}
