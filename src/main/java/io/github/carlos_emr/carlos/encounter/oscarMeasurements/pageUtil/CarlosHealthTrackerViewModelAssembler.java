/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Modifications by CARLOS Contributors, 2026: extracted view assembly from HealthTracker.jsp and HealthTrackerPage.jspf.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Flowsheet;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.dxresearch.bean.dxResearchBeanHandler;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.FlowSheetItem;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementInfo;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypeBeanHandler;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypesBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.healthtracker.HealthTrackerSubmissionParser;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosHealthTrackerViewModel.ChoiceOption;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosHealthTrackerViewModel.CompletedEform;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosHealthTrackerViewModel.EformTemplate;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosHealthTrackerViewModel.MeasurementEntry;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosHealthTrackerViewModel.PreventionEntry;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosHealthTrackerViewModel.Settings;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosHealthTrackerViewModel.SparklineSeries;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosHealthTrackerViewModel.SwitcherEntry;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosHealthTrackerViewModel.TrackerCard;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.MeasurementDropdownOptions;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prevention.PreventionData;
import io.github.carlos_emr.carlos.prevention.dto.PreventionSourceUnavailableException;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.Vector;
import java.util.function.Predicate;
import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Assembles {@link CarlosHealthTrackerViewModel} for {@code HealthTracker.jsp}.
 *
 * @since 2026-12-31
 */
@Component
public class CarlosHealthTrackerViewModelAssembler {

    private static final Logger logger = MiscUtils.getLogger();
    private static final ObjectMapper POINTS_MAPPER = new ObjectMapper();
    private static final int SPARK_WIDTH = 56;
    private static final int SPARK_HEIGHT = 18;
    private static final String[] SPARK_COLOURS = {"#0d6efd", "#198754"};

    private final SecurityInfoManager securityInfoManager;
    private final MeasurementTypeDao measurementTypeDao;
    private final ValidationsDao validationsDao;
    private final DemographicManager demographicManager;
    private final EctMeasurementTypeBeanHandler measurementTypeBeanHandler;

    public CarlosHealthTrackerViewModelAssembler(SecurityInfoManager securityInfoManager,
                                                 MeasurementTypeDao measurementTypeDao,
                                                 ValidationsDao validationsDao,
                                                 DemographicManager demographicManager,
                                                 EctMeasurementTypeBeanHandler measurementTypeBeanHandler) {
        this.securityInfoManager = securityInfoManager;
        this.measurementTypeDao = measurementTypeDao;
        this.validationsDao = validationsDao;
        this.demographicManager = demographicManager;
        this.measurementTypeBeanHandler = measurementTypeBeanHandler;
    }

    /**
     * Validates visit and flowsheet access, loads patient tracker readings, prevention rows,
     * switcher links, and eForm toolkit entries, and returns an immutable page model.
     *
     * @param request current HTTP request
     * @param user signed-in provider
     * @param mFlowsheet MeasurementFlowSheet resolved by the controller, or {@code null} when missing
     * @param templateConfig MeasurementTemplateFlowSheetConfig resolved by the controller
     * @param systemFlowsheets system flowsheets resolved by the controller for the switcher bar
     * @return immutable view model for {@code HealthTracker.jsp}
     * @throws ResponseStatusException 400 for malformed visit or patient ID, 404 for unknown flowsheet
     * @throws SecurityException when the provider lacks {@code _flowsheet} read or patient record access
     */
    public CarlosHealthTrackerViewModel assemble(HttpServletRequest request,
                                                 LoggedInInfo user,
                                                 MeasurementFlowSheet mFlowsheet,
                                                 MeasurementTemplateFlowSheetConfig templateConfig,
                                                 Map<String, MeasurementFlowSheet> systemFlowsheets) {
        int appointmentNo;
        try {
            appointmentNo = HealthTrackerVisit.fromRequest(request);
        } catch (IllegalArgumentException invalidVisit) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid Health Tracker appointment number", invalidVisit);
        }
        String appointmentNoText = Integer.toString(appointmentNo);

        if (user == null || user.getLoggedInProviderNo() == null) {
            throw new SecurityException("missing required sec object (_flowsheet)");
        }
        String providerNo = user.getLoggedInProviderNo();
        String demographicParam = request.getParameter("demographic_no");
        String canonicalDemoNo = OscarRoleObjectPrivilege.canonicalizePositiveDemographicNo(demographicParam);
        if (canonicalDemoNo == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A valid demographic_no is required");
        }

        String temp = request.getParameter("template");
        if (temp == null || temp.isBlank()) {
            temp = "tracker";
        }

        if (!OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
                securityInfoManager, user, "_flowsheet", "_flowsheet." + temp, SecurityInfoManager.READ, canonicalDemoNo)) {
            LogAction.addLog(providerNo, LogConst.NORIGHT + LogConst.READ,
                    LogConst.CON_FLOWSHEET, temp, request.getRemoteAddr(), canonicalDemoNo);
            throw new SecurityException("missing required sec object (_flowsheet)");
        }

        LogAction.addLog(providerNo, LogConst.READ, LogConst.CON_FLOWSHEET,
                temp, request.getRemoteAddr(), canonicalDemoNo);

        int demographicNoInt = Integer.parseInt(canonicalDemoNo);
        if (!securityInfoManager.isAllowedAccessToPatientRecord(user, demographicNoInt)) {
            LogAction.addLog(providerNo, LogConst.NORIGHT + LogConst.READ,
                    LogConst.CON_FLOWSHEET, temp, request.getRemoteAddr(), canonicalDemoNo);
            throw new SecurityException("missing required sec object (_flowsheet)");
        }

        boolean canWriteFlowsheet = OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
                securityInfoManager, user, "_flowsheet", "_flowsheet." + temp, SecurityInfoManager.WRITE, canonicalDemoNo);
        boolean canWriteFlowsheetBase = securityInfoManager.hasPrivilege(user, "_flowsheet", SecurityInfoManager.WRITE, null);
        boolean canAdminFlowsheetBase = securityInfoManager.hasPrivilege(user, "_flowsheet", "x", null);
        boolean canDeleteMeasurement = securityInfoManager.hasPrivilege(user, "_measurement", SecurityInfoManager.DELETE, null);

        String numEleParam = request.getParameter("numEle") == null ? "" : request.getParameter("numEle");
        int numElementsToShow = parseNumElements(numEleParam);

        String sdateParam = request.getParameter("sdate") == null ? "" : request.getParameter("sdate");
        String edateParam = request.getParameter("edate") == null ? "" : request.getParameter("edate");
        Date sdate = parseDate(sdateParam);
        Date edate = parseDate(edateParam);
        boolean showOutOfRangeOnly = "outOfRange".equals(request.getParameter("show"));

        String ornPilot = CarlosProperties.getInstance().getProperty("ORN_PILOT", "no");

        if (mFlowsheet == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Flowsheet not found: " + temp);
        }

        List<String> measurements = new ArrayList<>(mFlowsheet.getMeasurementList());
        boolean hasMeasurements = !measurements.isEmpty();

        MeasurementInfo mi = new MeasurementInfo(canonicalDemoNo);
        mi.getMeasurements(new ArrayList<>(measurements));
        mi.getPreventions(user, mFlowsheet);
        try {
            mFlowsheet.getMessages(mi);
        } catch (Exception e) {
            logger.error("Error getting messages for flowsheet ", e);
        }

        List<String> overdueMeasures = resolveOverdueMeasures(mi, mFlowsheet);
        String today = UtilDateUtilities.getToday("yyyy-MM-dd");
        String ycoordParam = request.getParameter("ycoord");
        String safeYcoord = (ycoordParam != null && ycoordParam.matches("\\d{1,7}")) ? ycoordParam : "0";
        String contextPath = request.getContextPath();
        String trackerRoute = LocalAddress.of("/encounter/oscarMeasurements/ViewHealthTracker")
                .with("demographic_no", canonicalDemoNo)
                .with("appointmentNo", appointmentNoText)
                .toString();

        SwitcherData switcher = buildSwitcher(
                templateConfig, systemFlowsheets, canonicalDemoNo, demographicNoInt, providerNo, temp, trackerRoute, user);

        List<TrackerCard> cards = buildCards(
                measurements, mFlowsheet, mi, user, canonicalDemoNo, demographicNoInt,
                today, sdate, edate, showOutOfRangeOnly, numElementsToShow);

        String patientNameAge = resolvePatientNameAge(user, canonicalDemoNo);

        boolean ornEnabled = "yes".equalsIgnoreCase(ornPilot) || "true".equalsIgnoreCase(ornPilot);
        String upperTemp = temp.toUpperCase(Locale.ROOT);
        boolean renalFlowsheet = ornEnabled
                && ("DIAB2".equals(upperTemp) || "CKD".equals(upperTemp) || "RENAL".equals(upperTemp));

        String groupToView = temp.toLowerCase(Locale.ROOT);
        List<CompletedEform> completedEforms = buildCompletedEforms(user, canonicalDemoNo, groupToView);
        List<EformTemplate> eformTemplates = buildEformTemplates(user, canonicalDemoNo, groupToView);

        String dxRegistryUrl = LocalAddress.of("/oscarResearch/oscarDxResearch/setupDxResearch")
                .with("demographicNo", canonicalDemoNo)
                .with("providerNo", providerNo)
                .with("quickList", "")
                .toString();
        String addMeasurementsUrl = LocalAddress.of("/encounter/oscarMeasurements/adminFlowsheet/ViewEditFlowsheet")
                .with("flowsheet", temp)
                .with("demographic", canonicalDemoNo)
                .with("add", "")
                .with("htracker", "")
                .with("appointmentNo", appointmentNoText)
                .toString();
        String printUrl = LocalAddress.of("/encounter/oscarMeasurements/ViewTemplateFlowSheetPrint")
                .with("demographic_no", canonicalDemoNo)
                .with("template", temp)
                .with("htracker", "")
                .with("appointmentNo", appointmentNoText)
                .toString();
        String editFlowsheetUrl = LocalAddress.of("/encounter/oscarMeasurements/adminFlowsheet/ViewEditFlowsheet")
                .with("flowsheet", temp)
                .with("demographic", canonicalDemoNo)
                .with("htracker", "")
                .with("appointmentNo", appointmentNoText)
                .toString();

        String topHtml = StringUtils.noNull(mFlowsheet.getTopHTMLStream());
        Settings settings = new Settings(
                contextPath,
                canonicalDemoNo,
                temp,
                contextPath + trackerRoute,
                contextPath + "/encounter/oscarMeasurements/DeleteData",
                canWriteFlowsheet,
                switcher.undiagnosedInUse(),
                overdueMeasures);

        return new CarlosHealthTrackerViewModel(
                canonicalDemoNo,
                appointmentNoText,
                temp,
                StringUtils.noNull(mFlowsheet.getDisplayName()),
                patientNameAge,
                today,
                safeYcoord,
                numEleParam,
                sdateParam,
                edateParam,
                sdate != null,
                showOutOfRangeOnly,
                hasMeasurements,
                !overdueMeasures.isEmpty(),
                canWriteFlowsheet,
                canWriteFlowsheetBase,
                canAdminFlowsheetBase,
                canDeleteMeasurement,
                switcher.undiagnosedInUse(),
                switcher.dxCodeQueryString(),
                dxRegistryUrl,
                renalFlowsheet,
                topHtml,
                addMeasurementsUrl,
                printUrl,
                editFlowsheetUrl,
                switcher.diagnosed(),
                switcher.undiagnosed(),
                cards,
                completedEforms,
                eformTemplates,
                settings);
    }

    private SwitcherData buildSwitcher(MeasurementTemplateFlowSheetConfig templateConfig,
                                       Map<String, MeasurementFlowSheet> systemFlowsheets,
                                       String canonicalDemoNo,
                                       int demographicNoInt,
                                       String providerNo,
                                       String temp,
                                       String trackerRoute,
                                       LoggedInInfo user) {
        List<SwitcherEntry> diagnosed = new ArrayList<>();
        List<SwitcherEntry> undiagnosed = new ArrayList<>();
        String dxCodeQueryString = "";
        if (templateConfig == null) {
            return new SwitcherData(diagnosed, undiagnosed, false, dxCodeQueryString);
        }

        dxResearchBeanHandler dxRes = new dxResearchBeanHandler(canonicalDemoNo);
        Vector<String> dxCodes = dxRes.getActiveCodeListWithCodingSystem();
        List<String> dxTriggered = new ArrayList<>(templateConfig.getFlowsheetsFromDxCodes(dxCodes));

        Predicate<MeasurementFlowSheet> isSwitcherEntry = candidate -> {
            if (candidate == null || candidate.isUniversal() || "tracker".equals(candidate.getName())) {
                return false;
            }
            Flowsheet settings = templateConfig.getFlowsheetSettings().get(candidate.getName());
            if (settings != null && !settings.isEnabled()) {
                return false;
            }
            return OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
                    securityInfoManager, user, "_flowsheet", "_flowsheet." + candidate.getName(),
                    SecurityInfoManager.READ, canonicalDemoNo);
        };

        Map<String, MeasurementFlowSheet> switcherFlowsheets = new LinkedHashMap<>();
        if (systemFlowsheets != null) {
            for (Map.Entry<String, MeasurementFlowSheet> entry : systemFlowsheets.entrySet()) {
                MeasurementFlowSheet candidate = entry.getValue();
                if (isSwitcherEntry.test(candidate)) {
                    switcherFlowsheets.put(entry.getKey(), candidate);
                }
            }
        }
        Set<String> offered = new HashSet<>(switcherFlowsheets.keySet());
        offered.add("tracker");
        for (MeasurementFlowSheet scoped : templateConfig.getScopedFlowsheets(providerNo, demographicNoInt, offered)) {
            if (isSwitcherEntry.test(scoped)) {
                switcherFlowsheets.put(scoped.getName(), scoped);
                if (scoped.isTriggeredBy(dxCodes)) {
                    dxTriggered.add(scoped.getName());
                }
            }
        }

        boolean inDiagnosed = false;
        boolean inUndiagnosed = false;
        for (MeasurementFlowSheet candidate : switcherFlowsheets.values()) {
            String name = candidate.getName();
            String url = LocalAddress.of(trackerRoute).with("template", name).toString();
            SwitcherEntry entry = new SwitcherEntry(name, StringUtils.noNull(candidate.getDisplayName()), url, name.equals(temp));
            if (dxTriggered.contains(name)) {
                diagnosed.add(entry);
                if (name.equals(temp)) {
                    inDiagnosed = true;
                }
            } else {
                undiagnosed.add(entry);
                if (name.equals(temp)) {
                    inUndiagnosed = true;
                }
            }
            if (name.equals(temp)) {
                try {
                    dxCodeQueryString = StringUtils.noNull(candidate.getDxTriggersQueryBuilder(canonicalDemoNo, providerNo));
                } catch (Exception e) {
                    logger.error("Error getting DxTriggers - Health Tracker", e);
                }
            }
        }

        boolean undiagnosedInUse = !"tracker".equals(temp) && !inDiagnosed && inUndiagnosed;
        return new SwitcherData(diagnosed, undiagnosed, undiagnosedInUse, dxCodeQueryString);
    }

    private List<TrackerCard> buildCards(List<String> measurements,
                                         MeasurementFlowSheet mFlowsheet,
                                         MeasurementInfo mi,
                                         LoggedInInfo user,
                                         String canonicalDemoNo,
                                         int demographicNoInt,
                                         String today,
                                         Date sdate,
                                         Date edate,
                                         boolean showOutOfRangeOnly,
                                         int numElementsToShow) {
        List<TrackerCard> cards = new ArrayList<>();
        EctMeasurementTypeBeanHandler mType = measurementTypeBeanHandler;

        for (String measure : measurements) {
            Map<String, String> h2 = mFlowsheet.getMeasurementFlowSheetInfo(measure);
            FlowSheetItem item = mFlowsheet.getFlowSheetItem(measure);
            boolean hidden = item.isHide() || mi.getHidden(measure);
            String displayName = h2.get("display_name");
            String guideline = StringUtils.noNull(h2.get("guideline"));

            if (h2.get("measurement_type") != null) {
                EctMeasurementTypeBeanHandler.EntryType entryType = mType.getEntryType(measure);
                EctMeasurementTypesBean mtypeBean = entryType.type();
                if (mtypeBean == null && (!entryType.unavailable() || hidden)) {
                    continue;
                }
                if (displayName == null || displayName.isBlank()) {
                    displayName = measure;
                }

                String fieldName = HealthTrackerSubmissionParser.fieldNameFor(measure);
                String validationName = mtypeBean == null || mtypeBean.getValidationName() == null
                        ? "" : mtypeBean.getValidationName();
                boolean yesNo = "Yes/No".equals(validationName)
                        || "Yes/No/NA".equals(validationName)
                        || "Yes/No/X".equals(validationName);
                boolean reviewOnly = "Review".equals(validationName);
                List<String> rawChoices = (yesNo || reviewOnly)
                        ? Collections.emptyList()
                        : MeasurementDropdownOptions.forValidationName(validationName);
                List<ChoiceOption> choiceOptions = new ArrayList<>();
                for (String choice : rawChoices) {
                    String suffix = choice.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9_]", "");
                    choiceOptions.add(new ChoiceOption(choice, fieldName + "-" + suffix));
                }

                String inputKind;
                if ("Yes/No/NA".equals(validationName)) {
                    inputKind = "yesNoNa";
                } else if (yesNo) {
                    inputKind = "yesNo";
                } else if (reviewOnly) {
                    inputKind = "review";
                } else if (!choiceOptions.isEmpty()) {
                    inputKind = "choice";
                } else {
                    inputKind = "text";
                }

                List<EctMeasurementsDataBean> alist = mi.getMeasurementData(measure);
                if (alist == null) {
                    alist = new ArrayList<>();
                }

                String headerColour = "";
                if (mi.hasRecommendation(measure)) {
                    headerColour = cssColour(mFlowsheet.getRecommendationColour());
                } else if (mi.hasWarning(measure)) {
                    headerColour = cssColour(mFlowsheet.getWarningColour());
                }

                boolean graphable = "yes".equals(h2.get("graphable"));
                boolean bloodPressure = "BP".equals(measure);
                List<SparklineSeries> sparklineSeries = graphable && alist.size() > 1
                        ? buildSparkline(alist, bloodPressure)
                        : List.of();

                String yesNoState = "";
                if (yesNo && !alist.isEmpty()) {
                    String latest = alist.get(0).getDataField();
                    if ("Yes".equalsIgnoreCase(latest)) {
                        yesNoState = "yes";
                    } else if ("No".equalsIgnoreCase(latest)) {
                        yesNoState = "no";
                    }
                }

                ValidationRule rule = mtypeBean == null
                        ? ValidationRule.NONE
                        : resolveValidationRule(measure, mtypeBean.getMeasuringInstrc());

                int shown = 0;
                List<MeasurementEntry> entries = new ArrayList<>();
                List<Map<String, String>> plotPoints = new ArrayList<>();
                for (EctMeasurementsDataBean mdb : alist) {
                    mFlowsheet.runRulesForMeasurement(user, mdb);
                    Date observed = mdb.getDateObservedAsDate();
                    String observedText = UtilDateUtilities.DateToString(observed);
                    String indicatorColour = mdb.getIndicationColour() == null
                            ? "" : cssColour(mFlowsheet.getIndicatorColour(mdb.getIndicationColour()));

                    if (sdate != null && edate != null && observed != null
                            && (observed.before(sdate) || observed.after(edate))) {
                        continue;
                    }
                    if (showOutOfRangeOnly && indicatorColour.isEmpty()) {
                        continue;
                    }
                    if (shown >= numElementsToShow) {
                        continue;
                    }
                    shown++;

                    String comment = mdb.getComments() == null ? "" : mdb.getComments().trim();
                    String enteredBy = "Entered by: " + StringUtils.noNull(mdb.getProviderFirstName())
                            + " " + StringUtils.noNull(mdb.getProviderLastName());
                    int months = mdb.getNumMonthSinceObserved();
                    String sourceLabUrl = mdb.getSourceLabNo() == null ? ""
                            : LocalAddress.of("/lab/CA/ALL/ViewLabDisplay")
                                    .with("segmentID", mdb.getSourceLabNo())
                                    .toString();

                    Map<String, String> point = new LinkedHashMap<>();
                    point.put("d", String.valueOf(observedText));
                    point.put("v", String.valueOf(mdb.getDataField()));
                    plotPoints.add(point);

                    entries.add(new MeasurementEntry(
                            mdb.getId(),
                            String.valueOf(mdb.getDataField()),
                            String.valueOf(observedText),
                            months + "M",
                            months + " months since last observed",
                            comment,
                            enteredBy,
                            indicatorColour,
                            indicatorLabel(mdb.getIndicationColour()),
                            sourceLabUrl));
                }

                String fullGraphUrl = LocalAddress.of("/encounter/GraphMeasurements")
                        .with("demographic_no", canonicalDemoNo)
                        .with("type", measure)
                        .toString();

                cards.add(new TrackerCard(
                        false,
                        hidden,
                        measure,
                        displayName,
                        guideline,
                        StringUtils.noNull(mi.getRecommendation(measure)),
                        StringUtils.noNull(mi.getWarning(measure)),
                        headerColour,
                        fieldName,
                        mtypeBean == null ? "" : String.valueOf(mtypeBean.getId()),
                        entryType.unavailable(),
                        inputKind,
                        choiceOptions,
                        conversionHint(measure),
                        inputHint(measure, validationName),
                        rule.min(),
                        rule.max(),
                        rule.pattern(),
                        "FUPP".equals(measure),
                        yesNoState,
                        graphable,
                        graphable && alist.size() > 1,
                        fullGraphUrl,
                        sparklineSeries,
                        bloodPressure,
                        toJson(plotPoints),
                        entries,
                        "",
                        "",
                        false,
                        List.of()));
            } else {
                String prevType = StringUtils.noNull(h2.get("prevention_type"));
                List<Map<String, Object>> plist;
                boolean preventionUnreadable = false;
                try {
                    plist = PreventionData.getPreventionData(user, prevType, demographicNoInt);
                    Collections.reverse(plist);
                } catch (PreventionSourceUnavailableException unavailable) {
                    plist = new ArrayList<>();
                    preventionUnreadable = true;
                    PreventionData.logUnreadable("health tracker", demographicNoInt);
                }

                List<PreventionEntry> preventionEntries = new ArrayList<>();
                for (Map<String, Object> hdata : plist) {
                    String id = String.valueOf(hdata.get("id"));
                    String com = PreventionData.getPreventionComment(id);
                    Map<String, String> hExt = PreventionData.getPreventionKeyValues(id);
                    String presult = hExt == null ? null : hExt.get("result");
                    String refusedLabel = refused(hdata.get("refused"));
                    String displayLabel = ("pending".equals(presult) && "Completed".equals(refusedLabel))
                            ? "Pending" : refusedLabel;
                    String popupUrl = LocalAddress.of("/prevention/ViewAddPreventionData")
                            .with("id", id)
                            .with("demographic_no", canonicalDemoNo)
                            .toString();
                    preventionEntries.add(new PreventionEntry(
                            id,
                            displayLabel,
                            String.valueOf(hdata.get("prevention_date")),
                            refusedIndicatorStyle(hdata.get("refused")),
                            "abnormal".equals(presult),
                            "Entered by: " + StringUtils.noNull((String) hdata.get("provider_name")),
                            com == null ? "" : com.trim(),
                            popupUrl));
                }

                String addPreventionUrl = LocalAddress.of("/prevention/ViewAddPreventionData")
                        .with("prevention", prevType)
                        .with("demographic_no", canonicalDemoNo)
                        .toString();

                cards.add(new TrackerCard(
                        true,
                        hidden,
                        measure,
                        StringUtils.noNull(displayName),
                        guideline,
                        "",
                        "",
                        "",
                        "",
                        "",
                        false,
                        "",
                        List.of(),
                        "",
                        "",
                        "",
                        "",
                        "",
                        false,
                        "",
                        false,
                        false,
                        "",
                        List.of(),
                        false,
                        "[]",
                        List.of(),
                        addPreventionUrl,
                        "addPreventionData" + Math.abs(prevType.hashCode()),
                        preventionUnreadable,
                        preventionEntries));
            }
        }
        return cards;
    }

    private List<CompletedEform> buildCompletedEforms(LoggedInInfo user, String canonicalDemoNo, String groupToView) {
        List<CompletedEform> result = new ArrayList<>();
        List<HashMap<String, ? extends Object>> eFormsCompleted =
                EFormUtil.listPatientEForms(user, EFormUtil.DATE, EFormUtil.CURRENT, canonicalDemoNo, groupToView);
        for (int i = 0; i < eFormsCompleted.size(); i++) {
            HashMap<String, ? extends Object> curForm = eFormsCompleted.get(i);
            String popupUrl = LocalAddress.of("/eform/efmshowform_data")
                    .with("fdid", String.valueOf(curForm.get("fdid")))
                    .with("appointment", "")
                    .toString();
            result.add(new CompletedEform(
                    String.valueOf(curForm.get("formName")),
                    String.valueOf(curForm.get("formSubject")),
                    String.valueOf(curForm.get("formDate")),
                    popupUrl,
                    "FormP" + i));
        }
        return result;
    }

    private List<EformTemplate> buildEformTemplates(LoggedInInfo user, String canonicalDemoNo, String groupToView) {
        List<EformTemplate> result = new ArrayList<>();
        List<HashMap<String, ? extends Object>> eForms =
                EFormUtil.listEFormsForLogin(user, "form_name", EFormUtil.CURRENT, groupToView);
        for (HashMap<String, ? extends Object> curForm : eForms) {
            String popupUrl = LocalAddress.of("/eform/efmformadd_data")
                    .with("fid", String.valueOf(curForm.get("fid")))
                    .with("demographic_no", canonicalDemoNo)
                    .toString();
            result.add(new EformTemplate(
                    String.valueOf(curForm.get("formName")),
                    String.valueOf(curForm.get("formSubject")),
                    popupUrl));
        }
        return result;
    }

    private String resolvePatientNameAge(LoggedInInfo user, String canonicalDemoNo) {
        Demographic demographic = demographicManager.getDemographic(user, canonicalDemoNo);
        if (demographic == null) {
            return "";
        }
        Locale locale = user.getLocale() != null ? user.getLocale() : Locale.getDefault();
        String age = UtilDateUtilities.calcAge(
                UtilDateUtilities.calcDate(
                        demographic.getYearOfBirth(),
                        demographic.getMonthOfBirth(),
                        demographic.getDateOfBirth()),
                locale);
        return StringUtils.noNull(demographic.getLastName()) + ", "
                + StringUtils.noNull(demographic.getFirstName()) + " "
                + StringUtils.noNull(demographic.getSex()) + " "
                + StringUtils.noNull(age);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static List<String> resolveOverdueMeasures(MeasurementInfo mi, MeasurementFlowSheet mFlowsheet) {
        List<?> raw = mi.getList();
        if (raw == null) {
            return List.of();
        }
        List<Object> recList = new ArrayList<>(raw);
        mFlowsheet.sortToCurrentOrder((ArrayList) recList);
        List<String> overdue = new ArrayList<>(recList.size());
        for (Object item : recList) {
            overdue.add(String.valueOf(item));
        }
        return overdue;
    }

    private ValidationRule resolveValidationRule(String inputType, String measuringInstruction) {
        try {
            List<MeasurementType> types = measurementTypeDao.findByTypeAndMeasuringInstruction(inputType, measuringInstruction);
            if (types == null || types.isEmpty()) {
                return ValidationRule.NONE;
            }
            Validations v = null;
            for (MeasurementType type : types) {
                Validations found = validationsDao.find(ConversionUtils.fromIntString(type.getValidation()));
                if (found != null) {
                    v = found;
                    break;
                }
            }
            if (v == null) {
                return ValidationRule.NONE;
            }
            String regExp = v.getRegularExp();
            Double maxValue = v.getMaxValue();
            Double minValue = v.getMinValue();
            String name = v.getName() == null ? "" : v.getName();

            if (regExp == null && maxValue != null && maxValue > 0) {
                return new ValidationRule(String.valueOf(minValue == null ? 0 : minValue), String.valueOf(maxValue), "");
            }
            if ("No Validations".equals(name)) {
                return ValidationRule.NONE;
            }
            if ("Numeric Value greater than or equal to 0".equals(name)) {
                return new ValidationRule("0", "", "");
            }
            if (regExp == null) {
                return ValidationRule.NONE;
            }
            return new ValidationRule("", "", regExp);
        } catch (Exception e) {
            logger.error("Error getting validation for Health Tracker {}", LogSafe.sanitize(inputType), e);
            return ValidationRule.NONE;
        }
    }

    private static int parseNumElements(String raw) {
        int numElementsToShow = Integer.MAX_VALUE;
        if (!raw.isEmpty()) {
            try {
                numElementsToShow = Integer.parseInt(raw);
            } catch (NumberFormatException e) {
                logger.debug("Health Tracker: ignoring non-numeric numEle");
            }
        }
        return numElementsToShow < 1 ? Integer.MAX_VALUE : numElementsToShow;
    }

    private static Date parseDate(String raw) {
        if (raw.isEmpty()) {
            return null;
        }
        try {
            return UtilDateUtilities.StringToDate(raw);
        } catch (Exception e) {
            return null;
        }
    }

    private static String refused(Object refusedFlag) {
        if ("1".equals(refusedFlag)) {
            return "Refused";
        }
        if ("2".equals(refusedFlag)) {
            return "Ineligible";
        }
        return "Completed";
    }

    private static String refusedIndicatorStyle(Object refusedFlag) {
        if ("1".equals(refusedFlag)) {
            return "background: #FFDDDD;";
        }
        if ("2".equals(refusedFlag)) {
            return "background: #FFCC24;";
        }
        return "";
    }

    private static String toJson(List<Map<String, String>> points) {
        try {
            return POINTS_MAPPER.writeValueAsString(points);
        } catch (Exception e) {
            logger.error("Could not serialize Health Tracker chart points", e);
            return "[]";
        }
    }

    static String cssColour(String colour) {
        if (colour == null) {
            return "";
        }
        String trimmed = colour.trim();
        return trimmed.matches("#[0-9A-Fa-f]{3,8}|[A-Za-z]{1,32}") ? trimmed : "";
    }

    private static Double numeric(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        try {
            return Double.valueOf(trimmed);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static List<SparklineSeries> buildSparkline(List<EctMeasurementsDataBean> alist, boolean bloodPressure) {
        List<List<Double>> series = new ArrayList<>();
        List<Double> systolic = new ArrayList<>();
        List<Double> diastolic = new ArrayList<>();
        for (int x = alist.size() - 1; x >= 0; x--) {
            String data = alist.get(x).getDataField();
            if (bloodPressure) {
                String[] parts = data == null ? new String[0] : data.split("/");
                systolic.add(parts.length > 0 ? numeric(parts[0]) : null);
                diastolic.add(parts.length > 1 ? numeric(parts[1]) : null);
            } else {
                systolic.add(numeric(data));
            }
        }
        series.add(systolic);
        if (bloodPressure) {
            series.add(diastolic);
        }

        double min = Double.MAX_VALUE;
        double max = -Double.MAX_VALUE;
        int points = 0;
        for (List<Double> line : series) {
            for (Double value : line) {
                if (value == null) {
                    continue;
                }
                min = Math.min(min, value);
                max = Math.max(max, value);
                points++;
            }
        }
        if (points < 2 || min > max) {
            return List.of();
        }
        double span = max - min;
        if (span == 0) {
            span = 1;
        }

        List<SparklineSeries> result = new ArrayList<>();
        for (int i = 0; i < series.size(); i++) {
            List<Double> line = series.get(i);
            StringBuilder path = new StringBuilder();
            for (int x = 0; x < line.size(); x++) {
                Double value = line.get(x);
                if (value == null) {
                    continue;
                }
                double px = line.size() < 2 ? SPARK_WIDTH : (double) x * SPARK_WIDTH / (line.size() - 1);
                double py = SPARK_HEIGHT - 1 - ((value - min) / span) * (SPARK_HEIGHT - 2);
                if (path.length() > 0) {
                    path.append(' ');
                }
                path.append(Math.round(px * 10) / 10.0).append(',').append(Math.round(py * 10) / 10.0);
            }
            if (path.length() > 0) {
                result.add(new SparklineSeries(SPARK_COLOURS[i % SPARK_COLOURS.length], path.toString()));
            }
        }
        return result;
    }

    private static String indicatorLabel(String indicationKey) {
        if (indicationKey == null) {
            return "";
        }
        String trimmed = indicationKey.trim();
        int space = trimmed.indexOf(' ');
        return space < 0 ? trimmed : trimmed.substring(0, space);
    }

    private static String conversionHint(String measurementType) {
        if ("WT".equals(measurementType)) {
            return "weight";
        }
        if ("HT".equals(measurementType)) {
            return "height";
        }
        if ("COUM".equals(measurementType)) {
            return "weeklyDose";
        }
        return "";
    }

    private static String inputHint(String measurementType, String validationName) {
        if (!conversionHint(measurementType).isEmpty()) {
            return "Double click to convert";
        }
        if ("BP".equals(measurementType)) {
            return "00/00 or 000/00";
        }
        return validationName == null ? "" : validationName;
    }

    private record SwitcherData(
            List<SwitcherEntry> diagnosed,
            List<SwitcherEntry> undiagnosed,
            boolean undiagnosedInUse,
            String dxCodeQueryString) { }

    private record ValidationRule(String min, String max, String pattern) {
        static final ValidationRule NONE = new ValidationRule("", "", "");
    }
}
