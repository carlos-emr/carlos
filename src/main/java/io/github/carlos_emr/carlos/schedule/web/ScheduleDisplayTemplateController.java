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
package io.github.carlos_emr.carlos.schedule.web;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Preview of a day template, which the week setting loads beside its list of templates.
 *
 * @since 2026-04-05
 */
@Controller
public class ScheduleDisplayTemplateController {

    private static final int DEFAULT_START_HOUR = 8;
    private static final int DEFAULT_END_HOUR = 18;

    private final SecurityInfoManager rights;
    private final SiteDao sites;
    private final ScheduleDisplayTemplateViewModelAssembler assembler;

    /**
     * Creates the controller with privilege, site, and preview assembler dependencies.
     *
     * @param rights    SecurityInfoManager privilege checks
     * @param sites     SiteDao site lookup for {@code _site_access_privacy}
     * @param assembler ScheduleDisplayTemplateViewModelAssembler preview builder
     */
    public ScheduleDisplayTemplateController(SecurityInfoManager rights, SiteDao sites,
                                             ScheduleDisplayTemplateViewModelAssembler assembler) {
        this.rights = rights;
        this.sites = sites;
        this.assembler = assembler;
    }

    /**
     * Renders the preview HTML fragment for one day template.
     *
     * @param owner    String provider number owning the template
     * @param name     String template name
     * @param user     LoggedInInfo current user
     * @param request  HttpServletRequest current request
     * @param response HttpServletResponse HTTP response for 404/422 errors
     * @param model    Model view model container
     * @return String logical view name, or {@code null} when an error response was sent
     * @throws IOException if sending an error response fails
     */
    @GetMapping("/schedule/DisplayTemplate")
    @RequiresSignIn("write to _admin.schedule or read of _appointment is checked here")
    public String show(@RequestParam(name = "providerid", required = false) String owner,
                       @RequestParam(name = "name", required = false) String name,
                       LoggedInInfo user, HttpServletRequest request, HttpServletResponse response,
                       Model model) throws IOException {
        ScheduleSiteAccessValidator.requireScheduleReader(rights, user);
        ScheduleSiteAccessValidator.requireProviderAccess(rights, sites, user, owner, true);
        HttpSession session = request.getSession(false);
        ProviderPreference preference = session == null ? null
                : (ProviderPreference) session.getAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE);
        int startHour = preference != null ? preference.getStartHour() : DEFAULT_START_HOUR;
        int endHour = preference != null ? preference.getEndHour() : DEFAULT_END_HOUR;
        ScheduleDisplayTemplateViewModelAssembler.Result result = assembler.assemble(owner, name, startHour, endHour);
        if (result.status() != HttpServletResponse.SC_OK) {
            response.sendError(result.status());
            return null;
        }
        model.addAttribute("page", result.viewModel());
        return "schedule/scheduleDisplayTemplate";
    }
}
