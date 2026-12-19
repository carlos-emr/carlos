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

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Closed storage routing for sparse-flag editions. Only these compiled identifiers
 * may enter SQL. Clinical definitions cannot name tables or choose a discriminator.
 */
enum RourkeEdition {
    GUIDE_2017("2017", RourkeSchema.TYPES, RourkeSchema.NOTES, 1505, 435),
    GUIDE_2020("2020", RourkeSchema.columns2020(), Set.of(), 1551, 451);

    private static final String ARCHIVED = "archived";

    final String year;
    final String form;
    final String table;
    final String view;
    final Map<String, String> types;
    final List<String> insert;
    final Set<String> noteKeys;
    final int fields;
    final int groups;

    RourkeEdition(String year, Map<String, String> types, Set<String> noteKeys, int fields, int groups) {
        this.year = year;
        this.form = "Rourke" + year;
        this.table = "form" + form;
        this.view = "formrourke" + year + "complete";
        this.types = types;
        this.insert = types.keySet().stream().sorted()
                .filter(key -> !"ID".equals(key) && !"formEdited".equals(key)).toList();
        this.noteKeys = noteKeys;
        this.fields = fields;
        this.groups = groups;
    }

    boolean preserved(String key) {
        return RourkeSchema.HIDDEN.contains(key) || ARCHIVED.equals(key) || key.startsWith("p5_");
    }

    boolean archived(Map<String, String> columns) {
        return types.containsKey(ARCHIVED) && !"0".equals(columns.get(ARCHIVED));
    }
}
