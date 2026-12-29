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

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Read-only gate for {@code billing/CA/BC/billingPrivateCodeAdjust.jsp}: the BC private billing code
 * list. Requires {@code _billing} read (the writer, BillingAddCodeController, needs {@code _billing} write)
 * and {@code _admin.billing} or {@code _admin} read (the menu entry's check; the page has none of its
 * own).
 *
 * <p>It only checks rights and forwards; the page loads its own data and its forms post to the writer
 * action. The BC billing administration menu and the page's own links open the page through this
 * gate, not through the writer.</p>
 *
 * @since 2026-10-16
 */
@PageController
public final class ViewBillingPrivateCodeAdjustController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;

    public ViewBillingPrivateCodeAdjustController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @GetOrPostMapping("/billing/CA/BC/ViewBillingPrivateCodeAdjust")
    @RequiresPrivilege("_billing")
    @Outcome(view = "/WEB-INF/jsp/billing/CA/BC/billingPrivateCodeAdjust.jsp")
    public String execute(HttpServletRequest request) throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        BcBillingAdminPageAccess.requireAny(securityInfoManager, loggedInInfo, "r", "_admin.billing", "_admin");
        return SUCCESS;
    }
}
