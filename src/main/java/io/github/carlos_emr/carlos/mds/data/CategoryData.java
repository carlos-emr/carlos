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
package io.github.carlos_emr.carlos.mds.data;

import io.github.carlos_emr.carlos.inboxhub.inboxdata.InboxPatientFilter;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.sql.SQLException;
import java.util.List;
import java.util.function.IntPredicate;

public class CategoryData {
    public CategoryData(
            String p0,
            String p1,
            String p2,
            boolean p3,
            boolean p4,
            String p5,
            String p6,
            String p7,
            String p8,
            String p9) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public int getMatchedHRMCount() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public List<PatientInfo> getPatientList() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public int getTotalDocs() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public int getTotalLabs() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public int getUnmatchedDocs() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public int getUnmatchedHRMCount() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public int getUnmatchedLabs() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void populateCountsAndPatients() throws SQLException {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setHrmPatientReadable(IntPredicate readable) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setPatientFilter(InboxPatientFilter visibility) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public static InboxPatientFilter visibilityFor(SecurityInfoManager security, LoggedInInfo actor) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
