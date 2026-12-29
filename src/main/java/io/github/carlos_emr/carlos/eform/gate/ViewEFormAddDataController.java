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
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

import java.io.IOException;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.web.bind.annotation.GetMapping;

/**
 * Gate for the blank/new eForm renderer.
 *
 * @since 2026-04-15
 */
@PageController
public class ViewEFormAddDataController extends BaseEFormViewController {

    private static final String INTERNAL_VIEW =
            "/WEB-INF/jsp/eform/efmformadd_data.jsp";

    public ViewEFormAddDataController(SecurityInfoManager securityInfoManager) {
        super(securityInfoManager);
    }

    @Override
    protected String executeView(
            HttpServletRequest request,
            HttpServletResponse response) throws ServletException, IOException {
        requirePrivilege(request, EFormViewRoutes.Privilege.EFORM_WRITE);
        PatientRecordAccess.require(securityInfoManager, loggedInInfo(request),
                request.getParameter("demographic_no"), "_eform", "w");
        return forwardToInternalView(request, response, INTERNAL_VIEW);
    }

    @GetMapping("/eform/efmformadd_data")
    @RequiresSignIn("which right it needs depends on the request: _admin.fieldnote, _eform, _admin.eform or _admin")
    public String efmformaddData(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        return execute(request, response);
    }
}
