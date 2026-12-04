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
package io.github.carlos_emr.carlos.chartspace;

import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * What a ChartSpace block is loaded for: the signed-in user, the validated patient, the user's
 * role names as the legacy eChart passes them to its role-based checks, and the chart's CAISI
 * program for blocks that filter by it.
 *
 * @param loggedInInfo  the signed-in user
 * @param demographicNo the validated patient number
 * @param roleNames     the session's {@code userrole} and {@code user} joined by a comma, exactly as
 *                      {@code EctDisplayAction.getRoleNames} builds them for the legacy object
 *                      privilege checks; never {@code null}
 * @param programId     the chart's program ({@code ChartProgramContext.resolveForPrint}): resolved
 *                      only for a loader whose {@link ChartSpaceBlockLoader#needsProgram()} is true,
 *                      otherwise {@code null}. "0" or {@code null} means no program filter.
 * @since 2026-11-30
 */
public record ChartSpaceBlockContext(LoggedInInfo loggedInInfo, int demographicNo, String roleNames, String programId) {

    public ChartSpaceBlockContext {
        roleNames = roleNames == null ? "" : roleNames;
    }

    /** A context for a block that does not filter by program. */
    public ChartSpaceBlockContext(LoggedInInfo loggedInInfo, int demographicNo, String roleNames) {
        this(loggedInInfo, demographicNo, roleNames, null);
    }
}
