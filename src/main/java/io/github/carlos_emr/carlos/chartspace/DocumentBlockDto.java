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
 * JSON of the ChartSpace Documents block:
 * {@code {"status":"OK"|"EMPTY"|"NO_ACCESS","items":[...]}}, newest observation date first,
 * undated documents last, as the legacy eChart box lists them.
 *
 * @param status the block's load status
 * @param items  the documents, empty unless {@code status} is OK
 * @since 2026-11-30
 */
public record DocumentBlockDto(BlockStatus status, List<Item> items) implements ChartSpaceBlockData {

    public DocumentBlockDto {
        items = status == BlockStatus.OK && items != null ? List.copyOf(items) : List.of();
    }

    /**
     * One document.
     *
     * @param description the document's description, as stored
     * @param type        its document type, empty when it has none
     * @param date        its observation date (yyyy-MM-dd), empty when it has none
     * @param urgent      flagged urgent
     * @param abnormal    flagged abnormal
     * @param path        the legacy viewer that opens it, relative to the application
     */
    public record Item(String description, String type, String date, boolean urgent, boolean abnormal, String path) {

        public Item {
            description = description == null ? "" : description;
            type = type == null ? "" : type;
            date = date == null ? "" : date;
            path = path == null ? "" : path;
        }
    }
}
