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

package io.github.carlos_emr.carlos.billing.CA.ON.util;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Serves the clinic's invoice letterhead, the image the Ontario third-party invoice
 * ({@code billingON3rdInv.jsp}) shows in place of the clinic's name, address and phone.
 *
 * <p>The letterhead is the active document of the {@code invoice_head_logo_doctype} type
 * ("invoice letterhead" by default), stored in DOCUMENT_DIR. Requires {@code _billing} read. The
 * invoice only ever shows an image, so only image types are served; no letterhead, a missing file or
 * a file of another type answers 404, and {@link InvoiceLetterheadResolver#hasServableLogo()} tells the
 * invoice to show the clinic's details instead.</p>
 *
 * @since 2007-02-19
 */
@PageController
public class DisplayInvoiceLogoController extends PageSupport {
    private final transient SecurityInfoManager securityInfoManager;
    private final InvoiceLetterheadResolver letterhead;

    public DisplayInvoiceLogoController(SecurityInfoManager securityInfoManager,
                                     InvoiceLetterheadResolver letterhead) {
        this.securityInfoManager = securityInfoManager;
        this.letterhead = letterhead;
    }

    private HttpServletRequest request = CurrentRequest.getRequest();
    private HttpServletResponse response = CurrentRequest.getResponse();

    @RequestMapping(path = "/billing/ca/on/DisplayInvoiceLogo", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute() throws IOException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "r", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }

        String logoPath = letterhead.getLogoImgAbsPath();
        File file = logoPath.isEmpty() ? null : InvoiceLetterheadResolver.trustedFile(logoPath);
        String contentType = file == null ? null : InvoiceLetterheadResolver.imageContentType(file.getName());
        if (contentType == null || !file.isFile()) {
            // The invoice falls back to the clinic's details when hasServableLogo() is false, so this
            // answer is only seen by a stale page or a direct request.
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        response.setContentType(contentType);
        response.setContentLengthLong(file.length());
        response.setHeader("Content-Disposition", "inline; filename=\"" + headerSafeName(file.getName()) + "\"");
        Files.copy(file.toPath(), response.getOutputStream());
        return NONE;
    }

    /** The file name as a quoted header value: anything but letters, digits, dot, dash and underscore becomes '_'. */
    private static String headerSafeName(String fileName) {
        return fileName.replaceAll("[^A-Za-z0-9._-]", "_");
    }
}
