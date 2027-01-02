/**
 * Copyright (c) 2014-2015. KAI Innovations Inc. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.integration.mcedt.mailbox;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.integration.mcedt.DelegateFactory;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The password with which CARLOS signs in to MCEDT. The page changes it here, not at the Ministry.
 *
 * @since 2026-12-29
 */
@Controller
@RequiresPrivilege("_admin.billing")
public class PasswordController {

    private final McedtPasswordService passwords;
    private final DelegateFactory delegateFactory;

    /**
     * Creates the controller with the password service and MCEDT delegate factory.
     *
     * @param passwords McedtPasswordService service storing the encrypted MCEDT password
     * @param delegateFactory DelegateFactory factory whose cached delegates are refreshed on change
     */
    public PasswordController(McedtPasswordService passwords, DelegateFactory delegateFactory) {
        this.passwords = passwords;
        this.delegateFactory = delegateFactory;
    }

    @GetMapping(value = "/mcedt/kaichpass", params = "!method")
    public String show(Model model) {
        return render(model, false);
    }

    @PostMapping("/mcedt/kaichpassChangePassword")
    @RequiresPrivilege(value = "_admin.billing", level = SecurityInfoManager.WRITE)
    public String change(@RequestParam(required = false) String password,
            @RequestParam(required = false) String conPassword, Model model, PageMessages messages) {
        boolean changed = false;
        if (StringUtils.isBlank(password)) {
            messages.addErrorText(messages.text("admin.securityrecord.formPassword") + " "
                    + messages.text("admin.securityrecord.msgIsRequired"));
        } else if (!password.equals(conPassword)) {
            messages.addError("provider.providerchangepassword.errorConfirmPasswordMismatch");
        } else {
            passwords.replace(password);
            delegateFactory.refreshDelegates();
            changed = true;
        }
        return render(model, changed);
    }

    private static String render(Model model, boolean passwordChanged) {
        model.addAttribute("page",
                new PasswordViewModel(CarlosProperties.getInstance().getProperty("mcedt.service.user"), passwordChanged));
        return "mcedt/mailbox/changepass";
    }
}
