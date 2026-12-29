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
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import org.apache.commons.lang3.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;
import io.github.carlos_emr.carlos.commn.dao.BillingONPremiumDao;
import io.github.carlos_emr.carlos.commn.model.BillingONPremium;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/**
 * @author mweston4
 */

@PageController
public class ApplyPractitionerPremiumController extends PageSupport {
    private final BillingONPremiumDao bPremiumDao;
    private final ProviderDao providerDao;

    public ApplyPractitionerPremiumController(BillingONPremiumDao bPremiumDao,
            ProviderDao providerDao) {
        this.bPremiumDao = bPremiumDao;
        this.providerDao = providerDao;
    }

    @PostMapping("/billing/CA/ON/ApplyPractitionerPremium")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    @Outcome(forward = "/billing/CA/ON/ViewGenRADesc")
    @Outcome(name = "failure", view = "/WEB-INF/jsp/error/failure.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response) {
        return applyPremium(request, response);
    }

    public String applyPremium(HttpServletRequest request, HttpServletResponse response) {
        // Reject before reading or changing premiums; the chained report is too late.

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
