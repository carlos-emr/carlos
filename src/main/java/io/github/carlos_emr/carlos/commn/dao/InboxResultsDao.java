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
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import java.util.Date;
import java.util.List;

/**
 * Data access contract for querying inbox document results across unmatched, single-patient,
 * patient-search, and provider/clinic scopes.
 *
 * @since 2026-12-19
 */
public interface InboxResultsDao {

    /**
     * Queries inbox documents matching the given filters and requires complete hydration
     * (throwing {@link IllegalStateException} if any routed rows could not be hydrated).
     *
     * @param providerNo String provider number filter ({@code "-1"} for all providers)
     * @param demographicNo String patient demographic number ({@code "0"} for unmatched, {@code null}/blank for unscoped)
     * @param patientFirstName String optional patient first-name substring filter
     * @param patientLastName String optional patient last-name substring filter
     * @param patientHealthNumber String optional patient health-number substring filter
     * @param status String routing status filter (blank excludes {@code 'X'} and {@code NULL})
     * @param isPaged boolean whether to apply pagination
     * @param page Integer zero-based page number when {@code isPaged} is {@code true}
     * @param pageSize Integer maximum page size when {@code isPaged} is {@code true}
     * @param mixLabsAndDocs boolean retained for caller signature compatibility
     * @param isAbnormal Boolean abnormal flag filter ({@code null} for all)
     * @param startDate Date optional inclusive lower date bound
     * @param endDate Date optional last day, listed up to its end whatever time the value carries
     * @param acknowledgedSince Date optional inclusive lower bound on routing {@code timestamp}
     * @return List&lt;LabResultData&gt; hydrated inbox document items
     */
    List<LabResultData> populateDocumentResultsData(
            String providerNo,
            String demographicNo,
            String patientFirstName,
            String patientLastName,
            String patientHealthNumber,
            String status,
            boolean isPaged,
            Integer page,
            Integer pageSize,
            boolean mixLabsAndDocs,
            Boolean isAbnormal,
            Date startDate,
            Date endDate,
            Date acknowledgedSince);

    /**
     * Queries inbox documents matching the given filters and returns both hydrated items and the
     * count of routed rows whose underlying document could not be loaded.
     *
     * @param providerNo String provider number filter ({@code "-1"} for all providers)
     * @param demographicNo String patient demographic number ({@code "0"} for unmatched, {@code null}/blank for unscoped)
     * @param patientFirstName String optional patient first-name substring filter
     * @param patientLastName String optional patient last-name substring filter
     * @param patientHealthNumber String optional patient health-number substring filter
     * @param status String routing status filter (blank excludes {@code 'X'} and {@code NULL})
     * @param isPaged boolean whether to apply pagination
     * @param page Integer zero-based page number when {@code isPaged} is {@code true}
     * @param pageSize Integer maximum page size when {@code isPaged} is {@code true}
     * @param mixLabsAndDocs boolean retained for caller signature compatibility
     * @param isAbnormal Boolean abnormal flag filter ({@code null} for all)
     * @param startDate Date optional inclusive lower date bound
     * @param endDate Date optional last day, listed up to its end whatever time the value carries
     * @param acknowledgedSince Date optional inclusive lower bound on routing {@code timestamp}
     * @return InboxDocumentResults hydrated items and omitted row count
     */
    default InboxDocumentResults readDocumentResults(
            String providerNo,
            String demographicNo,
            String patientFirstName,
            String patientLastName,
            String patientHealthNumber,
            String status,
            boolean isPaged,
            Integer page,
            Integer pageSize,
            boolean mixLabsAndDocs,
            Boolean isAbnormal,
            Date startDate,
            Date endDate,
            Date acknowledgedSince) {
        return new InboxDocumentResults(
                populateDocumentResultsData(
                        providerNo,
                        demographicNo,
                        patientFirstName,
                        patientLastName,
                        patientHealthNumber,
                        status,
                        isPaged,
                        page,
                        pageSize,
                        mixLabsAndDocs,
                        isAbnormal,
                        startDate,
                        endDate,
                        acknowledgedSince),
                0);
    }
}
