/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Read-only gate for {@code billing/CA/BC/billingAddReferralDoc.jsp}: the form that adds or updates a BC
 * referral doctor. Requires {@code _billing} read (the writer, AddReferralDocController, needs
 * {@code _billing} write) and {@code _admin.billing} or {@code _admin} write (the page's own check). An
 * optional {@code id} must be a plain integer; it is checked only after the rights.
 *
 * <p>It only checks rights and forwards; the page loads its own data and its forms post to the writer
 * action. The BC billing administration menu and the page's own links open the page through this
 * gate, not through the writer.</p>
 *
 * @since 2026-10-16
 */
@PageController
public final class ViewBillingAddReferralDocController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;

    public ViewBillingAddReferralDocController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = "/billing/CA/BC/ViewBillingAddReferralDoc", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/billing/CA/BC/billingAddReferralDoc.jsp")
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        BcBillingAdminPageAccess.requireSession(loggedInInfo);
        BcBillingAdminPageAccess.requireAny(securityInfoManager, loggedInInfo, "r", "_billing");
        BcBillingAdminPageAccess.requireAny(securityInfoManager, loggedInInfo, "w", "_admin.billing", "_admin");
        if (!BcBillingAdminPageAccess.isAbsentOrId(request.getParameter("id"))) {
            CurrentRequest.getResponse().sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        return SUCCESS;
    }
}
