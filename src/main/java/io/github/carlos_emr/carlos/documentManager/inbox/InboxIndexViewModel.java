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
package io.github.carlos_emr.carlos.documentManager.inbox;

import java.util.List;

/**
 * Immutable ViewModel rendered by {@code /WEB-INF/jsp/oscarMDS/Index.jsp}.
 *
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
        String selectedCategoryPatient,
        String selectedCategoryType,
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
        long categoryHash,
        List<PatientSidebarEntry> patients) {

    /**
     * Defensive copy for patient sidebar summaries.
     */
    public InboxIndexViewModel {
        patients = patients == null ? List.of() : List.copyOf(patients);
    }

    /**
     * Immutable sidebar summary for one matched visible patient.
     *
     * @param id          int demographic identifier
     * @param displayName String formatted display label
     * @param totalCount  int combined document (including HRM) and laboratory count
     * @param docCount    int document count (including folded HRM count)
     * @param labCount    int laboratory count
     * @param hrmCount    int HRM count
     */
    public record PatientSidebarEntry(
            int id,
            String displayName,
            int totalCount,
            int docCount,
            int labCount,
            int hrmCount) {
    }
}
