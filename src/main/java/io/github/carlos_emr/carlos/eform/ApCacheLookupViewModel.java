/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.eform;

import java.util.List;

/**
 * Immutable ViewModel for the scriptlet-free {@code efmformapconfig_lookup.jsp} hidden-input
 * fragment consumed by {@code APCache.js}.
 *
 * @param lookupType requested {@code oscarAPCacheLookupType} echoed back to {@code APCache.js}
 * @param entries ordered list of resolved {@code (name, value)} pairs
 * @param unresolvedKeysCsv comma-separated list of keys that failed to resolve, or {@code ""}
 * @since 2026-12-18
 */
public record ApCacheLookupViewModel(
        String lookupType,
        List<Entry> entries,
        String unresolvedKeysCsv) {

    public ApCacheLookupViewModel {
        lookupType = lookupType == null ? "" : lookupType;
        entries = entries == null ? List.of() : List.copyOf(entries);
        unresolvedKeysCsv = unresolvedKeysCsv == null ? "" : unresolvedKeysCsv;
    }

    public String getLookupType() {
        return lookupType;
    }

    public List<Entry> getEntries() {
        return entries;
    }

    public String getUnresolvedKeysCsv() {
        return unresolvedKeysCsv;
    }

    /**
     * Single key/value hidden input entry returned to {@code APCache.js}.
     *
     * @param name AP key name
     * @param value rendered output value
     */
    public record Entry(String name, String value) {
        public Entry {
            name = name == null ? "" : name;
            value = value == null ? "" : value;
        }

        public String getName() {
            return name;
        }

        public String getValue() {
            return value;
        }
    }
}
