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

import io.github.carlos_emr.carlos.billings.ca.bc.service.BcTeleplanAccessValidator;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanExportErrors;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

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

    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
    private ProviderDataDao providerDataDao = SpringUtils.getBean(ProviderDataDao.class);

    /**
     * Enforces the POST-only and billing-write/provider-scope gate contract and runs
     * legacy BC Teleplan group export generation.
     *
     * @return String the Struts result string
     * @throws Exception if the underlying Struts framework signals an error
     * @since 2026-04-13
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    @Override
    public String execute() throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        String providersParam = request.getParameter("providers");
        BcTeleplanAccessValidator.requireGeneratePrivilege(
                securityInfoManager, loggedInInfo, providersParam, providerDataDao);

        try {
            var selection = new io.github.carlos_emr.carlos.billings.ca.bc.service.LegacyBcTeleplanExportService.Selection(
                    providersParam, request.getParameter("monthCode"),
                    request.getParameter("verCode"), request.getParameter("billcenter"));
            SpringUtils.getBean(io.github.carlos_emr.carlos.billings.ca.bc.service.LegacyBcTeleplanExportService.class)
                    .generate(selection, loggedInInfo.getLoggedInProviderNo());
        } catch (Exception failure) {
            var error = TeleplanExportErrors.describe(failure);
            io.github.carlos_emr.carlos.utility.MiscUtils.getLogger().error("Legacy BC Teleplan export failed: "
                    + error.message(), TeleplanExportErrors.diagnostic(failure));
            response.sendError(error.status(), error.message());
            return NONE;
        }
        return SUCCESS;
    }
}
