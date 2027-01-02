/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 * <p>
 * Modifications made by Magenta Health in 2024.
 *
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications by CARLOS Contributors, 2026: rewritten from TicklerList2Action.java.
 */

package io.github.carlos_emr.carlos.tickler.service;

import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * One page of the list of ticklers. The names of the fields are those that the script of {@code ticklerMain.jsp} reads.
 *
 * @param draw            the number of the question, sent back unchanged
 * @param recordsTotal    the ticklers that the filter of the page finds
 * @param recordsFiltered those of them that contain the text of the search box
 * @param comments        by the number of the tickler, for those that have any
 */
public record TicklerListViewModel(int draw, int recordsTotal, int recordsFiltered, List<Row> data,
                                   Map<String, List<Comment>> comments) {

    /**
     * @param status  the letter that is stored
     * @param warning whether the tickler is overdue by the time that the clinic has set for a warning
     */
    public record Row(Integer id, String message, String serviceDate, String createDate, String status, String statusDesc,
                      String priority, Integer demographicNo, String demographicName, String creatorName,
                      String assigneeName, boolean warning, boolean hasComments, List<Link> links) {
    }

    /**
     * Something that is attached to a tickler. Of an item that the user may not open only the kind is known: no number
     * leaves the server.
     *
     * @param id       the number of the attachment
     * @param tableId  the number of the item
     * @param formName the name of an encounter form, if its number leads to one
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Link(String tableName, Integer id, Long tableId, String formName, Boolean restricted) {

        static Link closed(String tableName) {
            return new Link(tableName, null, null, null, Boolean.TRUE);
        }
    }

    /** @param updateDate the time of a comment of today, the day of an older one */
    public record Comment(Integer id, String message, String updateDate, String providerName,
                          @JsonProperty("isToday") boolean today) {
    }
}
