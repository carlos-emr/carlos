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
package io.github.carlos_emr.carlos.form.structured.rourke;

import io.github.carlos_emr.carlos.form.model.BooleanValueForm;
import io.github.carlos_emr.carlos.form.model.FormRourke2017;
import io.github.carlos_emr.carlos.form.model.FormRourke2020;
import io.github.carlos_emr.carlos.form.structured.persistence.TransactionalFormTables;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter.StorageUnavailable;
import io.github.carlos_emr.carlos.form.structured.service.RehabSubmission;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Set;

/** Shared concurrency checks for the two legacy editors that persist sparse choices. */
public final class LegacyRourkeRevision {

    private LegacyRourkeRevision() {}

    /**
     * Acquire the same patient and latest-row locks as the installed editor, on the DAO's own connection.
     * The caller must keep the transaction open through the parent and choice inserts.
     *
     * @param connection the writable transaction used for the append
     * @param draft the new entity built from this submission
     * @param submitted the editor's most recently acknowledged formId, or an explicit new-visit sentinel
     * @throws SQLException if a locking read fails
     */
    public static void requireCurrent(Connection connection, BooleanValueForm draft, String submitted) throws SQLException {
        RourkeEdition edition = switch (draft) {
            case FormRourke2017 _ -> RourkeEdition.GUIDE_2017;
            case FormRourke2020 _ -> RourkeEdition.GUIDE_2020;
            default -> throw new IllegalArgumentException("Unsupported Rourke edition");
        };
        Integer patient = draft.choiceOwner();
        if (patient == null || patient <= 0 || draft.getId() != null) throw new SecurityException("Invalid visit");
        int source = identifier(submitted);
        // Legacy writers append parent and choice rows only. They do not install or write native notes.
        if (!TransactionalFormTables.available(connection, Set.of("demographic", edition.table, "form_boolean_value"))) {
            throw new StorageUnavailable();
        }
        int latest = new RourkeStore(connection, edition).latest(patient, true);
        if (source > 0) verifyActive(connection, edition, patient, source, latest);
    }

    private static void verifyActive(Connection connection, RourkeEdition edition, int patient,
                                     int source, int latest) throws SQLException {
        if (source == latest && edition == RourkeEdition.GUIDE_2017) return;

        // The 2020 entity omits archived. Lock the exact physical row and never fall back to
        // the preceding visit if the most recent row was archived. A different chart is refused.
        try (var query = connection.prepareStatement(edition == RourkeEdition.GUIDE_2020
                ? "SELECT archived FROM formRourke2020 WHERE demographic_no=? AND ID=? FOR UPDATE"
                : "SELECT 0 FROM formRourke2017 WHERE demographic_no=? AND ID=? FOR UPDATE")) {
            query.setInt(1, patient);
            query.setInt(2, source);
            try (var rows = query.executeQuery()) {
                if (!rows.next()) throw new SecurityException("Exact form revision unavailable");
                if (source != latest || rows.getInt(1) != 0 || rows.wasNull()) throw new RehabSubmission.Stale();
            }
        }
    }

    /**
     * Parse a legacy chart or visit identifier. Only a visit may use the new-record sentinel.
     * The patient check in each writer requires a positive number.
     */
    public static int identifier(String submitted) {
        if ("0".equals(submitted) || "-1".equals(submitted)) return 0;
        if (submitted == null || !submitted.matches("[1-9]\\d{0,9}")) throw new RehabSubmission.Stale();
        long source = Long.parseLong(submitted);
        if (source > Integer.MAX_VALUE) throw new RehabSubmission.Stale();
        return (int) source;
    }
}
