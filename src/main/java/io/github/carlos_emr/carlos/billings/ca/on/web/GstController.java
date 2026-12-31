/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.math.BigDecimal;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.GstReportViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.GstControlViewModel;
import io.github.carlos_emr.carlos.billings.ca.service.GstSettingsService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The goods and services tax on private bills: its rate, and the report of what was charged.
 *
 * @since 2026-12-29
 */
@Controller
@RequiresPrivilege(value = "_admin.billing", level = SecurityInfoManager.WRITE)
public class GstController {

    private final GstReportViewModelAssembler report;
    private final GstSettingsService settings;

    public GstController(GstReportViewModelAssembler report, GstSettingsService settings) {
        this.report = report;
        this.settings = settings;
    }

    @GetMapping("/admin/GstReport")
    public String showReport(HttpServletRequest request, LoggedInInfo user, Model model) {
        model.addAttribute("gstReportModel", report.assemble(request, user));
        return "admin/gstreport";
    }

    @GetMapping("/admin/GstControl")
    public String showRate(Model model) {
        return ratePage(model);
    }

    @PostMapping("/admin/GstControl")
    public String changeRate(@Valid @ModelAttribute GstRateForm form, BindingResult problems, PageMessages messages,
                             Model model) {
        if (problems.hasErrors()) {
            messages.addErrors(problems);
        } else {
            settings.setCurrentPercent(new BigDecimal(form.gstPercent()));
        }
        return ratePage(model);
    }

    /** Always shows the rate that is stored, also after one that was refused. */
    private String ratePage(Model model) {
        BigDecimal percent = settings.getCurrentPercent();
        model.addAttribute("gstControlModel", new GstControlViewModel(percent == null ? "" : percent.toPlainString()));
        return "admin/gstControl";
    }
}
