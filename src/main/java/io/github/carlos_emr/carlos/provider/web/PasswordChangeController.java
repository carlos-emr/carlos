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
package io.github.carlos_emr.carlos.provider.web;

import java.util.Locale;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.login.LoginMessages;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.security.SelfServiceCredentialService;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PasswordPolicy;

/**
 * A provider changes the password and the PIN of the own login.
 *
 * @since 2026-12-29
 */
@Controller
public class PasswordChangeController {

    private static final Logger logger = MiscUtils.getLogger();
    private static final String CREDENTIALS_UNCHANGED_MESSAGE =
            "Credentials unchanged. Check the current values, confirmation and password policy. "
                    + "After repeated failed checks, wait five minutes before trying again.";

    private final ProviderChangePasswordViewModelAssembler assembler;
    private final SelfServiceCredentialService credentials;

    /**
     * Creates the controller.
     *
     * @param assembler   ProviderChangePasswordViewModelAssembler preparing the change-password form
     * @param credentials SelfServiceCredentialService validating and storing credential updates
     */
    public PasswordChangeController(
            ProviderChangePasswordViewModelAssembler assembler,
            SelfServiceCredentialService credentials) {
        this.assembler = assembler;
        this.credentials = credentials;
    }

    /** The form shows the parameter {@code errormsg}, with which {@link #update} says why it refused a change. */
    @GetMapping("/provider/ViewProviderChangePassword")
    @RequiresPrivilege("_appointment")
    public String show(
            @RequestParam(name = "errormsg", required = false) String errorMessage,
            LoggedInInfo user,
            Locale locale,
            Model model) {
        model.addAttribute("page", assembler.assemble(user, errorMessage, locale));
        return "provider/providerchangepassword";
    }

    /**
     * Validates and stores the new password and/or PIN. If either breaks the rules of the clinic or fails
     * credential verification, neither is stored and the user returns to the form.
     */
    @PostMapping("/provider/ViewProviderUpdatePassword")
    @RequiresPrivilege(value = "_appointment", level = SecurityInfoManager.WRITE)
    public String update(@RequestParam(name = "mypassword", required = false) String newPassword,
                         @RequestParam(name = "newpin", required = false) String newPin, LoggedInInfo user,
                         HttpServletRequest request) {
        PasswordPolicy.Validation broken = brokenRule(newPassword, newPin);
        if (broken != null) {
            // The symbolic reason only: never the password, its length or the groups of characters in it.
            logger.info("Refused a provider password or PIN change that breaks the configured policy: provider={}, reason={}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    LogSafe.sanitize(user.getLoggedInProviderNo()), LogSafe.sanitize(broken.auditReason()));
            String message = broken.message(key -> LoginMessages.message(request, key));
            return "redirect:" + LocalAddress.of("/provider/ViewProviderChangePassword").with("errormsg", message);
        }
        if (!credentials.change(user, request)) {
            return "redirect:" + LocalAddress.of("/provider/ViewProviderChangePassword")
                    .with("errormsg", CREDENTIALS_UNCHANGED_MESSAGE);
        }
        LogAction.addLog(user.getLoggedInProviderNo(), LogConst.UPDATE, "Password/PIN update.", "", request.getRemoteAddr());
        return "provider/providerupdatepassword";
    }

    /** The first rule that the password or the PIN breaks; {@code null} if none. An empty field is not to be changed. */
    private static PasswordPolicy.Validation brokenRule(String newPassword, String newPin) {
        CarlosProperties properties = CarlosProperties.getInstance();
        if (StringUtils.isNotEmpty(newPassword)) {
            PasswordPolicy.Validation password = PasswordPolicy.validate(newPassword, properties);
            if (!password.isValid()) {
                return password;
            }
        }
        if (StringUtils.isNotEmpty(newPin)) {
            PasswordPolicy.Validation pin = PasswordPolicy.validatePinLength(newPin, properties);
            if (!pin.isValid()) {
                return pin;
            }
        }
        return null;
    }

    /** How an administrator renews an account that is about to expire. */
    @GetMapping("/provider/ViewChangePassword")
    @RequiresPrivilege("_appointment")
    public String showRenewalSteps() {
        return "provider/changePassword";
    }
}
