/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mds.pageUtil;

import org.apache.commons.lang3.StringUtils;

import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;

/** What the pages of a report send with a review or a comment. */
public record ReportReviewForm(Integer segmentID, String labType, String status, String comment, String multiID, String ajaxcall) {

    /** Whether it says which report gets which status. */
    boolean isComplete() {
        return segmentID != null && segmentID > 0 && LabResultData.isReportType(labType) && !StringUtils.isEmpty(status);
    }

    char statusCode() {
        return status.charAt(0);
    }
}
