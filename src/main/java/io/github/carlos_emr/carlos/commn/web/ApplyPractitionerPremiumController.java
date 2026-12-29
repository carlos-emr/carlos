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

package io.github.carlos_emr.carlos.commn.web;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import org.apache.commons.lang3.StringUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.commn.dao.BillingONPremiumDao;
import io.github.carlos_emr.carlos.commn.model.BillingONPremium;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * @author mweston4
 */

@PageController
public class ApplyPractitionerPremiumController extends PageSupport {
    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();


    private final BillingONPremiumDao bPremiumDao;
    private final SecurityInfoManager securityInfoManager;
    private final ProviderDao providerDao;

    public ApplyPractitionerPremiumController(BillingONPremiumDao bPremiumDao, SecurityInfoManager securityInfoManager,
            ProviderDao providerDao) {
        this.bPremiumDao = bPremiumDao;
        this.securityInfoManager = securityInfoManager;
        this.providerDao = providerDao;
    }

    @RequestMapping(path = "/billing/CA/ON/ApplyPractitionerPremium", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(forward = "/billing/CA/ON/ViewGenRADesc")
    @Outcome(name = "failure", view = "/WEB-INF/jsp/error/failure.jsp")
    public String execute() {
        return applyPremium();
    }

    public String applyPremium() {
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_billing", "w", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }

        // Reject before reading or changing premiums; the chained report is too late.
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        // rano is the page's own hidden field; a missing or altered value is a bad request, not a 500.
        Integer raHeaderNo;
        try {
            raHeaderNo = Integer.valueOf(StringUtils.trimToEmpty(request.getParameter("rano")));
        } catch (NumberFormatException invalid) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        List<BillingONPremium> bPremiumList = bPremiumDao.getRAPremiumsByRaHeaderNo(raHeaderNo);

        for (BillingONPremium bPremium : bPremiumList) {

            String premiumId = String.valueOf(bPremium.getId());
            //check this providers is in OSCAR
            String providerNo = request.getParameter("providerNo" + premiumId);
            if (providerNo != null && !providerNo.isEmpty()) {
                Provider p = providerDao.getProvider(providerNo);

                String premiumSelected = request.getParameter("choosePremium" + premiumId);

                if (premiumSelected != null && premiumSelected.equals("Y")) {
                    bPremium.setStatus(true);
                } else {
                    bPremium.setStatus(false);
                    providerNo = null;
                }

                if (p != null) {
                    bPremium.setProviderNo(providerNo);
                    bPremiumDao.merge(bPremium);
                } else {
                    return "failure";
                }
            }
        }

        return SUCCESS;
    }
}
