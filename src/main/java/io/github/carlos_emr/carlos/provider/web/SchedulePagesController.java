/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.provider.web;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The parts of the legacy schedule that have an address of their own: its sheets, its menu, its script, the search for a
 * provider and the numbers on its tabs. {@link ProviderScheduleController} has the address that links and bookmarks name.
 *
 * @since 2026-12-31
 */
@Controller
@RequiresPrivilege("_appointment")
public class SchedulePagesController {

    /**
     * The right that each tab needs, which is the one that its entry in the menu needs (issue #2689). The last one is the
     * scratch pad: its window has no right of its own.
     */
    static final Map<String, String> RIGHTS_OF_TABS = Map.of(
            "oscar_new_lab", "_appointment.doctorLink",
            "oscar_new_tickler", "_tickler",
            "oscar_new_msg", "_msg",
            "oscar_aged_consults", "_con",
            "oscar_scratch", "_appointment");

    private final SecurityInfoManager rights;
    private final TabAlertsRefreshViewModelAssembler tabAlerts;

    public SchedulePagesController(SecurityInfoManager rights, TabAlertsRefreshViewModelAssembler tabAlerts) {
        this.rights = rights;
        this.tabAlerts = tabAlerts;
    }

    @GetMapping("/provider/ViewAppointmentAdminDay")
    public String showDay() {
        return "provider/appointmentprovideradminday";
    }

    @GetMapping("/provider/ViewAppointmentAdminMonth")
    public String showMonth() {
        return "provider/appointmentprovideradminmonth";
    }

    /** The page of an ER clerk, who does not see the schedule. */
    @GetMapping("/provider/ViewErClerk")
    public String showErClerk() {
        return "provider/er_clerk";
    }

    @GetMapping("/provider/ViewMainMenu")
    public String showMenu() {
        return "provider/mainMenu";
    }

    /** The schedule opens the search with the name in the address, and its form posts it. */
    @GetOrPostMapping("/provider/ViewReceptionistFindProvider")
    public String findProvider() {
        return "provider/receptionistfindprovider";
    }

    @GetMapping("/provider/ViewSchedulePageJs")
    public String showScript() {
        return "provider/schedulePage.js";
    }

    /** The number of new items on one tab. The schedule asks for it again and again. */
    @GetMapping("/provider/ViewTabAlertsRefresh")
    public String countNewItems(@RequestParam("id") String tab, LoggedInInfo user, Model model) {
        String right = RIGHTS_OF_TABS.get(tab);
        if (right == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        if (!rights.hasPrivilege(user, right, SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (" + right + ")");
        }
        model.addAttribute("page", tabAlerts.assemble(tab, user));
        return "provider/tabAlertsRefresh";
    }
}
