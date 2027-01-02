/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.web;

import io.github.carlos_emr.carlos.prescript.data.MedicationTimeline;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Service;

/**
 * Assembles {@link ChartDrugProfileViewModel} for {@code /rx/ViewChartDrugProfile} and
 * {@code /carlosrx/ViewChartDrugProfile}.
 *
 * @since 2027-01-01
 */
@Service
public class ChartDrugProfileViewModelAssembler {

    /**
     * Builds the medication-timeline view model for the authorized patient.
     *
     * @param user LoggedInInfo authenticated user
     * @param request HttpServletRequest containing timeline overlay and selection parameters
     * @return DrugProfileOutcome&lt;ChartDrugProfileViewModel&gt; ready view model or 400 if patient id is invalid
     */
    public DrugProfileOutcome<ChartDrugProfileViewModel> assemble(LoggedInInfo user, HttpServletRequest request) {
        String labType = StringUtils.noNull(request.getParameter("labType"));
        String demographicNo = StringUtils.noNull(request.getParameter("demographic_no"));
        if (demographicNo.isBlank()) {
            int resolved = RxSessionBeanResolver.requestedDemographicNo(request);
            demographicNo = resolved > 0 ? String.valueOf(resolved) : "";
        }
        int parsedDemographicNo;
        try {
            parsedDemographicNo = Integer.parseInt(demographicNo);
        } catch (NumberFormatException ignored) {
            return new DrugProfileOutcome.Error<>(400);
        }
        if (parsedDemographicNo <= 0) {
            return new DrugProfileOutcome.Error<>(400);
        }

        String testName = StringUtils.noNull(request.getParameter("testName"));
        String identifier = request.getParameter("identifier");
        if (identifier == null) {
            identifier = "NULL";
        }

        // Only the first visit defaults to all products; clearing every checkbox sends no drug values (#5004).
        boolean selectionSubmitted = "true".equals(request.getParameter("selectionSubmitted"));
        String[] requested = null;
        if (selectionSubmitted || request.getParameterValues("drug") != null) {
            requested = request.getParameterValues("drug");
            if (requested == null) {
                requested = new String[0];
            }
        }

        MedicationTimeline timeline = MedicationTimeline.load(user, parsedDemographicNo, requested);
        MedicationTimelineView timelineView = MedicationTimelineView.of(demographicNo, timeline);
        return new DrugProfileOutcome.Ready<>(
                new ChartDrugProfileViewModel(labType, demographicNo, testName, identifier, timelineView));
    }
}
