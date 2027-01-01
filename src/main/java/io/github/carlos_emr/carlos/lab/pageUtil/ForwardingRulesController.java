/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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

package io.github.carlos_emr.carlos.lab.pageUtil;

import java.util.List;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.lab.service.ForwardingRulesService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The rules by which the incoming reports of a provider are forwarded and filed. Providers change their own in a window
 * of the inbox, an administrator those of anybody in the administration.
 */
@Controller
@RequiresPrivilege(value = "_lab", level = SecurityInfoManager.WRITE)
public class ForwardingRulesController {

    private static final String PAGE = "oscarMDS/ForwardingRules";
    private static final String ADMINISTRATOR_PAGE = "admin/labforwardingrules";

    private final SecurityInfoManager rights;
    private final ForwardingRulesService rules;

    public ForwardingRulesController(SecurityInfoManager rights, ForwardingRulesService rules) {
        this.rights = rights;
        this.rules = rules;
    }

    @GetMapping(path = "/oscarMDS/ForwardingRules", params = "!operation")
    public String show(@RequestParam String providerNo, LoggedInInfo user, Model model) {
        requireRulesOf(providerNo, user);
        model.addAttribute("page", rules.loadAdminPage(providerNo));
        return PAGE;
    }

    @PostMapping("/oscarMDS/ForwardingRulesUpdate")
    public String update(@RequestParam String providerNo,
            @RequestParam(name = "providerNums", required = false) List<String> recipients,
            @RequestParam String status, LoggedInInfo user, Model model) {
        requireRulesOf(providerNo, user);
        rules.update(providerNo, recipients == null ? List.of() : recipients, "F".equals(status));
        model.addAttribute("page", rules.loadAdminPage(providerNo));
        return PAGE;
    }

    @PostMapping("/oscarMDS/ForwardingRulesRemoveProvider")
    public String removeRecipient(@RequestParam String providerNo, @RequestParam("remProviderNum") String recipient,
            LoggedInInfo user, Model model) {
        requireRulesOf(providerNo, user);
        rules.removeRecipient(providerNo, recipient);
        model.addAttribute("page", rules.loadAdminPage(providerNo));
        return PAGE;
    }

    @PostMapping("/oscarMDS/ForwardingRulesClear")
    public String clear(@RequestParam String providerNo, LoggedInInfo user, Model model) {
        requireRulesOf(providerNo, user);
        rules.clear(providerNo);
        model.addAttribute("page", rules.loadAdminPage(providerNo));
        return PAGE;
    }

    @GetMapping("/admin/labForwardingRules")
    public String showForAdministrator(@RequestParam(defaultValue = "0") String providerNo, LoggedInInfo user,
            Model model) {
        requireAdministrator(user);
        model.addAttribute("page", rules.loadAdminPage(providerNo));
        return ADMINISTRATOR_PAGE;
    }

    @PostMapping("/admin/ForwardingRulesUpdate")
    public String updateForAdministrator(@RequestParam String providerNo,
            @RequestParam(name = "providerNums", required = false) List<String> recipients,
            @RequestParam String status, LoggedInInfo user, Model model) {
        update(providerNo, recipients, status, user, model);
        return ADMINISTRATOR_PAGE;
    }

    @PostMapping("/admin/ForwardingRulesRemoveProvider")
    public String removeRecipientForAdministrator(@RequestParam String providerNo,
            @RequestParam("remProviderNum") String recipient, LoggedInInfo user, Model model) {
        removeRecipient(providerNo, recipient, user, model);
        return ADMINISTRATOR_PAGE;
    }

    @PostMapping("/admin/ForwardingRulesClear")
    public String clearForAdministrator(@RequestParam String providerNo, LoggedInInfo user, Model model) {
        clear(providerNo, user, model);
        return ADMINISTRATOR_PAGE;
    }

    private void requireRulesOf(String providerNo, LoggedInInfo user) {
        if (!providerNo.equals(user.getLoggedInProviderNo())) {
            requireAdministrator(user);
        }
    }

    private void requireAdministrator(LoggedInInfo user) {
        if (!rights.hasPrivilege(user, "_admin", SecurityInfoManager.WRITE, null)
                && !rights.hasPrivilege(user, "_admin.misc", SecurityInfoManager.WRITE, null)) {
            throw new SecurityException("missing required sec object (_admin or _admin.misc)");
        }
    }
}
