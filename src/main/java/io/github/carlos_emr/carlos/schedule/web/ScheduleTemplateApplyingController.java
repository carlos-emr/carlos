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
import java.sql.Date;
import java.util.Locale;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.schedule.service.ScheduleTemplateService;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.RefusalNotice;

/**
 * The week setting of a provider: which template each day of the week has during a period, and Delete for a period.
 * The page sends its form to {@link ScheduleCreateDateController}.
 *
 * @since 2026-04-05
 */
@Controller
@RequiresPrivilege(value = "_admin.schedule", level = SecurityInfoManager.WRITE)
public class ScheduleTemplateApplyingController {

    private final SecurityInfoManager rights;
    private final SiteDao sites;
    private final ScheduleTemplateService templates;
    private final ScheduleTemplateApplyingViewModelAssembler assembler;

    /**
     * Creates the controller with privilege, site, template service, and view model assembler dependencies.
     *
     * @param rights    SecurityInfoManager privilege checks
     * @param sites     SiteDao site lookup for {@code _site_access_privacy}
     * @param templates ScheduleTemplateService recurring-period deletion service
     * @param assembler ScheduleTemplateApplyingViewModelAssembler week-setting model builder
     */
    public ScheduleTemplateApplyingController(SecurityInfoManager rights, SiteDao sites,
                                              ScheduleTemplateService templates,
                                              ScheduleTemplateApplyingViewModelAssembler assembler) {
        this.rights = rights;
        this.sites = sites;
        this.templates = templates;
        this.assembler = assembler;
    }

    /**
     * Displays the week-setting editor for the specified provider and publishes its period token.
     *
     * @param providerNo   String target provider number
     * @param providerName String target provider display name
     * @param sdate        String optional selected period start date
     * @param alternate    String optional alternate-week toggle value
     * @param bFirstDisp   String optional first-display flag
     * @param user         LoggedInInfo current user
     * @param locale       Locale request locale
     * @param request      HttpServletRequest current request
     * @param response     HttpServletResponse HTTP response for 403/409 errors
     * @param model        Model view model container
     * @return String logical view name, or {@code null} when refused
     * @throws IOException if writing an error or refusal response fails
     */
    @GetMapping(value = "/schedule/TemplateApplying", params = "!delete")
    public String show(@RequestParam(name = "provider_no", required = false) String providerNo,
                       @RequestParam(name = "provider_name", defaultValue = "") String providerName,
                       @RequestParam(name = "sdate", required = false) String sdate,
                       @RequestParam(name = "alternate", required = false) String alternate,
                       @RequestParam(name = "bFirstDisp", required = false) String bFirstDisp,
                       LoggedInInfo user, Locale locale, HttpServletRequest request,
                       HttpServletResponse response, Model model) throws IOException {
        ScheduleSiteAccessValidator.requireProviderAccess(rights, sites, user, providerNo, false);
        if (providerNo == null || providerNo.isBlank()) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        ScheduleTemplateApplyingViewModelAssembler.Selection selection = assembler.assemble(
                user, providerNo, providerName, sdate, alternate, bFirstDisp, request.getContextPath(), locale);
        String templateSelection = ScheduleCalendarCache.selectTemplate(
                request.getSession(), providerNo, selection.rule());
        if (templateSelection == null) {
            RefusalNotice.send(request, response, HttpServletResponse.SC_CONFLICT,
                    "error.refusal.scheduleCalendarChanged",
                    "The calendar open in this session is for another provider.");
            return null;
        }
        model.addAttribute("page", selection.viewModel().withTemplateSelection(templateSelection));
        return "schedule/scheduletemplateapplying";
    }

    /** @param start the first date of the period that is chosen in the list */
    @PostMapping("/schedule/TemplatePeriodDelete")
    public String deletePeriod(@RequestParam("provider_no") String providerNo,
                               @RequestParam(name = "provider_name", defaultValue = "") String providerName,
                               @RequestParam("sdate") String start, LoggedInInfo user,
                               HttpServletRequest request, HttpServletResponse response) throws IOException {
        ScheduleSiteAccessValidator.requireProviderAccess(rights, sites, user, providerNo, false);
        Date date = ScheduleRequest.calendarDate(start);
        if (date == null) {
            RefusalNotice.send(request, response, HttpServletResponse.SC_BAD_REQUEST,
                    "error.refusal.scheduleDateInvalid", "The schedule date is not a calendar date.");
            return null;
        }
        templates.deletePeriod(providerNo, date);
        return "redirect:" + LocalAddress.of("/schedule/TemplateApplying").with("provider_no", providerNo)
                .with("provider_name", providerName);
    }
}
