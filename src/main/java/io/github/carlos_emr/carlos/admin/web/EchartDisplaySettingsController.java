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
import jakarta.servlet.http.HttpServletResponse;
import java.util.Optional;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.chartspace.ChartSpaceLayoutService;
import io.github.carlos_emr.carlos.chartspace.ChartSpacePreset;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.encounter.display.EchartCalculator;
import io.github.carlos_emr.carlos.encounter.display.EchartCalculatorResolver;
import io.github.carlos_emr.carlos.encounter.display.EchartClinicSettingsPersister;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Security gate and save of the eChart Display Settings admin page.
 *
 * <p>Requires {@code _admin} read privilege before forwarding to the JSP, matching
 * {@link BillingSettingsController}. The finer-grained {@code _admin.encounter} object
 * referenced by the eChart nav section in {@code leftNav.jspf} has no grants in seed
 * security data (it gates nav visibility only, in an OR list with {@code _admin}), so
 * gating this action on it would lock out every role, admins included.
 * POST requires write access before changing the preferences.</p>
 *
 * <p>The page holds the clinic's Ocean switch and ChartSpace default layout
 * (#4349, the layout of providers who have not chosen their own in Preferences &gt; eChart). The
 * submitted layout is checked against {@link ChartSpacePreset} before anything is written; an
 * unknown one saves nothing, Ocean included, and is never echoed back. Both are then saved in one
 * transaction ({@link EchartClinicSettingsPersister}).</p>
 *
 * <p>The page also carries the clinic-wide on/off switch for each {@link EchartCalculator} in the
 * chart's Calculators menu. A save stores a value for every calculator (ticked ones {@code true},
 * the rest {@code false}) in one transaction, so the stored state always matches what the
 * administrator saw. A save from a form that showed no switches leaves them as stored, and a save
 * refused for an unknown layout stores none.</p>
 *
 * @since 2026-09-18
 */
@PageController
public class EchartDisplaySettingsController extends PageSupport {

    /** Form field carrying the {@link EchartCalculator} name of each ticked calculator box. */
    static final String CALCULATOR_PARAMETER = "calculator";

    /**
     * Hidden field on every form that shows the calculator switches. An unticked box posts nothing,
     * so without it a form that never showed the switches would read as "every calculator off".
     */
    static final String CALCULATOR_SWITCHES_PARAMETER = "calculatorSwitches";

    /** The form field of the ChartSpace default layout. */
    static final String LAYOUT_FIELD = SystemPreferences.CHARTSPACE_PREFERENCE_KEYS.chartspace_default_layout.name();

    private final transient SecurityInfoManager securityInfoManager;
    private final transient SystemPreferencesDao systemPreferencesDao;
    private final transient ChartSpaceLayoutService layoutService;
    private final transient EchartClinicSettingsPersister persister;

    /** Struts object-factory constructor. */
    public EchartDisplaySettingsController() {
        this(SpringUtils.getBean(SecurityInfoManager.class), SpringUtils.getBean(SystemPreferencesDao.class),
                SpringUtils.getBean(ChartSpaceLayoutService.class), SpringUtils.getBean(EchartClinicSettingsPersister.class));
    }

    EchartDisplaySettingsController(SecurityInfoManager securityInfoManager, SystemPreferencesDao systemPreferencesDao,
                                 ChartSpaceLayoutService layoutService, EchartClinicSettingsPersister persister) {
        this.securityInfoManager = securityInfoManager;
        this.systemPreferencesDao = systemPreferencesDao;
        this.layoutService = layoutService;
        this.persister = persister;
    }

    @RequestMapping(path = "/admin/EchartDisplaySettings", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/admin/echartDisplaySettings.jsp")
    public String execute() {
        HttpServletRequest request = CurrentRequest.getRequest();
        String method = request.getMethod();
        boolean saveIntent = "Save".equals(request.getParameter("dboperation"));
        if ((!"GET".equals(method) && !"HEAD".equals(method) && !"POST".equals(method))
                || (saveIntent && !"POST".equals(method))) {
            CurrentRequest.getResponse().setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            CurrentRequest.getResponse().setHeader("Allow", saveIntent ? "POST" : "GET, HEAD, POST");
            return NONE;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String requiredPrivilege = "POST".equals(request.getMethod()) ? "w" : "r";
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", requiredPrivilege, null)) {
            throw new SecurityException("missing required sec object (_admin)");
        }
        var key = SystemPreferences.ECHART_PREFERENCE_KEYS.echart_show_ocean;
        boolean saveRequested = "POST".equals(method) && saveIntent;
        boolean saved = false;
        boolean layoutInvalid = false;
        boolean submittedOcean = "true".equals(request.getParameter(key.name()));
        ChartSpaceLayoutService.ClinicDefault clinicDefault = layoutService.clinicDefault();
        String selectedLayout = clinicDefault.chosen() ? clinicDefault.preset().id() : "";
        if (saveRequested) {
            String submittedLayout = request.getParameter(LAYOUT_FIELD);
            Optional<ChartSpacePreset> layout = ChartSpacePreset.fromId(submittedLayout);
            if (submittedLayout != null && layout.isEmpty()) {
                // Nothing is written, and the submitted value is not echoed back.
                layoutInvalid = true;
            } else {
                // A form rendered before the layout choice existed (a tab left open across an
                // upgrade) sends no layout field: its save keeps the clinic's choice as it is.
                persister.save(submittedOcean, layout.orElse(null), loggedInInfo.getLoggedInProviderNo());
                saved = true;
                selectedLayout = layout.map(ChartSpacePreset::id).orElse(selectedLayout);
            }
        }
        // The page shows what is stored: a save refused for an unknown layout stored nothing, so it
        // shows the stored Ocean setting, as it shows the stored calculator switches.
        boolean displayOcean;
        if (saved) {
            displayOcean = submittedOcean;
        } else {
            var preference = systemPreferencesDao.findPreferenceByName(key);
            displayOcean = preference == null || preference.getValueAsBoolean();
        }
        Map<EchartCalculator, Boolean> calculators;
        // A form rendered before the switches existed (a tab left open across an upgrade) carries
        // no marker; its save still stores the Ocean setting and leaves the switches alone. A save
        // refused for an unknown layout stores no switches either (saved stays false).
        if (saved && request.getParameter(CALCULATOR_SWITCHES_PARAMETER) != null) {
            calculators = submittedCalculators(request.getParameterValues(CALCULATOR_PARAMETER));
            Map<SystemPreferences.ECHART_CALCULATOR_KEYS, String> values =
                    new EnumMap<>(SystemPreferences.ECHART_CALCULATOR_KEYS.class);
            calculators.forEach((calculator, on) -> values.put(calculator.getPreferenceKey(), Boolean.toString(on)));
            systemPreferencesDao.upsertPreferences(values);
        } else {
            calculators = new EchartCalculatorResolver(systemPreferencesDao).availability();
        }
        request.setAttribute("displayOceanUI", displayOcean);
        request.setAttribute("calculatorAvailability", calculators);
        request.setAttribute("saved", saved);
        request.setAttribute("csLayoutPresets", ChartSpacePreset.values());
        // Blank when the clinic has not chosen one: the page then preselects the built-in default.
        request.setAttribute("csDefaultLayout", selectedLayout.isEmpty() ? ChartSpacePreset.DEFAULT.id() : selectedLayout);
        request.setAttribute("csDefaultLayoutStoredInvalid", !saved && clinicDefault.storedInvalid());
        request.setAttribute("csLayoutInvalid", layoutInvalid);
        return SUCCESS;
    }

    /**
     * Maps every calculator to whether its box was ticked. Values that name no calculator are
     * ignored, so a tampered form can switch off calculators but never invent one.
     */
    static Map<EchartCalculator, Boolean> submittedCalculators(String[] ticked) {
        Set<EchartCalculator> on = EnumSet.noneOf(EchartCalculator.class);
        if (ticked != null) {
            Arrays.stream(ticked)
                    .flatMap(value -> Arrays.stream(EchartCalculator.values()).filter(c -> c.name().equals(value)))
                    .forEach(on::add);
        }
        Map<EchartCalculator, Boolean> calculators = new EnumMap<>(EchartCalculator.class);
        for (EchartCalculator calculator : EchartCalculator.values()) {
            calculators.put(calculator, on.contains(calculator));
        }
        return calculators;
    }
}
