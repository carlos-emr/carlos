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
 * One box's display settings in a ChartSpace layout (#4349). Every value has already been checked
 * by {@link ChartSpaceLayoutValidator}; a {@code null} means "the page default", and is left out of
 * the JSON so a stored layout only carries what was changed.
 *
 * @param mode    how the box is shown
 * @param rows    rows shown before the box says "6 of 18", 1 to 30, or {@code null} for the default
 * @param color   the heading colour as lower-case {@code #rrggbb}, or {@code null} for the box's own
 * @param text    the text size, one of {@code sm}, {@code lg}, {@code xl}, or {@code null} for the default
 * @param bold    {@code true} for a bold heading, otherwise {@code null}
 * @since 2026-12-03
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ChartSpaceBoxSettings(ChartSpaceBoxMode mode, Integer rows, String color, String text, Boolean bold) {

    /** A box with nothing changed. */
    public static final ChartSpaceBoxSettings DEFAULT = new ChartSpaceBoxSettings(ChartSpaceBoxMode.AUTO, null, null, null, null);

    public ChartSpaceBoxSettings {
        mode = mode == null ? ChartSpaceBoxMode.AUTO : mode;
    }

    /** @param mode the mode, with every other setting at its default */
    public static ChartSpaceBoxSettings of(ChartSpaceBoxMode mode) {
        return new ChartSpaceBoxSettings(mode, null, null, null, null);
    }

    /** @return whether nothing differs from {@link #DEFAULT}, so the box need not be stored */
    @JsonIgnore
    public boolean isDefault() {
        return equals(DEFAULT);
    }
}
