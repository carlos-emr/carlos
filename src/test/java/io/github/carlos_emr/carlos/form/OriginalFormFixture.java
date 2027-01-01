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
package io.github.carlos_emr.carlos.form;

import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.store.RecordDirectory;
import java.util.List;

/** A site with no engine records or installed forms. Exercise the real guard and insert together. */
public final class OriginalFormFixture {
    private OriginalFormFixture() { }

    public static OriginalFormTable writableTables() {
        var records = mock(RecordDirectory.class);
        lenient().when(records.sources()).thenReturn(List.of());
        return new OriginalFormTable(records, mock(FormCatalog.class));
    }
}
