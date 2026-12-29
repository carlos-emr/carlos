/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.web;

import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdPrivileges;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLogoutService;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdReturnDestination;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Struts 2 action for {@code POST /oneId/unlink} (§7.2): severs the clinician's ONE ID account
 * link across all nodes after verifying fresh local password proof, without killing independent
 * local password sessions.
 *
 * @since 2026-12-05
 */
@PageController
public class OneIdUnlinkController extends OneIdControllerSupport {

    private static final long serialVersionUID = 1L;

    private final transient OneIdFeatureAvailability availability;
    private final transient SecurityInfoManager securityInfoManager;
    private final transient OneIdLogoutService logoutService;

    /** Default Struts constructor using lazy Spring bean resolution. */
    public OneIdUnlinkController() {
        this(new OneIdFeatureAvailability(), null, null);
    }

    /** Constructor for deterministic unit testing. */
    public OneIdUnlinkController(
            OneIdFeatureAvailability availability,
            SecurityInfoManager securityInfoManager,
            OneIdLogoutService logoutService) {
        this.availability = availability != null ? availability : new OneIdFeatureAvailability();
        this.securityInfoManager = securityInfoManager;
        this.logoutService = logoutService;
    }

    @RequestMapping(path = "/oneId/unlink", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute() throws Exception {
        HttpServletRequest req = request();
        HttpServletResponse resp = response();

        SecurityInfoManager sim = resolveBean(securityInfoManager, SecurityInfoManager.class);
        requirePrivilege(sim, req, OneIdPrivileges.USE, "r");

        applySensitiveHeaders(resp);

        if (!"POST".equalsIgnoreCase(req.getMethod())) {
            resp.setHeader("Allow", "POST");
            resp.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        if (!availability.isOntarioBillingRegion()) {
            return sendUnavailable(resp, availability);
        }

        String confirmUnlink = req.getParameter("confirmUnlink");
        if (!"true".equalsIgnoreCase(confirmUnlink)) {
            return redirectSeeOther(resp,
                    OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT.resolvePath(req.getContextPath()) + "?error=CONFIRM_REQUIRED");
        }

        OneIdLogoutService svc = resolveBean(logoutService, OneIdLogoutService.class);
        OneIdLogoutService.UnlinkOutcome outcome = svc.unlinkSelf(
                req,
                resp,
                req.getParameter("localPassword"),
                null,
                req.getRemoteAddr());
        if (!outcome.success()) {
            return redirectSeeOther(resp,
                    OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT.resolvePath(req.getContextPath())
                            + "?error=" + outcome.reasonCode());
        }
        return redirectSeeOther(resp,
                OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT.resolvePath(req.getContextPath()) + "?unlinked=1");
    }
}
