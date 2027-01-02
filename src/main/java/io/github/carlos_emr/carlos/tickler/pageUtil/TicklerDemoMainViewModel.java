/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications by CARLOS Contributors, 2026.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.tickler.pageUtil;

import java.util.List;

/**
 * Prepared data for {@code tickler/ticklerDemoMain.jsp}.
 *
 * @param demoview           patient view string echoed by forms ({@code "all"} when absent)
 * @param parentAjaxId       optional encounter panel id
 * @param updateParent       whether the opener encounter window should be notified
 * @param ticklerView        selected status filter ({@code A}, {@code C}, or {@code D})
 * @param xmlVdate           begin date filter
 * @param xmlAppointmentDate end date filter
 * @param showActionButtons  true when viewing non-deleted ticklers
 * @param beginCalendarUrl   calendar popup URL for the begin date
 * @param endCalendarUrl     calendar popup URL for the end date
 * @param addTicklerUrl      URL opening the Add Tickler popup, or {@code null} when no patient is loaded
 * @param customScriptPath   optional theme script path under {@code /js/custom/}, or {@code null} when absent
 * @param customScriptHideConReport theme script {@code hide-con-report} flag
 * @param customScriptCardswipe     theme script {@code cardswipe} flag
 * @param customScriptOceanHost     theme script {@code ocean-host} value
 * @param staleSelection     shared stale-selection notice model
 * @param rows               patient tickler rows in display order
 * @param settings           client settings for {@code js/tickler/ticklerDemoMain.js}
 * @since 2027-01-01
 */
public record TicklerDemoMainViewModel(
        String demoview,
        String parentAjaxId,
        String updateParent,
        String ticklerView,
        String xmlVdate,
        String xmlAppointmentDate,
        boolean showActionButtons,
        String beginCalendarUrl,
        String endCalendarUrl,
        String addTicklerUrl,
        String customScriptPath,
        String customScriptHideConReport,
        String customScriptCardswipe,
        String customScriptOceanHost,
        StaleTicklerSelectionViewModel staleSelection,
        List<Row> rows,
        Settings settings) {

    public TicklerDemoMainViewModel {
        rows = List.copyOf(rows);
    }

    /**
     * One tickler row in the patient tickler list.
     *
     * @param id              tickler identifier
     * @param demographicNo   patient identifier
     * @param cellClass       row CSS class ({@code lilac}, {@code white}, {@code lilacRed}, or {@code whiteRed})
     * @param statusCode      status enum name for {@code data-rendered-status}
     * @param statusLabel     human-readable status text
     * @param priority        priority name
     * @param demographicName patient {@code Last, First} label
     * @param doctorName      MRP formatted name
     * @param serviceDate     service date ({@code yyyy-MM-dd})
     * @param updateDate      update date ({@code yyyy-MM-dd})
     * @param assignedToName  assigned provider formatted name
     * @param message         tickler message
     * @param editUrl         edit popup URL, or {@code null} when editing is disabled
     * @param demographicUrl  demographic edit popup URL
     * @param attachments     attachment link entries
     * @param comments        visible comment rows (empty when editing is disabled)
     */
    public record Row(
            int id,
            int demographicNo,
            String cellClass,
            String statusCode,
            String statusLabel,
            String priority,
            String demographicName,
            String doctorName,
            String serviceDate,
            String updateDate,
            String assignedToName,
            String message,
            String editUrl,
            String demographicUrl,
            List<Attachment> attachments,
            List<CommentRow> comments) {
        public Row {
            attachments = List.copyOf(attachments);
            comments = List.copyOf(comments);
        }
    }

    /**
     * One attachment marker rendered inside a tickler message cell.
     *
     * @param displayName attachment title for viewable items
     * @param url         viewer URL, or {@code null} when restricted or unresolvable
     * @param viewable    true when the reader may view this attachment
     */
    public record Attachment(String displayName, String url, boolean viewable) {
    }

    /**
     * One historical comment row rendered below its tickler.
     *
     * @param cellClass    matching cell CSS class
     * @param providerName formatted author name, or empty when orphaned
     * @param dateOrTime   time if updated today, otherwise date
     * @param message      comment text
     */
    public record CommentRow(String cellClass, String providerName, String dateOrTime, String message) {
    }

    /**
     * Client settings serialized to {@code js/tickler/ticklerDemoMain.js}.
     *
     * @param contextPath     application context path
     * @param parentAjaxId    optional encounter panel id
     * @param updateParent    whether the opener window should be notified on load
     * @param noteGetUrl      GET endpoint loading an existing tickler note
     * @param noteSaveUrl     POST endpoint saving a tickler note
     * @param confirmDeleteText localized confirmation prompt for Delete
     * @param noteSaveFailedText localized alert text when saving a note fails
     * @param completeAction  form action path for Complete Selected
     * @param deleteAction    form action path for Delete Selected
     */
    public record Settings(
            String contextPath,
            String parentAjaxId,
            String updateParent,
            String noteGetUrl,
            String noteSaveUrl,
            String confirmDeleteText,
            String noteSaveFailedText,
            String completeAction,
            String deleteAction) {
    }
}
