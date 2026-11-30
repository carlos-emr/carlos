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

import java.util.List;

/**
 * Where each ChartSpace block sits: the row above the notes ({@code top}, at most four), the left
 * and right columns, and the hidden panel. Lists are block ids in display order.
 *
 * <p>This is the layout format the page receives as JSON and the one a provider's own layout will
 * be stored in. The page re-validates it ({@code chartspace-layout.js normalizeLayout}): an id the
 * page has no block for is dropped, a duplicate keeps its first place, and a fifth top block moves
 * to the right column. {@code version} lets a stored layout be upgraded when the format changes.</p>
 *
 * @param version the format version, {@link #CURRENT_VERSION} for layouts written now
 * @param top     the blocks above the notes
 * @param left    the left column
 * @param right   the right column
 * @param hidden  blocks in the hidden panel
 * @since 2026-11-30
 */
public record ChartSpaceLayout(int version, List<String> top, List<String> left, List<String> right,
                               List<String> hidden) {

    /** The format this code writes. */
    public static final int CURRENT_VERSION = 1;

    public ChartSpaceLayout {
        top = top == null ? List.of() : List.copyOf(top);
        left = left == null ? List.of() : List.copyOf(left);
        right = right == null ? List.of() : List.copyOf(right);
        hidden = hidden == null ? List.of() : List.copyOf(hidden);
    }

    /** A current-format layout. */
    public static ChartSpaceLayout of(List<String> top, List<String> left, List<String> right, List<String> hidden) {
        return new ChartSpaceLayout(CURRENT_VERSION, top, left, right, hidden);
    }
}
