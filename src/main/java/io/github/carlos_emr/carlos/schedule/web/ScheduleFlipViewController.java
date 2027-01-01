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
import java.text.ParseException;
import java.util.Locale;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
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
 * The free times of a provider over several weeks.
 *
 * @since 2026-04-05
 */
@Controller
public class ScheduleFlipViewController {

    private static final String DEFAULT_PROVIDER_NO = "174";
    private static final String PROVIDER_NO_PATTERN = "^[a-zA-Z0-9._-]+$";

    private final SecurityInfoManager rights;
    private final SiteDao sites;
    private final ScheduleFlipViewViewModelAssembler assembler;

    /**
     * Creates the controller with privilege, site, and flip-view assembler dependencies.
     *
     * @param rights    SecurityInfoManager privilege checks
     * @param sites     SiteDao site lookup for {@code _site_access_privacy}
     * @param assembler ScheduleFlipViewViewModelAssembler grid model builder
     */
    public ScheduleFlipViewController(SecurityInfoManager rights, SiteDao sites,
                                      ScheduleFlipViewViewModelAssembler assembler) {
        this.rights = rights;
        this.sites = sites;
        this.assembler = assembler;
    }

    /**
     * Renders the 31-day availability view for the requested provider.
     *
     * @param providerNo    String optional provider number (defaults to {@code 174} when unrestricted)
     * @param demographicNo String optional patient number carried across navigation
     * @param originalPage  String optional {@code originalpage} parameter
     * @param startDate     String optional starting date ({@code yyyy-MM-dd} or {@code today})
     * @param user          LoggedInInfo current user
     * @param locale        Locale request locale
     * @param request       HttpServletRequest current request
     * @param response      HttpServletResponse HTTP response for 400 errors
     * @param model         Model view model container
     * @return String logical view name, or {@code null} when an error response was sent
     * @throws IOException if sending an error response fails
     */
    @GetMapping("/schedule/FlipView")
    @RequiresPrivilege("_appointment")
    public String show(@RequestParam(name = "provider_no", required = false) String providerNo,
                       @RequestParam(name = "demographic_no", required = false) String demographicNo,
                       @RequestParam(name = "originalpage", required = false) String originalPage,
                       @RequestParam(name = "startDate", required = false) String startDate,
                       LoggedInInfo user, Locale locale, HttpServletRequest request,
                       HttpServletResponse response, Model model) throws IOException {
        ScheduleSiteAccessValidator.requireProviderAccess(rights, sites, user, providerNo, false);
        String effectiveProvider = providerNo != null ? providerNo : DEFAULT_PROVIDER_NO;
        if (!effectiveProvider.matches(PROVIDER_NO_PATTERN)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid provider_no");
            return null;
        }
        HttpSession session = request.getSession(false);
        ProviderPreference preference = session == null ? null
                : (ProviderPreference) session.getAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE);
        try {
            model.addAttribute("page", assembler.assemble(
                    effectiveProvider, demographicNo, originalPage, startDate, preference,
                    request.getContextPath(), locale));
        } catch (ParseException invalidDate) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid startDate");
            return null;
        }
        return "schedule/scheduleflipview";
    }
}
