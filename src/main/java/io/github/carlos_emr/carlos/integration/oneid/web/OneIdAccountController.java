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

import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince.Province;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdPrivileges;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAuthorizationFlowService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAuthorizationFlowService.LaunchOutcome;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdGrantEnforcementService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLogoutService;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdReturnDestination;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.OptionalBean;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The user's own ONE ID page and what its buttons do: connect this session, end the connection, and give up the link
 * between the CARLOS account and the ONE ID. Linking is in {@link OneIdLinkController}.
 *
 * @since 2026-12-05
 */
@Controller
@OnlyInProvince(Province.ONTARIO)
@RequiresPrivilege(OneIdPrivileges.USE)
public class OneIdAccountController {

    private static final Set<String> NOT_IN_USE = Set.of("ONEID_UNAVAILABLE", "STEP_UP_DISABLED");

    private final OneIdAccountViewModelAssembler account;
    private final OneIdFeatureAvailability availability;
    // The services need the key of the ONE ID store, so each is created with the first request that uses it.
    private final ObjectProvider<OneIdAuthorizationFlowService> flows;
    private final ObjectProvider<OneIdGrantEnforcementService> grants;
    private final ObjectProvider<OneIdLogoutService> endings;

    public OneIdAccountController(OneIdAccountViewModelAssembler account, OneIdFeatureAvailability availability,
            ObjectProvider<OneIdAuthorizationFlowService> flows, ObjectProvider<OneIdGrantEnforcementService> grants,
            ObjectProvider<OneIdLogoutService> endings) {
        this.account = account;
        this.availability = availability;
        this.flows = flows;
        this.grants = grants;
        this.endings = endings;
    }

    @GetMapping("/provider/oneIdAccount")
    public String show(LoggedInInfo user, HttpServletRequest request, HttpServletResponse response, Model model) {
        OneIdWebReplies.applySensitiveHeaders(response);
        model.addAttribute("oneIdAccount", account.assemble(user, request));
        return "provider/oneIdAccount";
    }

    /**
     * Starts the sign-in at ONE ID for this session, which goes on under the same session identifier.
     *
     * <p>A connect is for the organisation the form names, or else for the one the session's ONE ID
     * grant already has, so that a user who has chosen an organisation in this session is not asked
     * again; the launch still checks that the organisation is the user's. Only a session with no such
     * organisation leaves the choice to the launch (the user's only organisation, or CARLOS's picker
     * after an identity-only sign-in).</p>
     *
     * @param returnDestination one of {@link OneIdReturnDestination}: where the user goes afterwards
     */
    @PostMapping("/oneId/connect")
    public String connect(@RequestParam(required = false) String returnDestination,
            @RequestParam(required = false) String uao, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        Security login = user.getLoggedInSecurity();
        if (login == null || login.getSecurityNo() == null) {
            return OneIdWebReplies.status(request, response, "SESSION_NOT_READY", null);
        }
        String organisation = StringUtils.isBlank(uao) ? sessionOrganisation(request) : uao;
        LaunchOutcome outcome = flows.getObject().launchAuthorization(request, response,
                organisation == null
                        ? OneIdAuthorizationFlowService.FLOW_STEP_UP : OneIdAuthorizationFlowService.FLOW_UAO_SWITCH,
                login.getSecurityNo(), user.getLoggedInProviderNo(),
                OneIdReturnDestination.parseOrDefault(returnDestination, OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT),
                organisation, OneIdWebReplies.clientIp(request));
        if (!outcome.launched() && NOT_IN_USE.contains(StringUtils.defaultString(outcome.reasonCode()))) {
            return OneIdWebReplies.unavailable(response, availability);
        }
        return OneIdWebReplies.launch(request, response, outcome);
    }

    /** Ends the connection of this session. A session that was opened with ONE ID ends with it. */
    @PostMapping("/oneId/disconnect")
    public String disconnect(HttpServletRequest request, HttpServletResponse response) {
        boolean signedOut = endings.getObject().disconnect(request, response, request.getRemoteAddr())
                .localSessionInvalidated();
        return signedOut
                ? OneIdWebReplies.seeOther(response, OneIdReturnDestination.INDEX.resolvePath(request.getContextPath()))
                : backToPage(request, response, "disconnected=1");
    }

    /** Gives up the link on every server, after the password was typed again. Sessions that were opened with it go on. */
    @PostMapping("/oneId/unlink")
    public String unlink(@RequestParam(required = false) String confirmUnlink,
            @RequestParam(required = false) String localPassword, HttpServletRequest request,
            HttpServletResponse response) {
        if (!Boolean.parseBoolean(confirmUnlink)) {
            return backToPage(request, response, "error=CONFIRM_REQUIRED");
        }
        OneIdLogoutService.UnlinkOutcome outcome =
                endings.getObject().unlinkSelf(request, response, localPassword, null, request.getRemoteAddr());
        return backToPage(request, response, outcome.success() ? "unlinked=1" : "error=" + outcome.reasonCode());
    }

    private static String backToPage(HttpServletRequest request, HttpServletResponse response, String outcome) {
        return OneIdWebReplies.seeOther(response,
                OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT.resolvePath(request.getContextPath()) + "?" + outcome);
    }

    /** The organisation this session would use for the gateway, or {@code null}. */
    private String sessionOrganisation(HttpServletRequest request) {
        OneIdGrantEnforcementService enforcement = OptionalBean.orNull(grants);
        return enforcement == null ? null : enforcement.findSessionGrantOrganisation(request).orElse(null);
    }
}
