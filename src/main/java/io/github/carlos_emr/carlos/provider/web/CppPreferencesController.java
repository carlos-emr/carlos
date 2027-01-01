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
package io.github.carlos_emr.carlos.provider.web;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.provider.service.ProviderSettingsPersister;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;

/**
 * What a provider sees in the summary of the chart (cumulative patient profile): which parts, where they stand, and
 * which dates and details they show.
 */
@Controller
@RequiresPrivilege(value = "_pref", level = SecurityInfoManager.WRITE)
public class CppPreferencesController {

    private final UserPropertyDAO properties;
    private final ProviderSettingsPersister settings;

    public CppPreferencesController(UserPropertyDAO properties, ProviderSettingsPersister settings) {
        this.properties = properties;
        this.settings = settings;
    }

    @GetMapping(value = "/provider/CppPreferences", params = "!method")
    public String show(LoggedInInfo user, Model model) {
        CppPreferencesUIBean preferences = new CppPreferencesUIBean(user.getLoggedInProviderNo(), properties);
        preferences.loadValues();
        model.addAttribute("page", CppPreferencesViewModel.from(preferences));
        return "provider/cpp_preferences";
    }

    /** The fields of the form have the names under which the preferences are stored: {@code cpp.social_hx.position}. */
    @PostMapping("/provider/CppPreferencesSave")
    public String save(HttpServletRequest request, LoggedInInfo user) {
        CppPreferencesUIBean preferences = new CppPreferencesUIBean(user.getLoggedInProviderNo(), properties);
        preferences.deserializeParams(request.getParameterMap());
        Map<String, String> chosen = preferences.serialize();
        chosen.replaceAll((_, value) -> Objects.requireNonNullElse(value, ""));
        settings.save(user.getLoggedInProviderNo(), chosen);
        LogAction.addLogSynchronous(user, "SAVE_CUSTOM_CPP", "", null, null, preferences.toString());
        return "encounter/close";
    }
}
