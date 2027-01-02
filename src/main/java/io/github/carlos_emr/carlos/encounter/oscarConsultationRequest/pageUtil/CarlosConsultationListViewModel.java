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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import java.util.List;

import io.github.carlos_emr.carlos.consultation.dto.ConsultationMrpOptionDto;

/**
 * View model rendered by {@code ViewConsultationRequests.jsp}.
 *
 * @param showScheduleNav       boolean true when the schedule top navigation bar should be included
 * @param ontarioBillingRegion  boolean true when the Ontario eReferral workqueue link should be shown
 * @param multisites            boolean true when multisite columns and styling are enabled
 * @param ereferralWorkqueueUrl String URL to the Ontario eReferral workqueue
 * @param configUrl             String URL to the specialist/service configuration popup
 * @param consultantSearchUrl   String endpoint URL for consultant type-ahead suggestions
 * @param team                  String selected team filter ({@code ""}, {@code "-1"}, or team name)
 * @param teams                 List&lt;String&gt; team dropdown options allowed for the user
 * @param consultantId          String selected consultant id or empty
 * @param consultantLabel       String selected consultant display label or empty
 * @param filterProviderNo      String selected MRP provider number or empty
 * @param filterProviderLabel   String selected MRP display label or empty
 * @param mrpOptions            List&lt;ConsultationMrpOptionDto&gt; MRP dropdown options
 * @param formattedStartDate    String ISO-formatted start date filter or empty
 * @param formattedEndDate      String ISO-formatted end date filter or empty
 * @param includeCompleted      boolean true when completed requests are included
 * @param searchDate            String {@code "0"} for referral date, {@code "1"} for appointment date
 * @param orderby               String sort column token
 * @param desc                  String sort direction token ({@code "1"} descending)
 * @param offset                int current pagination offset
 * @param limit                 int current pagination page size
 * @param prevOffset            int previous page offset
 * @param nextOffset            int next page offset
 * @param hasPrev               boolean true when a previous page exists
 * @param hasMoreRows           boolean true when a lookahead row exists beyond this page
 * @param loaded                boolean true when the consultation list loaded without error
 * @param restrictedRows        boolean true when one or more rows were omitted for record-access reasons
 * @param rows                  List&lt;ConsultationRow&gt; visible rows on the current page
 * @param overdueTicklers       List&lt;OverdueTicklerLink&gt; overdue follow-up tickler links
 * @since 2027-01-02
 */
public record CarlosConsultationListViewModel(
        boolean showScheduleNav,
        boolean ontarioBillingRegion,
        boolean multisites,
        String ereferralWorkqueueUrl,
        String configUrl,
        String consultantSearchUrl,
        String team,
        List<String> teams,
        String consultantId,
        String consultantLabel,
        String filterProviderNo,
        String filterProviderLabel,
        List<ConsultationMrpOptionDto> mrpOptions,
        String formattedStartDate,
        String formattedEndDate,
        boolean includeCompleted,
        String searchDate,
        String orderby,
        String desc,
        int offset,
        int limit,
        int prevOffset,
        int nextOffset,
        boolean hasPrev,
        boolean hasMoreRows,
        boolean loaded,
        boolean restrictedRows,
        List<ConsultationRow> rows,
        List<OverdueTicklerLink> overdueTicklers) {

    /** Compact constructor ensuring immutable lists and non-null strings. */
    public CarlosConsultationListViewModel {
        ereferralWorkqueueUrl = ereferralWorkqueueUrl == null ? "" : ereferralWorkqueueUrl;
        configUrl = configUrl == null ? "" : configUrl;
        consultantSearchUrl = consultantSearchUrl == null ? "" : consultantSearchUrl;
        team = team == null ? "" : team;
        teams = teams == null ? List.of() : List.copyOf(teams);
        consultantId = consultantId == null ? "" : consultantId;
        consultantLabel = consultantLabel == null ? "" : consultantLabel;
        filterProviderNo = filterProviderNo == null ? "" : filterProviderNo;
        filterProviderLabel = filterProviderLabel == null ? "" : filterProviderLabel;
        mrpOptions = mrpOptions == null ? List.of() : List.copyOf(mrpOptions);
        formattedStartDate = formattedStartDate == null ? "" : formattedStartDate;
        formattedEndDate = formattedEndDate == null ? "" : formattedEndDate;
        searchDate = searchDate == null ? "0" : searchDate;
        orderby = orderby == null ? "" : orderby;
        desc = desc == null ? "" : desc;
        rows = rows == null ? List.of() : List.copyOf(rows);
        overdueTicklers = overdueTicklers == null ? List.of() : List.copyOf(overdueTicklers);
    }

    /**
     * One row in the team/clinic consultation request list table.
     *
     * @param statusCode      String consultation status code
     * @param urgencyCode     String consultation urgency code
     * @param sendTo          String team assignment or {@code "-1"}
     * @param patientName     String formatted patient name
     * @param mrpName         String formatted MRP name
     * @param serviceDesc     String consultation service description
     * @param specialistName  String specialist display name
     * @param oceanReferral   boolean true when the row carries an eReferral extension
     * @param referralDate    String ISO referral date
     * @param patientWillBook boolean true when the patient will book the appointment
     * @param apptDate        String formatted appointment date/time or {@code "N/A"}
     * @param followUpDate    String formatted follow-up date or {@code "N/A"}
     * @param siteBgColor     String sanitized CSS background colour for the site cell
     * @param siteShortName   String short site label
     * @param overdue         boolean true when the row should be highlighted overdue
     * @param viewUrl         String URL to open the consultation request detail view
     */
    public record ConsultationRow(
            String statusCode,
            String urgencyCode,
            String sendTo,
            String patientName,
            String mrpName,
            String serviceDesc,
            String specialistName,
            boolean oceanReferral,
            String referralDate,
            boolean patientWillBook,
            String apptDate,
            String followUpDate,
            String siteBgColor,
            String siteShortName,
            boolean overdue,
            String viewUrl) {

        /** Compact constructor coalescing null strings to empty strings. */
        public ConsultationRow {
            statusCode = statusCode == null ? "" : statusCode;
            urgencyCode = urgencyCode == null ? "" : urgencyCode;
            sendTo = sendTo == null ? "-1" : sendTo;
            patientName = patientName == null ? "" : patientName;
            mrpName = mrpName == null ? "" : mrpName;
            serviceDesc = serviceDesc == null ? "" : serviceDesc;
            specialistName = specialistName == null ? "" : specialistName;
            referralDate = referralDate == null ? "" : referralDate;
            apptDate = apptDate == null ? "" : apptDate;
            followUpDate = followUpDate == null ? "" : followUpDate;
            siteBgColor = siteBgColor == null ? "#FFFFFF" : siteBgColor;
            siteShortName = siteShortName == null ? "" : siteShortName;
            viewUrl = viewUrl == null ? "" : viewUrl;
        }
    }

    /**
     * One overdue follow-up tickler link shown below the table.
     *
     * @param url         String target URL built by {@link EctViewConsultationRequestsUtil#overdueTicklerPath}
     * @param patientName String patient label used when multiple patients qualify
     */
    public record OverdueTicklerLink(String url, String patientName) {

        /** Compact constructor coalescing null strings to empty strings. */
        public OverdueTicklerLink {
            url = url == null ? "" : url;
            patientName = patientName == null ? "" : patientName;
        }
    }
}
