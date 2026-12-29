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
import io.github.carlos_emr.carlos.integration.dhdr.assembler.DhdrConsentReportViewModelAssembler;
import io.github.carlos_emr.carlos.integration.dhdr.assembler.DhdrConsentReportViewModelAssembler.Problem;
import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrConsentReportCommand;
import io.github.carlos_emr.carlos.integration.dhdr.config.DhdrPrivileges;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrAvailability;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentReport;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrAvailabilityResolver;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrConsentReportLoader;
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
 * {@code GET, POST admin/dhdr/consentReport}: the temporary consent unblock report (OntarioMD
 * DHDR13.02, plan section 11.5). Requires {@code _admin.dhdr.audit} read, and exists on Ontario
 * installs only (404 elsewhere), whether or not DHDR is switched on.
 *
 * <p>GET shows the most recent decisions, unfiltered; any parameter is ignored. POST carries the
 * filters and the page, so that a patient's last name never appears in an address, a browser
 * history or an access log (plan section 4.3). Reading the report changes nothing: it is a
 * read gate that accepts POST, not a mutator. Each reading is written to the audit log without
 * the filters, which may name a patient.</p>
 *
 * @since 2026-12-08
 */
@PageController
public class ViewDhdrConsentReportController extends PageSupport {

    private static final long serialVersionUID = 1L;

    private static final Logger LOG = LogManager.getLogger(ViewDhdrConsentReportController.class);

    private final transient SecurityInfoManager securityInfoManager;
    private final ObjectProvider<DhdrAvailabilityResolver> availabilityResolver;
    private final ObjectProvider<DhdrAuditFilterValidator> validator;
    private final ObjectProvider<DhdrConsentReportLoader> loader;
    private final ObjectProvider<DhdrConsentReportViewModelAssembler> assembler;

    /**
     * @param securityInfoManager  SecurityInfoManager checks the privilege
     * @param availabilityResolver DhdrAvailabilityResolver says whether this is an Ontario install
     *                             and whether the DHDR tables can be read
     * @param validator            DhdrAuditFilterValidator reads the filters
     * @param loader               DhdrConsentReportLoader reads the page
     * @param assembler            DhdrConsentReportViewModelAssembler builds the page's model
     */
    public ViewDhdrConsentReportController(SecurityInfoManager securityInfoManager,
            ObjectProvider<DhdrAvailabilityResolver> availabilityResolver,
            ObjectProvider<DhdrAuditFilterValidator> validator,
            ObjectProvider<DhdrConsentReportLoader> loader,
            ObjectProvider<DhdrConsentReportViewModelAssembler> assembler) {
        this.securityInfoManager = securityInfoManager;
        this.availabilityResolver = availabilityResolver;
        this.validator = validator;
        this.loader = loader;
        this.assembler = assembler;
    }

    @RequestMapping(path = "/admin/dhdr/consentReport", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/admin/dhdr/consentReport.jsp")
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, DhdrPrivileges.ADMIN_AUDIT, "r", null)) {
            throw new SecurityException("missing required sec object (" + DhdrPrivileges.ADMIN_AUDIT + ")");
        }
        String method = request.getMethod();
        boolean posted = "POST".equals(method);
        if (!posted && !"GET".equals(method)) {
            response.setHeader("Allow", "GET, POST");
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
        if (posted) {
            for (String name : DhdrAuditFilterValidator.REPORT_FILTERS) {
                filters.put(name, request.getParameter(name));
            }
            filters.put(DhdrAuditFilterValidator.PAGE, request.getParameter(DhdrAuditFilterValidator.PAGE));
        }

        DhdrWebReplies.applySensitiveHeaders(response);
        if (availability.state() == DhdrAvailability.State.SCHEMA_NOT_READY) {
            request.setAttribute("model", assembler.getObject().assemble(filters, List.of(), null, Problem.UNREADABLE, bundle));
            return SUCCESS;
        }
        DhdrAuditFilterValidator.Result<DhdrConsentReportCommand> result = validator.getObject().consentReport(filters);
        if (!result.isValid()) {
            request.setAttribute("model", assembler.getObject().assemble(filters, result.errors(), null, null, bundle));
            return SUCCESS;
        }
        DhdrConsentReport report;
        try {
            report = loader.getObject().load(result.command());
        } catch (SecurityException denied) {
            throw denied;
        } catch (RuntimeException unreadable) {
            LOG.error("The DHDR consent report could not be read: {}", unreadable.getClass().getName());
            request.setAttribute("model", assembler.getObject().assemble(filters, List.of(), null, Problem.FAILED, bundle));
            return SUCCESS;
        }
        // The audit row says that the report was read, and which page; never the filters.
        LogAction.addLog(loggedInInfo, LogConst.READ, LogConst.CON_DHDR, "consentReport", null,
                "consentReport page=" + report.page().page() + (result.command().isFiltered() ? " filtered" : ""));
        request.setAttribute("model", assembler.getObject().assemble(filters, List.of(), report, null, bundle));
        return SUCCESS;
    }
}
