/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
package io.github.carlos_emr.carlos.billings.ca.on.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingShortcutPg2ViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.billings.ca.on.service.BillingShortcutPg2Service;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Struts 2Action gate for the Ontario billing shortcut confirmation page (page 2).
 *
 * <p>Enforces {@code _billing w} authorization, routes "Back to Edit" requests
 * back to {@code billingShortcutPg1View}, and otherwise delegates the
 * read-DAO data prep + bill persistence + post-save navigation directive to
 * {@link BillingShortcutPg2Service}. The JSP renders the resulting
 * {@link BillingShortcutPg2ViewModel} as a pure presentation layer — the 6
 * inline {@code SpringUtils.getBean} lookups it used to perform
 * (BillingDao, BillingDetailDao, ProviderDao, DemographicDao,
 * BillingServiceDao, BillingPercLimitDao) are now owned by the service.</p>
 *
 * @since 2003-07-22
 */
@PageController
public class BillingShortcutPg2SaveController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;

    private final BillingShortcutPg2Service billingShortcutPg2Service;

    public BillingShortcutPg2SaveController(SecurityInfoManager securityInfoManager,
                                          BillingShortcutPg2Service billingShortcutPg2Service) {
        this.securityInfoManager = securityInfoManager;
        this.billingShortcutPg2Service = billingShortcutPg2Service;
    }
    @RequestMapping(path = "/billing/CA/ON/BillingShortcutPg2Save", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/billing/CA/ON/billingShortcutPg2.jsp")
    @Outcome(name = "backToEdit", forward = "/billing/CA/ON/billingShortcutPg1View")
    public String execute() {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            throw new SecurityException("missing session");
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }

        // The service's persist branch writes Billing + BillingDetail rows.
        // Without a POST gate a forged GET URL would drive the persist path,
        // sidestepping CSRFGuard's body-token validation (default config only
        // validates non-GET request bodies). The "Back to Edit" branch below
        // is read-only and runs after we've confirmed POST.
        if (!BillingRequestGuards.requirePost(request, response)) {
            return NONE;
        }

        if ("Back to Edit".equals(request.getParameter("button"))) {
            return "backToEdit";
        }

        // BillingValidationException propagates to the package-level mapping
        // in struts-billing.xml (line 53-55) which renders
        // billingValidationError.jsp. The action mapping has no `error`
        // result, so a local catch returning ERROR would produce a
        // "no result defined" 500 page; the global mapping is the right
        // landing point for validation failures here.
        BillingShortcutPg2ViewModel model =
                billingShortcutPg2Service.assemble(request, loggedInInfo);
        request.setAttribute("shortcutPg2Model", model);

        return SUCCESS;
    }
}
