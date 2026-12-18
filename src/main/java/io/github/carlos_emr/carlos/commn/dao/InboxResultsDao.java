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
package io.github.carlos_emr.carlos.commn.dao;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;

/**
 * Data access contract for inbox documents, consultation HL7 attachments, and provider document routing checks.
 *
 * @since 2026-12-18
 */
public interface InboxResultsDao {

    @SuppressWarnings("rawtypes")
    ArrayList populateHL7ResultsData(String demographicNo, String consultationId, boolean attached);

    boolean isSentToProvider(String docNo, String providerNo);

    @SuppressWarnings("rawtypes")
    ArrayList populateDocumentResultsData(
            String providerNo,
            String demographicNo,
            String patientFirstName,
            String patientLastName,
            String patientHealthNumber,
            String status);

    ArrayList<LabResultData> populateDocumentResultsData(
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
            Boolean isAbnormal);

    ArrayList<LabResultData> populateDocumentResultsData(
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
            Date endDate);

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

    default InboxDocumentResults readDocumentResults(
            String providerNo,
            String demographicNo,
            String firstName,
            String lastName,
            String healthNumber,
            String status,
            boolean paged,
            Integer page,
            Integer pageSize,
            boolean mixed,
            Boolean abnormal,
            Date start,
            Date end,
            Date acknowledgedSince) {
        List<LabResultData> items = populateDocumentResultsData(
                providerNo,
                demographicNo,
                firstName,
                lastName,
                healthNumber,
                status,
                paged,
                page,
                pageSize,
                mixed,
                abnormal,
                start,
                end,
                acknowledgedSince);
        return new InboxDocumentResults(items == null ? List.of() : items, 0);
    }
}
