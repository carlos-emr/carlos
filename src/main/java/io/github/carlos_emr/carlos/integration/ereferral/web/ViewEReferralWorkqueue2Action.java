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

import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCommunicationDao;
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

/**
 * {@code GET /ereferral/viewWorkqueue}: read-only clinician eReferral and eConsult workqueue
 * displaying outbound/inbound requests, Task statuses, and revoked tombstones ({@code _con r}).
 *
 * @since 2026-12-21
 */
public class ViewEReferralWorkqueue2Action extends ActionSupport {

    private static final long serialVersionUID = 1L;
    private static final int DEFAULT_LIMIT = 50;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient SmartFeatureAvailability availability;
    private final transient EReferralRequestDao requestDao;
    private final transient EReferralCommunicationDao communicationDao;

    private String demographicNo;

    public ViewEReferralWorkqueue2Action() {
        this(
                SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(SmartFeatureAvailability.class),
                SpringUtils.getBean(EReferralRequestDao.class),
                SpringUtils.getBean(EReferralCommunicationDao.class));
    }

    public ViewEReferralWorkqueue2Action(
            SecurityInfoManager securityInfoManager,
            SmartFeatureAvailability availability,
            EReferralRequestDao requestDao,
            EReferralCommunicationDao communicationDao) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.availability = Objects.requireNonNull(availability, "availability");
        this.requestDao = Objects.requireNonNull(requestDao, "requestDao");
        this.communicationDao = Objects.requireNonNull(communicationDao, "communicationDao");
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

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_con)");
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

        List<EReferralRequest> rows;
        int demoId = parsePositiveInt(demographicNo);
        if (demoId > 0) {
            if (!SmartPrivileges.hasPatientChartAccess(securityInfoManager, loggedInInfo, demoId)) {
                throw new SecurityException("missing required sec object (_demographic)");
            }
            rows = requestDao.findByDemographicNo(demoId, DEFAULT_LIMIT);
        } else {
            rows = requestDao.findRecent(DEFAULT_LIMIT).stream()
                    .filter(row -> row != null
                            && row.getDemographicNo() != null
                            && row.getDemographicNo() > 0
                            && SmartPrivileges.hasPatientChartAccess(
                                    securityInfoManager, loggedInInfo, row.getDemographicNo()))
                    .toList();
        }

        request.setAttribute("ereferralLocale", LocaleUtils.resolveBundleLocale(request));
        request.setAttribute("ereferralRequests", rows);
        request.setAttribute("ereferralNeedsToBeSeenIds", communicationDao.findNeedsToBeSeen(
                rows.stream().filter(row -> !row.isRevoked()).map(EReferralRequest::getId).toList()));
        request.setAttribute("ereferralCanWrite",
                Boolean.valueOf(securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.WRITE, null)));
        return SUCCESS;
    }

    private static int parsePositiveInt(String raw) {
        if (raw == null || raw.isBlank() || !raw.trim().matches("^[0-9]{1,9}$")) {
            return -1;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }
}
