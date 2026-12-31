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
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdEnvironment;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdPrivileges;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileConfigService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileConfigService.ConfigActionOutcome;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The settings of ONE ID and of the provincial gateway: an administrator writes a draft, has it checked and then
 * makes it the settings in force. Every change shows the page again with its outcome.
 *
 * @since 2026-12-05
 */
@Controller
@OnlyInProvince(Province.ONTARIO)
public class OneIdAdminSettingsController {

    private final SecurityInfoManager rights;
    /** Both need the key of the ONE ID store, so they are created with the first request that uses them. */
    private final ObjectProvider<OneIdProfileConfigService> settings;
    private final ObjectProvider<OneIdProfileRuntimeLoader> profiles;

    public OneIdAdminSettingsController(SecurityInfoManager rights, ObjectProvider<OneIdProfileConfigService> settings,
            ObjectProvider<OneIdProfileRuntimeLoader> profiles) {
        this.rights = rights;
        this.settings = settings;
        this.profiles = profiles;
    }

    @GetMapping(value = "/admin/oneId/settings", params = "!operation")
    @RequiresPrivilege(OneIdPrivileges.ADMIN_CONFIG)
    public String show(LoggedInInfo user, Model model, HttpServletResponse response) {
        return page(user, model, response);
    }

    /** Stores the draft with its passwords. The firewall leaves the passwords alone at this address only. */
    @PostMapping("/admin/oneId/settingsSaveDraft")
    @RequiresPrivilege(value = OneIdPrivileges.ADMIN_CONFIG, level = SecurityInfoManager.WRITE)
    public String saveDraft(LoggedInInfo user, Model model, HttpServletRequest request, HttpServletResponse response) {
        OneIdProfileConfig stored = settings.getObject().loadOrDefaultConfig();
        OneIdRegistrationProfile draft = draftOf(stored);
        draft.setDeploymentId(deploymentId());
        OneIdDraftProfileParser form = new OneIdDraftProfileParser(request);
        form.applyTo(draft);
        List<String> errors = form.errors();
        ConfigActionOutcome outcome = errors.isEmpty()
                ? settings.getObject().saveDraft(form.expectedVersion(), draft, form.secrets(), securityNo(user),
                        user.getLoggedInProviderNo(), request.getRemoteAddr())
                : new ConfigActionOutcome(false, errors, stored, null);
        return page(outcome, user, model, response);
    }

    @PostMapping("/admin/oneId/settingsValidate")
    @RequiresPrivilege(value = OneIdPrivileges.ADMIN_CONFIG, level = SecurityInfoManager.WRITE)
    public String validate(@RequestParam(defaultValue = "false") boolean validateGateway, LoggedInInfo user,
            Model model, HttpServletRequest request, HttpServletResponse response) {
        return page(settings.getObject().validateDraft(validateGateway, securityNo(user), request.getRemoteAddr()),
                user, model, response);
    }

    /** Puts the checked draft in force. */
    @PostMapping("/admin/oneId/settingsActivate")
    @RequiresPrivilege(value = OneIdPrivileges.ADMIN_CONFIG, level = SecurityInfoManager.WRITE)
    public String activate(@RequestParam(defaultValue = "false") boolean confirmIssuerMigration, LoggedInInfo user,
            Model model, HttpServletRequest request, HttpServletResponse response) {
        return page(settings.getObject().activateDraft(confirmIssuerMigration, securityNo(user),
                user.getLoggedInProviderNo(), request.getRemoteAddr()), user, model, response);
    }

    /** Switches the three uses of ONE ID on or off; a box that is not ticked is not sent. */
    @PostMapping("/admin/oneId/settingsUpdateModes")
    @RequiresPrivilege(value = OneIdPrivileges.ADMIN_CONFIG, level = SecurityInfoManager.WRITE)
    public String updateModes(@RequestParam(defaultValue = "false") boolean directLoginEnabled,
            @RequestParam(defaultValue = "false") boolean stepUpEnabled,
            @RequestParam(defaultValue = "false") boolean gatewayEnabled, LoggedInInfo user,
            Model model, HttpServletRequest request, HttpServletResponse response) {
        return page(settings.getObject().updateModeSwitches(directLoginEnabled, stepUpEnabled, gatewayEnabled,
                securityNo(user), user.getLoggedInProviderNo(), request.getRemoteAddr()), user, model, response);
    }

    /** Ends the trust in one key at once. */
    @PostMapping("/admin/oneId/settingsWithdrawKey")
    @RequiresPrivilege(value = OneIdPrivileges.ADMIN_CONFIG, level = SecurityInfoManager.WRITE)
    public String withdrawKey(@RequestParam(required = false) String withdrawKeyAlias,
            @RequestParam(defaultValue = "false") boolean confirmWithdrawKey, LoggedInInfo user,
            Model model, HttpServletRequest request, HttpServletResponse response) {
        return page(settings.getObject().withdrawKey(withdrawKeyAlias, confirmWithdrawKey, securityNo(user),
                user.getLoggedInProviderNo(), request.getRemoteAddr()), user, model, response);
    }

    private String page(ConfigActionOutcome outcome, LoggedInInfo user, Model model, HttpServletResponse response) {
        model.addAttribute("oneIdActionSuccess", outcome.success());
        model.addAttribute("oneIdErrors", outcome.errors());
        model.addAttribute("oneIdSupportRef", outcome.supportRef());
        return page(user, model, response);
    }

    private String page(LoggedInInfo user, Model model, HttpServletResponse response) {
        OneIdControllerSupport.applySensitiveHeaders(response);
        OneIdProfileConfigService service = settings.getObject();
        OneIdProfileConfig config = service.loadOrDefaultConfig();
        model.addAttribute("oneIdConfig", config);
        model.addAttribute("oneIdDraft", draftOf(config));
        model.addAttribute("oneIdSecretSentinel", OneIdProfileConfigService.MASKED_SECRET_SENTINEL);
        model.addAttribute("oneIdGatewayClientSecretStored", service.isGatewayClientSecretStored(config));
        model.addAttribute("oneIdKeys", service.listKeys(config));
        model.addAttribute("oneIdWithdrawableKeys", service.withdrawableKeys(config));
        model.addAttribute("oneIdCanWrite",
                rights.hasPrivilege(user, OneIdPrivileges.ADMIN_CONFIG, SecurityInfoManager.WRITE, null));
        return "admin/oneid/settings";
    }

    private OneIdRegistrationProfile draftOf(OneIdProfileConfig config) {
        String stored = config.getDraftProfileJson();
        return StringUtils.isBlank(stored)
                ? OneIdRegistrationProfile.defaultDraft(deploymentId(), OneIdEnvironment.PST)
                : OneIdProfileRuntimeLoader.parseDraftProfileJson(stored);
    }

    private String deploymentId() {
        return profiles.getObject().getTrustRoots().getDeploymentId();
    }

    private static Integer securityNo(LoggedInInfo user) {
        return user.getLoggedInSecurity() == null ? null : user.getLoggedInSecurity().getSecurityNo();
    }
}
