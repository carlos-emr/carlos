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


package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingCodeData;

import org.apache.commons.lang3.StringUtils;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.billings.ca.on.web.BillingRequestGuards;

@PageController
public final class BillingAddCodeController extends PageSupport {
    private final SecurityInfoManager securityInfoManager;

    public BillingAddCodeController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = "/billing/CA/BC/billingAddCode", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/billing/CA/BC/billingCodeAdjust.jsp")
    @Outcome(name = "normalCodeError", view = "/WEB-INF/jsp/billing/CA/BC/billingAddCode.jsp")
    @Outcome(name = "private", view = "/WEB-INF/jsp/billing/CA/BC/billingPrivateCodeAdjust.jsp")
    @Outcome(name = "privateCodeError", view = "/WEB-INF/jsp/billing/CA/BC/billingAddPrivateCode.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response, @ModelAttribute BillingAddCodeForm form,
            PageMessages messages) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }
        // The add-code forms post; a GET or HEAD is refused before a billing code is added.
        if (!BillingRequestGuards.requirePost(request, response)) {
            return NONE;
        }
        if (request.getSession().getAttribute("user") == null) {
            return "Logout";
        }

        String pCode = form.getCode();
        String returnMessage = null;
        boolean added = true;

        if (form.getWhereTo() != null && form.getWhereTo().equals("private")) {
            form.setCode("A" + form.getCode());
        }

        BillingCodeData bcd = new BillingCodeData();
        List list = bcd.findBillingCodesByCode(form.getCode(), 1);

        form.setValue(StringUtils.trimToEmpty(form.getValue()));
        if (!BillingCodeData.isPrice(form.getValue())) {
            added = false;
            returnMessage = messages.text("billing.bc.fee.invalidPrice");
        } else if (list.size() == 0) {
            bcd.addBillingCode(form.getCode(), form.getDesc(), form.getValue());
            returnMessage = "Code Added Successfully";
        } else {
            added = false;
            returnMessage = "Code Already in use";
            request.setAttribute("code", pCode);
            request.setAttribute("desc", form.getDesc());
            request.setAttribute("value", form.getValue());

        }

        request.setAttribute("returnMessage", returnMessage);
        String retval;
        if (form.getWhereTo() == null || form.getWhereTo().equals("")) {
            if (added) {
                retval = SUCCESS;
                MiscUtils.getLogger().debug("success");
            } else {
                retval = "normalCodeError";
                MiscUtils.getLogger().debug("nCE");
            }
        } else {
            if (added) {
                retval = "private";
                MiscUtils.getLogger().debug("pri");
            } else {
                retval = "privateCodeError";
                MiscUtils.getLogger().debug("privCodErr");
            }
        }

        return retval;
    }
}
