/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.hrm.web;

import io.github.carlos_emr.carlos.integration.hrm.dao.HrmAlertEventDao;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmFeatureAvailability;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;

/**
 * Lets other pages tell an HRM administrator that alerts wait on the HRM configuration page, which nobody opens
 * while everything seems to work.
 *
 * @since 2026-12-25
 */
public final class HrmOpenAlertLoader {

    /** Request attribute with the number of open alerts; absent for anyone who may not see them. */
    public static final String COUNT_ATTR = "hrmOpenAlertCount";

    private final SecurityInfoManager securityInfoManager;
    private final HrmFeatureAvailability featureAvailability;
    private final HrmAlertEventDao alertEventDao;

    /**
     * @param securityInfoManager SecurityInfoManager decides who administers HRM
     */
    public HrmOpenAlertLoader(SecurityInfoManager securityInfoManager) {
        this(securityInfoManager, new HrmFeatureAvailability(), null);
    }

    HrmOpenAlertLoader(
            SecurityInfoManager securityInfoManager,
            HrmFeatureAvailability featureAvailability,
            HrmAlertEventDao alertEventDao) {
        this.securityInfoManager = securityInfoManager;
        this.featureAvailability = featureAvailability;
        this.alertEventDao = alertEventDao;
    }

    /**
     * Puts the number of open alerts on the request. A failure to read it must not keep the page from opening.
     *
     * @param request      HttpServletRequest request of the page
     * @param loggedInInfo LoggedInInfo person who opens the page
     */
    public void load(HttpServletRequest request, LoggedInInfo loggedInInfo) {
        if (!featureAvailability.isOntarioDeployment()
                || !HrmAdminSupport.hasAdminPrivilege(securityInfoManager, loggedInInfo, SecurityInfoManager.READ)) {
            return;
        }
        try {
            HrmAlertEventDao alerts = alertEventDao != null
                    ? alertEventDao
                    : HrmAdminSupport.optionalBean(HrmAlertEventDao.class);
            if (alerts != null) {
                request.setAttribute(COUNT_ATTR, alerts.countUnacknowledged());
            }
        } catch (RuntimeException e) {
            MiscUtils.getLogger().warn("Unable to count open HRM alerts: {}", e.getClass().getSimpleName());
        }
    }
}
