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

import java.io.IOException;
import java.util.regex.Pattern;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.model.EForm;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import org.springframework.web.bind.annotation.GetMapping;

/**
 * Read-only gate for {@code /eform/visualEformEditor}, the Visual eForm Editor.
 *
 * <p>With no {@code fid} the editor opens blank to create a new eForm, as it always has. With
 * {@code ?fid=<id>} it opens that stored template pre-loaded, so the eForm Library's Edit action can
 * point it at the form that was clicked (issue #3166). The id is validated here, before the page
 * renders: it must be a positive decimal integer naming a current (not deleted) template. The page
 * receives only the parsed integer, as the {@value #INITIAL_FID_ATTRIBUTE} request attribute, never
 * the raw parameter.</p>
 *
 * <p>The editor requires library write access. Pre-loading also requires clinical eForm
 * read access, matching the REST endpoint that fetches the stored template.</p>
 *
 * @since 2026-10-22
 */
@PageController
public class ViewVisualEFormEditorController extends BaseEFormViewController {

    /** Request attribute carrying the validated id of the template to pre-load. */
    static final String INITIAL_FID_ATTRIBUTE = "visualEditorInitialFid";

    private static final String ROUTE = "eform/visualEformEditor";

    // A positive decimal id of at most ten digits; the range check below rejects what overflows an int.
    private static final Pattern FID = Pattern.compile("[1-9][0-9]{0,9}");

    private final EFormDao eFormDao;

    ViewVisualEFormEditorController(EFormDao eFormDao, SecurityInfoManager securityInfoManager) {
        super(securityInfoManager);
        this.eFormDao = eFormDao;
    }

    @Override
    protected String executeView(
            HttpServletRequest request,
            HttpServletResponse response) throws ServletException, IOException {
        EFormViewRoutes.Route route = EFormViewRoutes.resolve(ROUTE);
        requirePrivilege(request, route.privilege());

        String rawFid = request.getParameter("fid");
        if (rawFid != null && !rawFid.isEmpty()) {
            if (!FID.matcher(rawFid).matches() || Long.parseLong(rawFid) > Integer.MAX_VALUE) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
            requirePrivilege(request, EFormViewRoutes.Privilege.EFORM_READ);
            Integer fid = Integer.valueOf(rawFid);
            EForm eForm = eFormDao.findById(fid);
            if (eForm == null || !eForm.isCurrent()) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND);
                return NONE;
            }
            request.setAttribute(INITIAL_FID_ATTRIBUTE, fid);
        }
        return forwardToInternalView(request, response, route.internalView());
    }

    @GetMapping("/eform/visualEformEditor")
    @RequiresSignIn("which right it needs depends on the request: _admin.fieldnote, _eform, _admin.eform or _admin")
    public String visualEformEditor(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        return execute(request, response);
    }
}
