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

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferenceResolver;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferences;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.BuildInfo;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.commons.lang3.StringUtils;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/** Read-only page assembly after the action has checked access and established the chart window. */
@Service
public class ChartSpaceViewModelAssembler {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final EchartDisplayPreferenceResolver preferences;
    private final SecurityInfoManager security;
    private final ChartSpaceHeaderViewModelAssembler headers;
    private final ChartSpaceLayoutValidator validator;

    public ChartSpaceViewModelAssembler(EchartDisplayPreferenceResolver preferences, SecurityInfoManager security,
                                       ChartSpaceHeaderViewModelAssembler headers, ChartSpaceLayoutValidator validator) {
        this.preferences = preferences;
        this.security = security;
        this.headers = headers;
        this.validator = validator;
    }

    /** Only the additional patient details selected by an authorized layout editor. */
    public Map<String, ChartSpaceHeaderViewModelAssembler.Value> headerItems(HttpServletRequest request, String providerNo,
                                                       Demographic patient, String requested) {
        List<String> fields = Arrays.stream(requested.split(","))
                .map(ChartSpaceHeaderItem::fromId).flatMap(Optional::stream)
                .filter(item -> item.kind() == ChartSpaceHeaderItem.Kind.PATIENT)
                .map(ChartSpaceHeaderItem::id).distinct().toList();
        return headers.assemble(providerNo, patient,
                preferences.resolve(providerNo), request.getLocale(), List.of(fields));
    }

    /** The caller has already checked this patient and issued the widget keys for this layout. */
    public ChartSpaceViewModel chart(HttpServletRequest request, ChartSpaceRequestValidator.Validated validated,
                                     Demographic patient, String context, ChartSpaceLayoutService.Resolved resolved,
                                     Map<String, String> keys) throws JsonProcessingException {
        LoggedInInfo viewer = validated.loggedInInfo();
        String provider = viewer.getLoggedInProviderNo();
        int number = validated.demographicNo();
        EchartDisplayPreferences display = preferences.resolve(provider);
        var chart = new ChartSpaceViewModel.Chart(number, context,
                ChartViewRoute.legacyUrl(request.getContextPath(), number, request, context),
                ChartViewRoute.notesUrl(request.getContextPath(), number, request, context),
                JSON.writeValueAsString(keys), LegacyNavbarCommands.blockIdsByCommandJson(),
                security.hasPrivilege(viewer, "_edoc", "w", String.valueOf(number)));
        var values = headers.assemble(provider, patient, display, request.getLocale(), resolved.layout().header());
        return page(request, patient, values, layout(viewer, display, resolved, request.getLocale()), chart, null,
                ocean(resolved.layout(), display));
    }

    /** The sample path takes no patient number and never loads a real header or external toolbar. */
    public ChartSpaceViewModel template(HttpServletRequest request, LoggedInInfo viewer,
                                        ChartSpaceLayoutService.Resolved resolved,
                                        ChartSpaceSamplePatient.Sample sample, String from) throws JsonProcessingException {
        var display = preferences.resolve(viewer.getLoggedInProviderNo());
        return page(request, ChartSpaceSamplePatient.patient(sample),
                ChartSpaceSamplePatient.headerValues(sample, request.getLocale()), layout(viewer, display, resolved, request.getLocale()),
                null, new ChartSpaceViewModel.Sample(sample.id(), from),
                new ChartSpaceViewModel.Ocean(oceanConfigured(), false, false, ""));
    }

    private record WidgetOption(String label, boolean single) { }

    private String catalogue(Locale locale) throws JsonProcessingException {
        Map<String, WidgetOption> options = new LinkedHashMap<>();
        validator.registeredWidgets().forEach((type, widget) -> {
            String key = "chartspace.edit.widget" + StringUtils.capitalize(type);
            options.put(type, new WidgetOption(LocaleUtils.getMessage(locale, key), widget.onePerLayout()));
        });
        return JSON.writeValueAsString(options);
    }

    private ChartSpaceViewModel.Layout layout(LoggedInInfo viewer, EchartDisplayPreferences display,
                                              ChartSpaceLayoutService.Resolved resolved, Locale locale) throws JsonProcessingException {
        return new ChartSpaceViewModel.Layout(ChartSpaceLayoutValidator.toJson(resolved.layout()), catalogue(locale),
                resolved.preset().labelKey(), resolved.preset().id(), resolved.source().name(), resolved.customised(),
                security.hasPrivilege(viewer, "_pref", "w", null), security.hasPrivilege(viewer, "_admin", "w", null),
                display.chartSpaceExpandOnHover(), resolved.unavailable());
    }

    private static boolean oceanConfigured() {
        return "ocean".equals(CarlosProperties.getInstance().getProperty("cme_js"));
    }

    private ChartSpaceViewModel.Ocean ocean(ChartSpaceLayout layout, EchartDisplayPreferences display) {
        boolean configured = oceanConfigured();
        boolean shown = configured && preferences.isOceanShown(display);
        boolean script = shown && layout.widgets().values().stream()
                .anyMatch(widget -> OceanWidgetType.TYPE_ID.equals(widget.type()));
        return new ChartSpaceViewModel.Ocean(configured, shown, script,
                CarlosProperties.getInstance().getProperty("ocean_host", ""));
    }

    private static ChartSpaceViewModel page(HttpServletRequest request, Demographic patient,
                                            Map<String, ChartSpaceHeaderViewModelAssembler.Value> values,
                                            ChartSpaceViewModel.Layout layout, ChartSpaceViewModel.Chart chart,
                                            ChartSpaceViewModel.Sample sample, ChartSpaceViewModel.Ocean ocean)
            throws JsonProcessingException {
        return new ChartSpaceViewModel(patient.getFullName(),
                ChartSpaceHeaderViewModelAssembler.age(patient, request.getLocale()),
                JSON.writeValueAsString(values),
                ChartSpaceAssetVersion.of(request.getServletContext(), BuildInfo.getInstance()),
                layout, ocean, chart, sample);
    }
}
