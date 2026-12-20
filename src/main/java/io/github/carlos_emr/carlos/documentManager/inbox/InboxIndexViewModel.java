/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; version 2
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
package io.github.carlos_emr.carlos.documentManager.inbox;

import java.util.List;

/**
 * Immutable MVC ViewModel backing {@code /WEB-INF/jsp/oscarMDS/Index.jsp}.
 *
 * @param providerNo                   String authenticated session provider number
 * @param searchProviderNo             String target inbox provider filter ({@code "-1"} for all providers)
 * @param demographicNo                String optional patient demographic filter
 * @param ackStatus                    String routing acknowledgment status filter
 * @param abnormalStatus               String abnormal filter ({@code "all"}, {@code "normalOnly"}, {@code "abnormalOnly"})
 * @param patientFirstName             String patient first-name search term
 * @param patientLastName              String patient last-name search term
 * @param patientHealthNumber          String patient health-number search term
 * @param startDate                    String inclusive start-date filter string
 * @param endDate                      String inclusive end-date filter string
 * @param selectedCategory             int active sidebar category code (1=all, 4=normal, 5=abnormal)
 * @param activePatientId              String active patient sidebar filter identifier
 * @param activeCategoryKind           String active category kind token ({@code "all"}, {@code "documents"}, {@code "labs"}, {@code "normal"}, {@code "abnormal"})
 * @param isListViewParam              Boolean nullable explicit list/reader mode request parameter
 * @param inboxDocumentsIncomplete     boolean whether document totals or pages are incomplete
 * @param legacyDocumentUploadEnabled  boolean whether legacy document uploader toggle is enabled
 * @param britishColumbiaBillingRegion boolean whether clinic billing region is British Columbia
 * @param baseHref                     String canonical base path for inbox navigation links
 * @param lnameParam                   String nullable raw {@code lname} request parameter
 * @param fnameParam                   String nullable raw {@code fname} request parameter
 * @param hnumParam                    String nullable raw {@code hnum} request parameter
 * @param totalNumDocs                 int combined count of documents, labs, and HRMs
 * @param totalDocs                    int total document count (including HRM documents)
 * @param totalLabs                    int total lab count
 * @param normalCount                  int normal result count
 * @param abnormalCount                int abnormal result count
 * @param unmatchedTotal               int combined unmatched document, lab, and HRM count
 * @param unmatchedDocs                int unmatched document count
 * @param unmatchedLabs                int unmatched lab count
 * @param unmatchedHrms                int unmatched HRM count
 * @param categoryDigest               long deterministic digest of sidebar counts and patient rows
 * @param patients                     List of immutable patient sidebar count entries
 * @since 2026-12-19
 */
public record InboxIndexViewModel(
        String providerNo,
        String searchProviderNo,
        String demographicNo,
        String ackStatus,
        String abnormalStatus,
        String patientFirstName,
        String patientLastName,
        String patientHealthNumber,
        String startDate,
        String endDate,
        int selectedCategory,
        String activePatientId,
        String activeCategoryKind,
        Boolean isListViewParam,
        boolean inboxDocumentsIncomplete,
        boolean legacyDocumentUploadEnabled,
        boolean britishColumbiaBillingRegion,
        String baseHref,
        String lnameParam,
        String fnameParam,
        String hnumParam,
        int totalNumDocs,
        int totalDocs,
        int totalLabs,
        int normalCount,
        int abnormalCount,
        int unmatchedTotal,
        int unmatchedDocs,
        int unmatchedLabs,
        int unmatchedHrms,
        long categoryDigest,
        List<PatientSidebarEntry> patients) {

    /**
     * Compact constructor normalizing nullable string fields and defensively copying {@code patients}.
     */
    public InboxIndexViewModel {
        providerNo = providerNo == null ? "" : providerNo;
        searchProviderNo = searchProviderNo == null ? "" : searchProviderNo;
        demographicNo = demographicNo == null ? "" : demographicNo;
        ackStatus = ackStatus == null ? "" : ackStatus;
        abnormalStatus = abnormalStatus == null ? "all" : abnormalStatus;
        patientFirstName = patientFirstName == null ? "" : patientFirstName;
        patientLastName = patientLastName == null ? "" : patientLastName;
        patientHealthNumber = patientHealthNumber == null ? "" : patientHealthNumber;
        startDate = startDate == null ? "" : startDate;
        endDate = endDate == null ? "" : endDate;
        activePatientId = activePatientId == null ? "" : activePatientId;
        activeCategoryKind = activeCategoryKind == null ? "all" : activeCategoryKind;
        baseHref = baseHref == null ? "" : baseHref;
        patients = patients == null ? List.of() : List.copyOf(patients);
    }

    /**
     * Immutable per-patient sidebar count summary entry.
     *
     * @param patientId int demographic number
     * @param lastName  String patient surname
     * @param firstName String patient given name
     * @param docCount  int matched document count (including HRM where applicable)
     * @param labCount  int matched HL7 lab count
     * @param hrmCount  int matched HRM report count
     * @since 2026-12-19
     */
    public record PatientSidebarEntry(
            int patientId,
            String lastName,
            String firstName,
            int docCount,
            int labCount,
            int hrmCount) {

        /**
         * Compact constructor normalizing nullable patient name strings and clamping negative counts.
         */
        public PatientSidebarEntry {
            lastName = lastName == null ? "" : lastName;
            firstName = firstName == null ? "" : firstName;
            docCount = Math.max(0, docCount);
            labCount = Math.max(0, labCount);
            hrmCount = Math.max(0, hrmCount);
        }

        /**
         * Returns the combined document and lab count shown on the patient summary row.
         *
         * @return int sum of document and lab counts
         */
        public int totalCount() {
            return docCount + labCount;
        }

        /**
         * Formats the patient display name as {@code "Last, First"}.
         *
         * @return String formatted display label
         */
        public String displayName() {
            if (!lastName.isEmpty() && !firstName.isEmpty()) {
                return lastName + ", " + firstName;
            }
            return !lastName.isEmpty() ? lastName : firstName;
        }
    }
}
