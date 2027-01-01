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
 *
 * Ported from the openo-beta/Open-O tickler attachment component
 * (PR #2491, Sebastian Ibanez) and adapted for CARLOS.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.tickler.pageUtil;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.data.TicklerAttachmentData;
import io.github.carlos_emr.carlos.documentManager.data.TicklerAttachmentParameters;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Prepared data for {@code ticklerAttachmentsPanel.jspf} and {@code ticklerAttachmentsDialog.jspf}.
 *
 * @param currentProviderNo  logged-in provider number used for assignee warnings
 * @param demographicNo      fixed patient number on Edit, or empty string when Add reads the form input
 * @param attachmentCount    total number of stored attachments (including restricted rows)
 * @param submittedMarkerName hidden parameter name marking an authoritative picker submission
 * @param renderedMarkerName hidden parameter name marking the rendered stored-attachment list
 * @param groups             per-type display groups in panel order
 * @param viewableItems      viewable items mirrored into delegate and rendered hidden inputs
 * @param dialogSettings     client settings for the attachment picker dialog script
 * @since 2027-01-01
 */
public record TicklerAttachmentsViewModel(
        String currentProviderNo,
        String demographicNo,
        int attachmentCount,
        String submittedMarkerName,
        String renderedMarkerName,
        List<Group> groups,
        List<Item> viewableItems,
        DialogSettings dialogSettings) {

    public TicklerAttachmentsViewModel {
        groups = List.copyOf(groups);
        viewableItems = List.copyOf(viewableItems);
    }

    /**
     * One attachment type section in the panel.
     *
     * @param paramName picker parameter name for the type
     * @param labelKey  message key for the group heading
     * @param entries   rows shown in this group
     */
    public record Group(String paramName, String labelKey, List<GroupEntry> entries) {
        public Group {
            entries = List.copyOf(entries);
        }
    }

    /**
     * One visible list item in a group.
     *
     * @param delegateId  DOM id of the paired hidden delegate input, or empty when restricted
     * @param displayName attachment title for viewable rows, or empty when restricted
     * @param viewable    whether the current user may view this attachment
     */
    public record GroupEntry(String delegateId, String displayName, boolean viewable) {
    }

    /**
     * One viewable attachment carried back in hidden inputs.
     *
     * @param paramName         picker checkbox parameter name
     * @param renderedParamName rendered-set parameter name
     * @param submissionValue   form value sent to the server
     * @param pickerElementId   picker checkbox DOM id
     * @param delegateId        hidden delegate input DOM id
     */
    public record Item(String paramName, String renderedParamName, String submissionValue,
                       String pickerElementId, String delegateId) {
    }

    /**
     * Serialized client configuration for {@code js/tickler/ticklerAttachmentsDialog.js}.
     *
     * @param chooseUrl         picker URL prefix ending with {@code demographicNo=}
     * @param saveAndCloseText  localized dialog close button label
     * @param selectPatientText localized prompt shown when no patient is selected
     */
    public record DialogSettings(String chooseUrl, String saveAndCloseText, String selectPatientText) {
    }

    /**
     * Builds the attachment panel and dialog model from already-resolved attachments.
     *
     * @param user          logged-in user
     * @param demographicNo patient number, or {@code null} when Add resolves it from the form
     * @param attachments   stored attachments for the tickler (empty for Add)
     * @param locale        current display locale
     * @param contextPath   application context path
     * @return immutable view model for the shared attachment includes
     */
    public static TicklerAttachmentsViewModel of(LoggedInInfo user, String demographicNo,
            List<TicklerAttachmentData> attachments, Locale locale, String contextPath) {
        List<TicklerAttachmentData> rows = attachments == null ? List.of() : attachments;
        Map<DocumentType, String> groupKeys = new LinkedHashMap<>();
        groupKeys.put(DocumentType.EFORM, "tickler.attachments.group.eForms");
        groupKeys.put(DocumentType.DOC, "tickler.attachments.group.documents");
        groupKeys.put(DocumentType.LAB, "tickler.attachments.group.labs");
        groupKeys.put(DocumentType.HRM, "tickler.attachments.group.hrm");
        groupKeys.put(DocumentType.FORM, "tickler.attachments.group.forms");

        List<Group> groups = new ArrayList<>();
        for (Map.Entry<DocumentType, String> entry : groupKeys.entrySet()) {
            String paramName = TicklerAttachmentParameters.parameterName(entry.getKey());
            List<GroupEntry> entries = new ArrayList<>();
            for (TicklerAttachmentData attachment : rows) {
                if (attachment.getDocumentType() != entry.getKey()) {
                    continue;
                }
                if (attachment.isViewable()) {
                    String pickerId = attachment.getPickerElementId();
                    entries.add(new GroupEntry("delegate_" + pickerId, attachment.getDisplayName(), true));
                } else {
                    entries.add(new GroupEntry("", "", false));
                }
            }
            groups.add(new Group(paramName, entry.getValue(), entries));
        }

        List<Item> viewableItems = new ArrayList<>();
        for (TicklerAttachmentData attachment : rows) {
            if (!attachment.isViewable()) {
                continue;
            }
            String pickerId = attachment.getPickerElementId();
            viewableItems.add(new Item(
                    attachment.getParameterName(),
                    TicklerAttachmentParameters.renderedParameterName(attachment.getDocumentType()),
                    attachment.getSubmissionValue(),
                    pickerId,
                    "delegate_" + pickerId));
        }

        String providerNo = user == null || user.getLoggedInProviderNo() == null ? "" : user.getLoggedInProviderNo();
        String safeContextPath = contextPath == null ? "" : contextPath;
        DialogSettings dialogSettings = new DialogSettings(
                safeContextPath + "/chooseTicklerAttachments?demographicNo=",
                LocaleUtils.getMessage(locale, "encounter.oscarConsultationRequest.ConsultationFormRequest.btnSaveAndClose"),
                LocaleUtils.getMessage(locale, "tickler.attachments.selectPatientFirst"));

        return new TicklerAttachmentsViewModel(
                providerNo,
                demographicNo == null ? "" : demographicNo,
                rows.size(),
                TicklerAttachmentParameters.SUBMITTED_MARKER,
                TicklerAttachmentParameters.RENDERED_MARKER,
                groups,
                viewableItems,
                dialogSettings);
    }
}
