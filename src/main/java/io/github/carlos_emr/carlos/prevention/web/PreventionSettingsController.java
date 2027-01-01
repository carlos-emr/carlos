/*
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
package io.github.carlos_emr.carlos.prevention.web;

import java.io.IOException;
import java.util.List;
import java.util.Locale;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.PreventionManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/**
 * Two settings of the clinic: which preventions put a stop sign on the appointment screen, and which types of prevention
 * the pages offer.
 */
@Controller
public class PreventionSettingsController {

    /** The values of the switch, which are stored as they are. */
    private static final String ALL_OFF = "master";
    private static final String NONE_OFF = "false";

    private final PreventionManager preventions;
    private final PreventionManagerViewModelAssembler notificationsAssembler;
    private final PreventionListManagerViewModelAssembler listAssembler;

    /**
     * Creates the controller with its manager and view-model assemblers.
     *
     * @param preventions            PreventionManager clinic prevention settings manager
     * @param notificationsAssembler PreventionManagerViewModelAssembler builder for the notification settings page
     * @param listAssembler          PreventionListManagerViewModelAssembler builder for the prevention list manager page
     */
    public PreventionSettingsController(PreventionManager preventions,
            PreventionManagerViewModelAssembler notificationsAssembler,
            PreventionListManagerViewModelAssembler listAssembler) {
        this.preventions = preventions;
        this.notificationsAssembler = notificationsAssembler;
        this.listAssembler = listAssembler;
    }

    @GetMapping(value = "/prevention/ViewPreventionManager", params = "!formAction")
    @RequiresPrivilege(value = "_prevention", level = SecurityInfoManager.WRITE)
    public String showNotifications(Model model) {
        model.addAttribute("page", notificationsAssembler.assemble());
        return "prevention/PreventionManager";
    }

    /** Turns all notifications on or off. */
    @PostMapping("/prevention/SavePreventionNotificationSwitch")
    @RequiresPrivilege(value = "_prevention", level = SecurityInfoManager.WRITE)
    public String saveNotificationSwitch(@RequestParam("master_radio") String master, @RequestParam String revision,
            HttpServletResponse response) throws IOException {
        if (!ALL_OFF.equals(master) && !NONE_OFF.equals(master)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        return store(List.of(master), revision, response);
    }

    /** Stores the preventions without a notification. The page sends an answer for each configured prevention. */
    @PostMapping("/prevention/SavePreventionNotificationSelection")
    @RequiresPrivilege(value = "_prevention", level = SecurityInfoManager.WRITE)
    public String saveNotificationSelection(@RequestParam String revision, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        List<PreventionNotificationAnswer> answers = PreventionNotificationAnswer.read(request,
                preventions.getPreventionTypeDescList());
        if (!answers.stream().allMatch(PreventionNotificationAnswer::isValid)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        List<String> disabled = answers.stream().filter(answer -> !answer.notifies())
                .map(PreventionNotificationAnswer::prevention).toList();
        return store(disabled.isEmpty() ? List.of(NONE_OFF) : disabled, revision, response);
    }

    private String store(List<String> disabled, String revision, HttpServletResponse response) throws IOException {
        if (!preventions.updateDisabledPreventions(disabled, revision)) {
            response.sendError(HttpServletResponse.SC_CONFLICT, "The settings have changed. Reload the form before saving.");
            return null;
        }
        return "redirect:/prevention/ViewPreventionManager";
    }

    @GetMapping(value = "/prevention/ViewPreventionListManager", params = "!formAction")
    @RequiresPrivilege(value = "_prevention", level = SecurityInfoManager.WRITE)
    public String showList(Locale locale, Model model) {
        model.addAttribute("page", listAssembler.assemble(locale));
        return "prevention/PreventionListManager";
    }

    /** @param hidden the names of the types that the pages do not offer, separated by commas; empty if they offer all */
    @PostMapping("/prevention/SavePreventionList")
    @RequiresPrivilege(value = "_prevention", level = SecurityInfoManager.WRITE)
    public String saveList(@RequestParam("prevention-bin") String hidden) {
        preventions.addCustomPreventionItems(hidden);
        return "redirect:/prevention/ViewPreventionListManager";
    }
}
