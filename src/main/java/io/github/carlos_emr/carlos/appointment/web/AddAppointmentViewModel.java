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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/appointment/addappointment.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.appointment.web;

import java.util.List;

/**
 * Immutable display model for {@code addappointment.jsp}.
 *
 * @since 2027-01-01
 */
public record AddAppointmentViewModel(
        boolean mobileOptimized,
        boolean timeoutEnabled,
        boolean appointmentTextRetry,
        String appointmentTextLabelKey,
        String appointmentTextMessageKey,
        Integer appointmentTextMaximum,
        boolean multipleSameDayGroupAppt,
        boolean doubleBooking,
        boolean doNotBook,
        boolean allowMultipleSameDayGroupAppt,
        boolean statusEditable,
        boolean multisites,
        boolean mcNumberEnabled,
        boolean showDemographicsCard,
        boolean showStatusBanner,
        boolean showAlertBanner,
        boolean showPasteButton,
        boolean pasteRestricted,
        boolean bookingDisabled,
        boolean showBookingButtons,
        String providerNo,
        String providerHeaderSuffix,
        String year,
        String month,
        String day,
        String dayOfWeekLabel,
        String appointmentDate,
        String startTime,
        String endTime,
        String duration,
        String demographicNo,
        String keyword,
        String reason,
        String location,
        String locationColor,
        String userIdDisplay,
        String creatorHidden,
        String status,
        String defaultStatusColor,
        String doctorDisplay,
        String notes,
        String resources,
        String createDateTimeRaw,
        String createDateTimeDisplay,
        String searchMode,
        String outOfDomain,
        String submissionParameter,
        String submissionToken,
        String statusExp,
        String patientStatus,
        String rosterStatus,
        String alert,
        String sex,
        String dob,
        String hin,
        String address,
        String city,
        String province,
        String postal,
        String phone,
        String phone2,
        String email,
        String postedType,
        boolean postedTypeUnlisted,
        List<String> billingRecommendations,
        List<ReasonCodeOption> reasonCodes,
        List<SiteOption> sites,
        List<StatusOption> statuses,
        List<TypeOption> types,
        List<FormCompletionRow> formCompletions,
        List<OverviewRow> overviewRows,
        Settings settings) {

    /** Copies all collections into unmodifiable lists. */
    public AddAppointmentViewModel {
        billingRecommendations = billingRecommendations == null ? List.of() : List.copyOf(billingRecommendations);
        reasonCodes = reasonCodes == null ? List.of() : List.copyOf(reasonCodes);
        sites = sites == null ? List.of() : List.copyOf(sites);
        statuses = statuses == null ? List.of() : List.copyOf(statuses);
        types = types == null ? List.of() : List.copyOf(types);
        formCompletions = formCompletions == null ? List.of() : List.copyOf(formCompletions);
        overviewRows = overviewRows == null ? List.of() : List.copyOf(overviewRows);
    }

    /** Option in the coded reason dropdown. */
    public record ReasonCodeOption(String id, String value, String label) {
    }

    /** Option in the multisite location dropdown. */
    public record SiteOption(String name, String shortName, String bgColor, boolean selected) {
    }

    /** Option in the appointment status dropdown. */
    public record StatusOption(String status, String description, String color, boolean selected) {
    }

    /** Option in the appointment type dropdown. */
    public record TypeOption(String name, int duration, String reason, String location, String notes,
                             String resources, boolean selected) {
    }

    /** Row in the completed forms card. */
    public record FormCompletionRow(String formName, String completionKey) {
    }

    /** Row in the upcoming/past appointment overview card. */
    public record OverviewRow(String date, String startTime, String providerName, String statusKind) {
    }

    /** Clipboard values applied by Paste when an appointment is stored in the session. */
    public record PasteData(String duration, String name, String demographicNo, String reason, String reasonCode,
                            String notes, String resources, String type, String location, String urgency,
                            String pasteStatus, boolean pasteLocation) {
    }

    /** Localized texts used by {@code addAppointment.js}. */
    public record Messages(String fillTimeField, String fillValidTimeField, String dateEmpty, String checkDuration,
                           String dobFormat, String min, String notes, String reason, String resources,
                           String location, String typeReasonLengthError) {
    }

    /** JSON-serialized settings consumed by {@code addAppointment.js}. */
    public record Settings(boolean timeoutEnabled, int timeoutSeconds, String pageLockProviderNo,
                           String pageLockUpdateUrl, String pageLockCancelUrl, String searchDemoUrl,
                           String repeatActionUrl, String doNotBookValue, PasteData pasteData, Messages messages) {
    }
}
