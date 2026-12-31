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

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.login.LoginMessages;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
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

    /** The form shows the parameter {@code errormsg}, with which {@link #update} says why it refused a change. */
    @GetMapping("/provider/ViewProviderChangePassword")
    @RequiresPrivilege("_appointment")
    public String show() {
        return "provider/providerchangepassword";
    }

    /**
     * The page stores the new password and the new PIN. If one of them breaks the rules of the clinic, the page does not
     * run and neither is stored: what the form checks in the browser is only a help for the user.
     */
    @PostMapping("/provider/ViewProviderUpdatePassword")
    @RequiresPrivilege(value = "_appointment", level = SecurityInfoManager.WRITE)
    public String update(@RequestParam(name = "mypassword", required = false) String newPassword,
                         @RequestParam(name = "newpin", required = false) String newPin, LoggedInInfo user,
                         HttpServletRequest request) {
        PasswordPolicy.Validation broken = brokenRule(newPassword, newPin);
        if (broken == null) {
            return "provider/providerupdatepassword";
        }
        // The symbolic reason only: never the password, its length or the groups of characters in it.
        logger.info("Refused a provider password or PIN change that breaks the configured policy: provider={}, reason={}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                LogSafe.sanitize(user.getLoggedInProviderNo()), LogSafe.sanitize(broken.auditReason()));
        String message = broken.message(key -> LoginMessages.message(request, key));
        return "redirect:" + LocalAddress.of("/provider/ViewProviderChangePassword").with("errormsg", message);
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
