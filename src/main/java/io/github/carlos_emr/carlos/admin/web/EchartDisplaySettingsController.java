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

import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.chartspace.ChartSpaceLayoutService;
import io.github.carlos_emr.carlos.chartspace.ChartSpacePreset;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences.ECHART_PREFERENCE_KEYS;
import io.github.carlos_emr.carlos.encounter.display.EchartCalculator;
import io.github.carlos_emr.carlos.encounter.display.EchartCalculatorResolver;
import io.github.carlos_emr.carlos.encounter.display.EchartClinicSettingsPersister;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * What the chart shows in the whole clinic: the Ocean toolbar, the ChartSpace layout of providers who have not chosen
 * one, and the calculators in its menu.
 *
 * <p>The right is {@code _admin} alone. No role comes with {@code _admin.encounter}, which the menu names as well.</p>
 *
 * @since 2026-09-18
 */
@Controller
public class EchartDisplaySettingsController {

    private final SystemPreferencesDao preferences;
    private final ChartSpaceLayoutService layouts;
    private final EchartCalculatorResolver calculators;
    private final EchartClinicSettingsPersister persister;

    public EchartDisplaySettingsController(SystemPreferencesDao preferences, ChartSpaceLayoutService layouts,
            EchartCalculatorResolver calculators, EchartClinicSettingsPersister persister) {
        this.preferences = preferences;
        this.layouts = layouts;
        this.calculators = calculators;
        this.persister = persister;
    }

    @GetMapping(value = "/admin/EchartDisplaySettings", params = "!dboperation")
    @RequiresPrivilege("_admin")
    public String show(Model model) {
        SystemPreferences ocean = preferences.findPreferenceByName(ECHART_PREFERENCE_KEYS.echart_show_ocean);
        ChartSpaceLayoutService.ClinicDefault layout = layouts.clinicDefault();
        model.addAttribute("displayOcean", ocean == null || ocean.getValueAsBoolean());
        model.addAttribute("layouts", ChartSpacePreset.values());
        model.addAttribute("defaultLayout", layout.preset());
        model.addAttribute("storedLayoutUnknown", layout.storedInvalid());
        model.addAttribute("calculators", calculators.availability());
        return "admin/echartDisplaySettings";
    }

    @PostMapping("/admin/EchartDisplaySettingsSave")
    @RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
    public String save(@RequestParam(name = "echart_show_ocean", required = false) boolean displayOcean,
            @RequestParam("chartspace_default_layout") String layout,
            @RequestParam(name = "calculator", required = false) List<EchartCalculator> offeredCalculators,
            LoggedInInfo user, Model model) {
        Optional<ChartSpacePreset> defaultLayout = ChartSpacePreset.fromId(layout);
        if (defaultLayout.isPresent()) {
            persister.save(displayOcean, defaultLayout.get(),
                    offeredCalculators == null ? List.of() : offeredCalculators, user.getLoggedInProviderNo());
            model.addAttribute("saved", true);
        } else {
            model.addAttribute("chosenLayoutUnknown", true);
        }
        return show(model);
    }
}
