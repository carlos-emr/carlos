/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.integration.dhdr.web;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.integration.dhdr.assembler.DhdrTransactionLogViewModelAssembler;
import io.github.carlos_emr.carlos.integration.dhdr.assembler.DhdrTransactionLogViewModelAssembler.Problem;
import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrTransactionLogCommand;
import io.github.carlos_emr.carlos.integration.dhdr.config.DhdrPrivileges;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrAvailability;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrTransactionLogPages;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrAvailabilityResolver;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrTransactionLogLoader;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrText;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrAuditFilterValidator;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.ResourceBundle;

/**
 * {@code GET admin/dhdr/transactionLog}: the DHDR transaction log (DHDR15.01, CM07.01, OAG04.01,
 * plan section 11.5), with one list of DHDR interactions and one of Context Management
 * interactions, each paged on its own. Requires {@code _admin.dhdr.audit} read, and exists on
 * Ontario installs only (404 elsewhere), whether or not DHDR is switched on.
 *
 * <p>Parameters, all optional: {@code from} and {@code to} ({@code yyyy-MM-dd}),
 * {@code providerNo}, {@code demographicNo}, {@code outcome}, {@code reference},
 * {@code dhdrPage} and {@code cmsPage}. None of them is a name, so they may be in the address.
 * The log holds no names or health card numbers; each reading is written to the audit log
 * without the filters.</p>
 *
 * @since 2026-12-08
 */
@PageController
public class ViewDhdrTransactionLogController extends PageSupport {

    private static final long serialVersionUID = 1L;

    private static final Logger LOG = LogManager.getLogger(ViewDhdrTransactionLogController.class);

    private final transient SecurityInfoManager securityInfoManager;
    private final ObjectProvider<DhdrAvailabilityResolver> availabilityResolver;
    private final ObjectProvider<DhdrAuditFilterValidator> validator;
    private final ObjectProvider<DhdrTransactionLogLoader> loader;
    private final ObjectProvider<DhdrTransactionLogViewModelAssembler> assembler;

    /**
     * @param securityInfoManager  SecurityInfoManager checks the privilege
     * @param availabilityResolver DhdrAvailabilityResolver says whether this is an Ontario install
     *                             and whether the DHDR tables can be read
     * @param validator            DhdrAuditFilterValidator reads the filters
     * @param loader               DhdrTransactionLogLoader reads the two pages
     * @param assembler            DhdrTransactionLogViewModelAssembler builds the page's model
     */
    public ViewDhdrTransactionLogController(SecurityInfoManager securityInfoManager,
            ObjectProvider<DhdrAvailabilityResolver> availabilityResolver,
            ObjectProvider<DhdrAuditFilterValidator> validator,
            ObjectProvider<DhdrTransactionLogLoader> loader,
            ObjectProvider<DhdrTransactionLogViewModelAssembler> assembler) {
        this.securityInfoManager = securityInfoManager;
        this.availabilityResolver = availabilityResolver;
        this.validator = validator;
        this.loader = loader;
        this.assembler = assembler;
    }

    @RequestMapping(path = "/admin/dhdr/transactionLog", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/admin/dhdr/transactionLog.jsp")
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, DhdrPrivileges.ADMIN_AUDIT, "r", null)) {
            throw new SecurityException("missing required sec object (" + DhdrPrivileges.ADMIN_AUDIT + ")");
        }
        if (!"GET".equals(request.getMethod())) {
            response.setHeader("Allow", "GET");
            DhdrWebReplies.sendError(response, HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        DhdrAvailability availability = availabilityResolver.getObject().resolve();
        if (!availability.isOntario()) {
            DhdrWebReplies.sendError(response, HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        ResourceBundle bundle = ResourceBundle.getBundle(DhdrText.BUNDLE, LocaleUtils.resolveBundleLocale(request));
        Map<String, String> filters = new HashMap<>();
        for (String name : DhdrAuditFilterValidator.LOG_FILTERS) {
            filters.put(name, request.getParameter(name));
        }
        filters.put(DhdrAuditFilterValidator.DHDR_PAGE, request.getParameter(DhdrAuditFilterValidator.DHDR_PAGE));
        filters.put(DhdrAuditFilterValidator.CMS_PAGE, request.getParameter(DhdrAuditFilterValidator.CMS_PAGE));

        DhdrWebReplies.applySensitiveHeaders(response);
        if (availability.state() == DhdrAvailability.State.SCHEMA_NOT_READY) {
            request.setAttribute("model",
                    assembler.getObject().assemble(filters, List.of(), null, null, Problem.UNREADABLE, bundle));
            return SUCCESS;
        }
        DhdrAuditFilterValidator.Result<DhdrTransactionLogCommand> result = validator.getObject().transactionLog(filters);
        if (!result.isValid()) {
            request.setAttribute("model", assembler.getObject().assemble(filters, result.errors(), null, null, null, bundle));
            return SUCCESS;
        }
        DhdrTransactionLogPages pages;
        try {
            pages = loader.getObject().load(result.command());
        } catch (SecurityException denied) {
            throw denied;
        } catch (RuntimeException unreadable) {
            LOG.error("The DHDR transaction log could not be read: {}", unreadable.getClass().getName());
            request.setAttribute("model",
                    assembler.getObject().assemble(filters, List.of(), result.command(), null, Problem.FAILED, bundle));
            return SUCCESS;
        }
        // The audit row says that the log was read, and which pages; never the filters.
        LogAction.addLog(loggedInInfo, LogConst.READ, LogConst.CON_DHDR, "transactionLog", null,
                "transactionLog dhdrPage=" + pages.dhdr().page() + " cmsPage=" + pages.cms().page());
        request.setAttribute("model", assembler.getObject().assemble(filters, List.of(), result.command(), pages, null, bundle));
        return SUCCESS;
    }
}
