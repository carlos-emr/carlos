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
package io.github.carlos_emr.carlos.eform.apcache;

/**
 * Immutable single key-value entry emitted by the eForm APCache lookup view.
 *
 * @param key   the requested AP key name (never {@code null})
 * @param value the resolved AP value (never {@code null})
 * @since 2026-12-18
 */
public record ApCacheLookupEntry(String key, String value) {

    public ApCacheLookupEntry {
        key = key == null ? "" : key;
        value = value == null ? "" : value;
    }

    /** JavaBean accessor for JSP EL compatibility. */
    public String getKey() {
        return key;
    }

    /** JavaBean accessor for JSP EL compatibility. */
    public String getValue() {
        return value;
    }
}
