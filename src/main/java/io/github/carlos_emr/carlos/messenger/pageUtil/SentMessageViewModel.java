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

/**
 * View model for {@code messenger/SentMessage.jsp}.
 *
 * @param scheduleNav               MessengerScheduleNav schedule shell navigation flags
 * @param sentTo                    String comma-separated names of reached recipients
 * @param recipientsNotReached      boolean {@code true} when at least one selected recipient could not be reached
 * @param patientLinkAfterSendFailed boolean {@code true} when linking the sent message to the patient failed
 * @param attachmentsAfterSendFailed boolean {@code true} when releasing staged attachments failed after send
 * @param archiveAfterSendFailed    boolean {@code true} when archiving the answered message failed after send
 * @param composeUrl                String URL for composing another message
 * @param inboxUrl                  String URL for returning to the inbox
 * @since 2026-12-31
 */
public record SentMessageViewModel(
        MessengerScheduleNav scheduleNav,
        String sentTo,
        boolean recipientsNotReached,
        boolean patientLinkAfterSendFailed,
        boolean attachmentsAfterSendFailed,
        boolean archiveAfterSendFailed,
        String composeUrl,
        String inboxUrl) {
}
