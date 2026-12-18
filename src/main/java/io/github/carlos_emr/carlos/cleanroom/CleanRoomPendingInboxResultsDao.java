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
package io.github.carlos_emr.carlos.cleanroom;

import io.github.carlos_emr.carlos.commn.dao.InboxResultsDao;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import java.util.Date;
import java.util.List;
import org.springframework.stereotype.Repository;

@Repository("inboxResultsDao")
public class CleanRoomPendingInboxResultsDao implements InboxResultsDao {
    private static UnsupportedOperationException pending() {
        return new UnsupportedOperationException("Clean-Room v2 pending batch implementation");
    }

    @Override
    public List<LabResultData> populateDocumentResultsData(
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
        throw pending();
    }
}
