/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.eform.apcache;

import java.io.IOException;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.eform.ApCacheLookupParameterResolver;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * GET/HEAD-only Struts 7 MVC action for {@code eform/efmformapconfig_lookup}.
 *
 * <p>Enforces {@code _eform} read access, single-load saved-form role-type and patient
 * authorization with identical non-oracle HTTP 403 refusals, positive 32-bit {@code fid}
 * validation, demographic canonicalization, and PHI-safe {@link LogAction} read auditing.</p>
 *
 * @since 2026-12-18
 */
@Component("apCacheLookup2Action")
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class ApCacheLookup2Action extends ActionSupport {

    public static final String VIEW_MODEL_ATTR = "apCacheLookupModel";

    private static final long serialVersionUID = 1L;
    private static final String ACCESS_DENIED = "Access denied";
    private static final String INVALID_FID = "Invalid fid";
    private static final String AUDIT_CONTENT = "eFormApCache";

    private final transient SecurityInfoManager securityInfoManager;
    private final transient EFormDataDao eFormDataDao;
    private final transient ApCacheLookupService lookupService;

    private transient ApCacheLookupViewModel apCacheLookupModel;

    /**
     * Public no-arg constructor for Struts reflective instantiation and black-box harnesses.
     */
    public ApCacheLookup2Action() {
        this(
                SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(EFormDataDao.class),
                new ApCacheLookupService());
    }

    /**
     * Dependency-injection constructor for Spring and unit tests.
     *
     * @param securityInfoManager authorization manager
     * @param eFormDataDao        saved eForm DAO
     * @param lookupService       APCache lookup execution service
     */
    @Autowired
    public ApCacheLookup2Action(
            SecurityInfoManager securityInfoManager,
            EFormDataDao eFormDataDao,
            ApCacheLookupService lookupService) {
        this.securityInfoManager = securityInfoManager;
        this.eFormDataDao = eFormDataDao;
        this.lookupService = lookupService;
    }

    public ApCacheLookupViewModel getApCacheLookupModel() {
        return apCacheLookupModel;
    }

    @SuppressFBWarnings(
            value = "IMPROPER_UNICODE",
            justification = "HTTP method comparison on standard ASCII verbs GET/HEAD")
    @Override
    public String execute() throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();

        String method = request.getMethod();
        if (!"GET".equalsIgnoreCase(method) && !"HEAD".equalsIgnoreCase(method)) {
            response.setHeader("Allow", "GET, HEAD");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.READ, null)) {
            return deny(response);
        }

        String fid;
        String demographicNo;

        if (ApCacheLookupParameterResolver.namesSavedForm(request)) {
            EFormData saved = loadSavedForm(request);
            if (saved == null || saved.getFormId() == null) {
                return deny(response);
            }
            if (!hasRoleTypeAccess(loggedInInfo, saved.getRoleType())) {
                return deny(response);
            }
            fid = String.valueOf(saved.getFormId());
            demographicNo = saved.getDemographicId() == null ? null : String.valueOf(saved.getDemographicId());
            if (!ApCacheLookupParameterResolver.mayReadPatient(securityInfoManager, loggedInInfo, demographicNo)) {
                return deny(response);
            }
        } else {
            String rawFid = ApCacheLookupParameterResolver.resolveFid(request);
            Integer parsedFid = parsePositiveInt(rawFid);
            if (parsedFid == null) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, INVALID_FID);
                return NONE;
            }
            fid = Integer.toString(parsedFid);
            demographicNo = ApCacheLookupParameterResolver.resolveDemographicNo(request);
            if (!ApCacheLookupParameterResolver.mayReadPatient(securityInfoManager, loggedInInfo, demographicNo)) {
                return deny(response);
            }
        }

        String canonicalDemographicNo = null;
        Integer canonicalDemographicId = null;
        if (demographicNo != null && !demographicNo.isBlank() && !"null".equals(demographicNo)) {
            try {
                int parsedDemographic = Integer.parseInt(demographicNo);
                canonicalDemographicNo = Integer.toString(parsedDemographic);
                canonicalDemographicId = parsedDemographic;
            } catch (NumberFormatException ex) {
                return deny(response);
            }
        }

        HttpSession existingSession = request.getSession(false);
        Object userAttr = existingSession == null ? null : existingSession.getAttribute("user");
        String providerNo = userAttr == null ? null : String.valueOf(userAttr);

        String lookupType = request.getParameter("oscarAPCacheLookupType");
        String appointment = request.getParameter("appointment");
        String[] keys = request.getParameterValues("key");

        apCacheLookupModel = lookupService.executeLookup(
                lookupType,
                fid,
                canonicalDemographicNo,
                providerNo,
                appointment,
                keys);

        if (canonicalDemographicId != null && canonicalDemographicId > 0) {
            LogAction.addLog(
                    loggedInInfo,
                    LogConst.READ,
                    AUDIT_CONTENT,
                    fid,
                    canonicalDemographicNo,
                    "fid=" + fid);
        }

        request.setAttribute(VIEW_MODEL_ATTR, apCacheLookupModel);
        return SUCCESS;
    }

    private EFormData loadSavedForm(HttpServletRequest request) {
        String rawFdid = request.getParameter("fdid");
        if (rawFdid == null || rawFdid.isBlank()) {
            return null;
        }
        try {
            return eFormDataDao.find(Integer.valueOf(rawFdid));
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private boolean hasRoleTypeAccess(LoggedInInfo loggedInInfo, String roleType) {
        if (roleType == null || roleType.isBlank()) {
            return true;
        }
        String trimmed = roleType.trim();
        if ("null".equals(trimmed)) {
            return true;
        }
        return securityInfoManager.hasPrivilege(loggedInInfo, "_eform." + trimmed, SecurityInfoManager.READ, null);
    }

    private static Integer parsePositiveInt(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            int parsed = Integer.parseInt(raw);
            return parsed > 0 ? Integer.valueOf(parsed) : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String deny(HttpServletResponse response) throws IOException {
        response.sendError(HttpServletResponse.SC_FORBIDDEN, ACCESS_DENIED);
        return NONE;
    }
}
