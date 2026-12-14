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
import jakarta.servlet.http.HttpServletResponse;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.beans.factory.annotation.Autowired;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcTeleplanAccessValidator;
import io.github.carlos_emr.carlos.billings.ca.bc.service.LegacyBcTeleplanExportService;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanExportErrors;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.AsciiStrings;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * Mutation gate for the legacy BC group export service. The service commits complete
 * files, activity, logs and claim statuses before forwarding to the activity-list JSP.
 * Enforces POST-only AND {@code _admin.billing w} for clinic-wide ({@code providers=all})
 * or cross-provider generation (or {@code _billing w} restricted to the caller's own practitioner
 * identity and site scope). GET requests return 405.
 * <p>
 * Class name retains the {@code View...} prefix for consistency with
 * sibling gate actions in this migration; behavior is mutation-gate.
 *
 * @since 2026-04-13
 */
public final class ViewGenTeleplanGroupReport2Action extends ActionSupport {

    private final transient SecurityInfoManager securityInfoManager;
    private final transient ProviderDataDao providerDataDao;
    private final transient SiteDao siteDao;
    private final transient ProviderDao providerDao;

    /**
     * Constructs the mutation gate with its Spring-injected collaborators.
     *
     * @param securityInfoManager SecurityInfoManager checks billing write and privacy scope privileges
     * @param providerDataDao ProviderDataDao resolves provider/team/site records
     * @param siteDao SiteDao enforces active-site filtering when site privacy is active
     * @param providerDao ProviderDao checks whether a practitioner number is shared outside scope
     */
    @Autowired
    public ViewGenTeleplanGroupReport2Action(SecurityInfoManager securityInfoManager,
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
    public ViewGenTeleplanGroupReport2Action() {
        this(SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(ProviderDataDao.class),
                null,
                null);
    }

    /**
     * Enforces the POST-only and billing-write/provider-scope gate contract and runs
     * legacy BC Teleplan group export generation.
     *
     * @return String the Struts result string
     * @throws Exception if the underlying Struts framework signals an error
     * @since 2026-04-13
     */
    @Override
    public String execute() throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!AsciiStrings.equalsIgnoreCase("POST", request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        if (loggedInInfo == null) {
            throw new SecurityException("missing required sec object (_admin.billing)");
        }

        String providersParam = request.getParameter("providers");
        BcTeleplanAccessValidator.requireGeneratePrivilege(
                securityInfoManager, loggedInInfo, providersParam, providerDataDao, siteDao, providerDao);

        // The selection check above covers the invoice header; the generator checks every claim line's
        // practitioner against this write scope inside its transaction (corrected invoices can mix them).
        BcTeleplanAccessValidator.Scope writeScope = BcTeleplanAccessValidator.resolveGenerateScope(
                securityInfoManager, loggedInInfo, providerDataDao, siteDao, providerDao);
        try {
            var selection = new LegacyBcTeleplanExportService.Selection(
                    providersParam, request.getParameter("monthCode"),
                    request.getParameter("verCode"), request.getParameter("billcenter"));
            SpringUtils.getBean(LegacyBcTeleplanExportService.class)
                    .generate(selection, loggedInInfo.getLoggedInProviderNo(), writeScope);
        } catch (SecurityException refused) {
            // An out-of-scope contributing practitioner is an authorization failure, not an export error.
            throw refused;
        } catch (Exception failure) {
            var error = TeleplanExportErrors.describe(failure);
            MiscUtils.getLogger().error("Legacy BC Teleplan export failed: "
                    + error.message(), TeleplanExportErrors.diagnostic(failure));
            response.sendError(error.status(), error.message());
            return NONE;
        }
        return SUCCESS;
    }
}
