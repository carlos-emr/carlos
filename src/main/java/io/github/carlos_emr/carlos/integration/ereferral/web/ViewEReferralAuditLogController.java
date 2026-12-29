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
package io.github.carlos_emr.carlos.integration.ereferral.web;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartAuditLogDao;
import io.github.carlos_emr.carlos.integration.smart.model.SmartAuditLog;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * {@code GET /admin/ereferral/viewAuditLog}: what applications and partner systems read or changed in CARLOS, newest
 * first and a page at a time, for everybody or for one patient ({@code _admin.ereferral r} or {@code _admin.smart r}).
 *
 * <p>The page is there on every Ontario install, also while the platform is switched off, because the entries stay.
 * Whoever reads it is written to the general log.</p>
 *
 * @since 2026-12-25
 */
@PageController
public class ViewEReferralAuditLogController extends PageSupport {

    private static final long serialVersionUID = 1L;
    private static final int PAGE_SIZE = 50;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient SmartFeatureAvailability availability;
    private final ObjectProvider<SmartAuditLogDao> auditLogDao;
    private final transient ProviderDao providerDao;

    @FormField
    private String demographicNo;
    @FormField
    private String after;

    /**
     * @param securityInfoManager SecurityInfoManager checks the privilege
     * @param availability        SmartFeatureAvailability says whether this is an Ontario install
     * @param auditLogDao         SmartAuditLogDao reads the entries
     * @param providerDao         ProviderDao the users' names
     */
    public ViewEReferralAuditLogController(
            SecurityInfoManager securityInfoManager,
            SmartFeatureAvailability availability,
            ObjectProvider<SmartAuditLogDao> auditLogDao,
            ProviderDao providerDao) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.availability = Objects.requireNonNull(availability, "availability");
        this.auditLogDao = Objects.requireNonNull(auditLogDao, "auditLogDao");
        this.providerDao = Objects.requireNonNull(providerDao, "providerDao");
    }

    /** @param demographicNo String the patient whose entries are wanted; blank for all */
    public void setDemographicNo(String demographicNo) {
        this.demographicNo = demographicNo;
    }

    /** @param after String id of the last entry of the page before */
    public void setAfter(String after) {
        this.after = after;
    }

    @RequestMapping(path = "/admin/ereferral/viewAuditLog", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/integration/ereferral/auditLog.jsp")
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, SmartPrivileges.EREFERRAL_ADMIN, "r", null)
                && !securityInfoManager.hasPrivilege(loggedInInfo, SmartPrivileges.SMART_ADMIN, "r", null)) {
            throw new SecurityException("missing required sec object (" + SmartPrivileges.EREFERRAL_ADMIN + ")");
        }
        if (!availability.isOntarioBillingRegion()) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        if (!"GET".equals(request.getMethod())) {
            response.setHeader("Allow", "GET");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        String wanted = demographicNo == null ? "" : demographicNo.trim();
        Long patient = readNumber(wanted, Integer.MAX_VALUE);
        Long last = readNumber(after, Long.MAX_VALUE);
        if (after != null && last == null) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        response.setHeader("Cache-Control", "no-store");
        request.setAttribute("ereferralLocale", LocaleUtils.resolveBundleLocale(request));
        request.setAttribute("auditDemographicNo", wanted);
        request.setAttribute("auditContinued", last != null);
        if (patient == null && !wanted.isEmpty()) {
            // Everybody's entries under a filter that was not understood could be taken for those of the patient.
            request.setAttribute("auditFilterInvalid", true);
            request.setAttribute("auditEntries", List.of());
            return SUCCESS;
        }

        // One more than the page shows, to know whether there is a next page.
        List<SmartAuditLog> found = auditLogDao.getObject().findNewestFirst(
                patient == null ? null : patient.intValue(), last, PAGE_SIZE + 1);
        List<SmartAuditLog> page = found.subList(0, Math.min(PAGE_SIZE, found.size()));
        Map<String, String> userNames = namesOfUsers(page);
        request.setAttribute("auditEntries",
                page.stream().map(row -> EReferralAuditEntryDto.of(row, userNames)).toList());
        if (found.size() > PAGE_SIZE) {
            request.setAttribute("auditNextAfter", page.getLast().getId());
        }
        LogAction.addLog(loggedInInfo, LogConst.READ, LogConst.CON_EREFERRAL, "auditLog",
                patient == null ? null : patient.toString(), null);
        return SUCCESS;
    }

    /** Reads a positive number up to {@code greatest}, or returns null for anything else. */
    private static Long readNumber(String text, long greatest) {
        if (text == null || !text.matches("[0-9]{1,18}")) {
            return null;
        }
        long number = Long.parseLong(text);
        return number > 0 && number <= greatest ? number : null;
    }

    private Map<String, String> namesOfUsers(List<SmartAuditLog> rows) {
        String[] numbers = rows.stream().map(SmartAuditLog::getProviderNo).filter(Objects::nonNull).distinct()
                .toArray(String[]::new);
        Map<String, String> names = new HashMap<>();
        if (numbers.length > 0) {
            for (Provider provider : providerDao.getProviders(numbers)) {
                names.put(provider.getProviderNo(), provider.getFormattedName());
            }
        }
        return names;
    }
}
