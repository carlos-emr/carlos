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

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.casemgmt.model.ProviderExt;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.providers.data.ProSignatureData;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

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

    /**
     * Persists the bound signature for the session provider after authorization.
     *
     * @return {@link #SUCCESS} on save, {@link #TOO_LONG} with HTTP 400 when the column cannot
     *         hold the signature, {@link #NONE} after HTTP 405 for a non-POST request, or {@code eject} when the session has no provider number
     * @throws ServletException if servlet processing fails
     * @throws IOException if the HTTP error cannot be written
     */
    @PostMapping("/EnterSignature")
    @RequiresPrivilege(value = "_pref", level = SecurityInfoManager.WRITE)
    @Outcome(view = "/WEB-INF/jsp/provider/providerSignature.jsp")
    @Outcome(name = "tooLong", view = "/WEB-INF/jsp/provider/editSignature.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response, @ModelAttribute ProEditSignatureForm form)
            throws ServletException, IOException {
        String providerNo = LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo();

        if (!ProviderExt.signatureFits(form.getSignature())) {
            // The form shows the typed text again, so that the provider can shorten it.
            request.setAttribute(REFUSED_SIGNATURE, form.getSignature());
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return TOO_LONG;
        }

        ProSignatureData sigData = new ProSignatureData();
        //String sig = frm.getSignature();
        sigData.enterSignature(providerNo, form.getSignature());


        return SUCCESS;

    }
}
