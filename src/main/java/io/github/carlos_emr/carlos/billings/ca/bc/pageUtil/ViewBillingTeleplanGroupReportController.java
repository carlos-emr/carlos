/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcTeleplanAccessValidator;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * The historical group-report bookmark opens {@code TeleplanSubmission.jsp}. Enforces
 * {@code _admin.billing r} or {@code _billing r} before forwarding to the JSP, and computes the
 * caller's provider/site scope so non-admin or site-restricted logins only view and select
 * authorized batches and practitioners.
 *
 * @since 2026-04-13
 */
@PageController
public final class ViewBillingTeleplanGroupReportController extends PageSupport {

    /** Request attribute holding the caller's resolved {@link BcTeleplanAccessValidator.Scope}. */
    public static final String SCOPE_ATTRIBUTE = "teleplanReadScope";
    /**
     * Request attribute holding the caller's {@link BcTeleplanAccessValidator.Scope} for generation:
     * the practitioner numbers {@code GenerateTeleplanFileController} would accept as a selection.
     */
    public static final String GENERATE_SCOPE_ATTRIBUTE = "teleplanGenerateScope";
    /** Request attribute indicating whether the caller may generate clinic-wide {@code all} batches. */
    public static final String CAN_GENERATE_ALL_ATTRIBUTE = "teleplanCanGenerateAll";

    private final transient SecurityInfoManager securityInfoManager;
    private final transient ProviderDataDao providerDataDao;
    private final transient SiteDao siteDao;
    private final transient ProviderDao providerDao;

    /**
     * Constructs the view gate with its Spring-injected collaborators.
     *
     * @param securityInfoManager SecurityInfoManager checks billing read and privacy scope privileges
     * @param providerDataDao ProviderDataDao resolves provider/team/site records
     * @param siteDao SiteDao enforces active-site filtering when site privacy is active
     * @param providerDao ProviderDao checks whether a practitioner number is shared outside scope
     */
    @Autowired
    public ViewBillingTeleplanGroupReportController(SecurityInfoManager securityInfoManager,
                                                 ProviderDataDao providerDataDao,
                                                 SiteDao siteDao,
                                                 ProviderDao providerDao) {
        this.securityInfoManager = securityInfoManager;
        this.providerDataDao = providerDataDao;
        this.siteDao = siteDao;
        this.providerDao = providerDao;
    }

    /**
     * No-argument compatibility constructor for legacy non-Spring instantiation.
     */
    public ViewBillingTeleplanGroupReportController() {
        this(SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(ProviderDataDao.class),
                null,
                null);
    }

    /**
     * Enforces billing read authorization and exposes the caller's BC Teleplan provider/site
     * read scope (archive listing) and generation scope (provider selection) to the JSP.
     *
     * @return String the Struts result string ({@link #SUCCESS})
     * @throws Exception if the underlying Struts framework signals an error
     * @since 2026-04-13
     */
    @RequestMapping(path = "/billing/CA/BC/ViewBillingTeleplanGroupReport",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/billing/CA/BC/TeleplanSubmission.jsp")
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        BcTeleplanAccessValidator.requireBillingRead(securityInfoManager, loggedInInfo);
        BcTeleplanAccessValidator.Scope scope = BcTeleplanAccessValidator.resolveReadScope(
                securityInfoManager, loggedInInfo, providerDataDao, siteDao, providerDao);
        // The provider list offers only selections the generator accepts, which is the write scope.
        BcTeleplanAccessValidator.Scope generateScope = BcTeleplanAccessValidator.resolveGenerateScope(
                securityInfoManager, loggedInInfo, providerDataDao, siteDao, providerDao);
        boolean canGenerateAll = BcTeleplanAccessValidator.canGenerateAll(securityInfoManager, loggedInInfo);
        request.setAttribute(SCOPE_ATTRIBUTE, scope);
        request.setAttribute(GENERATE_SCOPE_ATTRIBUTE, generateScope);
        request.setAttribute(CAN_GENERATE_ALL_ATTRIBUTE, canGenerateAll);

        return SUCCESS;
    }
}
