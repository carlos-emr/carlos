/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 */
package io.github.carlos_emr.carlos.form.web;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.regex.Pattern;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionExtDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.WorkFlowDao;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.commn.model.PreventionExt;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.commn.model.WorkFlow;
import io.github.carlos_emr.carlos.form.ClinicalFormService;
import io.github.carlos_emr.carlos.form.ClinicalFormType;
import io.github.carlos_emr.carlos.form.ClinicalForms;
import io.github.carlos_emr.carlos.form.FrmRhImmuneGlobulinRecord;
import io.github.carlos_emr.carlos.form.Growth0To36FormService;
import io.github.carlos_emr.carlos.form.LegacyPregnancyWeeks;
import io.github.carlos_emr.carlos.form.web.AddRhInjectionPageViewModel.ProviderOption;
import io.github.carlos_emr.carlos.form.web.GrowthFormPageViewModel.GrowthRow;
import io.github.carlos_emr.carlos.form.web.GrowthFormPageViewModel.PrintField;
import io.github.carlos_emr.carlos.form.web.GrowthFormPageViewModel.RowBlock;
import io.github.carlos_emr.carlos.form.web.RhImmuneGlobulinPageViewModel.StateOption;
import io.github.carlos_emr.carlos.form.web.RhInjectionDisplayViewModel.InjectionItem;
import io.github.carlos_emr.carlos.phone.PhoneColumn;
import io.github.carlos_emr.carlos.prevention.dto.PreventionDateDTO;
import io.github.carlos_emr.carlos.prevention.dto.PreventionDatePrecisionException;
import io.github.carlos_emr.carlos.prevention.dto.PreventionSourceUnavailableException;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Assembles immutable view models for the Rh Immune Globulin, Growth Chart, and Discharge Summary form pages.
 *
 * @since 2027-01-02
 */
@Service
public class RhAndGrowthFormPageAssembler {

    private static final Logger LOG = MiscUtils.getLogger();
    private static final String ISO_DATE_FORMAT = "yyyy-MM-dd";
    private static final String DATE_TIME_FORMAT = "yyyy-MM-dd HH:mm";
    private static final String RH_WORKFLOW_TYPE = "RH";

    private static final Pattern GROWTH_0_36_METRIC =
            Pattern.compile("date_\\d+|age_\\d+|length_\\d+|weight_\\d+|comment_\\d+|headCirc_\\d+");
    private static final Pattern GROWTH_0_36_PREFIX =
            Pattern.compile("date_|age_|length_|weight_|comment_|headCirc_");
    private static final Pattern GROWTH_CHART_METRIC =
            Pattern.compile("date_\\d+|age_\\d+|stature_\\d+|weight_\\d+|comment_\\d+|bmi_\\d+");
    private static final Pattern GROWTH_CHART_PREFIX =
            Pattern.compile("date_|age_|stature_|weight_|comment_|bmi_");

    private static final List<StateOption> RH_STATES = List.of(
            new StateOption("1", "No Appt made"),
            new StateOption("2", "Appt Booked"),
            new StateOption("3", "Injection 28"),
            new StateOption("4", "Requires Another Injection"),
            new StateOption("5", "Missed Appt"),
            new StateOption("C", "Closed"));

    private static final Map<String, List<String>> KNOWN_GRAPHIC_FILES = Map.of(
            "growthGirlLength0_36Print", List.of("growthGirlLength0_36Graphic", "growthGirlLength0_36Graphic2"),
            "growthBoyLength0_36Print", List.of("growthBoyLength0_36Graphic", "growthBoyLength0_36Graphic2"),
            "growthGirlHead0_36Print", List.of("growthGirlHead0_36Graphic", "growthGirlHead0_36Graphic2"),
            "growthBoyHead0_36Print", List.of("growthBoyHead0_36Graphic", "growthBoyHead0_36Graphic2"),
            "growthChartGirlPrint", List.of("growthChartGirlGraphic", "growthChartGirlGraphic2"),
            "growthChartBoyPrint", List.of("growthChartBoyGraphic", "growthChartBoyGraphic2"),
            "growthChartGirlBMIPrint", List.of("growthChartGirlGraphicBMI"),
            "growthChartBoyBMIPrint", List.of("growthChartBoyGraphicBMI"));

    private final WorkFlowDao workFlowDao;
    private final DemographicDao demographicDao;
    private final MeasurementDao measurementDao;
    private final ProviderDataDao providerDataDao;
    private final PreventionDao preventionDao;
    private final PreventionExtDao preventionExtDao;
    private final PartialDateDao partialDateDao;
    private final Growth0To36FormService growth0To36Forms;
    private final ClinicalFormService clinicalForms;
    private final ClinicDAO clinicDao;

    /**
     * Constructs the assembler with its required DAOs and form services.
     *
     * @param workFlowDao       WorkFlowDao active RH pregnancy workflows
     * @param demographicDao    DemographicDao master record prefill for new RH forms
     * @param measurementDao    MeasurementDao blood-type and Rh-type prefill for new RH forms
     * @param providerDataDao   ProviderDataDao provider lists and names for RH injection pages
     * @param preventionDao     PreventionDao RH injection prevention records
     * @param preventionExtDao  PreventionExtDao RH injection extension rows
     * @param partialDateDao    PartialDateDao prevention date-precision metadata
     * @param growth0To36Forms  Growth0To36FormService Growth 0–36 month form loader
     * @param clinicalForms     ClinicalFormService Growth Chart and Discharge Summary loader
     * @param clinicDao         ClinicDAO clinic heading loader for Discharge Summary
     */
    public RhAndGrowthFormPageAssembler(
            WorkFlowDao workFlowDao,
            @Qualifier("demographicDao") DemographicDao demographicDao,
            MeasurementDao measurementDao,
            ProviderDataDao providerDataDao,
            PreventionDao preventionDao,
            PreventionExtDao preventionExtDao,
            PartialDateDao partialDateDao,
            Growth0To36FormService growth0To36Forms,
            ClinicalFormService clinicalForms,
            ClinicDAO clinicDao) {
        this.workFlowDao = workFlowDao;
        this.demographicDao = demographicDao;
        this.measurementDao = measurementDao;
        this.providerDataDao = providerDataDao;
        this.preventionDao = preventionDao;
        this.preventionExtDao = preventionExtDao;
        this.partialDateDao = partialDateDao;
        this.growth0To36Forms = growth0To36Forms;
        this.clinicalForms = clinicalForms;
        this.clinicDao = clinicDao;
    }

    /**
     * Resolves an immutable page view model for any of the nine owned form views.
     *
     * @param request FormPageRequest normalized request context
     * @return Optional&lt;FormPageResolution&gt; resolved model, or empty when {@code request.view()} is not owned here
     */
    public Optional<FormPageResolution> resolve(FormPageRequest request) {
        if (request == null || request.view() == null) {
            return Optional.empty();
        }
        return switch (request.view()) {
            case "formRhImmuneGlobulin" -> Optional.of(FormPageResolution.ofModel(assembleRhForm(request)));
            case "addRhInjection" -> Optional.of(FormPageResolution.ofModel(assembleAddRhInjection(request)));
            case "RhInjectionDisplay" -> Optional.of(FormPageResolution.ofModel(assembleRhInjectionDisplay(request)));
            case "formGrowth0_36" -> Optional.of(FormPageResolution.ofModel(assembleGrowth0To36(request)));
            case "formGrowth0_36Print" -> Optional.of(FormPageResolution.ofModel(assembleGrowth0To36Print(request)));
            case "formGrowthChart" -> Optional.of(FormPageResolution.ofModel(assembleGrowthChart(request)));
            case "formGrowthChartPrint" -> Optional.of(FormPageResolution.ofModel(assembleGrowthChartPrint(request)));
            case "formDischargeSummary" -> Optional.of(FormPageResolution.ofModel(assembleDischargeSummary(request)));
            case "formDischargeSummaryPrint" -> Optional.of(FormPageResolution.ofModel(assembleDischargeSummary(request)));
            default -> Optional.empty();
        };
    }

    private RhImmuneGlobulinPageViewModel assembleRhForm(FormPageRequest request) {
        int demoNo = request.demographicNo();
        String demographicNo = String.valueOf(demoNo);
        int formId = request.formId();
        Map<String, String> values = loadRhValues(request, demoNo, formId);

        List<WorkFlow> activeWorkflows = workFlowDao.findActiveByWorkflowTypeAndDemographicNo(RH_WORKFLOW_TYPE, demographicNo);
        String rawRequestedWorkflowId = request.param("workflowId");
        String requestedWorkflowId = rawRequestedWorkflowId == null ? null : rawRequestedWorkflowId.trim();
        WorkFlow matched = matchWorkflow(activeWorkflows, requestedWorkflowId);

        boolean hasWorkflow = matched != null;
        String activeWorkflowId = "";
        String completionDate = "";
        String currentState = "";
        String currentStateName = "";
        String gestAge = "";
        String injectionWorkflowId = "";
        String injectionDate = "";
        boolean loadInjections = false;

        if (matched != null) {
            activeWorkflowId = matched.getId() == null ? "" : String.valueOf(matched.getId());
            if (matched.getCompletionDate() != null) {
                completionDate = UtilDateUtilities.DateToString(matched.getCompletionDate(), ISO_DATE_FORMAT);
            }
            currentState = StringUtils.defaultString(matched.getCurrentState());
            currentStateName = stateName(currentState);
            String computedWeeks = LegacyPregnancyWeeks.weeks(UtilDateUtilities.getToday(ISO_DATE_FORMAT), completionDate);
            gestAge = computedWeeks.isEmpty() ? "Unknown" : computedWeeks;
            injectionWorkflowId = activeWorkflowId;
            injectionDate = completionDate;
            loadInjections = !injectionWorkflowId.isEmpty();
        } else {
            // Preserve injection panel lookup after a workflow has been closed.
            String savedWorkflowId = values.getOrDefault("workflowId", "");
            if (!savedWorkflowId.isEmpty() && !"-1".equals(savedWorkflowId)) {
                String edd = values.getOrDefault("edd", "");
                if (edd.length() >= 10) {
                    Date parsed = UtilDateUtilities.StringToDate(edd.substring(0, 10), ISO_DATE_FORMAT);
                    if (parsed != null) {
                        injectionWorkflowId = savedWorkflowId;
                        injectionDate = UtilDateUtilities.DateToString(new java.sql.Date(parsed.getTime()), ISO_DATE_FORMAT);
                        loadInjections = true;
                    }
                }
            }
        }

        String contextPath = request.contextPath();
        RhImmuneGlobulinPageViewModel.Settings settings = new RhImmuneGlobulinPageViewModel.Settings(
                contextPath + "/form/RhInjectionDisplay",
                contextPath + "/prevention/DeletePrevention",
                "form/addRhInjection",
                LocaleUtils.getMessage(request.locale(), "form.rhInjectionDisplay.notDeleted"),
                demographicNo,
                injectionWorkflowId,
                injectionDate,
                formId,
                loadInjections);

        return new RhImmuneGlobulinPageViewModel(
                "formRhImmuneGlobulin.jsp",
                formId,
                request.viewOnly(),
                demographicNo,
                values,
                hasWorkflow,
                activeWorkflowId,
                requestedWorkflowId,
                completionDate,
                currentState,
                currentStateName,
                gestAge,
                RH_STATES,
                injectionWorkflowId,
                settings);
    }

    private Map<String, String> loadRhValues(FormPageRequest request, int demoNo, int formId) {
        if (formId > 0) {
            try {
                Properties props = new FrmRhImmuneGlobulinRecord().getFormRecord(request.user(), demoNo, formId);
                return FormPageAssemblerSupport.propertiesToMap(props);
            } catch (SQLException failure) {
                LOG.error("Unable to load Rh Immune Globulin form record{}", LogSafe.exceptionTrace(failure));
                throw new IllegalStateException("Unable to load Rh Immune Globulin form record", failure);
            }
        }
        Map<String, String> values = new LinkedHashMap<>();
        Demographic demo = demographicDao.getDemographicById(demoNo);
        if (demo != null) {
            Date dob = UtilDateUtilities.calcDate(demo.getYearOfBirth(), demo.getMonthOfBirth(), demo.getDateOfBirth());
            values.put("demographic_no", String.valueOf(demo.getDemographicNo()));
            values.put("formCreated", UtilDateUtilities.DateToString(new Date(), ISO_DATE_FORMAT));
            values.put("dob", StringUtils.defaultString(UtilDateUtilities.DateToString(dob, ISO_DATE_FORMAT)));
            values.put("sex", StringUtils.defaultString(demo.getSex()));
            values.put("phone", StringUtils.defaultString(PhoneColumn.shown(demo.getPhone())));
            values.put("motherSurname", StringUtils.defaultString(demo.getLastName()));
            values.put("motherFirstname", StringUtils.defaultString(demo.getFirstName()));
            values.put("motherHIN", StringUtils.defaultString(demo.getHin()));
            values.put("motherVC", StringUtils.defaultString(demo.getVer()));
            values.put("motherCity", StringUtils.defaultString(demo.getCity()));
            values.put("motherProvince", StringUtils.defaultString(demo.getProvince()));
            values.put("motherPostalCode", StringUtils.defaultString(demo.getPostal()));
            values.put("motherAddress", StringUtils.defaultString(demo.getAddress()));
            putLatestMeasurement(values, demoNo, "BLDT", "motherABO");
            putLatestMeasurement(values, demoNo, "RHT", "motherRHtype");
        }
        return values;
    }

    private void putLatestMeasurement(Map<String, String> target, int demoNo, String type, String fieldName) {
        Measurement measurement = measurementDao.findLatestByDemographicNoAndType(demoNo, type);
        if (measurement != null && measurement.getDataField() != null) {
            target.put(fieldName, measurement.getDataField());
        }
    }

    private static WorkFlow matchWorkflow(List<WorkFlow> activeWorkflows, String requestedWorkflowId) {
        if (activeWorkflows == null || activeWorkflows.isEmpty()) {
            return null;
        }
        if (requestedWorkflowId == null) {
            return activeWorkflows.get(0);
        }
        for (WorkFlow candidate : activeWorkflows) {
            if (candidate != null && candidate.getId() != null
                    && requestedWorkflowId.equals(String.valueOf(candidate.getId()))) {
                return candidate;
            }
        }
        return null;
    }

    private static String stateName(String key) {
        for (StateOption state : RH_STATES) {
            if (state.key().equals(key)) {
                return state.name();
            }
        }
        return "None";
    }

    private AddRhInjectionPageViewModel assembleAddRhInjection(FormPageRequest request) {
        String demographicNo = request.demographicNo() > 0
                ? String.valueOf(request.demographicNo())
                : StringUtils.defaultString(request.param("demographic_no"));
        String workflowId = StringUtils.defaultString(request.param("workflowId"));
        String formId = StringUtils.defaultIfBlank(request.param("formId"), "0");
        String selectedProviderNo = request.user() == null ? "" : StringUtils.defaultString(request.user().getLoggedInProviderNo());

        List<ProviderData> activeProviders = providerDataDao.findAll(false);
        List<ProviderOption> options = new ArrayList<>();
        if (activeProviders != null) {
            for (ProviderData provider : activeProviders) {
                if (provider == null) {
                    continue;
                }
                options.add(new ProviderOption(provider.getId(), provider.getLastName(), provider.getFirstName()));
            }
        }

        return new AddRhInjectionPageViewModel(
                demographicNo,
                workflowId,
                formId,
                UtilDateUtilities.getToday(ISO_DATE_FORMAT),
                "",
                selectedProviderNo,
                options,
                LocaleUtils.getMessage(request.locale(), "form.addRhInjection.reason.other"));
    }

    private RhInjectionDisplayViewModel assembleRhInjectionDisplay(FormPageRequest request) {
        String workflowId = request.param("id");
        String demographicNo = request.demographicNo() > 0
                ? String.valueOf(request.demographicNo())
                : request.param("demographicNo");
        String dueDateText = request.param("date");
        if (workflowId == null || demographicNo == null) {
            return new RhInjectionDisplayViewModel(false, List.of());
        }

        List<PreventionExt> matches;
        try {
            matches = preventionExtDao.findByKeyAndValue("workflowId", workflowId);
        } catch (PreventionDatePrecisionException precisionFailure) {
            throw precisionFailure;
        } catch (RuntimeException failure) {
            LOG.warn("{} shown as unreadable by RH injection panel{}", PreventionSourceUnavailableException.MESSAGE,
                    LogSafe.exceptionTrace(failure));
            return new RhInjectionDisplayViewModel(true, List.of());
        }

        Date dueDate = UtilDateUtilities.StringToDate(dueDateText);
        String trimmedDemo = demographicNo.trim();
        List<InjectionItem> items = new ArrayList<>();
        int shown = 0;

        if (matches != null) {
            for (PreventionExt match : matches) {
                if (match == null || match.getPreventionId() == null) {
                    continue;
                }
                Prevention prevention;
                List<PreventionExt> extRows;
                String recordedFormat;
                try {
                    prevention = preventionDao.find(match.getPreventionId());
                    if (prevention == null || prevention.isDeleted()) {
                        continue;
                    }
                    // Strictly list only the chart's own patient; a workflow id is not ownership proof.
                    String rowDemo = prevention.getDemographicId() == null ? null : prevention.getDemographicId().toString();
                    if (rowDemo == null || !trimmedDemo.equals(rowDemo)) {
                        continue;
                    }
                    extRows = preventionExtDao.findByPreventionId(prevention.getId());
                    recordedFormat = partialDateDao.getFormat(
                            PartialDate.PREVENTION, prevention.getId(), PartialDate.PREVENTION_PREVENTIONDATE);
                } catch (PreventionDatePrecisionException precisionFailure) {
                    throw precisionFailure;
                } catch (RuntimeException failure) {
                    LOG.warn("{} shown as unreadable by RH injection panel{}", PreventionSourceUnavailableException.MESSAGE,
                            LogSafe.exceptionTrace(failure));
                    return new RhInjectionDisplayViewModel(true, List.of());
                }

                Map<String, String> extMap = extensionValues(extRows);
                boolean imported = extMap.containsKey("cdsDatePrecision");
                PreventionDateDTO dateInfo = PreventionDateDTO.from(prevention.getPreventionDate(), recordedFormat);
                String preventionDate = dateInfo.isExact()
                        ? UtilDateUtilities.DateToString(prevention.getPreventionDate(), DATE_TIME_FORMAT)
                        : (dateInfo.getOriginalValue() == null ? "Unknown" : dateInfo.getOriginalValue());
                Date injectionDate = !imported || dateInfo.isExact() ? prevention.getPreventionDate() : null;
                String weeks = injectionDate != null && dueDate != null
                        ? LegacyPregnancyWeeks.weeks(
                                UtilDateUtilities.DateToString(injectionDate, ISO_DATE_FORMAT),
                                UtilDateUtilities.DateToString(dueDate, ISO_DATE_FORMAT))
                        : "Unknown";
                String statusCode = String.valueOf(prevention.getRefusedRawValue());
                String providerName = "0".equals(statusCode) ? lookupProviderName(prevention.getProviderNo()) : "";
                shown++;
                items.add(new InjectionItem(
                        shown,
                        String.valueOf(prevention.getId()),
                        preventionDate,
                        weeks,
                        statusCode,
                        providerName,
                        extMap.get("location"),
                        extMap.get("lot"),
                        extMap.get("product"),
                        extMap.get("dosage"),
                        extMap.get("reason")));
            }
        }
        return new RhInjectionDisplayViewModel(false, items);
    }

    private String lookupProviderName(String providerNo) {
        if (StringUtils.isBlank(providerNo)) {
            return "";
        }
        ProviderData provider = providerDataDao.findByProviderNo(providerNo);
        if (provider == null) {
            return "";
        }
        return StringUtils.defaultString(provider.getFirstName()) + " " + StringUtils.defaultString(provider.getLastName());
    }

    private static Map<String, String> extensionValues(List<PreventionExt> preventionExts) {
        Map<String, String> map = new HashMap<>();
        if (preventionExts != null) {
            for (PreventionExt ext : preventionExts) {
                if (ext != null && ext.getkeyval() != null) {
                    map.put(ext.getkeyval(), ext.getVal());
                }
            }
        }
        if (StringUtils.isBlank(map.get("name")) && StringUtils.isNotBlank(map.get("cdsName"))) {
            map.put("name", map.get("cdsName"));
        }
        return map;
    }

    private GrowthFormPageViewModel assembleGrowth0To36(FormPageRequest request) {
        Properties props = growth0To36Forms.load(request.user(), request.demographicNo(), request.formId());
        Map<String, String> values = FormPageAssemblerSupport.propertiesToMap(props);
        boolean girl = "F".equals(values.get("patientSex"));
        List<RowBlock> blocks = List.of(
                new RowBlock(1, 15, 25, buildGrowthRows(values, 1, 10, "length_", "headCirc_")),
                new RowBlock(2, 35, 45, buildGrowthRows(values, 11, 20, "length_", "headCirc_")));
        return new GrowthFormPageViewModel(
                "formGrowth0_36.jsp",
                request.formId(),
                request.viewOnly(),
                StringUtils.defaultString(request.param("provNo")),
                girl,
                values,
                blocks,
                List.of(),
                List.of(),
                growthSettings("growth0_36", girl, values.getOrDefault("dateOfBirth", ""), 20, request.locale()));
    }

    private GrowthFormPageViewModel assembleGrowthChart(FormPageRequest request) {
        ClinicalFormType<?> growthChartType = ClinicalForms.forFormClass("GrowthChart").orElseThrow();
        Properties props = clinicalForms.load(request.user(), growthChartType, request.demographicNo(), request.formId());
        Map<String, String> values = FormPageAssemblerSupport.propertiesToMap(props);
        boolean girl = "F".equals(values.get("patientSex"));
        List<RowBlock> blocks = new ArrayList<>(6);
        for (int block = 1; block <= 6; block++) {
            int start = (block - 1) * 7 + 1;
            blocks.add(new RowBlock(block, 0, 0, buildGrowthRows(values, start, start + 6, "stature_", "bmi_")));
        }
        return new GrowthFormPageViewModel(
                "formGrowthChart.jsp",
                request.formId(),
                request.viewOnly(),
                StringUtils.defaultString(request.param("provNo")),
                girl,
                values,
                blocks,
                List.of(),
                List.of(),
                growthSettings("growthChart", girl, values.getOrDefault("dateOfBirth", ""), 42, request.locale()));
    }

    private static List<GrowthRow> buildGrowthRows(
            Map<String, String> values, int start, int end, String lengthPrefix, String extraPrefix) {
        List<GrowthRow> rows = new ArrayList<>(end - start + 1);
        for (int i = start; i <= end; i++) {
            rows.add(new GrowthRow(
                    i,
                    values.getOrDefault("date_" + i, ""),
                    values.getOrDefault("age_" + i, ""),
                    values.getOrDefault("weight_" + i, ""),
                    values.getOrDefault(lengthPrefix + i, ""),
                    values.getOrDefault(extraPrefix + i, ""),
                    values.getOrDefault("comment_" + i, "")));
        }
        return rows;
    }

    private static GrowthFormPageViewModel.Settings growthSettings(
            String mode, boolean girl, String dob, int calendarRows, Locale locale) {
        return new GrowthFormPageViewModel.Settings(
                mode,
                girl,
                dob,
                calendarRows,
                LocaleUtils.getMessage(locale, "global.msgWannaSave"),
                LocaleUtils.getMessage(locale, "global.msgSaveExit"),
                LocaleUtils.getMessage(locale, "global.msgTypeANumber"));
    }

    private GrowthFormPageViewModel assembleGrowth0To36Print(FormPageRequest request) {
        int[] range = growth0To36PrintRange(request.param("print"));
        return assembleGrowthPrint(request, range, GROWTH_0_36_METRIC, GROWTH_0_36_PREFIX);
    }

    private GrowthFormPageViewModel assembleGrowthChartPrint(FormPageRequest request) {
        int[] range = growthChartPrintRange(request.param("print"));
        return assembleGrowthPrint(request, range, GROWTH_CHART_METRIC, GROWTH_CHART_PREFIX);
    }

    private static int[] growth0To36PrintRange(String printCode) {
        if (printCode == null) {
            return new int[] {1, 1, 10};
        }
        return switch (printCode) {
            case "2" -> new int[] {2, 11, 20};
            case "3" -> new int[] {3, 21, 30};
            case "4" -> new int[] {4, 31, 40};
            case "5" -> new int[] {5, 41, 50};
            case "6" -> new int[] {6, 51, 60};
            case "15" -> new int[] {1, 1, 5};
            case "25" -> new int[] {2, 6, 10};
            case "35" -> new int[] {3, 11, 15};
            case "45" -> new int[] {4, 16, 20};
            default -> new int[] {1, 1, 10};
        };
    }

    private static int[] growthChartPrintRange(String printCode) {
        if (printCode == null) {
            return new int[] {1, 1, 7};
        }
        return switch (printCode) {
            case "2" -> new int[] {2, 8, 14};
            case "3" -> new int[] {3, 15, 21};
            case "4" -> new int[] {4, 22, 28};
            case "5" -> new int[] {5, 29, 35};
            case "6" -> new int[] {6, 36, 42};
            default -> new int[] {1, 1, 7};
        };
    }

    private GrowthFormPageViewModel assembleGrowthPrint(
            FormPageRequest request, int[] range, Pattern metricPattern, Pattern prefixPattern) {
        int block = range[0];
        int start = range[1];
        int end = range[2];
        int blockSize = end - start + 1;

        List<PrintField> staticFields = new ArrayList<>();
        Map<String, String> metricValues = new LinkedHashMap<>();

        List<Map.Entry<String, String>> entries = new ArrayList<>(request.parameters().entrySet());
        entries.sort(Comparator.comparing(Map.Entry::getKey));
        for (Map.Entry<String, String> entry : entries) {
            String key = entry.getKey();
            if ("submit".equals(key) || "__cfgGraphicFile".equals(key)) {
                continue;
            }
            String val = StringUtils.defaultString(entry.getValue());
            if (metricPattern.matcher(key).matches()) {
                metricValues.put(key, val);
            } else {
                staticFields.add(new PrintField(key, val));
            }
        }

        // Swap the requested block's rows into positions 1..blockSize for the PDF template.
        for (String key : new ArrayList<>(metricValues.keySet())) {
            String[] parts = prefixPattern.split(key);
            if (parts.length < 2) {
                continue;
            }
            int index = Integer.parseInt(parts[1]);
            if (index >= start && index <= end) {
                int targetIndex = index - ((block - 1) * blockSize);
                String targetKey = key.substring(0, key.indexOf('_') + 1) + targetIndex;
                String currentValue = metricValues.getOrDefault(key, "");
                String targetValue = metricValues.getOrDefault(targetKey, "");
                metricValues.put(targetKey, currentValue);
                metricValues.put(key, targetValue);
            }
        }

        List<PrintField> allFields = new ArrayList<>(staticFields.size() + metricValues.size());
        allFields.addAll(staticFields);
        for (Map.Entry<String, String> entry : metricValues.entrySet()) {
            allFields.add(new PrintField(entry.getKey(), entry.getValue()));
        }

        List<String> graphicFiles = resolveGraphicFiles(request.param("__cfgfile"), request.param("__cfgGraphicFile"));
        return new GrowthFormPageViewModel(
                "",
                request.formId(),
                request.viewOnly(),
                "",
                false,
                Map.of(),
                List.of(),
                graphicFiles,
                allFields,
                null);
    }

    private static List<String> resolveGraphicFiles(String cfgFile, String firstGraphicFile) {
        if (cfgFile != null) {
            List<String> known = KNOWN_GRAPHIC_FILES.get(cfgFile);
            if (known != null) {
                return known;
            }
        }
        if (StringUtils.isNotBlank(firstGraphicFile)
                && KNOWN_GRAPHIC_FILES.values().stream().anyMatch(list -> list.contains(firstGraphicFile))) {
            return List.of(firstGraphicFile);
        }
        return List.of();
    }

    private DischargeSummaryPageViewModel assembleDischargeSummary(FormPageRequest request) {
        int programNo = parseProgramNo(request.currentProgramId());
        String provNo = request.user() == null ? null : request.user().getLoggedInProviderNo();
        // Delegates to the same ClinicalFormService path used by FrmDischargeSummaryRecord.getCaisiFormRecord.
        Properties props = clinicalForms.loadDischargeSummaryCaisi(
                request.demographicNo(), request.formId(), provNo, programNo);
        Map<String, String> values = FormPageAssemblerSupport.propertiesToMap(props);

        Clinic clinic = clinicDao.getClinic();
        String clinicName = clinic == null ? "" : StringUtils.defaultString(clinic.getClinicName());
        String clinicPhone = clinic == null ? "" : StringUtils.defaultString(clinic.getClinicPhone());
        String clinicFax = clinic == null ? "" : StringUtils.defaultString(clinic.getClinicFax());

        String formLink = request.formId() > 0 ? "formDischargeSummaryPrint.jsp" : "formDischargeSummary.jsp";
        Locale locale = request.locale();
        DischargeSummaryPageViewModel.Settings settings = new DischargeSummaryPageViewModel.Settings(
                LocaleUtils.getMessage(locale, "form.dischargeSummary.msgSavePreview"),
                LocaleUtils.getMessage(locale, "global.msgWannaSave"),
                LocaleUtils.getMessage(locale, "global.msgSaveExit"),
                LocaleUtils.getMessage(locale, "global.msgTypeANumber"),
                LocaleUtils.getMessage(locale, "global.msgInvalidDatePrefix"));

        return new DischargeSummaryPageViewModel(
                formLink,
                request.formId(),
                request.viewOnly(),
                clinicName,
                clinicPhone,
                clinicFax,
                values,
                settings);
    }

    private static int parseProgramNo(String currentProgramId) {
        if (StringUtils.isBlank(currentProgramId)) {
            return 0;
        }
        try {
            return Integer.parseInt(currentProgramId.trim());
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }
}
