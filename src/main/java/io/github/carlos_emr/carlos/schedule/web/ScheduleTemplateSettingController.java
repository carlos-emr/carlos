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
package io.github.carlos_emr.carlos.schedule.web;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * First page of the schedule setting, where a provider is chosen.
 *
 * @since 2026-04-05
 */
@Controller
public class ScheduleTemplateSettingController {

    private final ScheduleTemplateSettingViewModelAssembler assembler;

    /**
     * Creates the controller with its view model assembler.
     *
     * @param assembler ScheduleTemplateSettingViewModelAssembler page model builder
     */
    public ScheduleTemplateSettingController(ScheduleTemplateSettingViewModelAssembler assembler) {
        this.assembler = assembler;
    }

    /**
     * Renders the Schedule Setting entry page.
     *
     * @param user  LoggedInInfo current user
     * @param model Model view model container
     * @return String logical view name
     */
    @GetMapping("/schedule/TemplateSetting")
    @RequiresPrivilege("_admin.schedule")
    public String show(LoggedInInfo user, Model model) {
        model.addAttribute("page", assembler.assemble(user));
        return "schedule/scheduletemplatesetting";
    }
}
