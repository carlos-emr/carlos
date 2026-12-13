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
 */
package io.github.carlos_emr.carlos.integration.dhdr.dto;

import java.util.Optional;

/**
 * How a search period is given (DHDR02.01, DHDR02.02). The name is what the page posts and what
 * {@code dhdr_config.default_search_mode} and the transaction log store.
 *
 * @since 2026-12-08
 */
public enum DhdrSearchMode {

    /** A number of days back from today. */
    DAYS_BACK,

    /** A first and a last day. */
    DATE_RANGE,

    /** Every event the repository holds. */
    ALL_EVENTS;

    /**
     * @param code String a posted or stored mode name
     * @return Optional&lt;DhdrSearchMode&gt; the mode, or empty for any other text
     */
    public static Optional<DhdrSearchMode> fromCode(String code) {
        if (code == null) {
            return Optional.empty();
        }
        String trimmed = code.trim();
        for (DhdrSearchMode mode : values()) {
            if (mode.name().equals(trimmed)) {
                return Optional.of(mode);
            }
        }
        return Optional.empty();
    }
}
