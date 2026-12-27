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

import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Objects;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.interceptor.parameter.StrutsParameter;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * {@code GET /ereferral/viewWorkqueue}: read-only clinician eReferral and eConsult workqueue
 * displaying outbound/inbound requests, Task statuses, and revoked tombstones ({@code _con r} or
 * {@code _ereferral r}).
 *
 * @since 2026-12-21
 */
public class ViewEReferralWorkqueue2Action extends ActionSupport {

    private static final long serialVersionUID = 1L;
    private static final int DEFAULT_LIMIT = 50;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient SmartFeatureAvailability availability;
    private final transient EReferralRequestDao requestDao;
    private transient CaseManagementManager caseManagementManager;

    private String demographicNo;

    public ViewEReferralWorkqueue2Action() {
        this(
                SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(SmartFeatureAvailability.class),
                SpringUtils.getBean(EReferralRequestDao.class));
        this.caseManagementManager = resolveOptionalBean(CaseManagementManager.class);
    }

    public ViewEReferralWorkqueue2Action(
            SecurityInfoManager securityInfoManager,
            SmartFeatureAvailability availability,
            EReferralRequestDao requestDao) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.availability = Objects.requireNonNull(availability, "availability");
        this.requestDao = Objects.requireNonNull(requestDao, "requestDao");
    }

    /** Injects optional {@link CaseManagementManager} for CAISI program-domain isolation. */
    @Autowired(required = false)
    public void setCaseManagementManager(CaseManagementManager caseManagementManager) {
        this.caseManagementManager = caseManagementManager;
    }

    public String getDemographicNo() {
        return demographicNo;
    }

    @StrutsParameter
    public void setDemographicNo(String demographicNo) {
        this.demographicNo = demographicNo;
    }

    @Override
    public String execute() throws IOException {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        boolean hasGlobalRead = securityInfoManager.hasPrivilege(loggedInInfo, SmartPrivileges.CON, SecurityInfoManager.READ, null)
                || securityInfoManager.hasPrivilege(loggedInInfo, SmartPrivileges.EREFERRAL, SecurityInfoManager.READ, null);
        if (!hasGlobalRead) {
            throw new SecurityException("missing required sec object (_con/_ereferral)");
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

        String providerNo = loggedInInfo != null ? loggedInInfo.getLoggedInProviderNo() : null;
        List<EReferralRequest> rows;
        if (demographicNo != null && !demographicNo.isBlank()) {
            int demoId = parsePositiveInt(demographicNo);
            if (demoId <= 0) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
            if (!SmartPrivileges.hasPatientChartAccess(securityInfoManager, loggedInInfo, demoId)
                    || !SmartPrivileges.hasEReferralReadAccess(securityInfoManager, loggedInInfo, demoId)
                    || !SmartPrivileges.isInProgramDomain(caseManagementManager, providerNo, demoId)) {
                throw new SecurityException("missing required sec object (_demographic/_con)");
            }
            rows = requestDao.findByDemographicNo(demoId, DEFAULT_LIMIT);
        } else {
            rows = requestDao.findRecent(DEFAULT_LIMIT).stream()
                    .filter(row -> row != null
                            && row.getDemographicNo() != null
                            && row.getDemographicNo() > 0
                            && SmartPrivileges.hasPatientChartAccessReadOnly(
                                    securityInfoManager, loggedInInfo, row.getDemographicNo())
                            && SmartPrivileges.hasEReferralReadAccessReadOnly(
                                    securityInfoManager, loggedInInfo, row.getDemographicNo())
                            && SmartPrivileges.isInProgramDomain(
                                    caseManagementManager, providerNo, row.getDemographicNo()))
                    .toList();
        }

        request.setAttribute("ereferralLocale", LocaleUtils.resolveBundleLocale(request));
        request.setAttribute("ereferralRequests", rows);
        boolean canWrite = securityInfoManager.hasPrivilegeReadOnly(
                        loggedInInfo, SmartPrivileges.CON, SecurityInfoManager.WRITE, null)
                || securityInfoManager.hasPrivilegeReadOnly(
                        loggedInInfo, SmartPrivileges.EREFERRAL, SecurityInfoManager.WRITE, null);
        request.setAttribute("ereferralCanWrite", Boolean.valueOf(canWrite));
        return SUCCESS;
    }

    private static int parsePositiveInt(String raw) {
        if (raw == null || raw.isBlank() || !raw.trim().matches("^[0-9]{1,10}$")) {
            return -1;
        }
        try {
            int parsed = Integer.parseInt(raw.trim());
            return parsed > 0 ? parsed : -1;
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }

    private static <T> T resolveOptionalBean(Class<T> type) {
        try {
            return SpringUtils.getBean(type);
        } catch (RuntimeException ignored) {
            return null;
        }
    }
}
