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
package io.github.carlos_emr.carlos.hospitalReportManager;

import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;

public class HRMUtil {
    public static final String DATE = null;
    public static final String TYPE = null;

    private HRMUtil() {
    }

    public static HRMDocument getHRMDocumentById(LoggedInInfo loggedInInfo, Integer hrmId) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public static ArrayList<HashMap<String, ? extends Object>> listHRMDocuments(
            LoggedInInfo loggedInInfo,
            String sortBy,
            boolean sortAsc,
            String demographicNo,
            boolean filterDuplicates) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public static Path renderHRM(LoggedInInfo loggedInInfo, Integer hrmId) throws PDFGenerationException {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
