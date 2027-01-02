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
 */
package io.github.carlos_emr.carlos.chartspace;

import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Loads one ChartSpace block for a patient (#4349).
 *
 * <p>A block is one box on the chart page: Allergies, Medications and so on. Adding a block means
 * adding one Spring-managed implementation of this interface, plus its renderer in
 * {@code js/chartspace/}; {@link ChartSpaceBlockResolver} finds every implementation and
 * {@link ChartSpaceBlockController} serves them all at {@code encounter/chartspace/block?id=...}.</p>
 *
 * <p>Contract for implementations:</p>
 * <ul>
 *   <li>The caller has already passed {@link ChartSpaceRequestValidator} for this patient
 *       ({@code _eChart}, {@code _demographic}, patient-record and program-domain access).</li>
 *   <li>Check the block's own security object for this patient first, and answer
 *       {@link BlockStatus#NO_ACCESS} without reading any data when it is missing. "No access" is
 *       never shown as "empty".</li>
 *   <li>Read only; never change data.</li>
 * </ul>
 *
 * @since 2026-11-30
 */
public interface ChartSpaceBlockLoader {

    /**
     * @return the block's id: the {@code id} request parameter, the key the page's renderer and
     *         layout use, and lower camel case ({@code allergies}, {@code medications})
     */
    String blockId();

    /**
     * @param info          the signed-in user
     * @param demographicNo the validated patient number
     * @return the block's data; never {@code null}
     */
    ChartSpaceBlockData load(LoggedInInfo info, int demographicNo);

    /**
     * Loads the block for a request. The shared endpoint calls this; a block that needs the chart's
     * program ({@link #needsProgram()}) overrides it to read {@link ChartSpaceBlockContext#programId()}.
     *
     * @param context the user and patient of the request, and the program when it is needed
     * @return the block's data; never {@code null}
     */
    default ChartSpaceBlockData load(ChartSpaceBlockContext context) {
        return load(context.loggedInInfo(), context.demographicNo());
    }

    /**
     * @return {@code true} for a block whose legacy box filters by the chart's CAISI program (the
     *         history boxes, the issue lists); the endpoint then resolves the program into
     *         {@link ChartSpaceBlockContext#programId()}, which costs database reads, so other
     *         blocks do not ask for it
     */
    default boolean needsProgram() {
        return false;
    }
}
