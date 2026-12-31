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
package io.github.carlos_emr.carlos.integration.ereferral.web;

import java.util.Locale;
import java.util.UUID;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince.Province;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralConfigDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralMessageLogDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralConfig;
import io.github.carlos_emr.carlos.integration.ereferral.retry.EReferralRetryWorkerService;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralPartnerCredentialService;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralSettingsService;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralSettingsValidator;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

/**
 * Administration of eReferral: its settings and the messages that could not be delivered.
 *
 * @since 2026-12-21
 */
@Controller
@OnlyInProvince(Province.ONTARIO)
public class EReferralAdministrationController {

    private static final String SETTINGS_PAGE = "integration/ereferral/adminSettings";
    private static final String SETTINGS_ADDRESS = "/admin/ereferral/viewSettings";
    private static final int UNDELIVERED_SHOWN = 50;

    private final SecurityInfoManager rights;
    // Created on first use, because not every clinic has eReferral: each is asked for by the request that needs it.
    private final ObjectProvider<EReferralConfigDao> settings;
    private final ObjectProvider<EReferralMessageLogDao> messages;
    private final ObjectProvider<EReferralPartnerCredentialService> credentials;
    private final ObjectProvider<EReferralSettingsValidator> validator;
    private final ObjectProvider<EReferralSettingsService> settingsService;
    private final ObjectProvider<EReferralRetryWorkerService> deliveries;

    public EReferralAdministrationController(SecurityInfoManager rights, ObjectProvider<EReferralConfigDao> settings,
            ObjectProvider<EReferralMessageLogDao> messages,
            ObjectProvider<EReferralPartnerCredentialService> credentials,
            ObjectProvider<EReferralSettingsValidator> validator,
            ObjectProvider<EReferralSettingsService> settingsService,
            ObjectProvider<EReferralRetryWorkerService> deliveries) {
        this.rights = rights;
        this.settings = settings;
        this.messages = messages;
        this.credentials = credentials;
        this.validator = validator;
        this.settingsService = settingsService;
        this.deliveries = deliveries;
    }

    /**
     * @param saved    1 after the settings were saved
     * @param requeued 1 after a message was queued again; 0 when that was not possible, and the page says what may
     *                 have prevented it
     */
    @GetMapping(SETTINGS_ADDRESS)
    @RequiresPrivilege(SmartPrivileges.EREFERRAL_ADMIN)
    public String showSettings(@RequestParam(required = false) String saved,
            @RequestParam(required = false) String requeued, LoggedInInfo user, Locale locale, Model model) {
        if ("1".equals(requeued)) {
            model.addAttribute("ereferralSettingsOutcome", "ereferral.admin.done.requeued");
        } else if ("1".equals(saved)) {
            model.addAttribute("ereferralSettingsOutcome", "ereferral.admin.done.saved");
        }
        return settingsPage(settings.getObject().findSingleton().orElseGet(EReferralConfig::new), user, locale, model);
    }

    @PostMapping("/admin/ereferral/saveSettings")
    @RequiresPrivilege(value = SmartPrivileges.EREFERRAL_ADMIN, level = SecurityInfoManager.WRITE)
    public String saveSettings(@ModelAttribute EReferralSettingsForm form, LoggedInInfo user, Locale locale,
            Model model, HttpServletResponse response) {
        EReferralSettingsValidator.Checked checked =
                validator.getObject().check(form.toSettings(), form.partnerCredential());
        if (!checked.refused().isEmpty()) {
            model.addAttribute("ereferralSettingsErrors", checked.refused());
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return settingsPage(checked.settings(), user, locale, model);
        }
        settingsService.getObject().save(checked.settings(), checked.sealedCredential(), user);
        return "redirect:" + SETTINGS_ADDRESS + "?saved=1";
    }

    @PostMapping("/admin/ereferral/requeueMessage")
    @RequiresPrivilege(value = SmartPrivileges.EREFERRAL_ADMIN, level = SecurityInfoManager.WRITE)
    public String requeueMessage(@RequestParam Long messageLogId, LoggedInInfo user) {
        if (messageLogId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        boolean requeued = deliveries.getObject().requeueDeadLetterMessage(
                messageLogId, user.getLoggedInProviderNo(), UUID.randomUUID().toString());
        return "redirect:" + LocalAddress.of(SETTINGS_ADDRESS).with("requeued", requeued ? "1" : "0");
    }

    private String settingsPage(EReferralConfig shown, LoggedInInfo user, Locale locale, Model model) {
        model.addAttribute("ereferralLocale", locale);
        model.addAttribute("ereferralConfig", shown);
        model.addAttribute("ereferralCredentialStored", credentials.getObject().isStored());
        model.addAttribute("deadLetterMessages", messages.getObject().findDeadLettered(UNDELIVERED_SHOWN));
        model.addAttribute("canWriteSettings",
                rights.hasPrivilege(user, SmartPrivileges.EREFERRAL_ADMIN, SecurityInfoManager.WRITE, null));
        return SETTINGS_PAGE;
    }
}
