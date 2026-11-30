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
 * JSON of the ChartSpace Labs block:
 * {@code {"status":"OK"|"EMPTY"|"NO_ACCESS","items":[...]}}, the latest version of each lab in the
 * legacy eChart box's order.
 *
 * @param status the block's load status
 * @param items  the labs, empty unless {@code status} is OK
 * @since 2026-11-30
 */
public record LabBlockDto(BlockStatus status, List<Item> items) implements ChartSpaceBlockData {

    public LabBlockDto {
        items = status == BlockStatus.OK && items != null ? List.copyOf(items) : List.of();
    }

    /**
     * One lab.
     *
     * @param name     its label, else its discipline
     * @param date     its service date (yyyy-MM-dd), empty when unknown
     * @param abnormal flagged abnormal
     * @param unread   not yet opened by the signed-in provider (the legacy box's {@code *name*})
     * @param path     the legacy viewer that opens it, relative to the application
     */
    public record Item(String name, String date, boolean abnormal, boolean unread, String path) {

        public Item {
            name = name == null ? "" : name;
            date = date == null ? "" : date;
            path = path == null ? "" : path;
        }
    }
}
