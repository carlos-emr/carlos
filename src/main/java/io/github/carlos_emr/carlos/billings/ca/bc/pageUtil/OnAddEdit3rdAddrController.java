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

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.OnThirdPartyAddressEditViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingThirdPartyService;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnThirdPartyAddressEditViewModel;

import org.springframework.web.bind.annotation.PostMapping;

/**
 * Mutation gate for {@code billing/CA/BC/onAddEdit3rdAddr.jsp}. Enforces
 * {@code _billing} w privilege AND POST-only before forwarding to the
 * shared address editor. Created as part of
 * the BC billing migration. GET requests return 405 Method Not Allowed.
 *
 * @since 2026-04-13
 */
@PageController
public final class OnAddEdit3rdAddrController extends PageSupport {

    private final BillingThirdPartyService billingThirdPartyService;
    private final OnThirdPartyAddressEditViewModelAssembler editor;

    public OnAddEdit3rdAddrController(BillingThirdPartyService billingThirdPartyService,
                                      OnThirdPartyAddressEditViewModelAssembler editor) {
        this.billingThirdPartyService = billingThirdPartyService;
        this.editor = editor;
    }

    /**
     * Enforces the gate contract (privilege and POST-only where applicable) and
     * forwards to the JSP configured as the Struts {@code success} result. See the
     * class-level Javadoc for the exact privilege requirement.
     *
     * @return the Struts result string
     * @throws Exception if the underlying Struts framework signals an error
     * @since 2026-04-13
     */
    @PostMapping("/billing/CA/BC/OnAddEdit3rdAddr")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    @Outcome(view = "/WEB-INF/jsp/billing/CA/BC/onAddEdit3rdAddr.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response) throws Exception {
        request.setAttribute("addrModel", assembleViewModel(request, response));
        return SUCCESS;
    }

    private OnThirdPartyAddressEditViewModel assembleViewModel(HttpServletRequest request, HttpServletResponse response) {
        String submit = request.getParameter("submit");
        if ("Search".equals(submit)) {
            return editor.search(request.getParameter("company_name"));
        }
        if (!"Save".equals(submit)) {
            return editor.beforeSearch();
        }
        // The page sends "edit" or "add" followed by the name that was searched, or "search".
        String action = request.getParameter("action") == null ? "" : request.getParameter("action");
        Integer id = action.startsWith("edit") ? Integer.valueOf(request.getParameter("id")) : null;
        String searchedName = action.startsWith("edit") ? action.substring("edit".length())
                : action.startsWith("add") ? action.substring("add".length()) : null;
        return editor.afterSave(request, id,
                billingThirdPartyService.saveSearchedAddress(request, response, id, searchedName));
    }
}
