/*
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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.oscarWorkflow;

import java.util.List;

/**
 * Immutable view model for the active RH workflow queue ({@code WEB-INF/jsp/oscarWorkflow/WorkFlowList.jsp}).
 *
 * @param headerName                String optional header label supplied by the request
 * @param hasActiveRows             boolean whether any active RH workflows exist before patient access filtering
 * @param restrictedPatientsOmitted boolean whether one or more rows were omitted due to patient access restrictions
 * @param rows                      List&lt;Row&gt; visible workflow rows
 * @since 2027-01-01
 */
public record WorkFlowListViewModel(
        String headerName,
        boolean hasActiveRows,
        boolean restrictedPatientsOmitted,
        List<Row> rows) {

    public WorkFlowListViewModel {
        headerName = nonNull(headerName);
        rows = List.copyOf(rows);
    }

    private static String nonNull(String value) {
        return value == null ? "" : value;
    }

    /**
     * One visible row in the RH workflow list table.
     *
     * @param workflowType             String workflow type label
     * @param workflowUrl              String context-relative link to the row's RH form
     * @param createDateText           String display value for creation date/time
     * @param createDateSortValue      String sort key for creation date/time
     * @param lastName                 String patient last name
     * @param firstName                String patient first name
     * @param masterFileUrl            String context-relative link to the patient's master file, or empty if unavailable
     * @param completionDateText       String display value for EDD
     * @param completionDateSortValue  String sort key for EDD
     * @param stateName                String human-readable workflow state
     * @param gestationAge             String gestation age in weeks, or empty when no EDD is recorded
     * @param nextAppointment          String next appointment date display value
     * @param nextAppointmentSortValue String sort key for next appointment date
     * @param colour                   String allowlisted row background colour, or empty
     */
    public record Row(
            String workflowType,
            String workflowUrl,
            String createDateText,
            String createDateSortValue,
            String lastName,
            String firstName,
            String masterFileUrl,
            String completionDateText,
            String completionDateSortValue,
            String stateName,
            String gestationAge,
            String nextAppointment,
            String nextAppointmentSortValue,
            String colour) {

        public Row {
            workflowType = nonNull(workflowType);
            workflowUrl = nonNull(workflowUrl);
            createDateText = nonNull(createDateText);
            createDateSortValue = nonNull(createDateSortValue);
            lastName = nonNull(lastName);
            firstName = nonNull(firstName);
            masterFileUrl = nonNull(masterFileUrl);
            completionDateText = nonNull(completionDateText);
            completionDateSortValue = nonNull(completionDateSortValue);
            stateName = nonNull(stateName);
            gestationAge = nonNull(gestationAge);
            nextAppointment = nonNull(nextAppointment);
            nextAppointmentSortValue = nonNull(nextAppointmentSortValue);
            colour = nonNull(colour);
        }
    }
}
