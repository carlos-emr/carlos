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
import java.util.Optional;
import io.github.carlos_emr.carlos.chartspace.ChartSpaceLayoutService;
import io.github.carlos_emr.carlos.chartspace.ChartSpacePreset;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.encounter.display.EchartClinicSettingsPersister;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

/**
 * Security gate and save of the eChart Display Settings admin page.
 *
 * <p>Requires {@code _admin} read privilege before forwarding to the JSP, matching
 * {@link BillingSettings2Action}. The finer-grained {@code _admin.encounter} object
 * referenced by the eChart nav section in {@code leftNav.jspf} has no grants in seed
 * security data (it gates nav visibility only, in an OR list with {@code _admin}), so
 * gating this action on it would lock out every role, admins included.
 * POST requires write access before changing the preferences.</p>
 *
 * <p>The page holds two clinic settings: the Ocean switch and the ChartSpace default layout
 * (#4349, the layout of providers who have not chosen their own in Preferences &gt; eChart). The
 * submitted layout is checked against {@link ChartSpacePreset} before anything is written; an
 * unknown one saves nothing, Ocean included, and is never echoed back. Both are then saved in one
 * transaction ({@link EchartClinicSettingsPersister}).</p>
 *
 * @since 2026-09-18
 */
public class EchartDisplaySettings2Action extends ActionSupport {

    /** The form field of the ChartSpace default layout. */
    static final String LAYOUT_FIELD = SystemPreferences.CHARTSPACE_PREFERENCE_KEYS.chartspace_default_layout.name();

    private final transient SecurityInfoManager securityInfoManager;
    private final transient SystemPreferencesDao systemPreferencesDao;
    private final transient ChartSpaceLayoutService layoutService;
    private final transient EchartClinicSettingsPersister persister;

    /** Struts object-factory constructor. */
    public EchartDisplaySettings2Action() {
        this(SpringUtils.getBean(SecurityInfoManager.class), SpringUtils.getBean(SystemPreferencesDao.class),
                SpringUtils.getBean(ChartSpaceLayoutService.class), SpringUtils.getBean(EchartClinicSettingsPersister.class));
    }

    EchartDisplaySettings2Action(SecurityInfoManager securityInfoManager, SystemPreferencesDao systemPreferencesDao,
                                 ChartSpaceLayoutService layoutService, EchartClinicSettingsPersister persister) {
        this.securityInfoManager = securityInfoManager;
        this.systemPreferencesDao = systemPreferencesDao;
        this.layoutService = layoutService;
        this.persister = persister;
    }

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
        String requiredPrivilege = "POST".equals(request.getMethod()) ? "w" : "r";
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", requiredPrivilege, null)) {
            throw new SecurityException("missing required sec object (_admin)");
        }
        var key = SystemPreferences.ECHART_PREFERENCE_KEYS.echart_show_ocean;
        boolean saveRequested = "POST".equals(method) && saveIntent;
        boolean saved = false;
        boolean layoutInvalid = false;
        boolean displayOcean;
        ChartSpaceLayoutService.ClinicDefault clinicDefault = layoutService.clinicDefault();
        String selectedLayout = clinicDefault.chosen() ? clinicDefault.preset().id() : "";
        if (saveRequested) {
            displayOcean = "true".equals(request.getParameter(key.name()));
            Optional<ChartSpacePreset> layout = ChartSpacePreset.fromId(request.getParameter(LAYOUT_FIELD));
            if (layout.isEmpty()) {
                // Nothing is written, and the submitted value is not echoed back.
                layoutInvalid = true;
            } else {
                persister.save(displayOcean, layout.get(), loggedInInfo.getLoggedInProviderNo());
                saved = true;
                selectedLayout = layout.get().id();
            }
        } else {
            var preference = systemPreferencesDao.findPreferenceByName(key);
            displayOcean = preference == null || preference.getValueAsBoolean();
        }
        request.setAttribute("displayOceanUI", displayOcean);
        request.setAttribute("saved", saved);
        request.setAttribute("csLayoutPresets", ChartSpacePreset.values());
        // Blank when the clinic has not chosen one: the page then preselects the built-in default.
        request.setAttribute("csDefaultLayout", selectedLayout.isEmpty() ? ChartSpacePreset.DEFAULT.id() : selectedLayout);
        request.setAttribute("csDefaultLayoutStoredInvalid", !saved && clinicDefault.storedInvalid());
        request.setAttribute("csLayoutInvalid", layoutInvalid);
        return SUCCESS;
    }
}
