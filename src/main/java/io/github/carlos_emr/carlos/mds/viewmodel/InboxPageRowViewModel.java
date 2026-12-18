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
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.mds.viewmodel;

/**
 * Immutable Java 25 ViewModel representing one pre-computed inbox row in {@code oscarMDS/Page.jsp}.
 *
 * @since 2026-12-18
 */
public record InboxPageRowViewModel(
        String segmentId,
        String labType,
        String acknowledgedStatus,
        String patientName,
        String sex,
        boolean abnormal,
        boolean matchedToPatient,
        String label,
        String dateDisplay,
        String requestingClient,
        String disciplineDisplay,
        String rawDiscipline,
        String reportStatus,
        int ackCount,
        int multipleAckCount,
        boolean multipleAckCountUnavailable,
        String rowBgColor,
        String rowName,
        String rowCssClass,
        String unreadMarker,
        InboxItemKind itemKind,
        String duplicateLabIdsCsv) {

    public InboxPageRowViewModel {
        segmentId = segmentId == null ? "" : segmentId;
        labType = labType == null ? "" : labType;
        acknowledgedStatus = acknowledgedStatus == null ? "" : acknowledgedStatus;
        patientName = patientName == null ? "" : patientName;
        sex = sex == null ? "" : sex;
        label = label == null ? "" : label;
        dateDisplay = dateDisplay == null ? "" : dateDisplay;
        requestingClient = requestingClient == null ? "" : requestingClient;
        disciplineDisplay = disciplineDisplay == null ? "" : disciplineDisplay;
        rawDiscipline = rawDiscipline == null ? "" : rawDiscipline;
        reportStatus = reportStatus == null ? "" : reportStatus;
        rowBgColor = rowBgColor == null ? "" : rowBgColor;
        rowName = rowName == null ? "" : rowName;
        rowCssClass = rowCssClass == null ? "" : rowCssClass;
        unreadMarker = unreadMarker == null ? "" : unreadMarker;
        itemKind = itemKind == null ? InboxItemKind.BC_LAB : itemKind;
        duplicateLabIdsCsv = duplicateLabIdsCsv == null ? "" : duplicateLabIdsCsv;
    }

    public String getSegmentId() {
        return segmentId;
    }

    public String getLabType() {
        return labType;
    }

    public String getAcknowledgedStatus() {
        return acknowledgedStatus;
    }

    public String getPatientName() {
        return patientName;
    }

    public String getSex() {
        return sex;
    }

    public boolean isAbnormal() {
        return abnormal;
    }

    public boolean isMatchedToPatient() {
        return matchedToPatient;
    }

    public String getLabel() {
        return label;
    }

    public String getDateDisplay() {
        return dateDisplay;
    }

    public String getRequestingClient() {
        return requestingClient;
    }

    public String getDisciplineDisplay() {
        return disciplineDisplay;
    }

    public String getRawDiscipline() {
        return rawDiscipline;
    }

    public String getReportStatus() {
        return reportStatus;
    }

    public int getAckCount() {
        return ackCount;
    }

    public int getMultipleAckCount() {
        return multipleAckCount;
    }

    public boolean isMultipleAckCountUnavailable() {
        return multipleAckCountUnavailable;
    }

    public String getRowBgColor() {
        return rowBgColor;
    }

    public String getRowName() {
        return rowName;
    }

    public String getRowCssClass() {
        return rowCssClass;
    }

    public String getUnreadMarker() {
        return unreadMarker;
    }

    public InboxItemKind getItemKind() {
        return itemKind;
    }

    public String getItemKindName() {
        return itemKind.name();
    }

    public String getDuplicateLabIdsCsv() {
        return duplicateLabIdsCsv;
    }

    public boolean isDocument() {
        return itemKind == InboxItemKind.DOCUMENT;
    }

    public boolean isHrm() {
        return itemKind == InboxItemKind.HRM;
    }
}
