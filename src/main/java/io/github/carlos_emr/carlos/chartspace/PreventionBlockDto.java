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

import java.util.List;

/**
 * JSON of the ChartSpace Preventions block:
 * {@code {"status":"OK"|"EMPTY"|"NO_ACCESS"|"ERROR","items":[...]}}.
 *
 * <p>Items are in the legacy eChart's order: preventions with a warning first (in the clinic's
 * prevention list order), then the rest, undated ones first and the others newest first.</p>
 *
 * @param status the block's load status
 * @param items  the preventions, empty unless {@code status} is OK
 * @since 2026-11-30
 */
public record PreventionBlockDto(BlockStatus status, List<Item> items) implements ChartSpaceBlockData {

    public PreventionBlockDto {
        items = status == BlockStatus.OK && items != null ? List.copyOf(items) : List.of();
    }

    /** What the legacy box's symbol and colour say about one prevention. */
    public enum State {
        /** Due or overdue, by the decision support rules. */
        DUE,
        /** An imported record's date is not exact; the timing needs review before anything is shown. */
        TIMING_REVIEW,
        /** The saved name does not identify one catalogue concept. */
        CATALOGUE_REVIEW,
        /** The newest record has no recognised outcome. */
        STATUS_UNKNOWN,
        /** The newest record is up to date (or completed externally). */
        UP_TO_DATE,
        /** The patient declined. */
        DECLINED,
        /** The patient is ineligible. */
        INELIGIBLE,
        /** The newest record's result is pending. */
        PENDING,
        /** Nothing is recorded. */
        NOT_DOCUMENTED
    }

    /**
     * One prevention row.
     *
     * @param name        the prevention's name from the clinic's prevention list
     * @param description its longer description, the legacy box's tooltip
     * @param state       what the row's symbol and colour say
     * @param date        the newest record's date (yyyy-MM-dd), or empty when there is none or
     *                    its timing needs review
     */
    public record Item(String name, String description, State state, String date) {

        public Item {
            name = name == null ? "" : name;
            description = description == null ? "" : description;
            date = date == null ? "" : date;
        }
    }
}
