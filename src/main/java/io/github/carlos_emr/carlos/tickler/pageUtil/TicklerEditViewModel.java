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
 * Prepared data for {@code tickler/ticklerEdit.jsp}.
 *
 * @param ticklerNo            tickler identifier
 * @param versionParamName     hidden input name carrying the optimistic-concurrency token
 * @param ticklerVersion       optimistic-concurrency token computed from the loaded tickler
 * @param parentAjaxId         chart panel id to refresh after saving
 * @param demographicEditUrl   URL opening the patient edit popup
 * @param demographicLastName  patient last name
 * @param demographicFirstName patient first name
 * @param age                  formatted patient age
 * @param formattedDob         formatted patient date of birth
 * @param phone                home phone number
 * @param phone2               work phone number
 * @param cell                 cell phone number
 * @param chartNo              patient chart number
 * @param email                patient email address
 * @param originalMessage      initial tickler message
 * @param creatorName          creator display name, or provider number when no row exists
 * @param createDateText       formatted creation timestamp
 * @param comments             historical comment rows
 * @param suggestedTextUrl     URL opening the suggested-text editor popup
 * @param suggestedTexts       active suggested text options
 * @param statusCode           current status code ({@code A}, {@code C}, or {@code D})
 * @param priorityName         current priority name ({@code High}, {@code Normal}, or {@code Low})
 * @param assignees            selectable assignee options (includes inactive/missing current assignee first)
 * @param serviceDateText      current service date in {@code yyyy-MM-dd} format
 * @param attachments          prepared shared attachment panel and dialog model
 * @param settings             client configuration for {@code js/tickler/ticklerEdit.js}
 * @since 2027-01-01
 */
public record TicklerEditViewModel(
        int ticklerNo,
        String versionParamName,
        String ticklerVersion,
        String parentAjaxId,
        String demographicEditUrl,
        String demographicLastName,
        String demographicFirstName,
        String age,
        String formattedDob,
        String phone,
        String phone2,
        String cell,
        String chartNo,
        String email,
        String originalMessage,
        String creatorName,
        String createDateText,
        List<CommentRow> comments,
        String suggestedTextUrl,
        List<String> suggestedTexts,
        String statusCode,
        String priorityName,
        List<AssigneeOption> assignees,
        String serviceDateText,
        TicklerAttachmentsViewModel attachments,
        Settings settings) {

    public TicklerEditViewModel {
        comments = List.copyOf(comments);
        suggestedTexts = List.copyOf(suggestedTexts);
        assignees = List.copyOf(assignees);
    }

    /**
     * One historical tickler comment row.
     *
     * @param message      comment text
     * @param authorName   author display name, or empty when the provider row is missing
     * @param updateDate   formatted update timestamp
     */
    public record CommentRow(String message, String authorName, String updateDate) {
    }

    /**
     * One option in the assignee select list.
     *
     * @param providerNo provider number
     * @param label      display label (name or fallback provider number)
     * @param inactive   whether to append the localized inactive status suffix
     * @param selected   whether this option matches the current assignee
     */
    public record AssigneeOption(String providerNo, String label, boolean inactive, boolean selected) {
    }

    /**
     * Client settings serialized to {@code js/tickler/ticklerEdit.js}.
     *
     * @param demographicNo patient number used for the refresh broadcast channel
     * @param messages      localized error and validation texts
     */
    public record Settings(String demographicNo, Messages messages) {
    }

    /**
     * Localized messages used by {@code js/tickler/ticklerEdit.js}.
     *
     * @param errorNetworkFailed  network error alert
     * @param errorSessionExpired session expiry alert
     * @param permissionDenied    permission denial validation message
     * @param attachmentsError    refused attachments validation message
     * @param staleError          stale edit conflict message
     * @param errorSaveFailed     generic save failure / timeout alert
     * @param msgMissingDate      invalid or blank service date validation message
     */
    public record Messages(
            String errorNetworkFailed,
            String errorSessionExpired,
            String permissionDenied,
            String attachmentsError,
            String staleError,
            String errorSaveFailed,
            String msgMissingDate) {
    }
}
