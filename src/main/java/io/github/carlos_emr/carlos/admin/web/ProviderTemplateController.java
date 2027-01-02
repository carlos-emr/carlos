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
package io.github.carlos_emr.carlos.admin.web;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.admin.service.EncounterTemplateService;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.EncounterTemplateDao;
import io.github.carlos_emr.carlos.commn.model.EncounterTemplate;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * The page on which the text templates for chart notes are written.
 *
 * @since 2026-04-05
 */
@Controller
@RequiresPrivilege(value = "_newCasemgmt.templates", level = SecurityInfoManager.WRITE)
public class ProviderTemplateController {

    private static final String PAGE = "admin/providertemplate";
    private static final String RESULT = "result";

    private final EncounterTemplateDao templates;
    private final EncounterTemplateService changes;

    public ProviderTemplateController(EncounterTemplateDao templates, EncounterTemplateService changes) {
        this.templates = templates;
        this.changes = changes;
    }

    @GetMapping(value = "/admin/ProviderTemplate", params = "!dboperation")
    public String show(Model model) {
        model.addAttribute("allTemplates", templates.findAll());
        return PAGE;
    }

    /** @param name the template to open; the list is empty and sends none while there are no templates */
    @GetOrPostMapping("/admin/ProviderTemplateEdit")
    public String edit(@RequestParam(name = "name", required = false) String name, Model model) {
        if (name != null) {
            model.addAttribute("editTemplate", templates.find(name));
        }
        return show(model);
    }

    /** Stores a new template or gives the one of this name the text. What is not stored stays in the form. */
    @PostMapping("/admin/ProviderTemplateSave")
    public String save(@RequestParam(name = "name", defaultValue = "") String name,
            @RequestParam(name = "value", required = false) String text, LoggedInInfo user, HttpServletRequest request,
            Model model) {
        if (name.isBlank()) {
            return showAgain("admin.providertemplate.msgNameRequired", name, text, model);
        }
        try {
            changes.save(name, text, user.getLoggedInProviderNo());
        } catch (RuntimeException failure) {
            MiscUtils.getLogger().error("Could not save an encounter template: {}", LogSafe.exceptionTrace(failure));
            return showAgain("admin.providertemplate.msgSaveFailed", name, text, model);
        }
        audit(LogConst.UPDATE, name, user, request);
        model.addAttribute(RESULT, "admin.providertemplate.msgSaved");
        return show(model);
    }

    @PostMapping("/admin/ProviderTemplateDelete")
    public String delete(@RequestParam(name = "name", defaultValue = "") String name,
            @RequestParam(name = "value", required = false) String text, LoggedInInfo user, HttpServletRequest request,
            Model model) {
        if (name.isBlank()) {
            return showAgain("admin.providertemplate.msgNameRequired", name, text, model);
        }
        boolean deleted;
        try {
            deleted = changes.delete(name);
        } catch (RuntimeException failure) {
            MiscUtils.getLogger().error("Could not delete an encounter template: {}", LogSafe.exceptionTrace(failure));
            return showAgain("admin.providertemplate.msgDeleteFailed", name, text, model);
        }
        if (deleted) {
            audit(LogConst.DELETE, name, user, request);
        }
        model.addAttribute(RESULT, deleted ? "admin.providertemplate.msgDeleted" : "admin.providertemplate.msgNotFound");
        return show(model);
    }

    /** Shows the page with the reason and with what the user typed. */
    private String showAgain(String reason, String name, String text, Model model) {
        EncounterTemplate typed = new EncounterTemplate();
        typed.setEncounterTemplateName(name);
        typed.setEncounterTemplateValue(text);
        model.addAttribute("editTemplate", typed);
        model.addAttribute(RESULT, reason);
        return show(model);
    }

    private static void audit(String action, String name, LoggedInInfo user, HttpServletRequest request) {
        LogAction.addLog(user.getLoggedInProviderNo(), action, "encounterTemplate", name, request.getRemoteAddr());
    }
}
