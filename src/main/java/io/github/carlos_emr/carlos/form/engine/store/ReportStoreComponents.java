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

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

/**
 * Import just the directory and mapping services into a standalone reader. Ledger and revision DAOs remain
 * private to the directory, so there is no save, receipt writer, draft or delivery service to call.
 */
@Import({FormPersistence.class, LiveTableLoader.class, SourceInventory.class, CapturedRecordReader.class})
public class ReportStoreComponents {
    @Bean
    public RecordDirectory recordDirectory(FormPersistence persistence, LiveTableLoader tables, SourceInventory inventory) {
        return new RecordDirectoryDao(persistence, tables, inventory, new RevisionDao(persistence),
                new ReleaseDao(persistence), new FormLedgerDao(persistence, inventory));
    }
}
