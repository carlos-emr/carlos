/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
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
package io.github.carlos_emr.carlos.integration.smart.web;

import java.io.IOException;
import java.util.Locale;
import java.util.Map;

import io.github.carlos_emr.carlos.app.mvc.IncidentLog;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartKeyEnvelopeService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAdminService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartClientEntryException;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.method.HandlerMethod;

/**
 * Administration of the applications that open from a chart by SMART-on-FHIR: which are registered, the keys this
 * server signs identity tokens with, and the access that has been granted.
 *
 * @since 2026-12-21
 */
@Controller
public class SmartAdminController {

    private static final String PAGE = "integration/smart/adminClients";
    private static final String SAVED = "redirect:/admin/smart/viewClients?saved=1";
    private static final int LONGEST_LOGGED_TARGET = 80;

    private final SecurityInfoManager rights;
    /** The service needs the key of the SMART store, so it is created with the first request that uses it. */
    private final ObjectProvider<SmartAdminService> administration;

    public SmartAdminController(SecurityInfoManager rights, ObjectProvider<SmartAdminService> administration) {
        this.rights = rights;
        this.administration = administration;
    }

    @GetMapping("/admin/smart/viewClients")
    @RequiresPrivilege(SmartPrivileges.SMART_ADMIN)
    public String show(@ModelAttribute SmartAdminDoneForm done, LoggedInInfo user, Locale locale, Model model) {
        if (done.messageKey() != null) {
            model.addAttribute("smartOutcome", done.messageKey());
            model.addAttribute("smartOutcomeCount", done.revokedGrants());
        }
        return page(user, locale, model);
    }

    @PostMapping("/admin/smart/saveConfig")
    @RequiresPrivilege(value = SmartPrivileges.SMART_ADMIN, level = SecurityInfoManager.WRITE)
    public String saveConfig(@RequestParam(defaultValue = "false") boolean smartEnabled,
            @RequestParam(required = false) String fhirBaseUrl, LoggedInInfo user) {
        administration.getObject().savePlatformConfig(user, smartEnabled, fhirBaseUrl);
        return SAVED;
    }

    @PostMapping("/admin/smart/saveClient")
    @RequiresPrivilege(value = SmartPrivileges.SMART_ADMIN, level = SecurityInfoManager.WRITE)
    public String saveClient(@ModelAttribute SmartClientForm form, LoggedInInfo user, Locale locale, Model model,
            HttpServletResponse response) {
        try {
            administration.getObject().registerClient(user, form.clientId(), form.displayName(), form.authMethod(),
                    form.clientSecret(), form.jwksUri(), form.jwksJson(), form.redirectAddresses(),
                    form.allowedScopes());
        } catch (SmartClientEntryException refused) {
            model.addAttribute("smartClientEntries", form.entriesToShowAgain());
            model.addAttribute("smartClientErrors", Map.of(refused.getField(), refused.getMessageKey()));
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return page(user, locale, model);
        }
        return SAVED;
    }

    @PostMapping("/admin/smart/setClientEnabled")
    @RequiresPrivilege(value = SmartPrivileges.SMART_ADMIN, level = SecurityInfoManager.WRITE)
    public String setClientEnabled(@RequestParam String clientId, @RequestParam boolean enabled, LoggedInInfo user) {
        administration.getObject().setClientEnabled(user, clientId, enabled);
        return SAVED;
    }

    /** Makes a new key, which signs from now on. The one before it stays valid until its last token has run out. */
    @PostMapping("/admin/smart/rotateKey")
    @RequiresPrivilege(value = SmartPrivileges.SMART_ADMIN, level = SecurityInfoManager.WRITE)
    public String rotateKey(@RequestParam(required = false) String algorithm, LoggedInInfo user) {
        String chosen = StringUtils.isBlank(algorithm)
                ? SmartKeyEnvelopeService.DEFAULT_SIGNING_ALGORITHM : algorithm.trim();
        if (!SmartKeyEnvelopeService.SIGNING_ALGORITHMS.contains(chosen)) {
            throw new SmartProtocolException(400, "invalid_request", "Unknown signature type");
        }
        administration.getObject().rotateSigningKey(user, chosen);
        return "redirect:/admin/smart/viewClients?rotated=1";
    }

    /** Ends the trust in a key at once, together with the tokens it has signed. */
    @PostMapping("/admin/smart/withdrawKey")
    @RequiresPrivilege(value = SmartPrivileges.SMART_ADMIN, level = SecurityInfoManager.WRITE)
    public String withdrawKey(@RequestParam String kid, LoggedInInfo user) {
        administration.getObject().withdrawSigningKey(user, kid);
        return "redirect:/admin/smart/viewClients?withdrawn=1";
    }

    // Each address below refuses a request that names a target it does not use: the sender meant another button.

    @PostMapping(value = "/admin/smart/revokeGrantsOfClient", params = "!targetProviderNo")
    @RequiresPrivilege(value = SmartPrivileges.SMART_ADMIN, level = SecurityInfoManager.WRITE)
    public String revokeGrantsOfClient(@RequestParam String targetClientId, LoggedInInfo user) {
        int revoked = administration.getObject().revokeGrants(user, targetClientId, null, false);
        return revoked(user, "client " + targetClientId.trim(), revoked);
    }

    @PostMapping(value = "/admin/smart/revokeGrantsOfProvider", params = "!targetClientId")
    @RequiresPrivilege(value = SmartPrivileges.SMART_ADMIN, level = SecurityInfoManager.WRITE)
    public String revokeGrantsOfProvider(@RequestParam String targetProviderNo, LoggedInInfo user) {
        int revoked = administration.getObject().revokeGrants(user, null, targetProviderNo, false);
        return revoked(user, "provider " + targetProviderNo.trim(), revoked);
    }

    /** Ends the access that was granted by users who had signed in with ONE ID. */
    @PostMapping(value = "/admin/smart/revokeGrantsFromOneId", params = {"!targetClientId", "!targetProviderNo"})
    @RequiresPrivilege(value = SmartPrivileges.SMART_ADMIN, level = SecurityInfoManager.WRITE)
    public String revokeGrantsFromOneId(LoggedInInfo user) {
        return revoked(user, "ONE ID", administration.getObject().revokeOneIdGrants(user));
    }

    @PostMapping(value = "/admin/smart/revokeGrantsAll", params = {"!targetClientId", "!targetProviderNo"})
    @RequiresPrivilege(value = SmartPrivileges.SMART_ADMIN, level = SecurityInfoManager.WRITE)
    public String revokeGrantsAll(LoggedInInfo user) {
        return revoked(user, "all", administration.getObject().revokeGrants(user, null, null, true));
    }

    /** The service says with the exception which status answers a request that it refuses. */
    @ExceptionHandler
    public void refused(SmartProtocolException refusal, HandlerMethod handler, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        IncidentLog.expected(refusal, handler, request);
        response.sendError(refusal.getHttpStatus());
    }

    private static String revoked(LoggedInInfo user, String target, int grants) {
        LogAction.addLogSynchronous(user, LogConst.DELETE, LogConst.CON_SMART_GRANTS,
                StringUtils.left(target, LONGEST_LOGGED_TARGET), null, "revoked=" + grants);
        return "redirect:" + LocalAddress.of("/admin/smart/viewClients").with("revoked", grants);
    }

    private String page(LoggedInInfo user, Locale locale, Model model) {
        SmartAdminService service = administration.getObject();
        model.addAttribute("smartAdminLocale", locale);
        model.addAttribute("smartConfig", service.platformConfig(user));
        model.addAttribute("smartClients", service.listClients(user));
        model.addAttribute("smartSigningKeys",
                service.listSigningKeys(user).stream().map(SmartSigningKeyDto::of).toList());
        model.addAttribute("canWriteSmart",
                rights.hasPrivilege(user, SmartPrivileges.SMART_ADMIN, SecurityInfoManager.WRITE, null));
        return PAGE;
    }
}
