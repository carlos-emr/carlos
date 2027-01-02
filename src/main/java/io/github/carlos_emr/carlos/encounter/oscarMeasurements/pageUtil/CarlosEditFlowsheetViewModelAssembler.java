/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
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
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Vector;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.FlowSheetCustomization;
import io.github.carlos_emr.carlos.commn.service.FlowSheetCustomizationService;
import io.github.carlos_emr.carlos.commn.service.FlowSheetCustomizationService.ScopeLevel;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.FlowSheetItem;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypesBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypesBeanHandler;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosEditFlowsheetViewModel.CustomRow;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosEditFlowsheetViewModel.MeasurementRow;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosEditFlowsheetViewModel.MeasurementTypeOption;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosEditFlowsheetViewModel.Settings;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementTypeLoader;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlElement;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlFormat;

/**
 * Assembles {@link CarlosEditFlowsheetViewModel} for {@code adminFlowsheet/EditFlowsheet.jsp}.
 *
 * @since 2027-01-02
 */
@Component
public class CarlosEditFlowsheetViewModelAssembler {

    private static final String INVALID_DEMO_MESSAGE = "Invalid demographic number. Please enter a valid number.";
    private static final String CSRF_UNAVAILABLE_MESSAGE = "The security token is unavailable. Reload this page and try again.";
    private static final String PROMPT_DEMO_MESSAGE = "Enter demographic no:";
    private static final String REVERT_CONFIRM_MESSAGE = "Revert this measurement to settings from higher scope?";

    private final FlowSheetCustomizationService customizationService;
    private final DemographicDao demographicDao;
    private final MeasurementTypeLoader measurementTypeLoader;

    /**
     * Creates the flowsheet editor view model assembler.
     *
     * @param customizationService  FlowSheetCustomizationService for scope hierarchy checks
     * @param demographicDao        DemographicDao for loading patient banner details
     * @param measurementTypeLoader MeasurementTypeLoader for loading clinic measurement types
     */
    public CarlosEditFlowsheetViewModelAssembler(
            FlowSheetCustomizationService customizationService,
            DemographicDao demographicDao,
            MeasurementTypeLoader measurementTypeLoader) {
        this.customizationService = customizationService;
        this.demographicDao = demographicDao;
        this.measurementTypeLoader = measurementTypeLoader;
    }

    /**
     * Builds the view model for {@code EditFlowsheet.jsp}.
     *
     * @param request              HttpServletRequest current request
     * @param user                 LoggedInInfo authenticated caller
     * @param flowsheetOverride    explicit flowsheet identifier (e.g. after creation), or {@code null}
     * @param demographicOverride  explicit demographic number string, or {@code null}
     * @param errorMessageOverride explicit error message, or {@code null}
     * @param savedFlowsheet       base/scoped MeasurementFlowSheet resolved by the controller, or {@code null}
     * @param mFlowsheet           customized MeasurementFlowSheet resolved by the controller, or {@code null}
     * @param custList             scoped FlowSheetCustomization list loaded by the controller, or {@code null}
     * @param forAllPatients       whether a clinic-wide base flowsheet exists for this identifier
     * @param forProvider          whether a provider-wide flowsheet exists for this identifier
     * @param templateConfig       MeasurementTemplateFlowSheetConfig for display names, XML export, and item parsing
     * @return CarlosEditFlowsheetViewModel immutable view model
     * @throws ResponseStatusException with 400 on malformed Health Tracker visit or 404 when the flowsheet is missing
     */
    public CarlosEditFlowsheetViewModel assemble(
            HttpServletRequest request,
            LoggedInInfo user,
            String flowsheetOverride,
            String demographicOverride,
            String errorMessageOverride,
            MeasurementFlowSheet savedFlowsheet,
            MeasurementFlowSheet mFlowsheet,
            List<FlowSheetCustomization> custList,
            boolean forAllPatients,
            boolean forProvider,
            MeasurementTemplateFlowSheetConfig templateConfig) {
        CarlosHealthTrackerReturn trackerReturn = CarlosHealthTrackerReturn.fromRequest(request);

        String flowsheet = resolveFlowsheet(request, flowsheetOverride);
        String demographic = resolveDemographic(request, demographicOverride);
        String errorMessage = errorMessageOverride != null
                ? errorMessageOverride
                : (String) request.getAttribute("errorMessage");
        boolean hasErrorMessage = errorMessage != null;
        boolean hasDemographic = demographic != null && !demographic.isEmpty();
        boolean demographicIsNumeric = !hasDemographic || demographic.matches("\\d+");
        boolean openAddTab = request.getParameter("add") != null;

        if (hasDemographic && !demographicIsNumeric && !hasErrorMessage) {
            return invalidModel(flowsheet, demographic, errorMessage, trackerReturn, openAddTab);
        }

        if (savedFlowsheet == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }

        String providerNo = user.getLoggedInProviderNo();
        String scope = request.getParameter("scope");
        List<FlowSheetCustomization> effectiveCustList = custList == null ? List.of() : custList;

        Demographic demo = (hasDemographic && demographicIsNumeric) ? demographicDao.getDemographic(demographic) : null;
        if (hasDemographic && demographicIsNumeric && demo == null && !hasErrorMessage) {
            return invalidModel(flowsheet, demographic, errorMessage, trackerReturn, openAddTab);
        }

        if (mFlowsheet == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }

        String displayName = StringUtils.defaultString(
                forAllPatients && templateConfig != null
                        ? templateConfig.getDisplayName(flowsheet)
                        : savedFlowsheet.getDisplayName());

        XmlElement exported = templateConfig != null ? templateConfig.getExportFlowsheet(mFlowsheet) : null;
        String exportXml = exported != null ? exported.toXml(XmlFormat.pretty()) : "";

        List<String> measurements = mFlowsheet.getMeasurementList();
        List<MeasurementRow> measurementRows = buildMeasurementRows(
                mFlowsheet, measurements, effectiveCustList, flowsheet, scope,
                hasDemographic && demographicIsNumeric ? demographic : null, providerNo, trackerReturn);
        List<CustomRow> customRows = buildCustomRows(
                templateConfig, effectiveCustList, scope, demographic, providerNo);

        List<MeasurementTypeOption> addMeasurementTypes = buildMeasurementTypes();
        int totalPositions = (measurements == null ? 0 : measurements.size()) - effectiveCustList.size();
        List<Integer> positionOptions = new ArrayList<>();
        for (int i = 2; i < totalPositions; i++) {
            positionOptions.add(i);
        }

        String backUrl = "";
        if (hasDemographic) {
            LocalAddress backBase = LocalAddress.of(trackerReturn.fromTracker()
                            ? "/encounter/oscarMeasurements/ViewHealthTracker"
                            : "/encounter/oscarMeasurements/ViewTemplateFlowSheet")
                    .with("demographic_no", demographic)
                    .with("template", flowsheet);
            if ("slim".equals(request.getParameter("tracker"))) {
                backBase.with("tracker", "slim");
            }
            backUrl = trackerReturn.appendVisitQuery(backBase);
        }

        LocalAddress yourPatientsBase = LocalAddress.of("/encounter/oscarMeasurements/adminFlowsheet/ViewEditFlowsheet")
                .with("flowsheet", flowsheet);
        if (scope != null) {
            yourPatientsBase.with("displayName", displayName);
        }
        String yourPatientsUrl = trackerReturn.appendQuery(yourPatientsBase);

        String allPatientsUrl = trackerReturn.appendQuery(
                LocalAddress.of("/encounter/oscarMeasurements/adminFlowsheet/ViewEditFlowsheet")
                        .with("flowsheet", flowsheet)
                        .with("scope", "clinic")
                        .with("displayName", displayName));

        return new CarlosEditFlowsheetViewModel(
                flowsheet,
                displayName,
                StringUtils.defaultString(scope),
                StringUtils.defaultString(demographic),
                hasDemographic,
                false,
                forAllPatients,
                forProvider,
                StringUtils.defaultString(errorMessage),
                demo != null ? StringUtils.defaultString(demo.getLastName()) : "",
                demo != null ? StringUtils.defaultString(demo.getFirstName()) : "",
                trackerReturn,
                backUrl,
                yourPatientsUrl,
                allPatientsUrl,
                measurementRows,
                customRows,
                addMeasurementTypes,
                positionOptions,
                exportXml,
                new Settings(
                        flowsheet,
                        displayName,
                        trackerReturn.fromTracker(),
                        trackerReturn.trackerMode(),
                        trackerReturn.appointmentNo(),
                        openAddTab,
                        false,
                        CSRF_UNAVAILABLE_MESSAGE,
                        INVALID_DEMO_MESSAGE,
                        PROMPT_DEMO_MESSAGE,
                        REVERT_CONFIRM_MESSAGE));
    }

    private List<MeasurementRow> buildMeasurementRows(
            MeasurementFlowSheet mFlowsheet,
            List<String> measurements,
            List<FlowSheetCustomization> custList,
            String flowsheet,
            String scope,
            String numericDemographic,
            String providerNo,
            CarlosHealthTrackerReturn trackerReturn) {
        List<MeasurementRow> rows = new ArrayList<>();
        if (measurements == null) {
            return rows;
        }
        int position = 1;
        for (String mstring : measurements) {
            FlowSheetItem item = mFlowsheet.getFlowSheetItem(mstring);
            boolean preventionItem = item.getPreventionType() != null;
            boolean hidden = item.isHide();
            boolean inheritedHide = isHiddenAtHigherLevel(custList, mstring, scope, numericDemographic, providerNo);
            boolean hasUpdate = hasUpdateCustomization(custList, mstring, scope, numericDemographic, providerNo);

            LocalAddress editBase = LocalAddress.of("/encounter/oscarMeasurements/adminFlowsheet/ViewUpdateFlowsheet")
                    .with("flowsheet", flowsheet)
                    .with("measurement", mstring)
                    .withOptional("demographic", numericDemographic);
            String editUrl = trackerReturn.appendQuery(editBase);
            if (scope != null) {
                editUrl += "&scope=" + SafeEncode.forUriComponent(scope);
            }

            rows.add(new MeasurementRow(
                    position++,
                    mstring,
                    StringUtils.defaultString(item.getDisplayName()),
                    StringUtils.defaultString(item.getGuideline()),
                    preventionItem,
                    editUrl,
                    hidden,
                    inheritedHide,
                    hasUpdate));
        }
        return rows;
    }

    private List<CustomRow> buildCustomRows(
            MeasurementTemplateFlowSheetConfig templateConfig,
            List<FlowSheetCustomization> custList,
            String scope,
            String demographic,
            String providerNo) {
        List<CustomRow> rows = new ArrayList<>();
        for (FlowSheetCustomization cust : custList) {
            if ("delete".equals(cust.getAction())) {
                continue;
            }
            String mtype = "";
            FlowSheetItem item = templateConfig != null ? templateConfig.getItemFromString(cust.getPayload()) : null;
            if (item != null && item.getMeasurementType() != null) {
                mtype = item.getMeasurementType();
            }
            String custLevel = StringUtils.defaultString(customizationService.getScopeLevelName(cust));
            boolean higherScope = isFromHigherScope(custLevel, scope, demographic);
            String demoUrl = LocalAddress.of("/demographic/DemographicEdit")
                    .with("demographic_no", cust.getDemographicNo())
                    .toString();
            rows.add(new CustomRow(
                    cust.getId() == null ? "" : String.valueOf(cust.getId()),
                    StringUtils.defaultString(cust.getAction()),
                    StringUtils.defaultString(cust.getMeasurement()),
                    mtype,
                    StringUtils.defaultString(cust.getProviderNo()),
                    StringUtils.defaultString(cust.getDemographicNo()),
                    custLevel,
                    higherScope,
                    demoUrl));
        }
        return rows;
    }

    private List<MeasurementTypeOption> buildMeasurementTypes() {
        EctMeasurementTypesBeanHandler handler = new EctMeasurementTypesBeanHandler(measurementTypeLoader);
        Vector<EctMeasurementTypesBean> vec = handler.getMeasurementTypeVector();
        List<MeasurementTypeOption> options = new ArrayList<>(vec.size());
        for (EctMeasurementTypesBean bean : vec) {
            options.add(new MeasurementTypeOption(
                    StringUtils.defaultString(bean.getType()),
                    StringUtils.defaultString(bean.getTypeDisplayName())));
        }
        return options;
    }

    private boolean isHiddenAtHigherLevel(
            List<FlowSheetCustomization> custList,
            String measurement,
            String scope,
            String demographic,
            String currentProvider) {
        for (FlowSheetCustomization cust : custList) {
            if (!"delete".equals(cust.getAction()) || !measurement.equals(cust.getMeasurement())) {
                continue;
            }
            ScopeLevel customizationScope = customizationService.getScopeLevel(cust);
            boolean isClinicLevel = ScopeLevel.CLINIC == customizationScope;
            boolean isProviderLevel = currentProvider != null && currentProvider.equals(cust.getProviderNo())
                    && ScopeLevel.PROVIDER == customizationScope;
            if (demographic != null && !demographic.isEmpty()) {
                if (isClinicLevel || isProviderLevel) {
                    return true;
                }
            } else if (!"clinic".equals(scope) && isClinicLevel) {
                return true;
            }
        }
        return false;
    }

    private boolean hasUpdateCustomization(
            List<FlowSheetCustomization> custList,
            String measurement,
            String scope,
            String demographic,
            String currentProvider) {
        for (FlowSheetCustomization cust : custList) {
            if (!"update".equals(cust.getAction()) || !measurement.equals(cust.getMeasurement())) {
                continue;
            }
            boolean match;
            if (demographic != null && !demographic.isEmpty()) {
                match = demographic.equals(cust.getDemographicNo());
            } else if ("clinic".equals(scope)) {
                match = ScopeLevel.CLINIC == customizationService.getScopeLevel(cust);
            } else {
                match = currentProvider != null && currentProvider.equals(cust.getProviderNo())
                        && ScopeLevel.PROVIDER == customizationService.getScopeLevel(cust);
            }
            if (match) {
                return true;
            }
        }
        return false;
    }

    private static boolean isFromHigherScope(String custScope, String scope, String demographic) {
        boolean isCurrentPatientScope = demographic != null && !demographic.isEmpty();
        boolean isCurrentProviderScope = !isCurrentPatientScope && !"clinic".equals(scope);
        if (isCurrentPatientScope) {
            return "clinic".equals(custScope) || "provider".equals(custScope);
        }
        if (isCurrentProviderScope) {
            return "clinic".equals(custScope);
        }
        return false;
    }

    /**
     * Resolves the flowsheet identifier using override, request parameter, then request attribute.
     *
     * @param request           HttpServletRequest current request
     * @param flowsheetOverride explicit flowsheet identifier, or {@code null}
     * @return String resolved flowsheet identifier (never {@code null})
     */
    public static String resolveFlowsheet(HttpServletRequest request, String flowsheetOverride) {
        if (flowsheetOverride != null && !flowsheetOverride.isEmpty()) {
            return flowsheetOverride;
        }
        String fromParam = request.getParameter("flowsheet");
        if (fromParam != null) {
            return fromParam;
        }
        Object fromAttr = request.getAttribute("flowsheet");
        return fromAttr != null ? String.valueOf(fromAttr) : "";
    }

    /**
     * Resolves the trimmed demographic number string using request parameter, override, then request attribute.
     *
     * @param request             HttpServletRequest current request
     * @param demographicOverride explicit demographic number string, or {@code null}
     * @return String trimmed demographic number, or {@code null} when absent
     */
    public static String resolveDemographic(HttpServletRequest request, String demographicOverride) {
        String rawDemographic = request.getParameter("demographic");
        if (rawDemographic == null || rawDemographic.trim().isEmpty()) {
            if (demographicOverride != null && !demographicOverride.trim().isEmpty()) {
                rawDemographic = demographicOverride;
            } else if (request.getAttribute("demographic") != null) {
                rawDemographic = String.valueOf(request.getAttribute("demographic"));
            }
        }
        return rawDemographic != null ? rawDemographic.trim() : null;
    }

    private static CarlosEditFlowsheetViewModel invalidModel(
            String flowsheet,
            String demographic,
            String errorMessage,
            CarlosHealthTrackerReturn trackerReturn,
            boolean openAddTab) {
        return new CarlosEditFlowsheetViewModel(
                flowsheet,
                "",
                "",
                StringUtils.defaultString(demographic),
                demographic != null && !demographic.isEmpty(),
                true,
                false,
                false,
                StringUtils.defaultString(errorMessage),
                "",
                "",
                trackerReturn,
                "",
                "",
                "",
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                "",
                new Settings(
                        flowsheet,
                        "",
                        trackerReturn.fromTracker(),
                        trackerReturn.trackerMode(),
                        trackerReturn.appointmentNo(),
                        openAddTab,
                        true,
                        CSRF_UNAVAILABLE_MESSAGE,
                        INVALID_DEMO_MESSAGE,
                        PROMPT_DEMO_MESSAGE,
                        REVERT_CONFIRM_MESSAGE));
    }
}
