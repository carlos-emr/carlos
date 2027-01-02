/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/appointment/editappointment.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.appointment.web;

import java.util.List;

/**
 * Immutable display model for {@code editappointment.jsp}.
 *
 * @since 2027-01-01
 */
public record EditAppointmentViewModel(
        boolean appointmentMissing,
        boolean appointmentTextRetry,
        String appointmentTextLabelKey,
        String appointmentTextMessageKey,
        Integer appointmentTextMaximum,
        boolean showStatusBanner,
        String statusBannerText,
        boolean showAlertBanner,
        String alertText,
        boolean multipleSameDayGroupAppt,
        boolean allowMultipleSameDayGroupAppt,
        boolean statusEditable,
        boolean multisites,
        boolean siteSelected,
        boolean mcNumberEnabled,
        boolean showPasteLink,
        boolean pasteRestricted,
        String providerNameHeader,
        String appointmentNo,
        String providerNo,
        String demographicNo,
        String cdsDemographicNo,
        String appointmentDate,
        String startTime,
        String endTime,
        String duration,
        String searchMode,
        String keyword,
        String originalKeyword,
        String reason,
        String originalReason,
        String location,
        String locationColor,
        String userId,
        String createDateRaw,
        String createDateDisplay,
        String mcNumber,
        String status,
        String importedStatus,
        String selectedStatusColor,
        String signOrVerify,
        boolean showUnlistedStatus,
        String currentType,
        boolean currentTypeUnlisted,
        String doctorDisplay,
        String chartNo,
        String notes,
        String originalNotes,
        String resources,
        String originalResources,
        String lastCreatorDisplay,
        String lastDateTimeRaw,
        String lastDateTimeDisplay,
        String createdDateTimeRaw,
        String creatorHidden,
        String remarks,
        String versionParameter,
        String appointmentVersion,
        boolean urgencyChecked,
        String patientPhone,
        String patientRosterStatus,
        List<ReasonCodeOption> reasonCodes,
        List<SiteOption> sites,
        List<StatusOption> statuses,
        List<TypeOption> types,
        List<InvoiceRow> outstandingInvoices,
        List<FormCompletionRow> formCompletions,
        Settings settings) {

    /** Copies all collections into unmodifiable lists. */
    public EditAppointmentViewModel {
        reasonCodes = reasonCodes == null ? List.of() : List.copyOf(reasonCodes);
        sites = sites == null ? List.of() : List.copyOf(sites);
        statuses = statuses == null ? List.of() : List.copyOf(statuses);
        types = types == null ? List.of() : List.copyOf(types);
        outstandingInvoices = outstandingInvoices == null ? List.of() : List.copyOf(outstandingInvoices);
        formCompletions = formCompletions == null ? List.of() : List.copyOf(formCompletions);
    }

    /** Option in the coded reason dropdown. */
    public record ReasonCodeOption(String id, String value, String label, boolean selected) {
    }

    /** Option in the multisite location dropdown. */
    public record SiteOption(String name, String shortName, String bgColor, boolean selected) {
    }

    /** Option in the appointment status dropdown. */
    public record StatusOption(String status, String value, String description, String color, boolean selected) {
    }

    /** Option in the appointment type dropdown. */
    public record TypeOption(String name, int duration, String reason, String location, String notes,
                             String resources, boolean selected) {
    }

    /** Unpaid Ontario third-party invoice displayed beneath the appointment form. */
    public record InvoiceRow(String billingNo, String timestampDisplay, String total, String balance) {
    }

    /** Row in the completed forms table. */
    public record FormCompletionRow(String formName, String completionKey) {
    }

    /** Clipboard values applied by Paste when an appointment is stored in the session. */
    public record PasteData(String status, String duration, String name, String demographicNo, String chartNo,
                            String reason, String notes, String location, String resources, String type,
                            String urgency) {
    }

    /** Localized texts used by {@code editAppointment.js}. */
    public record Messages(String fillNameField, String receiptTitle, String receiptPending,
                           String noShowBilledConfirmation, String canceledBilledConfirmation,
                           String deleteBilledConfirmation, String deleteConfirmation,
                           String invalidDateFormat, String fillTimeField, String fillValidTimeField,
                           String checkDuration, String dobFormat, String min, String notes,
                           String reason, String resources, String location) {
    }

    /** JSON-serialized settings consumed by {@code editAppointment.js}. */
    public record Settings(String searchDemoUrl, String editDemographicUrl, String viewCardUrl,
                           String labelPrintUrl, String repeatActionUrl, String cancelRecordUrl,
                           String noShowRecordUrl, String cutRecordUrl, String copyRecordUrl,
                           String billingCorrectionUrl, PasteData pasteData, Messages messages) {
    }
}
