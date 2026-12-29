/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 */
package io.github.carlos_emr.carlos.signature.gate;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.access.SignedInUser;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.commn.model.enumerator.ModuleType;
import io.github.carlos_emr.carlos.utility.DigitalSignatureUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.web.bind.annotation.GetMapping;

/**
 * View gate for signature_pad/tabletSignature.jsp — HTML5 canvas signature capture. Uses the capture module and patient for authorization. GET/HEAD only.
 */
@PageController
public final class ViewTabletSignatureController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;

    public ViewTabletSignatureController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @GetMapping("/signature_pad/tabletSignature")
    @RequiresSignIn("which right it needs depends on the request: _eform")
    @Outcome(view = "/WEB-INF/jsp/signature_pad/tabletSignature.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response) throws Exception {
        LoggedInInfo loggedInInfo = SignedInUser.require(request);
        var session = request.getSession(false);
        String token = request.getParameter(DigitalSignatureUtils.SIGNATURE_REQUEST_ID_KEY);
        String provider = loggedInInfo.getLoggedInProviderNo();
        String declared = request.getParameter(ModuleType.class.getSimpleName());
        String patient = request.getParameter("demographicNo");
        // Legacy eForms open the pad with just a patient number. Other modules provide a capture.
        boolean created = token == null;
        if (created) {
            if (!securityInfoManager.hasPrivilege(loggedInInfo, "_eform", "w", (String) null)) {
                throw new SecurityException("Signature capture unavailable");
            }
            if (declared != null && ModuleType.getByName(declared) != ModuleType.E_FORM) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
            try {
                token = DigitalSignatureUtils.issue(session, provider, ModuleType.E_FORM, Integer.parseInt(patient));
            } catch (IllegalArgumentException invalid) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
        }
        var capture = DigitalSignatureUtils.find(session, provider, token);
        if (capture == null || (declared != null && ModuleType.getByName(declared) != capture.module())
                || (patient != null && !patient.equals(Integer.toString(capture.patient())))
                || !capture.writable(loggedInInfo, securityInfoManager)) {
            if (created && capture != null) capture.discard();
            throw new SecurityException("Signature capture unavailable");
        }
        request.setAttribute(DigitalSignatureUtils.SIGNATURE_REQUEST_ID_KEY, token);
        request.setAttribute("captureModule", capture.module().name());
        request.setAttribute("capturePatient", Integer.toString(capture.patient()));
        return SUCCESS;
    }
}
