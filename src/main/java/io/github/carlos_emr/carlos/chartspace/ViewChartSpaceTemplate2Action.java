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
package io.github.carlos_emr.carlos.chartspace;

import com.fasterxml.jackson.databind.ObjectMapper;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferenceResolver;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferences;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.BuildInfo;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Gate action for the ChartSpace template editor ({@code encounter/chartspace/template}, #4349): the
 * ChartSpace page drawn for a made-up patient ({@link ChartSpaceSamplePatient}), where a provider
 * edits their layout without opening anyone's health record.
 *
 * <p>Check order is the contract: HTTP method (GET or HEAD, else 405), a logged-in session (else
 * {@link SecurityException}), {@code _pref w} (editing one's own layout; else
 * {@link SecurityException}), then the parameters (400). The page reads no patient: it takes no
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
@Component(ViewChartSpaceTemplate2Action.SPRING_BEAN_NAME)
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class ViewChartSpaceTemplate2Action extends ActionSupport {

    public static final String SPRING_BEAN_NAME = "viewChartSpaceTemplate2Action";
    /** Where the editor was opened from. */
    static final String FROM_PREFERENCES = "preferences";
    static final String FROM_ECHART = "echart";
    private static final ObjectMapper JSON = new ObjectMapper();

    private final transient ChartSpaceLayoutService layoutService;
    private final transient EchartDisplayPreferenceResolver displayPreferences;
    private final transient SecurityInfoManager securityInfoManager;

    /**
     * Creates the action for Struts-managed instantiation paths, resolving collaborators from the
     * Spring context.
     */
    public ViewChartSpaceTemplate2Action() {
        this(SpringUtils.getBean(ChartSpaceLayoutService.class), SpringUtils.getBean(EchartDisplayPreferenceResolver.class),
                SpringUtils.getBean(SecurityInfoManager.class));
    }

    /**
     * @param layoutService       the layout the provider sees: theirs, the clinic default or the built-in one
     * @param displayPreferences  the provider's eChart display settings (hover behaviour)
     * @param securityInfoManager the provider's rights to edit their layout and the clinic's
     */
    @Autowired
    public ViewChartSpaceTemplate2Action(ChartSpaceLayoutService layoutService,
                                         EchartDisplayPreferenceResolver displayPreferences,
                                         SecurityInfoManager securityInfoManager) {
        this.layoutService = layoutService;
        this.displayPreferences = displayPreferences;
        this.securityInfoManager = securityInfoManager;
    }

    @Override
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (HTTP method); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (HTTP method); not a security or authorization decision")
    public String execute() throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();

        String method = request.getMethod();
        if (!"GET".equalsIgnoreCase(method) && !"HEAD".equalsIgnoreCase(method)) {
            response.setHeader("Allow", "GET, HEAD");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        LoggedInInfo loggedIn = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedIn == null) {
            throw new SecurityException("missing session");
        }
        if (!securityInfoManager.hasPrivilege(loggedIn, "_pref", "w", null)) {
            throw new SecurityException("missing required sec object (_pref)");
        }
        String sampleParam = request.getParameter("sample");
        Optional<ChartSpaceSamplePatient.Sample> sample = sampleParam == null
                ? Optional.of(ChartSpaceSamplePatient.Sample.SOME) : ChartSpaceSamplePatient.Sample.fromId(sampleParam);
        String from = request.getParameter("from") == null ? FROM_PREFERENCES : request.getParameter("from");
        if (sample.isEmpty() || !(FROM_PREFERENCES.equals(from) || FROM_ECHART.equals(from))) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        String providerNo = loggedIn.getLoggedInProviderNo();
        request.setAttribute("csTemplate", true);
        request.setAttribute("csTemplateSample", sample.get().id());
        request.setAttribute("csTemplateSamples", ChartSpaceSamplePatient.Sample.values());
        request.setAttribute("csTemplateFrom", from);
        // The layout this provider sees, as on a chart; the layout endpoint saves it with its own checks.
        ChartSpaceLayoutService.Resolved layout = layoutService.resolve(providerNo);
        request.setAttribute("csLayoutJson", ChartSpaceLayoutValidator.toJson(layout.layout()));
        request.setAttribute("csLayoutLabelKey", layout.preset().labelKey());
        request.setAttribute("csLayoutPresets", ChartSpacePreset.values());
        request.setAttribute("csLayoutPresetId", layout.preset().id());
        request.setAttribute("csLayoutSource", layout.source().name());
        // The versions a save sends back (basedOn), so it never overwrites a layout another window saved.
        request.setAttribute("csLayoutVersion", layoutService.version(false, providerNo));
        request.setAttribute("csClinicLayoutVersion", layoutService.version(true, null));
        request.setAttribute("csLayoutCustomised", layout.customised());
        request.setAttribute("csCanEditLayout", true);
        request.setAttribute("csCanSaveClinicLayout", securityInfoManager.hasPrivilege(loggedIn, "_admin", "w", null));
        // No patient: nothing to file a photo for, and Ocean's toolbar is never loaded. The editor still
        // offers the Ocean widget where the clinic has Ocean, as on a chart.
        request.setAttribute("csCanAddPhoto", false);
        EchartDisplayPreferences preferences = displayPreferences.resolve(providerNo);
        request.setAttribute("csExpandOnHover", preferences.chartSpaceExpandOnHover());
        request.setAttribute("csOceanConfigured", "ocean".equals(CarlosProperties.getInstance().getProperty("cme_js")));
        request.setAttribute("csOceanShown", false);
        request.setAttribute("csOceanScript", false);
        request.setAttribute("csAssetVersion", ChartSpaceAssetVersion.of(ServletActionContext.getServletContext(),
                BuildInfo.getInstance()));
        request.setAttribute("csLegacyBoxesJson", "{}");
        Demographic patient = ChartSpaceSamplePatient.patient(sample.get());
        request.setAttribute("csPatientName", patient.getFullName());
        request.setAttribute("csPatientAge", ChartSpaceHeaderViewModelAssembler.age(patient, request.getLocale()));
        request.setAttribute("csHeaderValuesJson", JSON.writeValueAsString(ChartSpaceHeaderViewModelAssembler.asJson(
                ChartSpaceSamplePatient.headerValues(sample.get(), request.getLocale()))));
        return SUCCESS;
    }
}
