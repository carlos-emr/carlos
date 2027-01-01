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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.pageUtil;

import java.util.List;
import java.util.Locale;

import io.github.carlos_emr.carlos.lab.ca.all.pageUtil.LabEmbeddedPdfPreviewModel;

/**
 * View model for {@code lab/CA/ALL/labDisplayAjax.jsp} (HL7 inbox preview fragment).
 *
 * @since 2027-01-01
 */
public record LabDisplayAjaxViewModel(
        Locale locale,
        boolean unreadable,
        boolean printError,
        boolean cmlVersionChainUnavailable,
        String segmentId,
        String labNo,
        String multiLabId,
        String providerNo,
        String searchProviderNo,
        boolean hasSearchProviderNo,
        String labStatus,
        boolean ackFlag,
        boolean skipComment,
        int displayLabVersion,
        String label,
        String labelDisplay,
        boolean labelEmpty,
        String discipline,
        boolean showDiscipline,
        String demographicId,
        boolean unmatchedPatient,
        String demoNameEncoded,
        String reqId,
        String reqTableId,
        String linkReqUrl,
        boolean recall,
        String forwardPickerUrl,
        String searchPatientUrl,
        String nextAppointment,
        String patientName,
        String dob,
        String age,
        String sex,
        String healthNum,
        String homePhone,
        String workPhone,
        String patientLocation,
        String serviceDate,
        boolean showReportedOn,
        String reportedOn,
        String reportStatusLabel,
        String clientRef,
        String accessionNum,
        String patientRemark,
        String docName,
        String ccDocs,
        String rawHl7,
        List<VersionLink> versionLinks,
        List<TicklerItem> ticklers,
        List<VersionAck> versionAcks,
        List<HeaderSection> sections,
        Settings settings) {

    /** Creates an immutable view model. */
    public LabDisplayAjaxViewModel {
        versionLinks = versionLinks == null ? List.of() : List.copyOf(versionLinks);
        ticklers = ticklers == null ? List.of() : List.copyOf(ticklers);
        versionAcks = versionAcks == null ? List.of() : List.copyOf(versionAcks);
        sections = sections == null ? List.of() : List.copyOf(sections);
    }

    /** Creates an unreadable-report sentinel model. */
    public static LabDisplayAjaxViewModel unreadable(Locale locale) {
        return new LabDisplayAjaxViewModel(
                locale, true, false, false, "", "", "", "", "", false, "", false, false, 0,
                "", "(not set)", true, "", false, "", false, "", "", "", "", false, "", "", "",
                "", "", "", "", "", "", "", "", "", false, "", "", "", "", "", "", "", "",
                List.of(), List.of(), List.of(), List.of(), null);
    }

    /** One version navigation link. */
    public record VersionLink(String label, boolean current, String url) {
    }

    /** One linked tickler summary. */
    public record TicklerItem(
            boolean completed,
            boolean highPriority,
            String priority,
            String serviceDate,
            String assignee,
            String statusLabel,
            String message) {
    }

    /** One version's acknowledgements block. */
    public record VersionAck(
            boolean showVersionLabel,
            String versionLabel,
            String versionIndex,
            List<AckEntry> entries) {

        /** Creates an immutable version acknowledgement block. */
        public VersionAck {
            entries = entries == null ? List.of() : List.copyOf(entries);
        }
    }

    /** One provider acknowledgement row with stable comment DOM IDs. */
    public record AckEntry(
            String providerName,
            String oscarProviderNo,
            String statusLabel,
            String timestamp,
            String commentTitle,
            String commentText) {
    }

    /** One header section of OBX/OBR rows. */
    public record HeaderSection(
            String title,
            boolean orderInformation,
            boolean unstructuredDoc,
            List<DisplayRow> rows) {

        /** Creates an immutable header section. */
        public HeaderSection {
            rows = rows == null ? List.of() : List.copyOf(rows);
        }
    }

    /** Kind of rendered table row inside a header section. */
    public enum RowKind {
        OBR_HEADER,
        OBX_DATA,
        OBX_NARRATIVE,
        MEDITECH_NARRATIVE,
        OBR_RESULT_FALLBACK
    }

    /** One precomputed table row inside a header section. */
    public record DisplayRow(
            RowKind kind,
            boolean odd,
            String lineClass,
            String indent,
            String obrName,
            String orderStatus,
            boolean showLink,
            String linkLabel,
            String linkHref,
            boolean embeddedPdf,
            boolean unsupportedEd,
            boolean italicValue,
            boolean leftAlignResult,
            boolean rtfPreview,
            String resultText,
            String embeddedPdfHref,
            boolean blocked,
            String abnFlag,
            String refRange,
            String units,
            String timestamp,
            String resultStatus,
            LabEmbeddedPdfPreviewModel pdfPreview) {
    }

    /** Settings serialized into {@code data-settings} for {@code js/lab/labDisplayAjax.js}. */
    public record Settings(
            String contextPath,
            String segmentId,
            int displayLabVersion,
            String labCommentProviderNo,
            boolean skipComment,
            boolean confirmAckEnabled,
            String recallTicklerQuery,
            String msgComment,
            String msgConfirmAck,
            String msgConfirmAckUnmatched,
            String msgConfirmRemoveLabel,
            String msgLabelRequired,
            String msgLabelNotSaved,
            String msgCommentNotSaved,
            String msgReviewNotSaved) {
    }
}
