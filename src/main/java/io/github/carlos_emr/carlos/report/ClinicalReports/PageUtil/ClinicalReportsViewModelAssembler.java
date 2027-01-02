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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.report.ClinicalReports.PageUtil;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Hashtable;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Vector;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.demographic.data.DemographicData;
import io.github.carlos_emr.carlos.demographic.data.DemographicNameAgeString;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypesBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypesBeanHandler;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementTypeLoader;
import io.github.carlos_emr.carlos.providers.data.ProviderData;
import io.github.carlos_emr.carlos.report.ClinicalReports.ClinicalReportManager;
import io.github.carlos_emr.carlos.report.ClinicalReports.Denominator;
import io.github.carlos_emr.carlos.report.ClinicalReports.Numerator;
import io.github.carlos_emr.carlos.report.ClinicalReports.PageUtil.ClinicalReportsViewModel.CheckboxOption;
import io.github.carlos_emr.carlos.report.ClinicalReports.PageUtil.ClinicalReportsViewModel.ClientConfig;
import io.github.carlos_emr.carlos.report.ClinicalReports.PageUtil.ClinicalReportsViewModel.ExtraNumerator;
import io.github.carlos_emr.carlos.report.ClinicalReports.PageUtil.ClinicalReportsViewModel.HistoryItem;
import io.github.carlos_emr.carlos.report.ClinicalReports.PageUtil.ClinicalReportsViewModel.ResultCell;
import io.github.carlos_emr.carlos.report.ClinicalReports.PageUtil.ClinicalReportsViewModel.ResultRow;
import io.github.carlos_emr.carlos.report.ClinicalReports.PageUtil.ClinicalReportsViewModel.SelectOption;
import io.github.carlos_emr.carlos.report.ClinicalReports.ReportEvaluator;
import io.github.carlos_emr.carlos.report.data.DemographicSets;
import io.github.carlos_emr.carlos.report.export.ScopedExportDrafts;
import io.github.carlos_emr.carlos.report.gate.ReportCalendarLocale;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpreadsheetCsv;
import io.github.carlos_emr.carlos.utility.TableSortValues;

/**
 * Assembles {@link ClinicalReportsViewModel} for {@code report/ClinicalReports.jsp}, replacing
 * the scriptlets, helper declarations, and inline CSV generation previously inside the JSP.
 *
 * @since 2027-01-01
 */
@Service
public class ClinicalReportsViewModelAssembler {

    private static final int EXTRA_NUMERATOR_COUNT = 11;
    private static final int MAX_INSTR_LENGTH = 25;

    private final MeasurementTypeLoader measurementTypeLoader;
    private final DemographicSets demographicSets;

    /**
     * Creates the clinical reports view model assembler.
     *
     * @param measurementTypeLoader MeasurementTypeLoader for loading clinic measurement types
     * @param demographicSets       DemographicSets service for listing patient set names
     */
    public ClinicalReportsViewModelAssembler(MeasurementTypeLoader measurementTypeLoader,
                                               DemographicSets demographicSets) {
        this.measurementTypeLoader = measurementTypeLoader;
        this.demographicSets = demographicSets;
    }

    /**
     * Builds the complete view model from the current request attributes and session history.
     *
     * @param request      HttpServletRequest current request holding evaluation attributes
     * @param loggedInInfo LoggedInInfo authenticated user context
     * @return ClinicalReportsViewModel prepared view model for rendering
     * @throws IOException if formatting the bounded CSV export draft fails
     */
    public ClinicalReportsViewModel assemble(HttpServletRequest request, LoggedInInfo loggedInInfo)
            throws IOException {
        return assemble(request, Map.of(), loggedInInfo);
    }

    /**
     * Builds the complete view model reading from the Spring MVC model map first and falling back
     * to request attributes (for JSP integration tests and legacy forwards).
     *
     * @param request      HttpServletRequest current request holding session and fallback attributes
     * @param model        Map&lt;String, Object&gt; attributes populated by the controller
     * @param loggedInInfo LoggedInInfo authenticated user context
     * @return ClinicalReportsViewModel prepared view model for rendering
     * @throws IOException if formatting the bounded CSV export draft fails
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public ClinicalReportsViewModel assemble(HttpServletRequest request,
                                             Map<String, Object> model,
                                             LoggedInInfo loggedInInfo)
            throws IOException {
        HttpSession session = request.getSession(false);
        String currentProvider = session != null && session.getAttribute("user") instanceof String u ? u : "";

        ClinicalReportManager reports = ClinicalReportManager.getInstance();
        List<Denominator> denominatorList = reports.getDenominatorList();
        List<Numerator> numeratorList = reports.getNumeratorList();

        String numeratorId = stringAttr(request, model, "numeratorId");
        String denominatorId = stringAttr(request, model, "denominatorId");
        Integer maxNumerator = attr(request, model, "max_numerator") instanceof Integer m ? m : null;

        Map<String, List<String>> numeratorKeys = new LinkedHashMap<>();
        List<SelectOption> primaryNumeratorOptions = new ArrayList<>();
        for (Numerator numerator : numeratorList) {
            if (numerator.hasReplaceableValues() && numerator.getReplaceableKeys() != null) {
                numeratorKeys.put(numerator.getId(), Arrays.asList(numerator.getReplaceableKeys()));
            }
            primaryNumeratorOptions.add(new SelectOption(
                    numerator.getId(),
                    numerator.getNumeratorName(),
                    equalNonNull(numeratorId, numerator.getId())));
        }

        Map<String, List<String>> denominatorKeys = new LinkedHashMap<>();
        List<SelectOption> denominatorOptions = new ArrayList<>();
        for (Denominator denominator : denominatorList) {
            if (denominator.hasReplaceableValues() && denominator.getReplaceableKeys() != null) {
                denominatorKeys.put(denominator.getId(), Arrays.asList(denominator.getReplaceableKeys()));
            }
            denominatorOptions.add(new SelectOption(
                    denominator.getId(),
                    denominator.getDenominatorName(),
                    equalNonNull(denominatorId, denominator.getId())));
        }

        EctMeasurementTypesBeanHandler measurementHandler = new EctMeasurementTypesBeanHandler(measurementTypeLoader);
        Vector<EctMeasurementTypesBean> measurementTypes = measurementHandler.getMeasurementTypeVector();
        Map<String, String> measurementTitles = new HashMap<>();
        for (EctMeasurementTypesBean measurementType : measurementTypes) {
            measurementTitles.put(measurementType.getType(), measurementType.getTypeDisplayName());
        }

        List<SelectOption> primaryMeasurementOptions = buildMeasurementOptions(
                measurementTypes, stringAttr(request, model, "numerator_measurements"), false);
        List<SelectOption> shortMeasurementOptions = buildMeasurementOptions(measurementTypes, null, true);

        List<ExtraNumerator> extraNumerators = new ArrayList<>(EXTRA_NUMERATOR_COUNT);
        for (int index = 0; index < EXTRA_NUMERATOR_COUNT; index++) {
            String selectedId = stringAttr(request, model, "numerator" + index + "Id");
            List<SelectOption> options = new ArrayList<>(numeratorList.size());
            for (Numerator numerator : numeratorList) {
                options.add(new SelectOption(
                        numerator.getId(),
                        numerator.getNumeratorName(),
                        equalNonNull(selectedId, numerator.getId())));
            }
            List<SelectOption> extraMeasurements = buildMeasurementOptions(
                    measurementTypes, stringAttr(request, model, "numerator" + index + "_measurements"), false);
            extraNumerators.add(new ExtraNumerator(
                    index,
                    options,
                    extraMeasurements,
                    defaultStringAttr(request, model, "numerator" + index + "_value"),
                    defaultStringAttr(request, model, "numerator" + index + "_startDate"),
                    defaultStringAttr(request, model, "numerator" + index + "_endDate")));
        }

        Object rawDenomProvider = attr(request, model, "denominator_provider_no");
        String defaultDenomProvider = rawDenomProvider != null ? String.valueOf(rawDenomProvider) : currentProvider;
        List<SelectOption> providerOptions = new ArrayList<>();
        for (Map<String, String> provider : ProviderData.getProviderList()) {
            String providerNo = provider.get("providerNo");
            String label = StringUtils.defaultString(provider.get("lastName"))
                    + " " + StringUtils.defaultString(provider.get("firstName"));
            providerOptions.add(new SelectOption(
                    providerNo, label, providerNo != null && providerNo.equals(defaultDenomProvider)));
        }

        String defaultPatientSet = defaultStringAttr(request, model, "denominator_patientSet");
        List<CheckboxOption> patientSetOptions = new ArrayList<>();
        for (String setName : demographicSets.getDemographicSets()) {
            patientSetOptions.add(new CheckboxOption(
                    setName, setName, setName != null && setName.equals(defaultPatientSet)));
        }

        String[] headings = attr(request, model, "showfields") instanceof String[] fields ? fields : null;
        Set<String> selectedFields = headings == null ? null : Set.of(headings);

        List<HistoryItem> historyItems = new ArrayList<>();
        if (session != null && session.getAttribute("ClinicalReports") instanceof List<?> history) {
            for (Object entry : history) {
                if (entry instanceof ReportEvaluator evaluator) {
                    historyItems.add(new HistoryItem(
                            evaluator.getName(),
                            evaluator.getNumeratorCount(),
                            evaluator.getDenominatorCount(),
                            evaluator.getKey()));
                }
            }
        }

        boolean hasSummary = attr(request, model, "denominator") != null;
        String summaryNumerator = defaultStringAttr(request, model, "numerator");
        String summaryDenominator = defaultStringAttr(request, model, "denominator");
        String summaryPercentage = defaultStringAttr(request, model, "percentage");
        String summaryCsv = defaultStringAttr(request, model, "csv");

        boolean hasResults = false;
        boolean restrictedPatientsOmitted = false;
        List<String> headers = new ArrayList<>();
        List<ResultRow> resultRows = new ArrayList<>();
        String exportToken = "";
        boolean exportOversized = false;

        if (attr(request, model, "list") instanceof List<?> rawList) {
            hasResults = true;
            String[] safeHeadings = headings == null ? new String[0] : headings;
            List<String> outputFields = new ArrayList<>();
            outputFields.add("_demographic_no");
            outputFields.add("_report_result");
            Map<String, String> forView = new HashMap<>();
            if (attr(request, model, "extraValues") instanceof List<?> extraEntries) {
                for (Object entry : extraEntries) {
                    if (entry instanceof Map.Entry<?, ?> kv) {
                        String key = String.valueOf(kv.getKey());
                        outputFields.add(key);
                        forView.put(key, kv.getValue() == null ? "" : String.valueOf(kv.getValue()));
                    }
                }
            }

            DemographicNameAgeString deName = DemographicNameAgeString.getInstance();
            DemographicData demoData = new DemographicData();
            ScopedExportDrafts.BoundedCsvWriter csvBuffer = ScopedExportDrafts.newClinicalCsvWriter();
            // Every header and data cell goes through SpreadsheetCsv.sanitizeCell (issue #5846):
            // patient names, addresses and measurement text are free text, and a leading = + - @
            // would run as a formula when opened in Excel or LibreOffice. ClinicalReportExportController
            // removes the guard tab again for the XLSX copy.
            try (CSVPrinter csvp = new CSVPrinter(csvBuffer, CSVFormat.DEFAULT)) {
                List<Hashtable> readable = deName.readableRows(loggedInInfo, (List<Hashtable>) rawList, "_demographic_no");
                restrictedPatientsOmitted = readable.size() < rawList.size();

                for (String heading : safeHeadings) {
                    String headerText = head(heading);
                    csvp.print(SpreadsheetCsv.sanitizeCell(headerText));
                    headers.add(headerText);
                }
                for (String outputField : outputFields) {
                    String headerText = replaceHeading(outputField, forView, measurementTitles);
                    csvp.print(SpreadsheetCsv.sanitizeCell(headerText));
                    headers.add(headerText);
                }
                csvp.println();

                for (Hashtable row : readable) {
                    String demoNo = String.valueOf(row.get("_demographic_no"));
                    Map<String, String> demoHash = deName.getNameAgeSexHashtable(loggedInInfo, demoNo);
                    Demographic demoObj = demoData.getDemographic(loggedInInfo, demoNo);
                    boolean failed = row.get("_report_result") != null
                            && "false".equals(String.valueOf(row.get("_report_result")));

                    List<ResultCell> cells = new ArrayList<>(safeHeadings.length + outputFields.size());
                    for (String heading : safeHeadings) {
                        String cellText = commonRow(heading, demoHash, demoObj);
                        csvp.print(SpreadsheetCsv.sanitizeCell(cellText));
                        cells.add(new ResultCell(cellText, "", "", false));
                    }
                    for (String outputField : outputFields) {
                        Object rawValue = row.get(outputField);
                        Object displayed = display(rawValue);
                        String displayedText = String.valueOf(displayed);
                        csvp.print(SpreadsheetCsv.sanitizeCell(displayedText));
                        TableSortValues.Key sortKey = TableSortValues.reportKey(
                                rawValue instanceof EctMeasurementsDataBean meas
                                        ? meas.getDateObserved()
                                        : displayed);
                        cells.add(new ResultCell(displayedText, sortKey.type(), sortKey.value(), true));
                    }
                    resultRows.add(new ResultRow(failed, cells));
                    csvp.println();
                }
            }

            if (session != null) {
                session.removeAttribute("clinicalReportCSV");
                if (csvBuffer.isExceeded()) {
                    exportOversized = true;
                } else {
                    String generatedCsv = csvBuffer.toString();
                    String providerNo = loggedInInfo != null && loggedInInfo.getLoggedInProviderNo() != null
                            ? loggedInInfo.getLoggedInProviderNo()
                            : currentProvider;
                    exportToken = ScopedExportDrafts.putClinicalCsv(session, providerNo, generatedCsv).orElse("");
                    exportOversized = exportToken.isEmpty() && !generatedCsv.isEmpty();
                }
            } else if (csvBuffer.isExceeded()) {
                exportOversized = true;
            }
        }

        return new ClinicalReportsViewModel(
                ReportCalendarLocale.calendarScript(request.getLocale()),
                defaultStringAttr(request, model, "name"),
                historyItems,
                Boolean.TRUE.equals(attr(request, model, "clinicalReportUnknown")),
                Boolean.TRUE.equals(attr(request, model, "clinicalReportInvalidValue")),
                primaryNumeratorOptions,
                primaryMeasurementOptions,
                shortMeasurementOptions,
                defaultStringAttr(request, model, "numerator_value"),
                defaultStringAttr(request, model, "numerator_startDate"),
                defaultStringAttr(request, model, "numerator_endDate"),
                extraNumerators,
                denominatorOptions,
                providerOptions,
                patientSetOptions,
                selectedFields == null || selectedFields.contains("lastName"),
                selectedFields == null || selectedFields.contains("firstName"),
                selectedFields == null || selectedFields.contains("sex"),
                selectedFields == null || selectedFields.contains("phone"),
                selectedFields == null || selectedFields.contains("address"),
                buildMeasurementOptions(measurementTypes, stringAttr(request, model, "report_measurement0"), true),
                buildMeasurementOptions(measurementTypes, stringAttr(request, model, "report_measurement1"), true),
                buildMeasurementOptions(measurementTypes, stringAttr(request, model, "report_measurement2"), true),
                Boolean.TRUE.equals(attr(request, model, "includeNonPositiveResults")),
                hasSummary,
                summaryNumerator,
                summaryDenominator,
                summaryPercentage,
                summaryCsv,
                hasResults,
                restrictedPatientsOmitted,
                headers,
                resultRows,
                exportToken,
                exportOversized,
                new ClientConfig(denominatorKeys, numeratorKeys, maxNumerator, EXTRA_NUMERATOR_COUNT));
    }

    private static List<SelectOption> buildMeasurementOptions(Vector<EctMeasurementTypesBean> measurementTypes,
                                                              String selectedType,
                                                              boolean abbreviateInstr) {
        List<SelectOption> options = new ArrayList<>(measurementTypes.size());
        for (EctMeasurementTypesBean type : measurementTypes) {
            String instr = StringUtils.defaultString(type.getMeasuringInstrc());
            if (abbreviateInstr && instr.length() > MAX_INSTR_LENGTH) {
                instr = StringUtils.abbreviate(instr, MAX_INSTR_LENGTH);
            }
            String label = StringUtils.defaultString(type.getTypeDisplayName())
                    + " (" + StringUtils.defaultString(type.getType()) + ") (" + instr + ")";
            options.add(new SelectOption(
                    type.getType(),
                    label,
                    equalNonNull(type.getType(), selectedType)));
        }
        return options;
    }

    private static Object display(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof EctMeasurementsDataBean measurement) {
            return measurement.getDateObserved() + ": " + measurement.getDataField();
        }
        return value;
    }

    private static String replaceHeading(String field, Map<String, String> forView,
                                         Map<String, String> measurementTitles) {
        if ("_demographic_no".equals(field)) {
            return "Demographic #";
        }
        if ("_report_result".equals(field)) {
            return "Report Result";
        }
        if (field != null && field.startsWith("report_measurement")) {
            String type = forView.get(field);
            return "Latest " + measurementTitles.get(type);
        }
        return field == null ? "" : field;
    }

    private static String head(String heading) {
        if (heading == null) {
            return "";
        }
        return switch (heading) {
            case "lastName" -> "Last Name";
            case "firstName" -> "First Name";
            case "sex" -> "Sex";
            case "phone" -> "Phone #";
            case "address" -> "Address";
            default -> heading;
        };
    }

    private static String commonRow(String heading, Map<String, String> demoHash, Demographic demoObj) {
        if (heading == null) {
            return "";
        }
        return switch (heading) {
            case "lastName" -> demoHash == null ? "" : demoHash.get("lastName");
            case "firstName" -> demoHash == null ? "" : demoHash.get("firstName");
            case "sex" -> demoHash == null ? "" : demoHash.get("sex");
            case "phone" -> demoObj == null ? "" : demoObj.getPhone();
            case "address" -> demoObj == null ? ""
                    : demoObj.getAddress() + " " + demoObj.getCity()
                    + " " + demoObj.getProvince() + " " + demoObj.getPostal();
            default -> heading;
        };
    }

    private static boolean equalNonNull(String left, String right) {
        return left != null && right != null && left.equals(right);
    }

    private static Object attr(HttpServletRequest request, Map<String, Object> model, String name) {
        if (model != null && model.containsKey(name)) {
            return model.get(name);
        }
        return request.getAttribute(name);
    }

    private static String stringAttr(HttpServletRequest request, Map<String, Object> model, String name) {
        Object value = attr(request, model, name);
        return value == null ? null : String.valueOf(value);
    }

    private static String defaultStringAttr(HttpServletRequest request, Map<String, Object> model, String name) {
        Object value = attr(request, model, name);
        return value == null ? "" : String.valueOf(value);
    }
}
