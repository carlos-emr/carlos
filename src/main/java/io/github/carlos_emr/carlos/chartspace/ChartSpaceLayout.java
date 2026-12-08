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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A ChartSpace layout (#4349): where each box sits and how it is shown. This is the JSON the page
 * receives and the document stored in {@code chartspace_layout} for a clinic default or a
 * provider's own layout.
 *
 * <p>Regions are box ids in display order: the row above the notes ({@code top}, at most
 * {@link ChartSpaceLayoutValidator#TOP_MAX}), the left column and the right column. A box id is a
 * built-in block's id or the id of one of the layout's {@link #widgets()}. A box's mode (shown,
 * always shown, in "More boxes", off) and display settings are in {@link #boxes()}; a box with no
 * entry there has the defaults.</p>
 *
 * <p>Only {@link ChartSpaceLayoutValidator} builds a layout from outside data. The page checks it
 * again ({@code chartspace-layout.js normalizeLayout}), so neither side trusts the other.</p>
 *
 * <p>The page's own sizes (column widths, the height of the boxes above the notes and how many sit
 * side by side) are in {@link #sizes()}; a layout without them uses its preset's. The patient bar's
 * rows of {@link ChartSpaceHeaderItem items} are in {@link #header()}; a layout without them has
 * {@link ChartSpaceHeaderItem#DEFAULT_ROWS}.</p>
 *
 * <p>Format history: version 1 held the regions and a {@code hidden} list and was never stored;
 * version 2 replaced {@code hidden} with per-box modes and added box settings and widgets, and later
 * the optional {@code sizes} and {@code header}, which a version 2 layout stored before them simply
 * does not have.</p>
 *
 * @param version the format version, {@link #CURRENT_VERSION}
 * @param preset  the id of the {@link ChartSpacePreset} the layout started from, for its name
 * @param top     the boxes above the notes
 * @param left    the left column
 * @param right   the right column
 * @param boxes   settings of the boxes that differ from the defaults, by box id
 * @param widgets the layout's own widgets, by widget id
 * @param sizes   the page's sizes that differ from the preset's
 * @param header  the patient bar: 1 to {@link ChartSpaceHeaderItem#MAX_ROWS} rows of header item ids
 * @since 2026-11-30
 */
public record ChartSpaceLayout(int version, String preset, List<String> top, List<String> left, List<String> right,
                               Map<String, ChartSpaceBoxSettings> boxes, Map<String, ChartSpaceWidget> widgets,
                               ChartSpacePageSizes sizes, List<List<String>> header) {

    /** The format this code reads and writes. */
    public static final int CURRENT_VERSION = 2;

    public ChartSpaceLayout {
        top = top == null ? List.of() : List.copyOf(top);
        left = left == null ? List.of() : List.copyOf(left);
        right = right == null ? List.of() : List.copyOf(right);
        // Insertion order is kept so the stored JSON is stable from one save to the next.
        boxes = boxes == null ? Map.of() : java.util.Collections.unmodifiableMap(new LinkedHashMap<>(boxes));
        widgets = widgets == null ? Map.of() : java.util.Collections.unmodifiableMap(new LinkedHashMap<>(widgets));
        sizes = sizes == null ? ChartSpacePageSizes.DEFAULT : sizes;
        header = header == null || header.isEmpty() ? ChartSpaceHeaderItem.DEFAULT_ROWS
                : header.stream().map(List::copyOf).toList();
    }

    /** A layout with its preset's sizes and the default header. */
    public ChartSpaceLayout(int version, String preset, List<String> top, List<String> left, List<String> right,
                            Map<String, ChartSpaceBoxSettings> boxes, Map<String, ChartSpaceWidget> widgets) {
        this(version, preset, top, left, right, boxes, widgets, ChartSpacePageSizes.DEFAULT, null);
    }

    /**
     * A built-in layout: regions and box modes, no widgets.
     *
     * @param preset the preset's id
     * @param top    the boxes above the notes
     * @param left   the left column
     * @param right  the right column
     * @param modes  boxes whose mode is not {@link ChartSpaceBoxMode#AUTO}
     * @return a current-format layout
     */
    public static ChartSpaceLayout preset(String preset, List<String> top, List<String> left, List<String> right,
                                          Map<String, ChartSpaceBoxMode> modes) {
        return preset(preset, top, left, right, modes, Map.of());
    }

    /**
     * A preset with widgets of its own, such as Cardiology's latest test results.
     *
     * @param widgets the preset's widgets by id (w1, w2...), placed in the regions like any box
     * @return the layout; the validator still checks the widgets against the clinic, so a widget for
     *         a measurement type the clinic does not define is dropped
     */
    public static ChartSpaceLayout preset(String preset, List<String> top, List<String> left, List<String> right,
                                          Map<String, ChartSpaceBoxMode> modes, Map<String, ChartSpaceWidget> widgets) {
        Map<String, ChartSpaceBoxSettings> boxes = new LinkedHashMap<>();
        modes.forEach((id, mode) -> boxes.put(id, ChartSpaceBoxSettings.of(mode)));
        return new ChartSpaceLayout(CURRENT_VERSION, preset, top, left, right, boxes, new LinkedHashMap<>(widgets));
    }

    /**
     * @param id a box id
     * @return the box's settings, or {@link ChartSpaceBoxSettings#DEFAULT} when it has none
     */
    public ChartSpaceBoxSettings box(String id) {
        return boxes.getOrDefault(id, ChartSpaceBoxSettings.DEFAULT);
    }
}
