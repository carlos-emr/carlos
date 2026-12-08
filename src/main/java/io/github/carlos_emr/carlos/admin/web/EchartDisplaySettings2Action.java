/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
import io.github.carlos_emr.carlos.commn.dao.OceanSettingDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.encounter.display.EchartCalculator;
import io.github.carlos_emr.carlos.encounter.display.EchartCalculatorResolver;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Security gate for the eChart Display Settings admin page.
 *
 * <p>Requires {@code _admin} read privilege before forwarding to the JSP, matching
 * {@link BillingSettings2Action}. The finer-grained {@code _admin.encounter} object
 * referenced by the eChart nav section in {@code leftNav.jspf} has no grants in seed
 * security data (it gates nav visibility only, in an OR list with {@code _admin}), so
 * gating this action on it would lock out every role, admins included.
 * POST requires write access before changing the preference.</p>
 *
 * <p>The page also carries the clinic-wide on/off switch for each {@link EchartCalculator} in the
 * chart's Calculators menu. A save stores a value for every calculator (ticked ones {@code true},
 * the rest {@code false}) in one transaction, so the stored state always matches what the
 * administrator saw. A save from a form that showed no switches leaves them as stored.</p>
 *
 * @since 2026-09-18
 */
public class EchartDisplaySettings2Action extends ActionSupport {

    /** Form field carrying the {@link EchartCalculator} name of each ticked calculator box. */
    static final String CALCULATOR_PARAMETER = "calculator";

    /**
     * Hidden field on every form that shows the calculator switches. An unticked box posts nothing,
     * so without it a form that never showed the switches would read as "every calculator off".
     */
    static final String CALCULATOR_SWITCHES_PARAMETER = "calculatorSwitches";

    @Override
    public String execute() {
        HttpServletRequest request = ServletActionContext.getRequest();
        String method = request.getMethod();
        boolean saveIntent = "Save".equals(request.getParameter("dboperation"));
        if ((!"GET".equals(method) && !"HEAD".equals(method) && !"POST".equals(method))
                || (saveIntent && !"POST".equals(method))) {
            ServletActionContext.getResponse().setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            ServletActionContext.getResponse().setHeader("Allow", saveIntent ? "POST" : "GET, HEAD, POST");
            return NONE;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
        String requiredPrivilege = "POST".equals(request.getMethod()) ? "w" : "r";
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", requiredPrivilege, null)) {
            throw new SecurityException("missing required sec object (_admin)");
        }

        var key = SystemPreferences.ECHART_PREFERENCE_KEYS.echart_show_ocean;
        boolean saved = "POST".equals(method) && saveIntent;
        boolean displayOcean;
        if (saved) {
            displayOcean = "true".equals(request.getParameter(key.name()));
            SpringUtils.getBean(OceanSettingDao.class).saveDisplayPreference(displayOcean,
                    loggedInInfo.getLoggedInProviderNo());
        } else {
            var preference = SpringUtils.getBean(SystemPreferencesDao.class).findPreferenceByName(key);
            displayOcean = preference == null || preference.getValueAsBoolean();
        }
        Map<EchartCalculator, Boolean> calculators;
        // A form rendered before the switches existed (a tab left open across an upgrade) carries
        // no marker; its save still stores the Ocean setting and leaves the switches alone.
        if (saved && request.getParameter(CALCULATOR_SWITCHES_PARAMETER) != null) {
            calculators = submittedCalculators(request.getParameterValues(CALCULATOR_PARAMETER));
            Map<SystemPreferences.ECHART_CALCULATOR_KEYS, String> values =
                    new EnumMap<>(SystemPreferences.ECHART_CALCULATOR_KEYS.class);
            calculators.forEach((calculator, on) -> values.put(calculator.getPreferenceKey(), Boolean.toString(on)));
            SpringUtils.getBean(SystemPreferencesDao.class).upsertPreferences(values);
        } else {
            calculators = new EchartCalculatorResolver(SpringUtils.getBean(SystemPreferencesDao.class)).availability();
        }
        request.setAttribute("displayOceanUI", displayOcean);
        request.setAttribute("calculatorAvailability", calculators);
        request.setAttribute("saved", saved);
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
