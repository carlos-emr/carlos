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

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * The sizes of a ChartSpace page's regions (#4349), set in the layout editor by dragging the edges
 * or typing a number. Every value has already been checked by {@link ChartSpaceLayoutValidator}; a
 * {@code null} means "the preset's own size" (chartspace.css), and is left out of the JSON.
 *
 * @param left       the left column's width, percent of the page, {@link #MIN_WIDTH} to {@link #MAX_WIDTH}
 * @param right      the right column's width, the same range; the two together leave the notes at
 *                   least {@link #MIN_MAIN} percent
 * @param topRows    the height of the boxes above the notes, in rows of text, {@link #MIN_TOP_ROWS} to
 *                   {@link #MAX_TOP_ROWS}; {@code null} lets each box show its own rows, as before
 * @param topColumns how many boxes sit side by side above the notes, 1 to {@link #MAX_TOP_COLUMNS};
 *                   {@code null} for two, as on the legacy eChart
 * @param leftColumn  {@code false} when the left column is switched off: it is never shown and takes
 *                    no width, and its boxes are in "More boxes" until it is switched on again (they
 *                    keep their places); {@code null} when it is on, the only other value stored
 * @param rightColumn the same for the right column
 * @since 2026-12-08
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ChartSpacePageSizes(Integer left, Integer right, Integer topRows, Integer topColumns,
                                  Boolean leftColumn, Boolean rightColumn) {

    /** The narrowest a side column may be, in percent of the page. */
    public static final int MIN_WIDTH = 10;
    /** The widest a side column may be, in percent of the page. */
    public static final int MAX_WIDTH = 40;
    /** The least the notes keep between the two columns, in percent of the page. */
    public static final int MIN_MAIN = 30;
    /**
     * The lowest the area above the notes may be set, in rows: none, for a page with nothing there
     * (a box left there still shows its title bar and one row).
     */
    public static final int MIN_TOP_ROWS = 0;
    /** The highest the area above the notes may be set, in rows. */
    public static final int MAX_TOP_ROWS = 60;
    /** The most boxes side by side above the notes. */
    public static final int MAX_TOP_COLUMNS = 4;

    /** Every size the preset's own. */
    public static final ChartSpacePageSizes DEFAULT = new ChartSpacePageSizes(null, null, null, null, null, null);

    /** Sizes without the columns switched on or off, as a layout stored before they could be. */
    public ChartSpacePageSizes(Integer left, Integer right, Integer topRows, Integer topColumns) {
        this(left, right, topRows, topColumns, null, null);
    }

    /** @return whether nothing differs from {@link #DEFAULT} */
    @JsonIgnore
    public boolean isDefault() {
        return equals(DEFAULT);
    }
}
