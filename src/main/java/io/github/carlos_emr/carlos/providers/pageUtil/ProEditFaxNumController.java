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

import java.util.List;
import java.util.Map;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.phone.PhoneFields;
import io.github.carlos_emr.carlos.phone.PhoneFormErrors;
import io.github.carlos_emr.carlos.phone.PhoneFormValidator;
import io.github.carlos_emr.carlos.phone.PhoneFormValue;
import io.github.carlos_emr.carlos.phone.PhoneRoute;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.providers.data.ProviderFaxUpdater;


import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;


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
@PageController
public class ProEditFaxNumController extends PageSupport {
    private final SecurityInfoManager securityInfoManager;

    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

    public ProEditFaxNumController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }


    // IMPROPER_UNICODE: case-insensitive comparison of the literal HTTP method name, not user-identity folding.
    @RequestMapping(path = "/EditFaxNum", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "phoneError", view = "/WEB-INF/jsp/common/phoneFormError.jsp")
    @Outcome(view = "/WEB-INF/jsp/provider/providerFax.jsp")
    @Outcome(name = "eject", view = "/WEB-INF/jsp/login/index.jsp")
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

        String providerNo = loggedInInfo.getLoggedInProviderNo();
        if (providerNo == null)
            return "eject";
        if (!isPost) {
            return SUCCESS;
        }

        var updater = new ProviderFaxUpdater(providerNo);
        var row = updater.firstProperty();
        String posted = request.getParameter("faxNumber");
        var value = new PhoneFormValue(PhoneFields.find("property", "faxnumber").orElseThrow(),
                "faxNumber", posted != null, row == null ? null : row.getValue(), posted, null, null, null, null, false);
        var checked = PhoneFormValidator.check(List.of(value), PhoneRoute.FORM, null);
        if (checked.refused()) {
            return PhoneFormErrors.refuse(request, response, checked,
                    Map.of("faxNumber", "provider.editRxFax.msgProviderFaxNumber"));
        }
        updater.saveChecked(row, checked);
        request.setAttribute("status", "complete");
        return SUCCESS;

    }

    @FormField
    private String faxNumber;

    public String getFaxNumber() {
        return faxNumber;
    }

    public void setFaxNumber(String faxNumber) {
        this.faxNumber = faxNumber;
    }
}
