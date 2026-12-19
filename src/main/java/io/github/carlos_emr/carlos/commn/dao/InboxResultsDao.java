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
            String p0,
            String p1,
            String p2,
            String p3,
            String p4,
            String p5,
            boolean p6,
            Integer p7,
            Integer p8,
            boolean p9,
            Boolean p10,
            Date p11,
            Date p12,
            Date p13);

    default InboxDocumentResults readDocumentResults(
            String p0,
            String p1,
            String p2,
            String p3,
            String p4,
            String p5,
            boolean p6,
            Integer p7,
            Integer p8,
            boolean p9,
            Boolean p10,
            Date p11,
            Date p12,
            Date p13) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
