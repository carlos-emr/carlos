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
 * View model for {@code messenger/ViewMessage.jsp}.
 *
 * @param scheduleNav          MessengerScheduleNav schedule shell navigation state
 * @param fromEncounter        boolean {@code true} when opened from a patient chart message list
 * @param fromSentBox          boolean {@code true} when opened from the Sent mailbox
 * @param boxType              String raw {@code boxType} parameter
 * @param mailboxSearch        String active mailbox search text
 * @param mailboxOrder         String active mailbox sort order
 * @param inboxUrl             String URL returning to inbox
 * @param sentUrl              String URL returning to sent mailbox
 * @param composeUrl           String URL opening compose view preserving forward/nav context
 * @param viewMessageId        String identifier of the displayed message
 * @param providerNo           String current provider number
 * @param chartPatientNo       String chart patient number when read via chart access, or empty
 * @param demographicNo        String linked/pre-selected patient number, or empty
 * @param selectedDemoName     String display name for pre-selected patient, or {@code "none"}
 * @param sentBy               String sender label
 * @param sentTo               String recipient label
 * @param subject              String message subject
 * @param date                 String formatted message date
 * @param time                 String formatted message time
 * @param body                 String stored message body (Markdown)
 * @param hasAttach            boolean whether chart-item attachments exist
 * @param hasPdfAttach         boolean whether PDF attachments exist
 * @param attachUrl            String URL opening the chart-item attachment popup
 * @param pdfAttachUrl         String URL opening the PDF attachment popup
 * @param attachedDemographics List&lt;LinkedPatient&gt; patients linked to this message
 * @param settings             Settings client-side configuration for {@code js/messenger/viewMessage.js}
 * @since 2026-12-31
 */
public record MessageViewModel(
        MessengerScheduleNav scheduleNav,
        boolean fromEncounter,
        boolean fromSentBox,
        String boxType,
        String mailboxSearch,
        String mailboxOrder,
        String inboxUrl,
        String sentUrl,
        String composeUrl,
        String viewMessageId,
        String providerNo,
        String chartPatientNo,
        String demographicNo,
        String selectedDemoName,
        String sentBy,
        String sentTo,
        String subject,
        String date,
        String time,
        String body,
        boolean hasAttach,
        boolean hasPdfAttach,
        String attachUrl,
        String pdfAttachUrl,
        List<LinkedPatient> attachedDemographics,
        Settings settings) {

    public MessageViewModel {
        attachedDemographics = List.copyOf(attachedDemographics);
    }

    /**
     * A patient linked to the displayed message.
     *
     * @param demographicNo       String patient identifier
     * @param name                String patient formatted name
     * @param writable            boolean whether the encounter-mode Write to Encounter button applies to this patient
     * @param editUrl             String URL opening the patient demographic editor
     * @param encounterUrl        String URL opening the patient's encounter chart
     * @param rxUrl               String URL opening the patient's prescription module
     * @param apptHistoryUrl      String URL opening the patient's appointment history
     * @param nextAppointmentDate String next scheduled appointment date, or empty
     */
    public record LinkedPatient(
            String demographicNo,
            String name,
            boolean writable,
            String editUrl,
            String encounterUrl,
            String rxUrl,
            String apptHistoryUrl,
            String nextAppointmentDate) {
    }

    /**
     * Settings passed to {@code js/messenger/viewMessage.js}.
     *
     * @param writeToEncounterUrl String POST URL for opening the encounter chart with this message
     * @param linkMessageUrl      String POST URL for linking a patient to this message
     * @param searchDemoUrl       String URL for opening the patient search popup
     * @param searchAutocompleteUrl String URL for inline patient autocomplete
     * @param apptProviderTitle   String window target name for encounter popups
     * @param viewerLoadWarning   String fallback notice when Toast UI viewer cannot initialize
     */
    public record Settings(
            String writeToEncounterUrl,
            String linkMessageUrl,
            String searchDemoUrl,
            String searchAutocompleteUrl,
            String apptProviderTitle,
            String viewerLoadWarning) {
    }
}
