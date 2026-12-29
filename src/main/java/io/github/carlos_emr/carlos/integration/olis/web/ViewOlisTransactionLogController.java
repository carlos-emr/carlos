/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.olis.web;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.config.OlisPrivileges;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisTransactionLogDao;
import io.github.carlos_emr.carlos.integration.olis.model.OlisTransactionLog;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Objects;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * {@code GET admin/olis/transactionLog}: renders the paginated PHI-free operational transaction
 * audit log ({@code /WEB-INF/jsp/admin/olis/transactionLog.jsp}, {@code _admin.olis r}).
 *
 * @since 2026-12-20
 */
@PageController
public class ViewOlisTransactionLogController extends PageSupport {

    private static final long serialVersionUID = 1L;
    private static final int DEFAULT_PAGE_SIZE = 50;
    private static final int MAX_PAGE_SIZE = 200;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient OlisFeatureAvailability featureAvailability;
    private final ObjectProvider<OlisTransactionLogDao> transactionLogDao;

    /**
     * Constructs the OLIS transaction audit log view action.
     *
     * @param securityInfoManager SecurityInfoManager RBAC privilege evaluator
     * @param featureAvailability OlisFeatureAvailability Ontario-region guard
     * @param transactionLogDao   OlisTransactionLogDao operational transaction log DAO
     */
    public ViewOlisTransactionLogController(
            SecurityInfoManager securityInfoManager,
            OlisFeatureAvailability featureAvailability,
            ObjectProvider<OlisTransactionLogDao> transactionLogDao) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.featureAvailability = Objects.requireNonNull(featureAvailability, "featureAvailability");
        this.transactionLogDao = Objects.requireNonNull(transactionLogDao, "transactionLogDao");
    }

    /**
     * Loads bounded operational OLIS transaction rows and forwards to the audit view JSP.
     *
     * @return String Struts result
     * @throws IOException if writing an HTTP error fails
     */
    @RequestMapping(path = "/admin/olis/transactionLog", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/admin/olis/transactionLog.jsp")
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, OlisPrivileges.ADMIN_OLIS, "r", null)) {
            throw new SecurityException("missing required sec object (" + OlisPrivileges.ADMIN_OLIS + ")");
        }
        if (!"GET".equals(request.getMethod())) {
            response.setHeader("Allow", "GET");
            OlisWebReplies.sendError(response, HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        if (!featureAvailability.isAvailable()) {
            OlisWebReplies.sendError(response, HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        Integer limitParam = OlisWebReplies.parsePositiveInt(request.getParameter("limit"));
        int limit = limitParam == null ? DEFAULT_PAGE_SIZE : Math.min(limitParam, MAX_PAGE_SIZE);
        Integer demoFilter = OlisWebReplies.parsePositiveInt(request.getParameter("demographicNo"));

        List<OlisTransactionLog> entries = demoFilter != null
                ? transactionLogDao.getObject().findByDemographicNo(demoFilter, limit)
                : transactionLogDao.getObject().findRecent(limit);

        LogAction.addLog(loggedInInfo, LogConst.READ, LogConst.CON_OLIS, "transactionLog", null,
                demoFilter != null ? "transactionLog filtered" : "transactionLog");
        OlisWebReplies.applySensitiveHeaders(response);
        request.setAttribute("olisTransactions", entries);
        request.setAttribute("olisLimit", limit);
        request.setAttribute("olisDemoFilter", demoFilter);
        return SUCCESS;
    }
}
