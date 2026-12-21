/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; version 3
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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform.viewmodel;

import java.util.List;

/**
 * Immutable ViewModel for the scriptlet-free {@code efmformapconfig_lookup.jsp} hidden-input
 * fragment.
 *
 * <p>Exposes JavaBean getters alongside record accessors for Jakarta EL compatibility.</p>
 *
 * @param lookupType        requested {@code oscarAPCacheLookupType}, coalesced to {@code ""}
 * @param entries           ordered key/value entries to emit as hidden inputs
 * @param unresolvedKeysCsv comma-joined unresolved key names, or {@code ""} when all succeeded
 * @since 2026-12-19
 */
public record ApConfigLookupViewModel(
        String lookupType,
        List<Entry> entries,
        String unresolvedKeysCsv) {

    /**
     * Compact constructor enforcing non-null defaults and defensive immutable copying.
     */
    public ApConfigLookupViewModel {
        lookupType = lookupType == null ? "" : lookupType;
        entries = entries == null ? List.of() : List.copyOf(entries);
        unresolvedKeysCsv = unresolvedKeysCsv == null ? "" : unresolvedKeysCsv;
    }

    /**
     * JavaBean getter for EL access to {@code lookupType}.
     *
     * @return non-null lookup type string
     */
    public String getLookupType() {
        return lookupType;
    }

    /**
     * JavaBean getter for EL iteration over {@code entries}.
     *
     * @return unmodifiable ordered list of lookup entries
     */
    public List<Entry> getEntries() {
        return entries;
    }

    /**
     * JavaBean getter for EL access to {@code unresolvedKeysCsv}.
     *
     * @return comma-joined unresolved key names, or {@code ""}
     */
    public String getUnresolvedKeysCsv() {
        return unresolvedKeysCsv;
    }

    /**
     * JavaBean boolean getter indicating whether one or more keys failed to resolve.
     *
     * @return {@code true} when {@code unresolvedKeysCsv} is non-empty
     */
    public boolean isHasFailures() {
        return !unresolvedKeysCsv.isEmpty();
    }

    /**
     * Single ordered hidden-input key/value entry in an APCache lookup response.
     *
     * @param key   AP key name
     * @param value rendered field value (HTML-encoded for non-JSON APs, raw JSON for JSON APs)
     */
    public record Entry(String key, String value) {

        /**
         * Compact constructor coalescing null key/value to {@code ""}.
         */
        public Entry {
            key = key == null ? "" : key;
            value = value == null ? "" : value;
        }

        /**
         * JavaBean getter for EL access to {@code key}.
         *
         * @return non-null AP key name
         */
        public String getKey() {
            return key;
        }

        /**
         * JavaBean getter for EL access to {@code value}.
         *
         * @return non-null rendered value
         */
        public String getValue() {
            return value;
        }
    }
}
