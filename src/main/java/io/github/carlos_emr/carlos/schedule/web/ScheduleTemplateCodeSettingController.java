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

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateCodeDao;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplateCode;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.schedule.service.ScheduleTemplateCodeService;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.io.IOException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The letters that stand for a kind of appointment in the day templates.
 *
 * @since 2026-04-05
 */
@Controller
@RequiresPrivilege(value = "_admin.schedule", level = SecurityInfoManager.WRITE)
public class ScheduleTemplateCodeSettingController {

    private final ScheduleTemplateCodeDao codes;
    private final ScheduleTemplateCodeService changes;

    public ScheduleTemplateCodeSettingController(ScheduleTemplateCodeDao codes, ScheduleTemplateCodeService changes) {
        this.codes = codes;
        this.changes = changes;
    }

    @GetMapping(value = "/schedule/TemplateCodeSetting", params = "!dboperation")
    public String show(Model model) {
        return page(null, model);
    }

    /** Shows the chosen code in the form. */
    @GetOrPostMapping("/schedule/TemplateCodeSettingEdit")
    public String edit(@RequestParam(name = "code", required = false) String code, Model model) {
        return page(isLetter(code) ? codes.findByCode(code) : null, model);
    }

    /** Changes the code with this letter, or adds it. */
    @PostMapping("/schedule/TemplateCodeSettingSave")
    public String save(@Valid @ModelAttribute ScheduleTemplateCodeForm form, BindingResult problems,
                       PageMessages messages, HttpServletResponse response, Model model) {
        if (problems.hasErrors()) {
            // Preserve the page, hints, and validation order instead of sending a bare 400 error.
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            messages.addErrors(problems);
            if (!problems.hasFieldErrors("code") && !problems.hasFieldErrors("bookinglimit")
                    && problems.hasFieldErrors("color")) {
                model.addAttribute("colourRefused", true);
            }
            model.addAttribute("scheduleTemplateCodeForm", form);
            model.addAttribute("saveRefused", true);
            return page(null, model);
        }
        changes.save(form.code().charAt(0), form, ScheduleTemplateCodeColour.normalizedColour(form.color()));
        return page(null, model);
    }

    @PostMapping("/schedule/TemplateCodeSettingDelete")
    public String delete(@RequestParam(name = "code", required = false) String code, HttpServletResponse response,
                         Model model) throws IOException {
        if (!isLetter(code)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        changes.delete(code.charAt(0));
        return page(null, model);
    }

    private static boolean isLetter(String code) {
        return code != null && code.length() == 1 && !Character.isISOControl(code.charAt(0));
    }

    /** @param opened the code whose values the form shows; null for the empty form */
    private String page(ScheduleTemplateCode opened, Model model) {
        model.addAttribute("codes", codes.findAll().stream().sorted(ScheduleTemplateCode.CodeComparator).toList());
        model.addAttribute("opened", opened);
        if (opened != null && ScheduleTemplateCodeColour.validColour(opened.getColor())) {
            model.addAttribute("colour", ScheduleTemplateCodeColour.normalizedColour(opened.getColor()));
        }
        return "schedule/scheduletemplatecodesetting";
    }
}
