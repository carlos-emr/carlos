/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2026 CARLOS EMR Project. All Rights Reserved.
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
 */
package io.github.carlos_emr.carlos.prescript.util;

import io.github.carlos_emr.CarlosProperties;

/**
 * Rx settings in the CARLOS properties file, read under their {@code prescript.} name and, when that
 * is not set, under the {@code rx.} name installations carried over from OSCAR use (issue #4797).
 *
 * <p>The namespace cleanup a08586ca65 renamed {@code rx.policy} and {@code rx.default_instruction} to
 * {@code prescript.*} along with the packages. Reading only the new names silently ignored every
 * existing setting, so both are read, the new one first. A blank new name counts as unset, so a template
 * line such as {@code prescript.policy=} cannot switch off an installation's {@code rx.policy}.</p>
 *
 * @since 2026-10-16
 */
final class RxSettings {

    static final String PREFIX = "prescript.";
    static final String LEGACY_PREFIX = "rx.";

    private RxSettings() {
    }

    /**
     * @param name the setting without its prefix, for example {@code policy}
     * @return the {@code prescript.<name>} value unless it is blank, else the {@code rx.<name>} value,
     *         else {@code null}
     */
    static String get(String name) {
        CarlosProperties properties = CarlosProperties.getInstance();
        String value = properties.getProperty(PREFIX + name);
        return value != null && !value.isBlank() ? value : properties.getProperty(LEGACY_PREFIX + name);
    }
}
