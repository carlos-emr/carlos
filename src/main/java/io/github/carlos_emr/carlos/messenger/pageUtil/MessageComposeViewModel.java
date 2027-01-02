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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.messenger.pageUtil;

import java.util.List;

/**
 * View model for {@code messenger/CreateMessage.jsp}.
 *
 * @param scheduleNav          MessengerScheduleNav schedule shell navigation state
 * @param attachmentKey        String compose window attachment staging key
 * @param formSubmissionParam  String CSRF/idempotency guard field name
 * @param formSubmissionToken  String single-send guard token issued for this render
 * @param archiveMessageId     String original message ID for Send and Archive, or empty
 * @param subject              String initial subject text
 * @param body                 String initial Markdown body text
 * @param demographicNo        String linked patient identifier, or empty
 * @param selectedDemoName     String display name for linked patient, or {@code "none"}
 * @param recall               boolean {@code true} when composing a lab recall message
 * @param delegate             String default recall delegate composite id
 * @param delegateName         String default recall delegate display name
 * @param hasStagedAttachments boolean {@code true} when staged attachments exist for this compose key
 * @param inboxUrl             String URL returning to the inbox
 * @param clearUrl             String URL clearing this compose window
 * @param toastUiI18nCode      String validated Toast UI i18n script code ({@code es-es}, {@code fr-fr}, {@code pl-pl}, {@code pt-br}), or {@code null}
 * @param groups               List&lt;Group&gt; collapsible recipient groups
 * @param localMembers         List&lt;Member&gt; local provider recipient checkboxes
 * @param settings             Settings client-side configuration for {@code js/messenger/createMessage.js}
 * @since 2026-12-31
 */
public record MessageComposeViewModel(
        MessengerScheduleNav scheduleNav,
        String attachmentKey,
        String formSubmissionParam,
        String formSubmissionToken,
        String archiveMessageId,
        String subject,
        String body,
        String demographicNo,
        String selectedDemoName,
        boolean recall,
        String delegate,
        String delegateName,
        boolean hasStagedAttachments,
        String inboxUrl,
        String clearUrl,
        String toastUiI18nCode,
        List<Group> groups,
        List<Member> localMembers,
        Settings settings) {

    public MessageComposeViewModel {
        groups = List.copyOf(groups);
        localMembers = List.copyOf(localMembers);
    }

    /**
     * One recipient member checkbox row.
     *
     * @param safeCompositeId String space-free composite ID safe for HTML element IDs
     * @param compositeId     String composite provider identifier posted as {@code provider}
     * @param lastName        String provider last name
     * @param firstName       String provider first name
     * @param checked         boolean whether pre-selected for reply
     */
    public record Member(
            String safeCompositeId,
            String compositeId,
            String lastName,
            String firstName,
            boolean checked) {
    }

    /**
     * One collapsible Messenger recipient group.
     *
     * @param id          String raw group ID posted as {@code tableDFR}
     * @param safeId      String space-free group ID for HTML ID/class names
     * @param description String group display name
     * @param members     List&lt;Member&gt; members belonging to this group
     */
    public record Group(String id, String safeId, String description, List<Member> members) {
        public Group {
            members = List.copyOf(members);
        }
    }

    /**
     * Settings passed to {@code js/messenger/createMessage.js}.
     *
     * @param attachmentKey         String compose window staging key
     * @param answeredMessageId     int replied/forwarded message ID, or {@code 0}
     * @param chartPatientNo        String chart patient number when answering from a chart, or empty
     * @param demographicNo         String linked patient number, or empty
     * @param demoName              String linked patient display name, or empty
     * @param submissionError       String server-side validation/refusal notice, or empty
     * @param searchDemoUrl         String URL opening the patient search popup
     * @param searchAutocompleteUrl String URL serving inline patient autocomplete
     * @param attachmentFramesetUrl String URL opening the chart PDF attachment chooser
     * @param subjectMaxLength      int max subject code points
     * @param editorLanguage        String Toast UI editor language code
     * @param editorLoadWarning     String fallback warning if Toast UI fails to initialize
     * @param msgEmptyMessage       String localized empty-body validation alert
     * @param msgNoProvider         String localized no-recipient validation alert
     * @param msgSubjectTooLong     String localized subject-length validation alert
     * @param msgSelectDemographic  String localized missing-patient alert for Attach Patient
     */
    public record Settings(
            String attachmentKey,
            int answeredMessageId,
            String chartPatientNo,
            String demographicNo,
            String demoName,
            String submissionError,
            String searchDemoUrl,
            String searchAutocompleteUrl,
            String attachmentFramesetUrl,
            int subjectMaxLength,
            String editorLanguage,
            String editorLoadWarning,
            String msgEmptyMessage,
            String msgNoProvider,
            String msgSubjectTooLong,
            String msgSelectDemographic) {
    }
}
