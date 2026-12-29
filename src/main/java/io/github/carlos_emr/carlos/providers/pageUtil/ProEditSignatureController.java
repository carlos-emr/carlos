/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.providers.pageUtil;

import java.io.IOException;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.casemgmt.model.ProviderExt;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.providers.data.ProSignatureData;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Saves the authenticated provider's signature using _pref write permission and POST.
 *
 * @since 2026-09-17
 */
@PageController
public class ProEditSignatureController extends PageSupport {
    /** Result, and request attribute with the typed text, of a signature that cannot be stored whole. */
    public static final String TOO_LONG = "tooLong";
    public static final String REFUSED_SIGNATURE = "refusedSignature";

    private final SecurityInfoManager securityInfoManager;

    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

    public ProEditSignatureController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }


    /**
     * Persists the bound signature for the session provider after authorization.
     *
     * @return {@link #SUCCESS} on save, {@link #TOO_LONG} with HTTP 400 when the column cannot
     *         hold the signature, {@link #NONE} after HTTP 405 for a non-POST request, or {@code eject} when the session has no provider number
     * @throws SecurityException if _pref write permission is absent
     * @throws ServletException if servlet processing fails
     * @throws IOException if the HTTP error cannot be written
     */
    @RequestMapping(path = "/EnterSignature", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/provider/providerSignature.jsp")
    @Outcome(name = "tooLong", view = "/WEB-INF/jsp/provider/editSignature.jsp")
    public String execute()
            throws ServletException, IOException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_pref", "w", null)) {
            throw new SecurityException("missing required sec object (_pref)");
        }

        if (!"POST".equals(request.getMethod())) {
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST required");
            return NONE;
        }
        String providerNo = LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo();
        if (providerNo == null)
            return "eject";

        if (!ProviderExt.signatureFits(this.signature)) {
            // The form shows the typed text again, so that the provider can shorten it.
            request.setAttribute(REFUSED_SIGNATURE, this.signature);
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return TOO_LONG;
        }

        ProSignatureData sigData = new ProSignatureData();
        //String sig = frm.getSignature();
        sigData.enterSignature(providerNo, this.signature);


        return SUCCESS;

    }

    @FormField
    String signature;

    public String getSignature() {
        if (signature == null)
            signature = new String();
        return signature;
    }

    public void setSignature(String str) {
        MiscUtils.getLogger().debug("signature has been set");
        signature = str;
    }
}
