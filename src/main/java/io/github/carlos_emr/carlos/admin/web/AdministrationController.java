/*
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
package io.github.carlos_emr.carlos.admin.web;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmAlertEventDao;
import io.github.carlos_emr.carlos.integration.hrm.web.HrmPageNoticeLoader;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The two ways into the administration: the page with the menu, and the list of all links.
 *
 * <p>Both pages show each entry only to those who may use it. One of the rights that an entry needs is therefore enough to
 * open them.
 *
 * @since 2026-04-13
 */
@Controller
public class AdministrationController {

    private final SecurityInfoManager rights;
    private final ObjectProvider<HrmAlertEventDao> hrmAlerts;
    private final AdministrationIndexViewModelAssembler indexViews;

    public AdministrationController(SecurityInfoManager rights, ObjectProvider<HrmAlertEventDao> hrmAlerts,
            AdministrationIndexViewModelAssembler indexViews) {
        this.rights = rights;
        this.hrmAlerts = hrmAlerts;
        this.indexViews = indexViews;
    }

    /** Users know the address of the directory, {@code /administration/}. */
    @GetMapping({"/administration", "/administration/", "/administration/index"})
    @RequiresPrivilege({"_admin", "_admin.userAdmin", "_admin.schedule", "_admin.billing", "_admin.resource", "_admin.reporting",
            "_admin.misc", "_admin.flowsheet", "_admin.systemMessage", "_admin.issueEditor", "_admin.programs",
            "_admin.oneid.recovery"})
    public String show(HttpServletRequest request, LoggedInInfo user, Model model) {
        new HrmPageNoticeLoader(rights, hrmAlerts.getIfAvailable(), null).loadOpenAlerts(request, user);
        model.addAttribute("page", indexViews.assemble(request, user));
        return "administration/index";
    }

    @GetMapping("/admin/ViewAdmin")
    @RequiresPrivilege({"_admin", "_admin.userAdmin", "_admin.schedule", "_admin.billing", "_admin.invoices", "_admin.resource",
            "_admin.reporting", "_admin.backup", "_admin.messenger", "_admin.eform", "_admin.encounter", "_admin.misc",
            "_admin.flowsheet", "_admin.systemMessage", "_admin.issueEditor", "_admin.programs"})
    public String showList(HttpServletRequest request, LoggedInInfo user, Model model) {
        model.addAttribute("page", AdminMenuViewModelAssembler.assemble(
                rights, user, request.getSession(false), request.getServletContext()));
        return "admin/admin";
    }
}
