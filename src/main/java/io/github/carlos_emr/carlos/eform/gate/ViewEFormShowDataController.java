/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.eform.gate;

import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

import java.io.IOException;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.web.bind.annotation.GetMapping;

/**
 * Gate for the saved eForm renderer.
 *
 * @since 2026-04-15
 */
@PageController
public class ViewEFormShowDataController extends BaseEFormViewController {

    private static final String INTERNAL_VIEW =
            "/WEB-INF/jsp/eform/efmshowform_data.jsp";
    private final EFormDataDao eFormDataDao;

    public ViewEFormShowDataController(EFormDataDao eFormDataDao, SecurityInfoManager securityInfoManager) {
        super(securityInfoManager);
        this.eFormDataDao = eFormDataDao;
    }

    @Override
    protected String executeView(
            HttpServletRequest request,
            HttpServletResponse response) throws ServletException, IOException {
        requirePrivilege(request, EFormViewRoutes.Privilege.EFORM_READ);
        // A fid alone is the library's patient-free template preview.
        String fdid = request.getParameter("fdid");
        if (fdid == null || fdid.isEmpty()) fdid = (String) request.getAttribute("fdid");
        if (request.getParameter("fid") == null) {
            if (PatientRecordAccess.canonicalizePositiveDemographicNo(fdid) == null) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
            var form = eFormDataDao.find(Integer.parseInt(fdid));
            if (form == null || form.getDemographicId() == null || form.getDemographicId() <= 0) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND);
                return NONE;
            }
            String patient = form.getDemographicId().toString();
            for (String parameter : java.util.List.of("demographic_no", "demographicNo", "demographicId")) {
                String requested = request.getParameter(parameter);
                if (requested != null && !patient.equals(requested)) throw new SecurityException("Patient mismatch");
            }
            PatientRecordAccess.require(securityInfoManager, loggedInInfo(request), patient, "_eform", "r");
            String role = org.apache.commons.lang3.StringUtils.trimToNull(form.getRoleType());
            if (role != null && !"null".equals(role)
                    && !securityInfoManager.hasPrivilege(loggedInInfo(request), "_eform." + role, "r", null)) {
                throw new SecurityException("Missing eForm role");
            }
        } else if (fdid != null && !fdid.isEmpty()) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        return forwardToInternalView(request, response, INTERNAL_VIEW);
    }

    @GetMapping("/eform/efmshowform_data")
    @RequiresSignIn("which right it needs depends on the request: _admin.fieldnote, _eform, _admin.eform or _admin")
    public String efmshowformData(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        return execute(request, response);
    }
}
