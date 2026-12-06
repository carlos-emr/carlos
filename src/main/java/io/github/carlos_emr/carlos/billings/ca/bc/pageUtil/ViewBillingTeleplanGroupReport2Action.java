/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.billings.ca.bc.service.BcTeleplanAccessValidator;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

/**
 * View gate for {@code billing/CA/BC/billingTeleplanGroupReport.jsp}. Enforces
 * {@code _admin.billing r} or {@code _billing r} before forwarding to the JSP, and computes the
 * caller's provider/site scope so non-admin or site-restricted logins only view and select
 * authorized batches and practitioners.
 *
 * @since 2026-04-13
 */
public final class ViewBillingTeleplanGroupReport2Action extends ActionSupport {

    /** Request attribute holding the caller's resolved {@link BcTeleplanAccessValidator.Scope}. */
    public static final String SCOPE_ATTRIBUTE = "teleplanReadScope";
    /** Request attribute indicating whether the caller may generate clinic-wide {@code all} batches. */
    public static final String CAN_GENERATE_ALL_ATTRIBUTE = "teleplanCanGenerateAll";

    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
    private ProviderDataDao providerDataDao = SpringUtils.getBean(ProviderDataDao.class);

    /**
     * Enforces billing read authorization and exposes the caller's BC Teleplan provider/site
     * scope to the JSP.
     *
     * @return String the Struts result string ({@link #SUCCESS})
     * @throws Exception if the underlying Struts framework signals an error
     * @since 2026-04-13
     */
    @Override
    public String execute() throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        BcTeleplanAccessValidator.requireBillingRead(securityInfoManager, loggedInInfo);
        BcTeleplanAccessValidator.Scope scope = BcTeleplanAccessValidator.resolveReadScope(
                securityInfoManager, loggedInInfo, providerDataDao);
        boolean canGenerateAll = BcTeleplanAccessValidator.canGenerateAll(securityInfoManager, loggedInInfo);
        request.setAttribute(SCOPE_ATTRIBUTE, scope);
        request.setAttribute(CAN_GENERATE_ALL_ATTRIBUTE, canGenerateAll);

        return SUCCESS;
    }
}
