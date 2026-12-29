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
package io.github.carlos_emr.carlos.billings.ca.on.web;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingShortcutPg1ViewModel;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingShortcutPg1ViewModelAssembler;

/**
 * View gate for {@code billing/CA/ON/billingShortcutPg1.jsp}.
 *
 * <p>The shortcut page-1 JSP previously had no dedicated view action — it was
 * reached only via {@code BillingShortcutPg2SaveController.backToEdit}, which
 * forwarded directly at the WEB-INF JSP, and so the JSP bore the full burden
 * of session validation, logout-redirect on missing user, and DAO prep.</p>
 *
 * <p>This gate enforces {@code _billing} read privilege, allows GET / HEAD /
 * POST (the shortcut form self-posts), and exposes a
 * {@link BillingShortcutPg1ViewModel} as request attribute
 * {@code shortcutPg1Model}. Both the new {@code billing/CA/ON/billingShortcutPg1View}
 * mapping and the {@code BillingShortcutPg2Save} {@code backToEdit} result
 * chain through this action so the JSP no longer needs its session-null
 * redirect scriptlet.</p>
 *
 * @since 2026-04-24
 */
@PageController
public class ViewBillingShortcutPg1ViewController extends PageSupport {
    private final BillingShortcutPg1ViewModelAssembler assembler;

    private BillingShortcutPg1ViewModel shortcutPg1Model;

    public ViewBillingShortcutPg1ViewController(BillingShortcutPg1ViewModelAssembler assembler) {
        this.assembler = assembler;
    }

    @GetOrPostMapping("/billing/CA/ON/billingShortcutPg1View")
    @RequiresPrivilege("_billing")
    @Outcome(view = "/WEB-INF/jsp/billing/CA/ON/billingShortcutPg1.jsp")
    public String execute(HttpServletRequest request) throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        this.shortcutPg1Model = assembler.assemble(request, loggedInInfo);
        request.setAttribute("shortcutPg1Model", this.shortcutPg1Model);
        return SUCCESS;
    }

    public BillingShortcutPg1ViewModel getShortcutPg1Model() {
        return shortcutPg1Model;
    }
}
