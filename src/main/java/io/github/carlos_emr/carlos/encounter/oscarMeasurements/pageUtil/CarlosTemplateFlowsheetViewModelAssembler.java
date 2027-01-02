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
 * Modifications by CARLOS Contributors, 2026: extracted view assembly from TemplateFlowSheet.jsp and TemplateFlowSheetPage.jspf.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.DrugReasonDao;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetDrugDao;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetDxDao;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.DrugReason;
import io.github.carlos_emr.carlos.commn.model.FlowSheetDrug;
import io.github.carlos_emr.carlos.dxresearch.bean.dxResearchBean;
import io.github.carlos_emr.carlos.dxresearch.bean.dxResearchBeanHandler;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.FlowSheetItem;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementInfo;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypeBeanHandler;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosTemplateFlowsheetViewModel.AllergyEntry;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosTemplateFlowsheetViewModel.AssociatedRxGroup;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosTemplateFlowsheetViewModel.CellEntry;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosTemplateFlowsheetViewModel.DxEntry;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosTemplateFlowsheetViewModel.FlowsheetRow;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosTemplateFlowsheetViewModel.LinkedDrugCourse;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosTemplateFlowsheetViewModel.LinkedDrugRow;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosTemplateFlowsheetViewModel.RxEntry;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosTemplateFlowsheetViewModel.Settings;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prevention.PreventionData;
import io.github.carlos_emr.carlos.prevention.PreventionTypeAliases;
import io.github.carlos_emr.carlos.prevention.dto.PreventionDateDTO;
import io.github.carlos_emr.carlos.prevention.dto.PreventionSourceUnavailableException;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.Vector;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Assembles {@link CarlosTemplateFlowsheetViewModel} for {@code TemplateFlowSheet.jsp}.
 *
 * @since 2026-12-31
 */
@Component
public class CarlosTemplateFlowsheetViewModelAssembler {

    private static final Logger logger = MiscUtils.getLogger();
    private static final int DX_ABBREV_LIMIT = 15;
    private static final int RX_ABBREV_LIMIT = 12;

    private final SecurityInfoManager securityInfoManager;
    private final FlowSheetDrugDao flowSheetDrugDao;
    private final FlowSheetDxDao flowSheetDxDao;
    private final DrugReasonDao drugReasonDao;
    private final DrugDao drugDao;
    private final DemographicManager demographicManager;
    private final EctMeasurementTypeBeanHandler measurementTypeBeanHandler;

    public CarlosTemplateFlowsheetViewModelAssembler(SecurityInfoManager securityInfoManager,
                                                     FlowSheetDrugDao flowSheetDrugDao,
                                                     FlowSheetDxDao flowSheetDxDao,
                                                     DrugReasonDao drugReasonDao,
                                                     @Qualifier("drugDao") DrugDao drugDao,
                                                     DemographicManager demographicManager,
                                                     EctMeasurementTypeBeanHandler measurementTypeBeanHandler) {
        this.securityInfoManager = securityInfoManager;
        this.flowSheetDrugDao = flowSheetDrugDao;
        this.flowSheetDxDao = flowSheetDxDao;
        this.drugReasonDao = drugReasonDao;
        this.drugDao = drugDao;
        this.demographicManager = demographicManager;
        this.measurementTypeBeanHandler = measurementTypeBeanHandler;
    }

    /**
     * Validates flowsheet access, loads decision-support rules, measurements, preventions,
     * linked drugs, diagnoses, allergies, and comments, and returns an immutable page model.
     *
     * @param request current HTTP request
     * @param user signed-in provider
     * @param mFlowsheet MeasurementFlowSheet resolved by the controller, or {@code null} when missing
     * @return immutable view model for {@code TemplateFlowSheet.jsp}
     * @throws ResponseStatusException 400 when patient ID or template is missing/invalid, 404 for unknown template
     * @throws SecurityException when the provider lacks {@code _flowsheet} read or patient record access
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public CarlosTemplateFlowsheetViewModel assemble(HttpServletRequest request,
                                                     LoggedInInfo user,
                                                     MeasurementFlowSheet mFlowsheet) {
        if (user == null || user.getLoggedInProviderNo() == null) {
            throw new SecurityException("missing required sec object (_flowsheet)");
        }
        String providerNo = user.getLoggedInProviderNo();
        String demographicNo = OscarRoleObjectPrivilege.canonicalizePositiveDemographicNo(
                request.getParameter("demographic_no"));
        String temp = request.getParameter("template");
        if (demographicNo == null || temp == null || temp.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }

        int patient = Integer.parseInt(demographicNo);
        if (!OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
                securityInfoManager, user, "_flowsheet", "_flowsheet." + temp, SecurityInfoManager.READ, demographicNo)
                || !securityInfoManager.isAllowedAccessToPatientRecord(user, patient)) {
            LogAction.addLog(providerNo, LogConst.NORIGHT + LogConst.READ, LogConst.CON_FLOWSHEET,
                    temp, request.getRemoteAddr(), demographicNo);
            throw new SecurityException("missing required sec object (_flowsheet)");
        }
        LogAction.addLog(providerNo, LogConst.READ, LogConst.CON_FLOWSHEET,
                temp, request.getRemoteAddr(), demographicNo);

        boolean canWriteFlowsheet = OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
                securityInfoManager, user, "_flowsheet", "_flowsheet." + temp, SecurityInfoManager.WRITE, demographicNo);
        boolean canWriteFlowsheetBase = securityInfoManager.hasPrivilege(user, "_flowsheet", SecurityInfoManager.WRITE, null);
        boolean canReadRx = securityInfoManager.hasPrivilege(user, "_rx", SecurityInfoManager.READ, null);

        String numEleParam = request.getParameter("numEle") == null ? "" : request.getParameter("numEle");
        int numElementsToShow = 4;
        int linkedDrugLimit = Integer.MAX_VALUE;
        if (!numEleParam.isEmpty()) {
            try {
                numElementsToShow = Integer.parseInt(numEleParam);
                if (numElementsToShow > 0) {
                    linkedDrugLimit = numElementsToShow;
                }
            } catch (Exception e) {
                logger.debug("might be ok, might no, not sure, some one else left this blank", e);
            }
        }

        String sdateParam = request.getParameter("sdate") == null ? "" : request.getParameter("sdate");
        String edateParam = request.getParameter("edate") == null ? "" : request.getParameter("edate");
        Date sdate = parseDate(sdateParam);
        Date edateRaw = parseDate(edateParam);
        Date edate = edateRaw == null ? null : UtilDateUtilities.endOfDay(edateRaw);

        String showParam = request.getParameter("show");
        boolean lastOnly = "lastOnly".equals(showParam);
        boolean onlyOverdue = "overdue".equals(showParam);
        boolean onlyOutOfRange = "outOfRange".equals(showParam);
        if (lastOnly) {
            linkedDrugLimit = 1;
        }

        if (mFlowsheet == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, temp + "Flowsheet not found");
        }

        MeasurementInfo mi = new MeasurementInfo(demographicNo);
        mi.getMeasurements(new ArrayList<>(mFlowsheet.getMeasurementList()));
        mi.getPreventions(user, mFlowsheet);
        try {
            mFlowsheet.getMessages(mi);
        } catch (Exception e) {
            logger.error("Error getting messages for flowsheet ", e);
        }

        List<MeasurementFlowSheet.DisplayedItem> measurements = mFlowsheet.getDisplayedItems(mi, measurementTypeBeanHandler);
        ArrayList recList = mi.getList();
        mFlowsheet.sortToCurrentOrder(recList);

        String flowsheetName = io.github.carlos_emr.carlos.util.StringUtils.noNull(mFlowsheet.getDisplayName());
        List<String> warnings = copyStrings(mi.getWarnings());
        List<String> recommendations = copyStrings(mi.getRecommendations());
        List<String> comments = new ArrayList<>();

        String[] selected = request.getParameterValues("selectedMeasurement");
        List<String> selectedCodes = selected == null ? null : Arrays.asList(selected);
        String legacy = request.getParameter("selectedItems");
        List<String> selectedLabels = legacy == null ? null : Arrays.asList(legacy.split(","));

        List<FlowsheetRow> rows = new ArrayList<>();
        List<String> addAllMeasurements = new ArrayList<>();
        buildRows(measurements, mFlowsheet, mi, user, demographicNo, patient, temp,
                selectedCodes, selectedLabels, onlyOverdue, onlyOutOfRange, lastOnly,
                numElementsToShow, sdate, edate, rows, addAllMeasurements, comments);

        List<LinkedDrugRow> linkedDrugRows = buildLinkedDrugRows(temp, patient, linkedDrugLimit, sdate, edate);

        boolean medical = mFlowsheet.isMedical();
        List<DxEntry> dxList = medical ? buildDxList(temp, demographicNo, patient) : List.of();
        List<RxEntry> rxList = medical && canReadRx ? buildRxList(temp, patient) : List.of();
        List<AllergyEntry> allergyList = medical && canReadRx ? buildAllergyList(user, patient) : List.of();

        boolean showAssociatedRx = "diab2".equals(temp) || "chf".equals(temp);
        List<AssociatedRxGroup> associatedRxGroups = showAssociatedRx
                ? buildAssociatedRxGroups(temp, patient)
                : List.of();

        String addAllWindowName = "addMeasurementData" + Math.abs("ADDTHEMALL".hashCode());
        LocalAddress addAllAddress = LocalAddress.of("/encounter/oscarMeasurements/ViewAddMeasurementData")
                .with("demographic_no", demographicNo)
                .with("template", temp);
        for (String m : addAllMeasurements) {
            addAllAddress.with("measurement", m);
        }

        LocalAddress addOverdueAddress = LocalAddress.of("/encounter/oscarMeasurements/ViewAddMeasurementData")
                .with("demographic_no", demographicNo);
        for (Object overdue : recList) {
            addOverdueAddress.with("measurement", String.valueOf(overdue));
        }
        addOverdueAddress.with("template", temp);

        String addBmiUrl = LocalAddress.of("/encounter/oscarMeasurements/ViewAddMeasurementData")
                .with("demographic_no", demographicNo)
                .with("measurement", "WT")
                .with("measurement", "HT")
                .with("measurement", "BMI")
                .with("template", temp)
                .toString();

        String baseFlowsheetUrl = LocalAddress.of("/encounter/oscarMeasurements/ViewTemplateFlowSheet")
                .with("demographic_no", demographicNo)
                .with("template", temp)
                .toString();
        String lastOnlyUrl = LocalAddress.of(baseFlowsheetUrl).with("show", "lastOnly").toString();
        String outOfRangeUrl = LocalAddress.of(baseFlowsheetUrl).with("show", "outOfRange").toString();
        String overdueUrl = LocalAddress.of(baseFlowsheetUrl).with("show", "overdue").toString();
        String customPrintUrl = LocalAddress.of("/encounter/oscarMeasurements/ViewTemplateFlowSheetPrint")
                .with("demographic_no", demographicNo)
                .with("template", temp)
                .toString();

        String patientNameAge = resolvePatientNameAge(user, demographicNo);
        String topHtml = io.github.carlos_emr.carlos.util.StringUtils.noNull(mFlowsheet.getTopHTMLStream());

        Settings settings = new Settings(request.getContextPath() + baseFlowsheetUrl, demographicNo, canWriteFlowsheet);

        return new CarlosTemplateFlowsheetViewModel(
                demographicNo,
                temp,
                flowsheetName,
                patientNameAge,
                numEleParam,
                sdateParam,
                edateParam,
                lastOnlyUrl,
                outOfRangeUrl,
                overdueUrl,
                baseFlowsheetUrl,
                customPrintUrl,
                !recList.isEmpty(),
                canWriteFlowsheet,
                canWriteFlowsheetBase,
                canReadRx,
                medical,
                addAllAddress.toString(),
                addAllWindowName,
                addOverdueAddress.toString(),
                addBmiUrl,
                dxList,
                rxList,
                allergyList,
                warnings,
                recommendations,
                topHtml,
                rows,
                linkedDrugRows,
                showAssociatedRx,
                associatedRxGroups,
                comments,
                settings);
    }

    private void buildRows(List<MeasurementFlowSheet.DisplayedItem> measurements,
                           MeasurementFlowSheet mFlowsheet,
                           MeasurementInfo mi,
                           LoggedInInfo user,
                           String demographicNo,
                           int patient,
                           String temp,
                           List<String> selectedCodes,
                           List<String> selectedLabels,
                           boolean onlyOverdue,
                           boolean onlyOutOfRange,
                           boolean lastOnly,
                           int numElementsToShow,
                           Date sdate,
                           Date edate,
                           List<FlowsheetRow> rows,
                           List<String> addAllMeasurements,
                           List<String> comments) {
        int num = lastOnly ? 1 : numElementsToShow;

        for (MeasurementFlowSheet.DisplayedItem displayed : measurements) {
            String measure = displayed.id();
            Map<String, String> h2 = mFlowsheet.getMeasurementFlowSheetInfo(measure);
            FlowSheetItem item = mFlowsheet.getFlowSheetItem(measure);

            boolean hideRow = item.isHide()
                    || (onlyOverdue && !mi.hasRecommendation(measure) && !mi.hasWarning(measure));

            if (h2.get("measurement_type") != null) {
                String prevName = displayed.displayName();
                String rowHeading = displayed.rowHeading(item);
                List<EctMeasurementsDataBean> alist = mi.getMeasurementData(measure);
                if (alist == null) {
                    alist = List.of();
                }

                String headerColour = "";
                if (mi.hasRecommendation(measure)) {
                    headerColour = CarlosHealthTrackerViewModelAssembler.cssColour(mFlowsheet.getRecommendationColour());
                } else if (mi.hasWarning(measure)) {
                    headerColour = CarlosHealthTrackerViewModelAssembler.cssColour(mFlowsheet.getWarningColour());
                }
                String headerStyle = headerColour.isEmpty() ? "" : "background-color: " + headerColour;

                if (selectedCodes != null ? !selectedCodes.contains(measure)
                        : selectedLabels != null && !selectedLabels.contains(prevName)) {
                    hideRow = true;
                }

                boolean graphable = "yes".equals(h2.get("graphable"));
                boolean hasGraphPlot = graphable && alist.size() > 1;
                String graphUrl = LocalAddress.of("/encounter/GraphMeasurements")
                        .with("demographic_no", demographicNo)
                        .with("type", measure)
                        .toString();
                String addMeasurementUrl = LocalAddress.of("/encounter/oscarMeasurements/ViewAddMeasurementData")
                        .with("measurement", measure)
                        .with("demographic_no", demographicNo)
                        .with("template", temp)
                        .toString();

                List<CellEntry> entries = new ArrayList<>();
                int k = 0;
                String valueName = io.github.carlos_emr.carlos.util.StringUtils.noNull(h2.get("value_name"));
                for (EctMeasurementsDataBean mdb : alist) {
                    mFlowsheet.runRulesForMeasurement(user, mdb);
                    String value = String.valueOf(mdb.getDataField());
                    Date itDate = mdb.getDateObservedAsDate();
                    String dateText = String.valueOf(UtilDateUtilities.DateToString(itDate));
                    String id = String.valueOf(mdb.getId());

                    boolean hidden = false;
                    boolean passesDateFilter = true;
                    if (sdate != null && itDate != null && itDate.before(sdate)) {
                        passesDateFilter = false;
                        hidden = true;
                    }
                    if (edate != null && itDate != null && itDate.after(edate)) {
                        passesDateFilter = false;
                        hidden = true;
                    }
                    if (passesDateFilter) {
                        k++;
                        if (k > num) {
                            hidden = true;
                        }
                    }

                    String safeIndColour = mdb.getIndicationColour() == null
                            ? "" : CarlosHealthTrackerViewModelAssembler.cssColour(
                                    mFlowsheet.getIndicatorColour(mdb.getIndicationColour()));
                    String cellStyle = safeIndColour.isEmpty() ? "" : "background-color:" + safeIndColour;
                    if (onlyOutOfRange && cellStyle.isEmpty()) {
                        hidden = true;
                    }

                    String com = mdb.getComments();
                    boolean hasComment = !hideRow && !hidden && StringUtils.isNotBlank(com);
                    int footnoteIndex = 0;
                    if (hasComment) {
                        comments.add(com);
                        footnoteIndex = comments.size();
                    }

                    String popupUrl = LocalAddress.of("/encounter/oscarMeasurements/ViewAddMeasurementData")
                            .with("measurement", measure)
                            .with("id", id)
                            .with("demographic_no", demographicNo)
                            .with("template", temp)
                            .toString();
                    String sourceLabUrl = mdb.getSourceLabNo() == null ? ""
                            : LocalAddress.of("/lab/CA/ALL/ViewLabDisplay")
                                    .with("segmentID", mdb.getSourceLabNo())
                                    .toString();
                    String tooltipBody = io.github.carlos_emr.carlos.util.StringUtils.noNull(com)
                            + "\nEntered By:" + io.github.carlos_emr.carlos.util.StringUtils.noNull(mdb.getProviderFirstName())
                            + " " + io.github.carlos_emr.carlos.util.StringUtils.noNull(mdb.getProviderLastName());

                    entries.add(new CellEntry(
                            hidden,
                            popupUrl,
                            "addMeasurementData",
                            cellStyle,
                            value + " -- Date:" + dateText,
                            tooltipBody,
                            valueName + ": " + value,
                            dateText + " " + mdb.getNumMonthSinceObserved() + "M",
                            footnoteIndex,
                            sourceLabUrl));
                }

                rows.add(new FlowsheetRow(
                        false,
                        hideRow,
                        measure,
                        rowHeading,
                        rowHeading,
                        joinTooltipWarnings(mi.getWarning(measure), mi.getRecommendation(measure)),
                        io.github.carlos_emr.carlos.util.StringUtils.noNull(h2.get("guideline")),
                        headerStyle,
                        graphable,
                        hasGraphPlot,
                        graphUrl,
                        addMeasurementUrl,
                        "addMeasurementData" + Math.abs(prevName.hashCode()),
                        "",
                        false,
                        entries));
                addAllMeasurements.add(measure);
            } else {
                if (hideRow || onlyOutOfRange || selectedCodes != null || selectedLabels != null) {
                    continue;
                }
                String prevType = io.github.carlos_emr.carlos.util.StringUtils.noNull(h2.get("prevention_type"));
                List<Map<String, Object>> alist;
                boolean preventionUnreadable = false;
                try {
                    alist = PreventionData.getPreventionData(user, prevType, patient);
                    Collections.reverse(alist);
                } catch (PreventionSourceUnavailableException unavailable) {
                    alist = new ArrayList<>();
                    preventionUnreadable = true;
                    PreventionData.logUnreadable("flowsheet", patient);
                }

                List<CellEntry> entries = new ArrayList<>();
                int prevCount = 0;
                for (Map<String, Object> hdata : alist) {
                    boolean hidden = false;
                    Date prevDate = (Date) hdata.get("prevention_date_asDate");
                    boolean passesDateFilter = true;
                    if (sdate != null && prevDate != null && prevDate.before(sdate)) {
                        passesDateFilter = false;
                        hidden = true;
                    }
                    if (edate != null && prevDate != null && prevDate.after(edate)) {
                        passesDateFilter = false;
                        hidden = true;
                    }
                    if (passesDateFilter) {
                        prevCount++;
                        if (prevCount > num) {
                            hidden = true;
                        }
                    }
                    Object preventionDateInfo = hdata.get("prevention_date_info");
                    if (preventionDateInfo instanceof PreventionDateDTO dto && !dto.isExact()) {
                        hidden = false;
                    }
                    String id = String.valueOf(hdata.get("id"));
                    String com = !hidden ? PreventionData.getPreventionComment(id) : null;
                    int footnoteIndex = 0;
                    if (com != null) {
                        comments.add(com);
                        footnoteIndex = comments.size();
                    }
                    String age = String.valueOf(hdata.get("age"));
                    String preventionDate = String.valueOf(hdata.get("prevention_date"));
                    String popupUrl = LocalAddress.of("/prevention/ViewAddPreventionData")
                            .with("id", id)
                            .with("demographic_no", demographicNo)
                            .toString();

                    entries.add(new CellEntry(
                            hidden,
                            popupUrl,
                            "addPreventionData",
                            refusedStyle(hdata.get("refused")),
                            age + " -- Date:" + preventionDate,
                            io.github.carlos_emr.carlos.util.StringUtils.noNull(com),
                            "Age: " + age,
                            "Date: " + preventionDate,
                            footnoteIndex,
                            ""));
                }

                String addPreventionUrl = LocalAddress.of("/prevention/ViewAddPreventionData")
                        .with("prevention", prevType)
                        .with("demographic_no", demographicNo)
                        .toString();
                String displayName = io.github.carlos_emr.carlos.util.StringUtils.noNull(h2.get("display_name"));

                rows.add(new FlowsheetRow(
                        true,
                        false,
                        measure,
                        displayName,
                        displayName,
                        joinTooltipWarnings(mi.getWarning(measure), mi.getRecommendation(measure)),
                        io.github.carlos_emr.carlos.util.StringUtils.noNull(h2.get("guideline")),
                        "",
                        false,
                        false,
                        "",
                        addPreventionUrl,
                        "addPreventionData" + Math.abs(prevType.hashCode()),
                        PreventionTypeAliases.current(prevType),
                        preventionUnreadable,
                        entries));
            }
        }
    }

    private List<DxEntry> buildDxList(String temp, String demographicNo, int patient) {
        dxResearchBeanHandler dxResearchBeanHand = new dxResearchBeanHandler(demographicNo);
        Vector<dxResearchBean> patientDx = dxResearchBeanHand.getDxResearchBeanVector();
        HashMap<String, String> dxMap = flowSheetDxDao.getFlowSheetDxMap(temp, patient);
        List<DxEntry> result = new ArrayList<>();
        if (patientDx == null) {
            return result;
        }
        for (dxResearchBean code : patientDx) {
            String desc = io.github.carlos_emr.carlos.util.StringUtils.noNull(code.getDescription());
            String abbreviated = StringUtils.abbreviate(desc, DX_ABBREV_LIMIT);
            String pDx = dxMap.get(code.getType() + "" + code.getDxSearchCode());
            result.add(new DxEntry(desc, abbreviated, code.getDxSearchCode(), code.getType(), pDx != null));
        }
        return result;
    }

    private List<RxEntry> buildRxList(String temp, int patient) {
        RxPrescriptionData.Prescription[] arr =
                new RxPrescriptionData().getCurrentUniquePrescriptionsByPatient(patient);
        Set<String> linkedAtcCodes = new HashSet<>();
        for (FlowSheetDrug linkedDrug : flowSheetDrugDao.getFlowSheetDrugs(temp, patient)) {
            linkedAtcCodes.add(linkedDrug.getAtcCode());
        }
        List<RxEntry> result = new ArrayList<>();
        if (arr == null) {
            return result;
        }
        for (RxPrescriptionData.Prescription rx : arr) {
            String rxD = Objects.toString(rx.getRxDate(), "");
            String rxP = io.github.carlos_emr.carlos.util.StringUtils.noNull(rx.getFullOutLine()).replace(';', ' ');
            if (rx.getEndDate() != null) {
                rxP += "   " + rx.getEndDate();
            }
            String rxAtc = rx.getAtcCode();
            boolean linked = rxAtc != null && linkedAtcCodes.contains(rxAtc);
            boolean linkable = !linked && rxAtc != null && !rxAtc.isBlank();
            result.add(new RxEntry(rxD + " - " + rxP, StringUtils.abbreviate(rxP, RX_ABBREV_LIMIT),
                    rxAtc == null ? "" : rxAtc, linked, linkable));
        }
        return result;
    }

    private List<AllergyEntry> buildAllergyList(LoggedInInfo user, int patient) {
        RxPatientData.Patient rxPatient = RxPatientData.getPatient(user, patient);
        if (rxPatient == null) {
            return List.of();
        }
        Allergy[] allergies = rxPatient.getActiveAllergies();
        if (allergies == null) {
            return List.of();
        }
        List<AllergyEntry> result = new ArrayList<>(allergies.length);
        for (Allergy allergy : allergies) {
            String entryDate = String.valueOf(allergy.getEntryDate());
            String desc = io.github.carlos_emr.carlos.util.StringUtils.noNull(allergy.getDescription());
            result.add(new AllergyEntry(entryDate + " - " + desc, StringUtils.abbreviate(desc, RX_ABBREV_LIMIT)));
        }
        return result;
    }

    private List<LinkedDrugRow> buildLinkedDrugRows(String temp, int patient, int linkedDrugLimit, Date sdate, Date edate) {
        List<LinkedDrugRow> result = new ArrayList<>();
        RxPrescriptionData prescriptData = new RxPrescriptionData();
        List<FlowSheetDrug> atcCodes = flowSheetDrugDao.getFlowSheetDrugs(temp, patient);
        for (FlowSheetDrug fsd : atcCodes) {
            RxPrescriptionData.Prescription[] arr = prescriptData.getPrescriptionScriptsByPatientATC(patient, fsd.getAtcCode());
            if (arr == null || arr.length == 0) {
                continue;
            }
            if (linkedDrugLimit != Integer.MAX_VALUE) {
                Arrays.sort(arr, Comparator.comparing(RxPrescriptionData.Prescription::getRxDate,
                        Comparator.nullsLast(Comparator.reverseOrder())));
            }
            List<LinkedDrugCourse> courses = new ArrayList<>();
            int coursesShown = 0;
            for (RxPrescriptionData.Prescription pres : arr) {
                if (coursesShown == linkedDrugLimit) {
                    break;
                }
                Date start = pres.getRxDate();
                if (start != null && ((sdate != null && start.before(sdate)) || (edate != null && start.after(edate)))) {
                    continue;
                }
                coursesShown++;
                courses.add(new LinkedDrugCourse(
                        io.github.carlos_emr.carlos.util.StringUtils.noNull(pres.getBrandName()),
                        Objects.toString(pres.getRxDate(), "")));
            }
            result.add(new LinkedDrugRow(io.github.carlos_emr.carlos.util.StringUtils.noNull(arr[0].getGenericName()), courses));
        }
        return result;
    }

    private List<AssociatedRxGroup> buildAssociatedRxGroups(String temp, int patient) {
        String code = "diab2".equals(temp) ? "250" : "428";
        List<DrugReason> reasons = drugReasonDao.getReasonsByIcd9CodeAndDemographicNo(code, patient);
        if (reasons == null || reasons.isEmpty()) {
            return List.of();
        }
        Map<String, Drug> uniqueDrugs = new HashMap<>();
        List<Drug> allDrugs = new ArrayList<>();
        for (DrugReason reason : reasons) {
            Drug d = drugDao.find(reason.getDrugId());
            if (d == null) {
                continue;
            }
            allDrugs.add(d);
            if (!StringUtils.isEmpty(d.getRegionalIdentifier())) {
                uniqueDrugs.put(d.getRegionalIdentifier(), d);
            } else if (!StringUtils.isEmpty(d.getCustomName())) {
                uniqueDrugs.put(d.getCustomName(), d);
            }
        }
        List<AssociatedRxGroup> groups = new ArrayList<>();
        for (String key : uniqueDrugs.keySet()) {
            List<Drug> thisDrug = new ArrayList<>();
            for (Drug d : allDrugs) {
                if ((d.getRegionalIdentifier() != null && key.equals(d.getRegionalIdentifier()))
                        || (d.getCustomName() != null && key.equals(d.getCustomName()))) {
                    thisDrug.add(d);
                }
            }
            if (thisDrug.isEmpty()) {
                continue;
            }
            Drug first = thisDrug.get(0);
            String drugName = first.getBrandName() != null ? first.getBrandName()
                    : io.github.carlos_emr.carlos.util.StringUtils.noNull(first.getCustomName());
            thisDrug.sort(Drug.START_DATE_COMPARATOR);
            Collections.reverse(thisDrug);
            List<String> rxDates = new ArrayList<>(thisDrug.size());
            for (Drug d : thisDrug) {
                rxDates.add(String.valueOf(d.getRxDate()));
            }
            groups.add(new AssociatedRxGroup(drugName, rxDates));
        }
        return groups;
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
        return io.github.carlos_emr.carlos.util.StringUtils.noNull(demographic.getLastName()) + ", "
                + io.github.carlos_emr.carlos.util.StringUtils.noNull(demographic.getFirstName()) + " "
                + io.github.carlos_emr.carlos.util.StringUtils.noNull(demographic.getSex()) + " "
                + io.github.carlos_emr.carlos.util.StringUtils.noNull(age);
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

    private static List<String> copyStrings(List<?> items) {
        if (items == null || items.isEmpty()) {
            return List.of();
        }
        List<String> result = new ArrayList<>(items.size());
        for (Object item : items) {
            result.add(String.valueOf(item));
        }
        return result;
    }

    private static String refusedStyle(Object re) {
        if ("1".equals(re)) {
            return "background: #FFDDDD;";
        }
        if ("2".equals(re)) {
            return "background: #FFCC24;";
        }
        return "";
    }

    private static String joinTooltipWarnings(String warning, String recommendation) {
        StringBuilder sb = new StringBuilder();
        if (warning != null && !warning.isEmpty()) {
            sb.append(warning);
        }
        if (recommendation != null && !recommendation.isEmpty()) {
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(recommendation);
        }
        return sb.toString();
    }
}
