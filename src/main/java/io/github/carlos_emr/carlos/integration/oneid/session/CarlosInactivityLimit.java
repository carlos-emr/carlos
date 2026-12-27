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
package io.github.carlos_emr.carlos.integration.oneid.session;

import io.github.carlos_emr.CarlosProperties;

/**
 * The inactivity limit of a CARLOS session, {@code INACTIVITY_LIMIT_MINS}, as {@code LoginFilter}
 * applies it: 60 minutes when the property is not set. A session opened with ONE ID follows the
 * same limit as one opened with a password.
 *
 * @since 2026-12-24
 */
public final class CarlosInactivityLimit {

    /** The limit in minutes when the property is not set or is not a positive whole number. */
    public static final int DEFAULT_MINUTES = 60;

    private static final String PROPERTY = "INACTIVITY_LIMIT_MINS";

    private CarlosInactivityLimit() {
    }

    /** @return long the limit in seconds; read on every call, as the other readers of the property do */
    public static long seconds() {
        return minutes(CarlosProperties.getInstance().getProperty(PROPERTY)) * 60L;
    }

    /**
     * @param setting String the property's text, or {@code null}
     * @return int the limit in minutes, always positive
     */
    public static int minutes(String setting) {
        if (setting != null && !setting.isBlank()) {
            try {
                int minutes = Integer.parseInt(setting.trim());
                if (minutes > 0) {
                    return minutes;
                }
            } catch (NumberFormatException notANumber) {
                return DEFAULT_MINUTES;
            }
        }
        return DEFAULT_MINUTES;
    }
}
