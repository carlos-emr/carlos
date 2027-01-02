/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications by CARLOS Contributors, 2026.
 * Extracted from WEB-INF/jsp/rx/TopLinks.jsp so the shared header fragment
 * contains no scriptlets or security tag checks.
 */
package io.github.carlos_emr.carlos.prescript.web;

/**
 * Immutable view model for {@code WEB-INF/jsp/rx/TopLinks.jsp}.
 *
 * @since 2027-01-01
 */
public final class RxTopLinksViewModel {

    private final String demographicNo;
    private final String chartContext;
    private final boolean canViewMrp;

    /**
     * Constructs the view model for the Rx top header bar.
     *
     * @param demographicNo String positive demographic identifier, or empty string when absent
     * @param chartContext String signed chart program context token, or empty string when absent
     * @param canViewMrp boolean true when the caller may read {@code _newCasemgmt.doctorName}
     */
    public RxTopLinksViewModel(String demographicNo, String chartContext, boolean canViewMrp) {
        this.demographicNo = demographicNo == null ? "" : demographicNo;
        this.chartContext = chartContext == null ? "" : chartContext;
        this.canViewMrp = canViewMrp;
    }

    /** @return String demographic identifier for {@code rx-patient-context.js} */
    public String getDemographicNo() {
        return demographicNo;
    }

    /** @return String chart context token for {@code rx-patient-context.js} */
    public String getChartContext() {
        return chartContext;
    }

    /** @return boolean true when the caller holds read access to {@code _newCasemgmt.doctorName} */
    public boolean isCanViewMrp() {
        return canViewMrp;
    }
}
