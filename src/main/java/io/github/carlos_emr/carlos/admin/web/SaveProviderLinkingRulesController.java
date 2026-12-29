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
 *
 * Provider linking rules were first implemented by Deval Italiya in
 * open-osp/Open-O pull request #196 (GPL); this CARLOS implementation is
 * adapted from that work.
 */
package io.github.carlos_emr.carlos.admin.web;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.lab.service.ProviderLinkingRulesService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Saves the clinic-wide Provider Linking Rules switch.
 *
 * <p>POST only: GET and HEAD answer 405 before authorization or any write, because CSRFGuard does
 * not protect GET and the switch changes who receives lab and HRM results clinic-wide. Requires
 * {@code _admin} write (the service checks again and audits the change). The form sends
 * {@code enabled=true} when the switch is on and nothing when it is off, as an unchecked HTML
 * checkbox does. On success the browser is redirected back to the view (post/redirect/get), so a
 * reload cannot resubmit.</p>
 *
 * @since 2026-09-26
 */
@PageController
public class SaveProviderLinkingRulesController extends PageSupport {

    // transient: ActionSupport implements Serializable; Spring-managed beans are not serializable.
    private final transient SecurityInfoManager securityInfoManager;
    private final transient ProviderLinkingRulesService providerLinkingRulesService;

    public SaveProviderLinkingRulesController(SecurityInfoManager securityInfoManager,
                                           ProviderLinkingRulesService providerLinkingRulesService) {
        this.securityInfoManager = securityInfoManager;
        this.providerLinkingRulesService = providerLinkingRulesService;
    }

    @RequestMapping(path = "/admin/saveProviderLinkingRules", method = {RequestMethod.GET, RequestMethod.POST})
    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(value = "UNVALIDATED_REDIRECT",
            justification = "Container context path plus a constant application route; no request parameter determines the destination")
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", SecurityInfoManager.WRITE, null)) {
            throw new SecurityException("missing required sec object (_admin)");
        }

        providerLinkingRulesService.setEnabled(loggedInInfo, "true".equals(request.getParameter("enabled")));
        response.sendRedirect(request.getContextPath() + "/admin/providerLinkingRules?saved=true");
        return NONE;
    }
}
