/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * Clean-Room v2 minimal Tier B ABI stub (zero legacy implementation).
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import java.util.Date;
import java.util.List;

public interface InboxResultsDao {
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
        return new InboxDocumentResults(
                populateDocumentResultsData(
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
                        acknowledgedSince),
                0);
    }
}
