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

import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.encounter.data.EctProgram;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferenceResolver;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferences;
import io.github.carlos_emr.carlos.utility.BuildInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;
import java.util.function.BiFunction;

/**
 * Gate action for the read-only ChartSpace page ({@code encounter/chartspace}).
 *
 * <p>Protects the page with the {@code _eChart} read privilege checked against
 * the requested patient, after validating the {@code demographicNo} parameter.
 * Check order is the contract: HTTP method, logged-in session, parameter
 * validity (400), privilege, then request attribute and view result.</p>
 *
 * <p>After the checks pass it loads the patient through {@code DemographicManager} (a missing
 * patient is a 404) and exposes the full name and localized age for the page title and heading.</p>
 *
 * <p>GET/HEAD only: the page is a pure view and must never mutate state, so
 * every other method is rejected with 405 before any other work.</p>
 *
 * <p>Deliberately does not touch {@code EctSessionBean} or any other
 * per-session "current chart" state: ChartSpace reads the id from the request
 * only, so it can be open alongside an already-open eChart for a different
 * patient without disturbing it.</p>
 *
 * @since 2026-10-08
 */
@Component(ViewChartSpace2Action.SPRING_BEAN_NAME)
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class ViewChartSpace2Action extends ActionSupport {

    public static final String SPRING_BEAN_NAME = "viewChartSpace2Action";
    private static final com.fasterxml.jackson.databind.ObjectMapper HEADER_JSON = new com.fasterxml.jackson.databind.ObjectMapper();

    private final transient ChartSpaceRequestValidator validator;
    private final transient DemographicManager demographicManager;
    private final transient ChartSpaceLayoutService layoutService;
    private final transient EchartDisplayPreferenceResolver displayPreferences;
    private final transient SecurityInfoManager securityInfoManager;
    private final transient ChartSpaceHeaderViewModelAssembler headerValues;
    private final transient BiFunction<HttpServletRequest, LoggedInInfo, String> chartContexts;

    /**
     * Creates the action for Struts-managed instantiation paths, resolving
     * collaborators from the Spring context.
     *
     * @throws org.springframework.beans.BeansException if a required bean is unavailable
     */
    public ViewChartSpace2Action() {
        this(SpringUtils.getBean(ChartSpaceRequestValidator.class), SpringUtils.getBean(DemographicManager.class),
                SpringUtils.getBean(ChartSpaceLayoutService.class),
                SpringUtils.getBean(EchartDisplayPreferenceResolver.class), SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(ChartSpaceHeaderViewModelAssembler.class));
    }

    /**
     * Creates the action with explicit collaborators for Spring injection and tests.
     *
     * @param validator shared ChartSpace request checks
     * @param demographicManager privilege-aware patient lookup for the page header
     * @param layoutService the layout the provider sees: theirs, the clinic default or the built-in one
     * @param displayPreferences the provider's eChart display settings (ChartSpace hover behaviour)
     * @param securityInfoManager whether the provider may change their own layout or the clinic's
     * @param headerValues the patient details the layout's header places
     */
    @Autowired
    public ViewChartSpace2Action(ChartSpaceRequestValidator validator, DemographicManager demographicManager,
                                 ChartSpaceLayoutService layoutService,
                                 EchartDisplayPreferenceResolver displayPreferences,
                                 SecurityInfoManager securityInfoManager,
                                 ChartSpaceHeaderViewModelAssembler headerValues) {
        this(validator, demographicManager, layoutService, displayPreferences, securityInfoManager, headerValues,
                ViewChartSpace2Action::issueChartContext);
    }

    /** Test seam: {@code chartContexts} replaces issuing the window's chart context, which reads the database. */
    ViewChartSpace2Action(ChartSpaceRequestValidator validator, DemographicManager demographicManager,
                          ChartSpaceLayoutService layoutService, EchartDisplayPreferenceResolver displayPreferences,
                          SecurityInfoManager securityInfoManager, ChartSpaceHeaderViewModelAssembler headerValues,
                          BiFunction<HttpServletRequest, LoggedInInfo, String> chartContexts) {
        this.chartContexts = chartContexts;
        this.validator = validator;
        this.demographicManager = demographicManager;
        this.layoutService = layoutService;
        this.displayPreferences = displayPreferences;
        this.securityInfoManager = securityInfoManager;
        this.headerValues = headerValues;
    }

    @Override
    public String execute() throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();

        Optional<ChartSpaceRequestValidator.Validated> validated = validator.validate(request, response);
        if (validated.isEmpty()) {
            return NONE;
        }

        // Only after the validator has passed: the lookup re-checks _demographic r per patient. With
        // its extensions, MRP and next appointment, for the header's details (as the legacy header).
        Demographic patient = demographicManager.getDemographicWithExt(validated.get().loggedInInfo(),
                validated.get().demographicNo());
        if (patient == null) {
            // Direct response: own the error and end Struts processing. No identifiers in the message.
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        // This window's chart program, chosen and checked as the legacy chart chooses its own
        // (Index2.jsp): a program queue's programId, else the provider's default, which must be one of
        // their programs; or the window's signed chartContext, carried back from the legacy chart.
        // Every box and the note search send it, and the notes frame and the legacy link carry it, so
        // they read under this window's program, not whichever chart window chose a program last.
        String chartContext;
        try {
            chartContext = chartContexts.apply(request, validated.get().loggedInInfo());
        } catch (SecurityException unavailableProgram) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN, "Unavailable chart program selection");
            return NONE;
        }
        request.setAttribute("csChartContext", chartContext);
        request.setAttribute("demographicNo", validated.get().demographicNo());
        // The layout this provider sees (#4349): their choice, else the clinic default, else the
        // built-in default. The page receives it as JSON and re-validates it.
        ChartSpaceLayoutService.Resolved layout = layoutService.resolve(validated.get().loggedInInfo().getLoggedInProviderNo());
        request.setAttribute("csLayoutJson", ChartSpaceLayoutValidator.toJson(layout.layout()));
        request.setAttribute("csLayoutLabelKey", layout.preset().labelKey());
        // The presets the layout editor offers, and the one this layout started from.
        request.setAttribute("csLayoutPresets", ChartSpacePreset.values());
        request.setAttribute("csLayoutPresetId", layout.preset().id());
        request.setAttribute("csLayoutSource", layout.source().name());
        request.setAttribute("csLayoutCustomised", layout.customised());
        // Which layout controls the page offers; the save endpoint checks the same privileges again.
        LoggedInInfo loggedIn = validated.get().loggedInInfo();
        boolean canEdit = securityInfoManager.hasPrivilege(loggedIn, "_pref", "w", null);
        request.setAttribute("csCanEditLayout", canEdit);
        request.setAttribute("csCanSaveClinicLayout", securityInfoManager.hasPrivilege(loggedIn, "_admin", "w", null));
        // The Photos widget files photos as documents; the upload endpoint checks the same again.
        request.setAttribute("csCanAddPhoto", securityInfoManager.hasPrivilege(loggedIn, "_edoc", "w",
                String.valueOf(validated.get().demographicNo())));
        EchartDisplayPreferences preferences = displayPreferences.resolve(validated.get().loggedInInfo().getLoggedInProviderNo());
        // A layout edit may add a detail that was deliberately omitted at page load.
        // Keep the normal patient and program checks above and the same item allowlist.
        String requested = request.getParameter("headerItems");
        if (requested != null) {
            if (!canEdit) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN);
                return NONE;
            }
            List<String> fields = java.util.Arrays.stream(requested.split(","))
                    .map(ChartSpaceHeaderItem::fromId).flatMap(Optional::stream)
                    .filter(item -> item.kind() == ChartSpaceHeaderItem.Kind.PATIENT)
                    .map(ChartSpaceHeaderItem::id).distinct().toList();
            var values = headerValues.assemble(loggedIn.getLoggedInProviderNo(), patient, preferences,
                    request.getLocale(), List.of(fields));
            // Serialized before the response is touched, so a failure still yields a clean error,
            // not half a body. The values carry PHI, hence no-store.
            byte[] body = HEADER_JSON.writeValueAsBytes(ChartSpaceHeaderViewModelAssembler.asJson(values));
            response.setHeader("Cache-Control", "no-store");
            response.setContentType("application/json;charset=UTF-8");
            response.getOutputStream().write(body); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- application/json body serialized by Jackson; the request only picks allowlisted header item ids
            return NONE;
        }
        // Each widget's key, which the page sends back with the widget's reads, so a box reads the
        // widget it was built from even after another window saves a change (ChartSpaceIssuedWidgets).
        // Issued for the page only: the header request above builds no boxes.
        request.setAttribute("csWidgetKeysJson", HEADER_JSON.writeValueAsString(
                ChartSpaceIssuedWidgets.issue(request.getSession(), layout.layout())));
        request.setAttribute("csExpandOnHover", preferences.chartSpaceExpandOnHover());
        // Ocean (#4349), with the legacy eChart's switches: cme_js=ocean loads the toolbar's loader
        // script; the clinic's Show Ocean setting and the provider's Display OCEAN UI preference decide
        // whether a page offers it the #ocean_placeholder. The loader is only included when the
        // layout has an Ocean widget to host it and the toolbar may show, so otherwise nothing is
        // loaded from Ocean.
        boolean oceanWidget = layout.layout().widgets().values().stream()
                .anyMatch(widget -> OceanWidgetType.TYPE_ID.equals(widget.type()));
        boolean oceanConfigured = "ocean".equals(CarlosProperties.getInstance().getProperty("cme_js"));
        boolean oceanShown = oceanConfigured && displayPreferences.isOceanShown(preferences);
        request.setAttribute("csOceanConfigured", oceanConfigured);
        request.setAttribute("csOceanShown", oceanShown);
        request.setAttribute("csOceanScript", oceanWidget && oceanShown);
        request.setAttribute("csOceanHost", CarlosProperties.getInstance().getProperty("ocean_host", ""));
        // The way back to the legacy eChart for the same encounter (#4349); the JSP encodes it.
        request.setAttribute("csLegacyChartUrl", ChartViewRoute.legacyUrl(request.getContextPath(),
                validated.get().demographicNo(), request, chartContext));
        // The notes frame: the same legacy eChart, asked for its notes and note editor only.
        request.setAttribute("csNotesUrl", ChartViewRoute.notesUrl(request.getContextPath(),
                validated.get().demographicNo(), request, chartContext));
        // Appended to ChartSpace's own scripts and stylesheet so a deploy is never run with stale code.
        request.setAttribute("csAssetVersion", ChartSpaceAssetVersion.of(ServletActionContext.getServletContext(),
                BuildInfo.getInstance()));
        // Legacy popups name the box they changed by its legacy command; the page maps it to a block.
        request.setAttribute("csLegacyBoxesJson", LegacyNavbarCommands.blockIdsByCommandJson());
        request.setAttribute("csPatientName", patient.getFullName());
        // Already localized by Demographic ("45 years"); empty when no year of birth is recorded
        // (getAgeAsOf would take it as 1900 and show an age of about 126 years).
        String age = ChartSpaceHeaderViewModelAssembler.age(patient, request.getLocale());
        if (age != null && !age.isBlank()) {
            request.setAttribute("csPatientAge", age);
        }
        // The patient details the layout's header places (#4349), and nothing more of the record.
        request.setAttribute("csHeaderValuesJson", HEADER_JSON.writeValueAsString(ChartSpaceHeaderViewModelAssembler.asJson(
                headerValues.assemble(loggedIn.getLoggedInProviderNo(), patient, preferences, request.getLocale(),
                        layout.layout().header()))));
        return SUCCESS;
    }

    /**
     * Issues (or, for a request that carries one, checks) this chart window's signed program context,
     * as the legacy chart does before it opens (Index2.jsp).
     *
     * @param request  the ChartSpace page request, its patient already validated
     * @param loggedIn the provider opening the chart
     * @return the window's chart context token
     * @throws SecurityException if the program asked for is not one of the provider's, or a carried
     *         context is not this login's or this patient's
     */
    static String issueChartContext(HttpServletRequest request, LoggedInInfo loggedIn) {
        String provider = loggedIn.getLoggedInProviderNo();
        // A chart opened from another provider's schedule keeps that provider's default program, as
        // the legacy chart's entry bean does; membership is still checked against the caller.
        String entryProvider = request.getParameter("providerNo");
        if (entryProvider == null || !entryProvider.matches("[a-zA-Z0-9]{1,6}")) {
            entryProvider = provider;
        }
        ChartProgramContext.initialize(request, new EctProgram(request.getSession()), provider, entryProvider);
        return ChartProgramContext.token(request);
    }
}
