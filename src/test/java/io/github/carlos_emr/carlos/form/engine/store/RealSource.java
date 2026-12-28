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
package io.github.carlos_emr.carlos.form.engine.store;

import com.fasterxml.jackson.databind.JsonNode;

/** Replaces what the site says about one of its real sources for the time of a test. */
final class RealSource implements AutoCloseable {
    private final StoreDatabase database;
    private final String key;

    /** @param inventory describes the source {@code key} and no other one */
    RealSource(StoreDatabase database, String key, JsonNode inventory) {
        this.database = database;
        this.key = key;
        database.sql("CREATE TEMPORARY TABLE kept_source AS SELECT * FROM native_form_source WHERE source_key = ?", key);
        try {
            database.sql("DELETE FROM native_form_source WHERE source_key = ?", key);
            database.grant(inventory);
        } catch (RuntimeException failure) {
            close();
            throw failure;
        }
    }

    @Override
    public void close() {
        database.sql("DELETE FROM native_form_source WHERE source_key = ?", key);
        database.sql("INSERT INTO native_form_source SELECT * FROM kept_source");
    }
}
