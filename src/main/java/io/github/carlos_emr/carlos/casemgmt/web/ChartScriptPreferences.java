/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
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
package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferences;

/**
 * Provider display flags passed to {@code casemgmt/caseManagementScript.jspf}.
 *
 * @param showFamilyDoctor    boolean whether the Family Doctor navbar panel is shown
 * @param showReferringDoctor boolean whether the Referring Doctor navbar panel is shown
 * @since 2027-01-01
 */
public record ChartScriptPreferences(boolean showFamilyDoctor, boolean showReferringDoctor) {

    /** Request attribute name read by {@code casemgmt/caseManagementScript.jspf}. */
    public static final String ATTRIBUTE = "chartScriptPrefs";

    /**
     * Converts resolved display preferences into the script fragment flags.
     *
     * @param preferences EchartDisplayPreferences resolved provider preferences
     * @return ChartScriptPreferences immutable preference flags
     */
    public static ChartScriptPreferences from(EchartDisplayPreferences preferences) {
        if (preferences == null) {
            return new ChartScriptPreferences(false, false);
        }
        return new ChartScriptPreferences(preferences.showFamilyDoctor(), preferences.showReferringDoctor());
    }
}
