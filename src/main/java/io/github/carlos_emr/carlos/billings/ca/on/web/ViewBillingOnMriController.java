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

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnMriViewModel;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnMriViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingDataLoadException;

/**
 * View gate for {@code billing/CA/ON/billingONMRI.jsp}, the "Generate OHIP
 * File" page (Medical Records Interchange / OHIP claim diskette — not
 * magnetic resonance imaging).
 *
 * <p>Enforces {@code _billing r} privilege, then assembles a
 * {@link BillingOnMriViewModel} via {@link BillingOnMriViewModelAssembler}
 * so the JSP can read pre-resolved records instead of doing 4 inline
 * {@code SpringUtils.getBean} lookups.</p>
 *
 * @since 2026-04-13
 */
@PageController
public class ViewBillingOnMriController extends PageSupport {
    private final BillingOnMriViewModelAssembler billingONMRIAssembler;
    public ViewBillingOnMriController(BillingOnMriViewModelAssembler billingONMRIAssembler) {
        this.billingONMRIAssembler = billingONMRIAssembler;
    }

    @GetOrPostMapping("/billing/CA/ON/ViewBillingONMRI")
    @RequiresPrivilege("_billing")
    @Outcome(view = "/WEB-INF/jsp/billing/CA/ON/billingONMRI.jsp")
    public String execute(HttpServletRequest request) throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        BillingOnMriViewModel model;
        try {
            model = billingONMRIAssembler.assemble(request, loggedInInfo);
        } catch (SecurityException | BillingDataLoadException e) {
            // Preserve security failures and already-classified load failures so Struts and the
            // error page keep their established audit and user-facing contracts.
            throw e;
        } catch (RuntimeException e) {
            throw new BillingDataLoadException("Failed to load OHIP report view model", e);
        }
        request.setAttribute("mriModel", model);

        // Replicates the legacy session-attribute the JSP scriptlet set so the
        // download servlet (OscarDownload) can resolve homepath=ohipdownload to
        // the OHIP file directory. Now lives in the action so the JSP body
        // remains scriptlet-free.
        request.getSession().setAttribute("ohipdownload",
                CarlosProperties.getInstance().getProperty("HOME_DIR"));

        return SUCCESS;
    }
}
