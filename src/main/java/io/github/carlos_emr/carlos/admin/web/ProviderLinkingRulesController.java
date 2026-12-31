/*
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

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.lab.service.ProviderLinkingRulesService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Administration &gt; Labs/Inbox &gt; Provider Linking Rules: the switch that sends results to the most responsible provider
 * of a patient as well.
 *
 * <p>The switch decides who gets laboratory and hospital reports in the whole clinic. Whoever may read the administration sees
 * it, and only {@code _admin} write turns it. The service checks that again and records each change.
 *
 * @since 2026-09-26
 */
@Controller
public class ProviderLinkingRulesController {

    private final SecurityInfoManager rights;
    private final ProviderLinkingRulesService rules;

    public ProviderLinkingRulesController(SecurityInfoManager rights, ProviderLinkingRulesService rules) {
        this.rights = rights;
        this.rules = rules;
    }

    @GetMapping("/admin/providerLinkingRules")
    @RequiresPrivilege("_admin")
    public String show(@RequestParam(required = false) String saved, LoggedInInfo user, Model model) {
        model.addAttribute("page", new ProviderLinkingRulesViewModel(rules.isEnabled(),
                rights.hasPrivilege(user, "_admin", SecurityInfoManager.WRITE, null), "true".equals(saved)));
        return "admin/providerLinkingRules";
    }

    /** @param enabled {@code true} when the box is ticked; a browser sends nothing for an empty one, and that turns it off */
    @PostMapping("/admin/saveProviderLinkingRules")
    @RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
    public String save(@RequestParam(required = false) String enabled, LoggedInInfo user) {
        rules.setEnabled(user, "true".equals(enabled));
        return "redirect:/admin/providerLinkingRules?saved=true";
    }
}
