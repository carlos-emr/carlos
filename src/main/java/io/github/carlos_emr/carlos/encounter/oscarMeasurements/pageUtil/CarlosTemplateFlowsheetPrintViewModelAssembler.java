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
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetDrugDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.FlowSheetDrug;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.FlowSheetItem;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementInfo;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypeBeanHandler;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosTemplateFlowsheetPrintViewModel.DrugEntry;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosTemplateFlowsheetPrintViewModel.DrugRow;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosTemplateFlowsheetPrintViewModel.ItemEntry;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosTemplateFlowsheetPrintViewModel.ItemRow;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosTemplateFlowsheetPrintViewModel.Settings;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prevention.PreventionData;
import io.github.carlos_emr.carlos.prevention.dto.PreventionDateDTO;
import io.github.carlos_emr.carlos.prevention.dto.PreventionSourceUnavailableException;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Assembles {@link CarlosTemplateFlowsheetPrintViewModel} for {@code TemplateFlowSheetPrint.jsp}.
 *
 * @since 2027-01-02
 */
@Component
public class CarlosTemplateFlowsheetPrintViewModelAssembler {

    private static final Set<String> HANDOUT_ITEMS = Set.of(
            "FGLC", "A1C", "TCHD", "LDL", "HDL", "TG", "BP", "ACR", "SCR",
            "EYEE", "FTE", "FTLS", "WT", "WC", "SMCD");

    private final FlowSheetDrugDao flowSheetDrugDao;
    private final DemographicManager demographicManager;
    private final EctMeasurementTypeBeanHandler measurementTypeBeanHandler;

    /**
     * Creates the flowsheet print view model assembler.
     *
     * @param flowSheetDrugDao           FlowSheetDrugDao for ATC drug items attached to the flowsheet
     * @param demographicManager         DemographicManager for formatting the patient name and age label
     * @param measurementTypeBeanHandler EctMeasurementTypeBeanHandler for resolving displayed measurement labels
     */
    public CarlosTemplateFlowsheetPrintViewModelAssembler(
            FlowSheetDrugDao flowSheetDrugDao,
            DemographicManager demographicManager,
            EctMeasurementTypeBeanHandler measurementTypeBeanHandler) {
        this.flowSheetDrugDao = flowSheetDrugDao;
        this.demographicManager = demographicManager;
        this.measurementTypeBeanHandler = measurementTypeBeanHandler;
    }

    /**
     * Builds the view model for the Custom Print page and its preview sheet.
     *
     * @param request       HttpServletRequest current request
     * @param user          LoggedInInfo authenticated caller
     * @param demographicNo canonical positive demographic number string
     * @param mFlowsheet    MeasurementFlowSheet resolved by the controller, or {@code null} when missing/unknown
     * @return CarlosTemplateFlowsheetPrintViewModel immutable view model
     * @throws ResponseStatusException with 400 on malformed numeric/visit parameters or 404 when the template is missing/unknown
     */
    public CarlosTemplateFlowsheetPrintViewModel assemble(HttpServletRequest request,
                                                          LoggedInInfo user,
                                                          String demographicNo,
                                                          MeasurementFlowSheet mFlowsheet) {
        CarlosHealthTrackerReturn trackerReturn = CarlosHealthTrackerReturn.fromRequest(request);
        String templateName = request.getParameter("template");
        if (templateName == null || templateName.isBlank()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }

        int patientId = parsePositiveInt(demographicNo);
        if (mFlowsheet == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }

        boolean printView = request.getParameter("printView") != null;
        boolean handoutPreset = request.getParameter("patientHandout") != null;
        String showParam = request.getParameter("show");
        boolean lastOnly = "lastOnly".equals(showParam);
        boolean outOfRange = "outOfRange".equals(showParam);
        String viewMode = (lastOnly || outOfRange) ? showParam : "";
        String activeView = lastOnly ? "lastOnly" : (outOfRange ? "outOfRange" : "all");
        Integer defaultLimit = parseOptionalInt(request.getParameter("num"));

        Map<String, Object> forPrint = parsePrintSelections(request);
        boolean ownChoice = forPrint.values().stream().anyMatch(choice -> !"all".equals(choice));

        MeasurementInfo mi = new MeasurementInfo(demographicNo);
        // Decision support reads every item, hidden ones included, so hidden items with readings
        // are not reported as never recorded. Display uses the displayed list.
        mi.getMeasurements(new ArrayList<>(mFlowsheet.getMeasurementList()));
        mi.getPreventions(user, mFlowsheet);
        try {
            mFlowsheet.getMessages(mi);
        } catch (Exception ignored) {
            // Preserve legacy behavior when decision support rules fail to evaluate.
        }
        List<MeasurementFlowSheet.DisplayedItem> measurements = mFlowsheet.getDisplayedItems(mi, measurementTypeBeanHandler);

        List<String> comments = new ArrayList<>();
        List<ItemRow> itemRows = buildItemRows(
                user, demographicNo, patientId, templateName, mFlowsheet, mi, measurements,
                forPrint, printView, handoutPreset, lastOnly, outOfRange, defaultLimit, comments);
        List<DrugRow> drugRows = buildDrugRows(
                patientId, templateName, forPrint, printView, lastOnly, defaultLimit);

        List<String> warnings = mi.getWarnings() == null ? List.of() : mi.getWarnings();
        List<String> recommendations = mi.getRecommendations() == null ? List.of() : mi.getRecommendations();
        boolean showComments = !printView || "print".equals(request.getParameter("print-comments-chk"));
        boolean showRecommendations = !printView || "print".equals(request.getParameter("print-recommendation-chk"));

        LocalAddress backBase = LocalAddress.of(trackerReturn.fromTracker()
                        ? "/encounter/oscarMeasurements/ViewHealthTracker"
                        : "/encounter/oscarMeasurements/ViewTemplateFlowSheet")
                .with("demographic_no", demographicNo)
                .with("template", templateName);
        String backUrl = trackerReturn.appendVisitQuery(backBase);

        String allUrl = trackerReturn.appendQuery(LocalAddress.of("/encounter/oscarMeasurements/ViewTemplateFlowSheetPrint")
                .with("demographic_no", demographicNo)
                .with("template", templateName));
        String lastOnlyUrl = allUrl + "&show=lastOnly";
        String outOfRangeUrl = allUrl + "&show=outOfRange";

        return new CarlosTemplateFlowsheetPrintViewModel(
                demographicNo,
                templateName,
                StringUtils.defaultString(mFlowsheet.getDisplayName()),
                formatPatientNameAge(demographicManager, user, demographicNo),
                printView,
                viewMode,
                lastOnly,
                outOfRange,
                ownChoice,
                UtilDateUtilities.getToday("yyyy-MM-dd"),
                trackerReturn,
                backUrl,
                allUrl,
                lastOnlyUrl,
                outOfRangeUrl,
                itemRows,
                drugRows,
                comments,
                warnings,
                recommendations,
                false,
                showComments,
                showRecommendations,
                new Settings(activeView));
    }

    private List<ItemRow> buildItemRows(
            LoggedInInfo user,
            String demographicNo,
            int patientId,
            String templateName,
            MeasurementFlowSheet mFlowsheet,
            MeasurementInfo mi,
            List<MeasurementFlowSheet.DisplayedItem> measurements,
            Map<String, Object> forPrint,
            boolean printView,
            boolean handoutPreset,
            boolean lastOnly,
            boolean outOfRange,
            Integer defaultLimit,
            List<String> comments) {
        List<ItemRow> rows = new ArrayList<>();
        for (MeasurementFlowSheet.DisplayedItem displayed : measurements) {
            String measure = displayed.id();
            Map<String, String> h2 = mFlowsheet.getMeasurementFlowSheetInfo(measure);
            FlowSheetItem item = mFlowsheet.getFlowSheetItem(measure);
            if (h2 == null || item == null) {
                continue;
            }
            boolean selected = handoutPreset && HANDOUT_ITEMS.contains(measure);
            boolean sectionHidden = item.isHide() || (forPrint.get(measure) == null && printView);
            Object selection = forPrint.get(measure);

            if (h2.get("measurement_type") != null) {
                String rowHeading = displayed.rowHeading(item);
                String valueName = String.valueOf(h2.get("value_name"));
                List<EctMeasurementsDataBean> alist = mi.getMeasurementData(measure);
                List<ItemEntry> entries = new ArrayList<>();
                int shownCount = 0;
                for (EctMeasurementsDataBean mdb : alist) {
                    mFlowsheet.runRulesForMeasurement(user, mdb);
                    String com = mdb.getComments();
                    int commentNumber = 0;
                    if (com != null && !com.trim().isEmpty()) {
                        comments.add(com);
                        commentNumber = comments.size();
                    }

                    boolean hidden = false;
                    int limit = defaultLimit != null ? defaultLimit : 1000;
                    if (lastOnly) {
                        limit = 1;
                    }
                    if (selection instanceof Integer chosenCount) {
                        limit = chosenCount;
                    } else if (selection instanceof DateRange range) {
                        // The period chosen for the item replaces Last Only.
                        limit = alist.size();
                        Date itDate = mdb.getDateObservedAsDate();
                        if (isOutsideRange(itDate, range)) {
                            hidden = true;
                        }
                    }

                    String clinicalFlag = mdb.getIndicationColour();
                    boolean flagged = clinicalFlag != null && !clinicalFlag.isBlank();
                    String bgColour = flagged ? cssColour(mFlowsheet.getIndicatorColour(clinicalFlag)) : "";
                    if (outOfRange && !flagged) {
                        hidden = true;
                    }
                    // Only a value that is still shown uses up the number to show.
                    if (!hidden && ++shownCount > limit) {
                        hidden = true;
                    }

                    String popupUrl = LocalAddress.of("/encounter/oscarMeasurements/ViewAddMeasurementData")
                            .with("measurement", measure)
                            .with("id", String.valueOf(mdb.getId()))
                            .with("demographic_no", demographicNo)
                            .with("template", templateName)
                            .toString();
                    String titleText = "Entered By: "
                            + StringUtils.defaultString(mdb.getProviderFirstName()) + " "
                            + StringUtils.defaultString(mdb.getProviderLastName());
                    entries.add(new ItemEntry(
                            hidden,
                            popupUrl,
                            bgColour,
                            titleText,
                            String.valueOf(mdb.getDataField()),
                            String.valueOf(mdb.getDateObserved()),
                            String.valueOf(mdb.getNumMonthSinceObserved()),
                            commentNumber,
                            "",
                            ""));
                }
                rows.add(new ItemRow(
                        measure, true, sectionHidden, selected, rowHeading,
                        StringUtils.defaultString(h2.get("display_name")),
                        StringUtils.defaultString(h2.get("guideline")),
                        valueName, false, entries));
            } else {
                String prevType = h2.get("prevention_type");
                ArrayList<Map<String, Object>> alist;
                boolean preventionUnreadable = false;
                try {
                    alist = PreventionData.getPreventionData(user, prevType, patientId);
                    Collections.reverse(alist);
                } catch (PreventionSourceUnavailableException unavailable) {
                    alist = new ArrayList<>();
                    preventionUnreadable = true;
                    PreventionData.logUnreadable("flowsheet print", patientId);
                }

                List<ItemEntry> entries = new ArrayList<>();
                for (int k = 0; k < alist.size(); k++) {
                    Map<String, Object> hdata = alist.get(k);
                    String idStr = String.valueOf(hdata.get("id"));
                    String com = PreventionData.getPreventionComment(idStr);
                    int commentNumber = 0;
                    if (com != null) {
                        comments.add(com);
                        commentNumber = comments.size();
                    } else {
                        com = "";
                    }

                    boolean hidden = false;
                    int limit = defaultLimit != null ? defaultLimit : 1000;
                    if (lastOnly) {
                        limit = 1;
                    }
                    if (selection instanceof Integer chosenCount) {
                        limit = chosenCount;
                    } else if (selection instanceof DateRange range) {
                        Date itDate = (Date) hdata.get("prevention_date_asDate");
                        if (isOutsideRange(itDate, range)) {
                            hidden = true;
                        }
                    }
                    if (k >= limit) {
                        hidden = true;
                    }
                    Object preventionDateInfo = hdata.get("prevention_date_info");
                    if (preventionDateInfo instanceof PreventionDateDTO dto && !dto.isExact()) {
                        hidden = false;
                    }

                    String popupUrl = LocalAddress.of("/prevention/ViewAddPreventionData")
                            .with("id", idStr)
                            .with("demographic_no", demographicNo)
                            .toString();
                    String age = String.valueOf(hdata.get("age"));
                    String prevDate = String.valueOf(hdata.get("prevention_date"));
                    entries.add(new ItemEntry(
                            hidden,
                            popupUrl,
                            refusedColour(hdata.get("refused")),
                            "",
                            age,
                            prevDate,
                            "",
                            commentNumber,
                            age + " -- Date:" + prevDate,
                            com));
                }
                rows.add(new ItemRow(
                        measure, false, sectionHidden, selected, "",
                        String.valueOf(h2.get("display_name")),
                        String.valueOf(h2.get("guideline")),
                        "", preventionUnreadable, entries));
            }
        }
        return rows;
    }

    private List<DrugRow> buildDrugRows(
            int patientId,
            String templateName,
            Map<String, Object> forPrint,
            boolean printView,
            boolean lastOnly,
            Integer defaultLimit) {
        List<DrugRow> rows = new ArrayList<>();
        RxPrescriptionData prescriptData = new RxPrescriptionData();
        List<FlowSheetDrug> atcCodes = flowSheetDrugDao.getFlowSheetDrugs(templateName, patientId);
        if (atcCodes == null) {
            return rows;
        }
        for (FlowSheetDrug fsd : atcCodes) {
            RxPrescriptionData.Prescription[] arr = prescriptData.getPrescriptionScriptsByPatientATC(
                    patientId, fsd.getAtcCode());
            if (arr == null || arr.length == 0) {
                continue;
            }
            if (lastOnly) {
                Arrays.sort(arr, Comparator.comparing(RxPrescriptionData.Prescription::getRxDate,
                        Comparator.nullsLast(Comparator.reverseOrder())));
            }
            String measure = fsd.getAtcCode();
            boolean sectionHidden = forPrint.get(measure) == null && printView;
            Object selection = forPrint.get(measure);
            List<DrugEntry> entries = new ArrayList<>();
            for (int k = 0; k < arr.length; k++) {
                RxPrescriptionData.Prescription pres = arr[k];
                boolean hidden = false;
                int limit = defaultLimit != null ? defaultLimit : 1000;
                if (lastOnly) {
                    limit = 1;
                }
                if (selection instanceof Integer chosenCount) {
                    limit = chosenCount;
                } else if (selection instanceof DateRange range) {
                    if (isOutsideRange(pres.getRxDate(), range)) {
                        hidden = true;
                    }
                }
                if (k >= limit) {
                    hidden = true;
                }
                entries.add(new DrugEntry(hidden, StringUtils.defaultString(pres.getBrandName()), String.valueOf(pres.getRxDate())));
            }
            rows.add(new DrugRow(measure, sectionHidden, StringUtils.defaultString(arr[0].getGenericName()), entries));
        }
        return rows;
    }

    private static Map<String, Object> parsePrintSelections(HttpServletRequest request) {
        Map<String, Object> forPrint = new HashMap<>();
        String[] elesToPrint = request.getParameterValues("printHP");
        if (elesToPrint == null) {
            return forPrint;
        }
        for (String toPrint : elesToPrint) {
            String printStyle = request.getParameter("printStyle" + toPrint);
            if (printStyle == null || "all".equals(printStyle)) {
                forPrint.put(toPrint, "all");
            } else if ("num".equals(printStyle)) {
                String numEle = request.getParameter("numEle" + toPrint);
                forPrint.put(toPrint, parseInt(numEle));
            } else if ("range".equals(printStyle)) {
                Date sdate = UtilDateUtilities.StringToDate(request.getParameter("sDate" + toPrint));
                Date edate = UtilDateUtilities.endOfDay(UtilDateUtilities.StringToDate(request.getParameter("eDate" + toPrint)));
                forPrint.put(toPrint, new DateRange(sdate, edate));
            }
        }
        return forPrint;
    }

    private static boolean isOutsideRange(Date date, DateRange range) {
        if (date == null) {
            return false;
        }
        return (range.start() != null && date.before(range.start()))
                || (range.end() != null && date.after(range.end()));
    }

    private static String refusedColour(Object refused) {
        if ("1".equals(refused)) {
            return "#FFDDDD";
        }
        if ("2".equals(refused)) {
            return "#FFCC24";
        }
        return "";
    }

    private static String cssColour(String colour) {
        if (colour == null) {
            return "";
        }
        String trimmed = colour.trim();
        return trimmed.matches("#[0-9A-Fa-f]{3,8}|[A-Za-z]{1,32}") ? trimmed : "";
    }

    private static int parsePositiveInt(String raw) {
        int value = parseInt(raw);
        if (value < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return value;
    }

    private static Integer parseOptionalInt(String raw) {
        if (raw == null) {
            return null;
        }
        return parseInt(raw);
    }

    private static int parseInt(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException invalid) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
    }

    /**
     * Formats the patient banner label matching {@code <oscar:nameage>} output.
     */
    static String formatPatientNameAge(DemographicManager demographicManager, LoggedInInfo user, String demographicNo) {
        if (demographicManager == null || demographicNo == null || !demographicNo.matches("\\d{1,10}")) {
            return "";
        }
        int id;
        try {
            id = Integer.parseInt(demographicNo);
        } catch (NumberFormatException invalid) {
            return "";
        }
        if (id <= 0) {
            return "";
        }
        Demographic demographic = demographicManager.getDemographic(user, demographicNo);
        if (demographic == null) {
            return "";
        }
        Locale locale = user != null && user.getLocale() != null ? user.getLocale() : Locale.getDefault();
        String age = UtilDateUtilities.calcAge(
                UtilDateUtilities.calcDate(demographic.getYearOfBirth(), demographic.getMonthOfBirth(),
                        demographic.getDateOfBirth()),
                locale);
        if (age == null) {
            age = "";
        }
        return StringUtils.defaultString(demographic.getLastName()) + ", "
                + StringUtils.defaultString(demographic.getFirstName()) + " "
                + StringUtils.defaultString(demographic.getSex()) + " " + age;
    }

    private record DateRange(Date start, Date end) {
    }
}
