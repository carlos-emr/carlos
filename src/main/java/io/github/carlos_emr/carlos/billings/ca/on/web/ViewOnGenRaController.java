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
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnRaViewModel;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.billings.ca.on.assembler.OnRaViewModelAssembler;

/**
 * View gate for {@code billing/CA/ON/onGenRA.jsp}. Enforces {@code _billing}
 * {@code r} privilege before forwarding to the JSP at its
 * {@code /WEB-INF/jsp/} location.
 *
 * <p>Also assembles the {@link OnRaViewModel} the JSP renders (RA-header
 * row list filtered by {@code _team_billing_only}, {@code _team_access_privacy},
 * or {@code _site_access_privacy} privacy flags). The view model is exposed
 * as request attribute {@code onGenRAModel}; the JSP body became 100% EL on
 * 2026-04-25.</p>
 *
 * @since 2026-04-13
 */
@PageController
public class ViewOnGenRaController extends PageSupport {
    private final OnRaViewModelAssembler assembler;

    public ViewOnGenRaController(OnRaViewModelAssembler assembler) {
        this.assembler = assembler;
    }

    @GetOrPostMapping("/billing/CA/ON/ViewOnGenRA")
    @RequiresPrivilege("_billing")
    @Outcome(view = "/WEB-INF/jsp/billing/CA/ON/onGenRA.jsp")
    public String execute(HttpServletRequest request) throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        OnRaViewModel model = assembler.assemble(request, loggedInInfo);
        request.setAttribute("onGenRAModel", model);

        return SUCCESS;
    }
}
