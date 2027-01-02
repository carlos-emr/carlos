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

import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Service;

import java.util.Objects;

/**
 * Assembles {@link RxTopLinksViewModel} for {@code /rx/ViewTopLinks} and {@code /rx/TopLinksFragment}.
 *
 * @since 2027-01-01
 */
@Service
public class RxTopLinksViewModelAssembler {

    private final SecurityInfoManager securityInfoManager;

    /**
     * Creates a new assembler.
     *
     * @param securityInfoManager SecurityInfoManager used to check {@code _newCasemgmt.doctorName} read privilege
     */
    public RxTopLinksViewModelAssembler(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Builds the view model from the current request and authenticated user.
     *
     * @param user LoggedInInfo authenticated user
     * @param request HttpServletRequest carrying demographic and chart context parameters
     * @return RxTopLinksViewModel immutable header bar state
     */
    public RxTopLinksViewModel assemble(LoggedInInfo user, HttpServletRequest request) {
        int requestedDemographicNo = RxSessionBeanResolver.requestedDemographicNo(request);
        String demographicNo = requestedDemographicNo > 0 ? String.valueOf(requestedDemographicNo) : "";
        String chartContext = Objects.toString(ChartProgramContext.token(request), "");
        boolean canViewMrp = user != null
                && securityInfoManager.hasPrivilege(user, "_newCasemgmt.doctorName", SecurityInfoManager.READ, null);
        return new RxTopLinksViewModel(demographicNo, chartContext, canViewMrp);
    }
}
