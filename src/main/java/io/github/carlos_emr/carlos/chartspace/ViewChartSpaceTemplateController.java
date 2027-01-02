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
package io.github.carlos_emr.carlos.chartspace;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;

/**
 * The ChartSpace template editor ({@code encounter/chartspace/template}, #4349): the
 * ChartSpace page drawn for a made-up patient ({@link ChartSpaceSamplePatient}), where a provider
 * edits their layout without opening anyone's health record.
 *
 * <p>It needs {@code _pref w}, the right to edit one's own layout. The page reads no patient: it takes no
 * patient id, and its boxes are filled in the browser with invented rows
 * ({@code chartspace-samples.js}). Its layout is the provider's own, which the layout endpoint saves
 * with its own checks.</p>
 *
 * <p>Parameters: {@code sample} is {@code none}, {@code some} (the default) or {@code lots};
 * {@code from} is {@code preferences} (the default) or {@code echart}, where the editor was opened
 * from.</p>
 *
 * @since 2026-12-09
 */
@Controller
public class ViewChartSpaceTemplateController {

    /** Where the editor was opened from. */
    static final String FROM_PREFERENCES = "preferences";
    static final String FROM_ECHART = "echart";

    private final ChartSpaceLayoutService layoutService;
    private final ChartSpaceViewModelAssembler pages;

    public ViewChartSpaceTemplateController(ChartSpaceLayoutService layoutService,
            ChartSpaceViewModelAssembler pages) {
        this.layoutService = layoutService;
        this.pages = pages;
    }

    @GetMapping("/encounter/chartspace/template")
    @RequiresPrivilege(value = "_pref", level = SecurityInfoManager.WRITE)
    public String show(@RequestParam(required = false) String sample,
            @RequestParam(required = false) String from, LoggedInInfo user, HttpServletRequest request, Model model)
            throws IOException {
        ChartSpaceSamplePatient.Sample patient = sample == null ? ChartSpaceSamplePatient.Sample.SOME
                : ChartSpaceSamplePatient.Sample.fromId(sample).orElseThrow(ViewChartSpaceTemplateController::unknown);
        String origin = from == null ? FROM_PREFERENCES : from;
        if (!FROM_PREFERENCES.equals(origin) && !FROM_ECHART.equals(origin)) {
            throw unknown();
        }
        model.addAttribute(ChartSpaceViewModel.ATTRIBUTE, pages.template(request, user,
                layoutService.resolve(user.getLoggedInProviderNo()), patient, origin));
        return "chartspace/chartSpace";
    }

    private static ResponseStatusException unknown() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST);
    }
}
