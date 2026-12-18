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

import java.util.List;
import java.util.Map;
import io.github.carlos_emr.carlos.phone.PhoneFields;
import io.github.carlos_emr.carlos.phone.PhoneFormErrors;
import io.github.carlos_emr.carlos.phone.PhoneFormValidator;
import io.github.carlos_emr.carlos.phone.PhoneFormValue;
import io.github.carlos_emr.carlos.phone.PhoneRoute;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.providers.data.ProviderFaxUpdater;


import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.interceptor.parameter.StrutsParameter;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;


/** Saves the logged-in provider's validated fax number on POST only. */
public class ProEditFaxNum2Action extends ActionSupport {
    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();


    public String execute()
            throws Exception {
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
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

        String posted = request.getParameter("faxNumber");
        if (posted == null) {
            return ERROR;
        }
        var updater = new ProviderFaxUpdater(providerNo);
        var row = updater.firstProperty();
        var value = new PhoneFormValue(PhoneFields.find("property", "faxnumber").orElseThrow(),
                "faxNumber", true, row == null ? null : row.getValue(), posted, null, null, null, null, false);
        var checked = PhoneFormValidator.check(List.of(value), PhoneRoute.FORM, null);
        if (checked.refused()) {
            return PhoneFormErrors.refuse(request, response, checked,
                    Map.of("faxNumber", "provider.editRxFax.msgProviderFaxNumber"));
        }
        updater.saveChecked(row, checked);
        request.setAttribute("status", "complete");
        return SUCCESS;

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
