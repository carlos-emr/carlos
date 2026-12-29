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
package io.github.carlos_emr.carlos.form.engine.lifecycle;

import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord;
import java.time.ZoneId;

/**
 * One saved record loaded solely for read-only export without creating a session editor or running open-time operations.
 *
 * @param plan presentation definition (primary or alternate) that owns the record
 * @param record stored record content
 * @param zone time zone of the site used for timestamps in the export
 * @param amended a completed revision whose answers differ from the previous completed revision of this instance
 */
public record ExportedForm(FormPlan plan, StoredRecord record, ZoneId zone, boolean amended) {
    /** A record with no known amendment. */
    public ExportedForm(FormPlan plan, StoredRecord record, ZoneId zone) {
        this(plan, record, zone, false);
    }
}
