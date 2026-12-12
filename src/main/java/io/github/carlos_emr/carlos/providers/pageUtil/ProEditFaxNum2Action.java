/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.providers.data.ProviderFaxUpdater;


import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.interceptor.parameter.StrutsParameter;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import java.util.regex.Pattern;

/**
 * Edits the logged-in provider's prescription and consultation fax number ({@code EditFaxNum}).
 *
 * <p>A GET or HEAD without a {@code faxNumber} renders the editor; only a POST saves. CSRFGuard does
 * not check GET, so a GET or HEAD that carries {@code faxNumber} is refused with 405 before anything
 * is written (#7110). The number is checked on the server before it is stored, because the stored
 * value is printed back into the editor and used to send faxes.</p>
 *
 * @since 2001-11-01
 */
public class ProEditFaxNum2Action extends ActionSupport {
    /** Telephone punctuation only, with a literal space but no other whitespace; the same rule as {@code EditPhoneNum}. */
    static final Pattern FAX_NUMBER = Pattern.compile("[0-9+()\\-. xX]{1,40}");

    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();


    // IMPROPER_UNICODE: case-insensitive comparison of the literal HTTP method name, not user-identity folding.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE",
            justification = "case-insensitive comparison of the literal HTTP method name, not user-identity folding")
    public String execute()
            throws Exception {
        // Refuse a save sent by GET or HEAD before any lookup or write; a bare GET or HEAD is the editor view.
        String method = request.getMethod();
        boolean isPost = "POST".equalsIgnoreCase(method);
        if (!isPost) {
            boolean readView = "GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method);
            if (!readView || request.getParameter("faxNumber") != null) {
                response.setHeader("Allow", readView ? "POST" : "GET, HEAD, POST");
                response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
                return NONE;
            }
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            return "eject";
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_pref", "w", null)) {
            throw new SecurityException("missing required sec object (_pref)");
        }

        String forward;
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        if (providerNo == null)
            return "eject";
        if (!isPost) {
            return SUCCESS;
        }

        ProviderFaxUpdater faxUpdater = new ProviderFaxUpdater(providerNo);
        if (faxNumber != null && FAX_NUMBER.matcher(faxNumber).matches() && faxUpdater.setFax(faxNumber)) {
            request.setAttribute("status", new String("complete"));
            forward = SUCCESS;
        } else
            forward = ERROR;

        return forward;

    }

    private String faxNumber;

    public String getFaxNumber() {
        return faxNumber;
    }

    @StrutsParameter
    public void setFaxNumber(String faxNumber) {
        this.faxNumber = faxNumber;
    }
}
