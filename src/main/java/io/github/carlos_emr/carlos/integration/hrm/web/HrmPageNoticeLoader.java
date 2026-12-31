/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.hrm.web;

import io.github.carlos_emr.carlos.integration.hrm.dao.HrmAlertEventDao;
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmSftpConfigDao;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmSftpConfig;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmFeatureAvailability;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;

/**
 * What pages outside the HRM ones show about HRM: to an administrator, that alerts wait on the HRM configuration
 * page, which nobody opens while everything seems to work; to a reader of hospital reports, that he can fetch them.
 *
 * @since 2026-12-25
 */
public final class HrmPageNoticeLoader {

    /** Request attribute with the number of open alerts; absent for anyone who may not see them. */
    public static final String COUNT_ATTR = "hrmOpenAlertCount";

    /** Request attribute that is true when the user can fetch hospital reports at once. */
    public static final String FETCH_ATTR = "hrmFetchOffered";

    private final SecurityInfoManager securityInfoManager;
    private final HrmFeatureAvailability featureAvailability;
    private final HrmAlertEventDao alertEventDao;
    private final HrmSftpConfigDao configDao;

    /**
     * @param securityInfoManager SecurityInfoManager decides who administers HRM
     */
    public HrmPageNoticeLoader(SecurityInfoManager securityInfoManager) {
        this(securityInfoManager, new HrmFeatureAvailability(), optionalBean(HrmAlertEventDao.class),
                optionalBean(HrmSftpConfigDao.class));
    }

    HrmPageNoticeLoader(
            SecurityInfoManager securityInfoManager,
            HrmFeatureAvailability featureAvailability,
            HrmAlertEventDao alertEventDao,
            HrmSftpConfigDao configDao) {
        this.securityInfoManager = securityInfoManager;
        this.featureAvailability = featureAvailability;
        this.alertEventDao = alertEventDao;
        this.configDao = configDao;
    }

    /**
     * Puts the number of open alerts on the request. A failure to read it must not keep the page from opening.
     *
     * @param request      HttpServletRequest request of the page
     * @param loggedInInfo LoggedInInfo person who opens the page
     */
    public void loadOpenAlerts(HttpServletRequest request, LoggedInInfo loggedInInfo) {
        if (alertEventDao == null || !featureAvailability.isOntarioDeployment()
                || !HrmAdminRight.has(securityInfoManager, loggedInInfo, SecurityInfoManager.READ)) {
            return;
        }
        try {
            request.setAttribute(COUNT_ATTR, alertEventDao.countUnacknowledged());
        } catch (RuntimeException e) {
            MiscUtils.getLogger().warn("Unable to count open HRM alerts{}", LogSafe.exceptionTrace(e));
        }
    }

    /**
     * Offers to fetch hospital reports where the clinic receives them through HRM.
     *
     * @param request      HttpServletRequest request of the page
     * @param loggedInInfo LoggedInInfo person who opens the page
     */
    public void loadFetchLink(HttpServletRequest request, LoggedInInfo loggedInInfo) {
        if (configDao == null || !featureAvailability.isOntarioDeployment()
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", SecurityInfoManager.READ, null)) {
            return;
        }
        try {
            request.setAttribute(FETCH_ATTR, configDao.findSingleton().filter(HrmSftpConfig::isEnabled).isPresent());
        } catch (RuntimeException e) {
            MiscUtils.getLogger().warn("Unable to read the HRM settings{}", LogSafe.exceptionTrace(e));
        }
    }

    /** The bean, or {@code null} on a server that cannot create it. */
    private static <T> T optionalBean(Class<T> type) {
        try {
            return SpringUtils.getBean(type);
        } catch (RuntimeException notAvailable) {
            MiscUtils.getLogger().warn("The notices of HRM do without {}{}", type.getSimpleName(),
                    LogSafe.exceptionTrace(notAvailable));
            return null;
        }
    }
}
