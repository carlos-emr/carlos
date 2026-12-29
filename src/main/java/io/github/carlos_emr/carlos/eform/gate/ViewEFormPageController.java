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

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PagePath;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/**
 * Shared explicit gate for moved eForm page entrypoints.
 *
 * @since 2026-04-15
 */
@PageController
public class ViewEFormPageController extends BaseEFormViewController {
    private static final String FIELDNOTE_SELECTION = "eform/fieldNoteReport/fieldnoteselect";
    private static final String FORM_EDITOR = "eform/efmformmanageredit";

    public ViewEFormPageController(SecurityInfoManager securityInfoManager) {
        super(securityInfoManager);
    }

    @Override
    protected boolean isMethodAllowed(HttpServletRequest request) {
        String address = address(request);
        if (FIELDNOTE_SELECTION.equals(address)) {
            if (hasFieldNoteMutation(request)) {
                return "POST".equals(request.getMethod());
            }
            return super.isMethodAllowed(request) || "POST".equals(request.getMethod());
        }
        if (super.isMethodAllowed(request)) {
            return true;
        }

        if (!"POST".equals(request.getMethod())) {
            return false;
        }

        return FORM_EDITOR.equals(address)
                && request.getParameter("formHtmlG") != null;
    }

    @Override
    protected String allowedMethods(HttpServletRequest request) {
        String address = address(request);
        if (FIELDNOTE_SELECTION.equals(address) && hasFieldNoteMutation(request)) {
            return "POST";
        }
        if (FORM_EDITOR.equals(address) || FIELDNOTE_SELECTION.equals(address)) {
            return "GET, HEAD, POST";
        }
        return super.allowedMethods(request);
    }

    /** The address of this page within the application, without the slash in front. */
    private static String address(HttpServletRequest request) {
        return PagePath.of(request).substring(1);
    }

    private static boolean hasFieldNoteMutation(HttpServletRequest request) {
        return request.getParameter("selected_eform") != null || request.getParameter("unselect_eform") != null;
    }

    @Override
    protected String executeView(
            HttpServletRequest request,
            HttpServletResponse response) throws ServletException, IOException {
        EFormViewRoutes.Route route = EFormViewRoutes.resolve(address(request));
        if (route == null) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        requirePrivilege(request, route.privilege());
        if (route.privilege() == EFormViewRoutes.Privilege.FIELDNOTE_READ) {
            request.setAttribute("canManageFieldNotes", securityInfoManager.hasPrivilege(
                    loggedInInfo(request), "_admin.fieldnote", "w", null));
        }
        return forwardToInternalView(request, response, route.internalView());
    }

    // The Rich Text Letters that clinics have installed contain the .jsp address.
    @GetOrPostMapping({"/eform/attachEform", "/eform/displayAttachedFiles", "/eform/efmformrtl_templates",
            "/eform/efmformrtl_templates.jsp", "/eform/efmformmanager", "/eform/efmformmanagerdeleted",
            "/eform/efmformmanageredit", "/eform/efmformslistadd", "/eform/efmimagemanager",
            "/eform/efmmanageformgroups", "/eform/efmmanageindependent", "/eform/efmmanageindependentdeleted",
            "/eform/efmpatientformlist", "/eform/efmpatientformlistsingle", "/eform/efmpatientformlistdeleted",
            "/eform/eformGenerator", "/eform/Eform_dbtags", "/eform/eformFloatingToolbar/eform_floating_toolbar",
            "/eform/partials/upload", "/eform/partials/import", "/eform/partials/upload_image",
            "/eform/fieldNoteReport/fieldnotereport", "/eform/fieldNoteReport/fieldnotereportdetail",
            "/eform/fieldNoteReport/fieldnoteselect"})
    @RequiresSignIn("which right it needs depends on the request: _admin.fieldnote, _eform, _admin.eform or _admin")
    public String attachEform(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        return execute(request, response);
    }
}
