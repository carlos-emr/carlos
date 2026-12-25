/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.chartspace;

import io.github.carlos_emr.carlos.provider.web.CppPreferencesUIBean;

/**
 * A provider's eChart "CPP preferences" (Preferences, the details shown beside CPP items and
 * medications), read as the legacy boxes read them (#4349). An interface so tests can supply them.
 *
 * @since 2026-12-11
 */
@FunctionalInterface
public interface ChartSpaceCppPreferences {

    /** The legacy read: the provider's stored preferences, in effect only when switched on. */
    ChartSpaceCppPreferences LEGACY = providerNo -> {
        CppPreferencesUIBean preferences = new CppPreferencesUIBean(providerNo);
        preferences.loadValues();
        return "on".equals(preferences.getEnable()) ? preferences : null;
    };

    /**
     * @param providerNo the signed-in provider
     * @return their preferences, or {@code null} when they have switched them off
     * @throws RuntimeException when the stored preferences cannot be read; the loaders treat the
     *         details as optional and show their rows without them
     */
    CppPreferencesUIBean enabledFor(String providerNo);
}
