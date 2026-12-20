/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.commn.model.enumerator;

/**
 * Canonical active key names stored in the {@code demographicExt} table.
 *
 * @since 2026-12-19
 */
public enum DemographicExtKey {

    /** Demographic extension key identifying the patient's midwife provider. */
    MIDWIFE("midwife"),

    /** Demographic extension key identifying the patient's nurse provider. */
    NURSE("nurse"),

    /** Demographic extension key identifying the patient's resident provider. */
    RESIDENT("resident");

    private final String key;

    DemographicExtKey(String key) {
        this.key = key;
    }

    /**
     * Returns the exact {@code key_val} database string stored in {@code demographicExt}.
     *
     * @return String the canonical extension key value
     */
    public String getKey() {
        return key;
    }
}
