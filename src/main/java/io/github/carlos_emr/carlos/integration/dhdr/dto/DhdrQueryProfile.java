/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dhdr.dto;

import java.util.Optional;

/**
 * The three search shapes Ontario Health has published for DHDR. The administrator selects one;
 * the name is stored in {@code dhdr_config.query_profile}.
 *
 * @since 2026-12-08
 */
public enum DhdrQueryProfile {

    /** The current consumer statement (2025): a Bundle search with {@code composition.*} parameters. */
    DOCUMENT_BUNDLE_2025,

    /** The 2023 statement: a Bundle search with the shorter parameter names. */
    DOCUMENT_BUNDLE_2023,

    /** The older statement: a search on MedicationDispense itself. */
    MEDICATION_DISPENSE_LEGACY;

    /**
     * @return boolean whether this shape asks DHDR for the most recent events first
     *         ({@code _sort=-whenprepared}). The older shapes name no sort, so when a search stops
     *         early the events it did not read may be recent ones.
     */
    public boolean asksNewestFirst() {
        return this == DOCUMENT_BUNDLE_2025;
    }

    /**
     * @param code String a stored profile name
     * @return Optional&lt;DhdrQueryProfile&gt; the profile, or empty for a name this release does not know
     */
    public static Optional<DhdrQueryProfile> fromCode(String code) {
        if (code == null) {
            return Optional.empty();
        }
        String trimmed = code.trim();
        for (DhdrQueryProfile profile : values()) {
            if (profile.name().equals(trimmed)) {
                return Optional.of(profile);
            }
        }
        return Optional.empty();
    }
}
