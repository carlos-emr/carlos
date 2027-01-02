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
 * View model for {@code messenger/DisplayMessages.jsp} and {@code messenger/DisplayDemographicMessages.jsp}.
 *
 * @param scheduleNav        MessengerScheduleNav schedule shell navigation state
 * @param pageType           int mailbox type ({@code 0}=inbox, {@code 1}=sent, {@code 2}=deleted, {@code 3}=patient)
 * @param demographicNo      String patient identifier when filtered to a patient, otherwise empty
 * @param demographicName    String formatted patient name ({@code Last, First}), otherwise empty
 * @param orderby            String validated sort order token
 * @param searchString       String active search filter text
 * @param moreMessages       boolean whether all messages are shown on the patient list
 * @param updateFailureCount Integer number of messages left unchanged by the previous bulk action, or {@code null}
 * @param composeUrl         String link to compose a message
 * @param inboxUrl           String link to inbox tab
 * @param sentUrl            String link to sent tab
 * @param deletedUrl         String link to archive/deleted tab
 * @param listFormAction     String default POST action for the list form
 * @param archiveAction      String POST formaction for archiving selected messages
 * @param markReadAction     String POST formaction for marking selected messages read
 * @param markUnreadAction   String POST formaction for marking selected messages unread
 * @param restoreAction      String POST formaction for restoring archived messages
 * @param unlinkAction       String POST action for unlinking patient messages
 * @param statusSortUrl      String sort link for the Status column
 * @param fromSortUrl        String sort link for the From column
 * @param sentToSortUrl      String sort link for the To column
 * @param subjectSortUrl     String sort link for the Subject column
 * @param dateSortUrl        String sort link for the Date column
 * @param linkedSortUrl      String sort link for the Linked column
 * @param previousUrl        String pagination link to previous page, or {@code null}
 * @param nextUrl            String pagination link to next page, or {@code null}
 * @param allMessagesUrl     String link showing all messages on the patient list, or {@code null}
 * @param rows               List&lt;MessageRow&gt; display rows in order
 * @since 2026-12-31
 */
public record MessageListViewModel(
        MessengerScheduleNav scheduleNav,
        int pageType,
        String demographicNo,
        String demographicName,
        String orderby,
        String searchString,
        boolean moreMessages,
        Integer updateFailureCount,
        String composeUrl,
        String inboxUrl,
        String sentUrl,
        String deletedUrl,
        String listFormAction,
        String archiveAction,
        String markReadAction,
        String markUnreadAction,
        String restoreAction,
        String unlinkAction,
        String statusSortUrl,
        String fromSortUrl,
        String sentToSortUrl,
        String subjectSortUrl,
        String dateSortUrl,
        String linkedSortUrl,
        String previousUrl,
        String nextUrl,
        String allMessagesUrl,
        List<MessageRow> rows) {

    public MessageListViewModel {
        rows = List.copyOf(rows);
    }

    /**
     * One message row in a mailbox or patient message list.
     *
     * @param messageId     String message identifier
     * @param statusKey     String i18n resource key for message status
     * @param unread        boolean {@code true} when rendered bold (new/unread)
     * @param integrated    boolean {@code true} for integrated messages ({@code type == 3})
     * @param hasAttachment boolean {@code true} when file or PDF attachments are present
     * @param hasFileAttach boolean {@code true} when transferred chart attachment is present
     * @param sentBy        String sender name
     * @param sentTo        String recipient list (may be truncated client-side)
     * @param subject       String message subject
     * @param date          String formatted date string
     * @param time          String formatted time string
     * @param viewUrl       String URL opening this message in {@code ViewMessage}
     * @param nameAge       String formatted linked-patient name/sex/age string, or empty
     */
    public record MessageRow(
            String messageId,
            String statusKey,
            boolean unread,
            boolean integrated,
            boolean hasAttachment,
            boolean hasFileAttach,
            String sentBy,
            String sentTo,
            String subject,
            String date,
            String time,
            String viewUrl,
            String nameAge) {
    }
}
