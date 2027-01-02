/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; version 3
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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform.web;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.eform.ApCacheLookupParameterResolver;
import io.github.carlos_emr.carlos.eform.service.ApConfigLookupService;
import io.github.carlos_emr.carlos.eform.viewmodel.ApConfigLookupViewModel;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Looks up the values of database tags while an eForm is being filled in.
 *
 * <p>Enforces {@code _eform} read access, single-query saved-form role and patient checks with
 * uniform non-oracle {@code 403} refusals, positive 32-bit {@code fid} validation, canonical
 * integer {@code demographicNo} normalization, and PHI-safe read auditing.</p>
 *
 * @since 2026-12-19
 */
@Controller
public class ApConfigLookupController {

    private static final String ACCESS_DENIED_MESSAGE = "Access denied";
    private static final String INVALID_FID_MESSAGE = "Invalid fid";
    public static final String VIEW_MODEL_ATTR = "lookupViewModel";

    private final SecurityInfoManager securityInfoManager;
    private final EFormDataDao eFormDataDao;
    private final ApConfigLookupService lookupService;

    /**
     * @param securityInfoManager privilege and patient-access manager
     * @param eFormDataDao        DAO for single-load saved-form authorization
     * @param lookupService       APCache key lookup service
     */
    public ApConfigLookupController(
            SecurityInfoManager securityInfoManager,
            EFormDataDao eFormDataDao,
            ApConfigLookupService lookupService) {
        this.securityInfoManager = securityInfoManager;
        this.eFormDataDao = eFormDataDao;
        this.lookupService = lookupService;
    }

    /** The answer is a part of a page. A refusal says the same for every reason, so that it does not tell what is stored. */
    @GetMapping("/eform/efmformapconfig_lookup")
    @RequiresPrivilege("_eform")
    public String show(HttpServletRequest request, HttpServletResponse response, LoggedInInfo loggedInInfo, Model model)
            throws IOException {
        final String fid;
        final String rawDemographicNo;

        if (ApCacheLookupParameterResolver.namesSavedForm(request)) {
            Integer fdid = parse32BitInt(request.getParameter("fdid"));
            if (fdid == null) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN, ACCESS_DENIED_MESSAGE);
                return null;
            }
            // Single authoritative load of the saved eForm row
            EFormData saved = eFormDataDao.find(fdid);
            if (saved == null || saved.getFormId() == null) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN, ACCESS_DENIED_MESSAGE);
                return null;
            }
            String roleType = saved.getRoleType();
            if (roleType != null && !roleType.isBlank() && !"null".equals(roleType.trim())) {
                if (!securityInfoManager.hasPrivilege(
                        loggedInInfo, "_eform." + roleType.trim(), SecurityInfoManager.READ, null)) {
                    response.sendError(HttpServletResponse.SC_FORBIDDEN, ACCESS_DENIED_MESSAGE);
                    return null;
                }
            }
            fid = saved.getFormId().toString();
            rawDemographicNo = saved.getDemographicId() == null
                    ? null
                    : saved.getDemographicId().toString();
            if (!ApCacheLookupParameterResolver.mayReadPatient(
                    securityInfoManager, loggedInInfo, rawDemographicNo)) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN, ACCESS_DENIED_MESSAGE);
                return null;
            }
        } else {
            String resolvedFid = ApCacheLookupParameterResolver.resolveFid(request, eFormDataDao);
            Integer parsedFid = parsePositive32BitInt(resolvedFid);
            if (parsedFid == null) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, INVALID_FID_MESSAGE);
                return null;
            }
            fid = parsedFid.toString();
            rawDemographicNo = ApCacheLookupParameterResolver.resolveDemographicNo(request, eFormDataDao);
            if (!ApCacheLookupParameterResolver.mayReadPatient(
                    securityInfoManager, loggedInInfo, rawDemographicNo)) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN, ACCESS_DENIED_MESSAGE);
                return null;
            }
        }

        String canonicalDemographicNo = null;
        Integer canonicalDemographicId = null;
        if (rawDemographicNo != null
                && !rawDemographicNo.isBlank()
                && !"null".equals(rawDemographicNo)) {
            Integer parsedDemo = parse32BitInt(rawDemographicNo);
            if (parsedDemo == null) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN, ACCESS_DENIED_MESSAGE);
                return null;
            }
            canonicalDemographicId = parsedDemo;
            canonicalDemographicNo = Integer.toString(parsedDemo);
        }

        String providerNo = resolveProviderNo(request, loggedInInfo);
        String rawAppointment = request.getParameter("appointment");
        String appointmentNo = isAsciiDigits(rawAppointment) ? rawAppointment : null;
        String lookupType = request.getParameter("oscarAPCacheLookupType");
        String[] keyParams = request.getParameterValues("key");
        List<String> keys = keyParams == null ? List.of() : Arrays.asList(keyParams);

        ApConfigLookupViewModel found = lookupService.lookup(
                fid, canonicalDemographicNo, providerNo, appointmentNo, lookupType, keys);
        model.addAttribute(VIEW_MODEL_ATTR, found);

        if (canonicalDemographicId != null && canonicalDemographicId > 0) {
            LogAction.addLogSynchronous(
                    loggedInInfo,
                    LogConst.READ,
                    "eform_apconfig_lookup",
                    fid,
                    canonicalDemographicNo,
                    null);
        }

        return "eform/efmformapconfig_lookup";
    }

    private static String resolveProviderNo(HttpServletRequest request, LoggedInInfo loggedInInfo) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            Object userAttr = session.getAttribute("user");
            if (userAttr instanceof String userStr && !userStr.isBlank()) {
                return userStr;
            }
        }
        return loggedInInfo.getLoggedInProviderNo();
    }

    private static Integer parse32BitInt(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return Integer.valueOf(raw.trim());
        } catch (NumberFormatException _) {
            return null;
        }
    }

    private static Integer parsePositive32BitInt(String raw) {
        Integer parsed = parse32BitInt(raw);
        return (parsed != null && parsed > 0) ? parsed : null;
    }

    private static boolean isAsciiDigits(String value) {
        if (value == null || value.isEmpty()) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }
}
