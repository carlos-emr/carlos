/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.commn.web;

import java.util.HashMap;
import java.util.Hashtable;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetCustomizationDao;
import io.github.carlos_emr.carlos.commn.model.FlowSheetCustomization;
import io.github.carlos_emr.carlos.commn.service.FlowSheetCustomizationPersister;
import io.github.carlos_emr.carlos.commn.service.FlowSheetCustomizationPersister.Target;
import io.github.carlos_emr.carlos.commn.service.FlowSheetCustomizationService;
import io.github.carlos_emr.carlos.commn.service.FlowSheetCustomizationService.CascadeCheckResult;
import io.github.carlos_emr.carlos.commn.service.FlowSheetCustomizationService.ScopeLevel;
import io.github.carlos_emr.carlos.demographic.PatientHeaderViewModelAssembler;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.FlowSheetItem;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypeBeanHandler;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosEditFlowsheetViewModelAssembler;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosHealthTrackerReturn;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.FlowsheetRuleParser;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.FlowsheetRuleValidator;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.InvalidRuleDefinitionException;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.Recommendation;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.TargetColour;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlFormat;

/**
 * The changes in the flowsheet editor: a new measurement, other settings of one, hiding it, and taking each of these back.
 * They apply to one patient, to all patients of the user or to the clinic, which only an administrator may change.
 */
@Controller
@RequiresPrivilege(value = "_flowsheet", level = SecurityInfoManager.WRITE)
public class FlowSheetCustomController {
    private static final String PATIENT_RECORD = "_demographic";

    private static final Logger logger = MiscUtils.getLogger();
    private static final String EDITOR = "encounter/oscarMeasurements/adminFlowsheet/EditFlowsheet";

    private final FlowSheetCustomizationPersister changes;
    private final FlowSheetCustomizationDao flowSheetCustomizationDao;
    private final FlowSheetCustomizationService scopes;
    private final SecurityInfoManager securityInfoManager;
    private final PatientHeaderViewModelAssembler patientHeaders;
    private final CarlosEditFlowsheetViewModelAssembler editFlowsheetViewModels;
    private final EctMeasurementTypeBeanHandler measurementTypeBeanHandler;

    public FlowSheetCustomController(FlowSheetCustomizationPersister changes,
                                     FlowSheetCustomizationDao flowSheetCustomizationDao,
                                     FlowSheetCustomizationService scopes,
                                     SecurityInfoManager securityInfoManager,
                                     PatientHeaderViewModelAssembler patientHeaders,
                                     CarlosEditFlowsheetViewModelAssembler editFlowsheetViewModels,
                                     EctMeasurementTypeBeanHandler measurementTypeBeanHandler) {
        this.changes = changes;
        this.flowSheetCustomizationDao = flowSheetCustomizationDao;
        this.scopes = scopes;
        this.securityInfoManager = securityInfoManager;
        this.patientHeaders = patientHeaders;
        this.editFlowsheetViewModels = editFlowsheetViewModels;
        this.measurementTypeBeanHandler = measurementTypeBeanHandler;
    }

    /**
     * Reads the settings of the measurement and its rules from the request itself, because the fields of the rules are
     * numbered.
     *
     * @param count the position of the measurement that the new one follows; missing or 0 when it comes last
     */
    @PostMapping("/encounter/oscarMeasurements/adminFlowsheet/FlowSheetCustomAddMeasurement")
    public String addMeasurement(@ModelAttribute FlowSheetChangeForm form, @RequestParam(required = false) Integer count,
                                 HttpServletRequest request, LoggedInInfo user, PageMessages messages, Model model) {
        requireNamedPatient(form, user);
        Target target = authorizedTarget(form, user);
        Map<String, String> fields = fields(request);
        String measurement = form.measurement();
        if (StringUtils.isBlank(measurement)) {
            return refused(request, user, model, form.flowsheet(), "Measurement is required to save a flowsheet customization.", form.patient());
        }
        // An item whose type the clinic does not have can be neither shown nor entered.
        if (measurementTypeBeanHandler.getMeasurementType(measurement) == null) {
            return refused(request, user, model, form.flowsheet(), messages.text("flowsheet.chooseMeasurement"), form.patient());
        }
        List<String> measurements = flowsheet(target).getMeasurementList();
        if (count != null && count != 0 && (count < 0 || count >= measurements.size())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        String after = count == null || count == 0 ? null : measurements.get(count);

        List<Recommendation> rules = FlowsheetRuleParser.monthRanges(fields, measurement);
        if (!areValid(rules, List.of(), measurement)) {
            return refused(request, user, model, form.flowsheet(), "Invalid rule definition.", form.patient());
        }
        FlowSheetItem item = item(measurement, fields);
        item.setRecommendations(rules);
        return answer(changes.add(target, measurement, xml(item), after), "Cannot add measurement: blocked at", request, user, form, model, form.patient());
    }

    /** Reads the settings from the request itself, because the fields of the rules and targets are numbered. */
    @PostMapping("/encounter/oscarMeasurements/adminFlowsheet/FlowSheetCustomUpdateMeasurement")
    public String updateMeasurement(@ModelAttribute FlowSheetChangeForm form, @RequestParam("measurement_type") String measurement,
                                    HttpServletRequest request, LoggedInInfo user, Model model) {
        requireNamedPatient(form, user);
        Target target = authorizedTarget(form, user);
        Map<String, String> fields = fields(request);
        flowsheet(target);
        FlowSheetItem item = item(measurement, fields);
        List<Recommendation> rules = FlowsheetRuleParser.recommendations(fields);
        List<TargetColour> targets = FlowsheetRuleParser.targets(fields);
        if (!areValid(rules, targets, item.getItemName())) {
            return refused(request, user, model, form.flowsheet(), "Invalid rule definition.", form.patient());
        }
        item.setTargetColour(targets);
        item.setRecommendations(rules);
        changes.update(target, item.getItemName(), xml(item));
        return editor(form);
    }

    @PostMapping("/encounter/oscarMeasurements/adminFlowsheet/FlowSheetCustomHideMeasurement")
    public String hideMeasurement(@ModelAttribute FlowSheetChangeForm form, HttpServletRequest request, LoggedInInfo user, Model model) {
        Target target = authorizedTarget(form, user);
        flowsheet(target);
        requireMeasurement(form);
        Integer authorizedPatient = target.level() == ScopeLevel.PATIENT ? form.patient() : null;
        return answer(changes.hide(target, form.measurement()), "Cannot hide measurement: blocked at", request, user, form, model, authorizedPatient);
    }

    @PostMapping("/encounter/oscarMeasurements/adminFlowsheet/FlowSheetCustomRestoreMeasurement")
    public String restoreMeasurement(@ModelAttribute FlowSheetChangeForm form, HttpServletRequest request, LoggedInInfo user, Model model) {
        Target target = authorizedTarget(form, user);
        requireMeasurement(form);
        Integer authorizedPatient = target.level() == ScopeLevel.PATIENT ? form.patient() : null;
        return answer(changes.restore(target, form.measurement()), "Cannot restore measurement: blocked at", request, user, form, model, authorizedPatient);
    }

    @PostMapping("/encounter/oscarMeasurements/adminFlowsheet/FlowSheetCustomRevertMeasurement")
    public String revertMeasurement(@ModelAttribute FlowSheetChangeForm form, HttpServletRequest request, LoggedInInfo user, Model model) {
        Target target = authorizedTarget(form, user);
        requireMeasurement(form);
        Integer authorizedPatient = target.level() == ScopeLevel.PATIENT ? form.patient() : null;
        return answer(changes.revert(target, form.measurement()), "Cannot revert measurement: blocked at", request, user, form, model, authorizedPatient);
    }

    /** @param id the change to take back, as the list of changes names it */
    @PostMapping("/encounter/oscarMeasurements/adminFlowsheet/FlowSheetCustomRemoveChange")
    public String removeChange(@ModelAttribute FlowSheetChangeForm form, @RequestParam int id, HttpServletRequest request, LoggedInInfo user, Model model) {
        requireNamedPatient(form, user);
        Target target = authorizedTarget(form, user);
        return answer(changes.takeBack(target, id), "Cannot remove customization: created at", request, user, form, model, form.patient());
    }

    /**
     * The editor after a change. It asks for the rights of the change and no other one, so that whoever changed something
     * sees it. Links open {@code ViewEditFlowsheet}, which belongs to the chart and asks for the right to that.
     */
    @GetMapping("/encounter/oscarMeasurements/adminFlowsheet/FlowSheetCustomEditor")
    public String showEditor(@ModelAttribute FlowSheetChangeForm form, HttpServletRequest request, LoggedInInfo user, Model model) {
        requireNamedPatient(form, user);
        authorizedTarget(form, user);
        String patientId = form.patient() == null ? null : form.patient().toString();
        if (patientId != null) {
            model.addAttribute("patientHeader", patientHeaders.assemble(patientId));
        }
        CarlosHealthTrackerReturn.fromRequest(request);
        String flowsheet = CarlosEditFlowsheetViewModelAssembler.resolveFlowsheet(request, form.flowsheet());
        String demographic = CarlosEditFlowsheetViewModelAssembler.resolveDemographic(request, patientId);
        boolean hasErrorMessage = request.getAttribute("errorMessage") != null;
        boolean hasDemographic = demographic != null && !demographic.isEmpty();
        boolean demographicIsNumeric = !hasDemographic || demographic.matches("\\d+");
        MeasurementTemplateFlowSheetConfig templateConfig = null;
        MeasurementFlowSheet savedFlowsheet = null;
        MeasurementFlowSheet mFlowsheet = null;
        List<FlowSheetCustomization> custList = List.of();
        boolean forAllPatients = false;
        boolean forProvider = false;
        if (!flowsheet.isEmpty() && !(hasDemographic && !demographicIsNumeric && !hasErrorMessage)) {
            String providerNo = user.getLoggedInProviderNo();
            Integer flowsheetPatient = hasDemographic && demographicIsNumeric ? Integer.valueOf(demographic) : null;
            templateConfig = MeasurementTemplateFlowSheetConfig.getInstance();
            savedFlowsheet = templateConfig.getFlowSheet(flowsheet, providerNo, flowsheetPatient);
            if (savedFlowsheet != null) {
                String scope = request.getParameter("scope");
                if ("clinic".equals(scope)) {
                    custList = flowSheetCustomizationDao.getFlowSheetCustomizations(flowsheet);
                } else if (flowsheetPatient == null) {
                    custList = flowSheetCustomizationDao.getFlowSheetCustomizations(flowsheet, providerNo);
                } else {
                    custList = flowSheetCustomizationDao.getFlowSheetCustomizations(flowsheet, providerNo, flowsheetPatient);
                }
                if (custList == null) {
                    custList = List.of();
                }
                forAllPatients = templateConfig.getFlowSheet(flowsheet) != null;
                forProvider = flowsheetPatient == null
                        || templateConfig.getFlowSheet(flowsheet, providerNo, null) != null;
                mFlowsheet = templateConfig.getFlowSheet(flowsheet, providerNo, flowsheetPatient, custList);
            }
        }
        model.addAttribute("page", editFlowsheetViewModels.assemble(
                request, user, form.flowsheet(), patientId, null,
                savedFlowsheet, mFlowsheet, custList, forAllPatients, forProvider, templateConfig));
        return EDITOR;
    }

    /** The right to change the patient's record, or patients' records in general, and for the clinic the right to administer. */
    private Target authorizedTarget(FlowSheetChangeForm form, LoggedInInfo user) {
        Target target = form.target(user.getLoggedInProviderNo());
        if (target.level() == ScopeLevel.PATIENT) {
            PatientRecordAccess.require(securityInfoManager, user, target.patient().toString(), PATIENT_RECORD, SecurityInfoManager.WRITE);
        } else if (!securityInfoManager.hasPrivilege(user, PATIENT_RECORD, SecurityInfoManager.WRITE, null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        scopes.validateScopePermission(user, form.scope());
        return target;
    }

    /** These forms can also name a patient when the change is for the clinic. */
    private void requireNamedPatient(FlowSheetChangeForm form, LoggedInInfo user) {
        if (form.patient() != null) {
            PatientRecordAccess.require(securityInfoManager, user, form.patient().toString(), PATIENT_RECORD, SecurityInfoManager.WRITE);
        }
    }

    private static void requireMeasurement(FlowSheetChangeForm form) {
        if (!form.isComplete()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
    }

    /** A flowsheet that was made for one patient or provider is known only through them. */
    private static MeasurementFlowSheet flowsheet(Target target) {
        MeasurementFlowSheet flowsheet = target.flowsheet() == null ? null
                : MeasurementTemplateFlowSheetConfig.getInstance().getFlowSheet(target.flowsheet(), target.userNo(), target.patient());
        if (flowsheet == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return flowsheet;
    }

    /** The first value of every field that the request has. */
    private static Map<String, String> fields(HttpServletRequest request) {
        Map<String, String> fields = new HashMap<>();
        request.getParameterMap().forEach((name, values) -> fields.put(name, values[0]));
        return fields;
    }

    private static FlowSheetItem item(String measurement, Map<String, String> fields) {
        Hashtable<String, String> settings = new Hashtable<>();
        settings.put("measurement_type", measurement);
        for (String name : List.of("display_name", "guideline", "graphable", "value_name")) {
            settings.put(name, Objects.requireNonNullElse(fields.get(name), ""));
        }
        return new FlowSheetItem(settings);
    }

    private static String xml(FlowSheetItem item) {
        return MeasurementTemplateFlowSheetConfig.getInstance().getItemFromObject(item).toXml(XmlFormat.pretty());
    }

    private static boolean areValid(List<Recommendation> rules, List<TargetColour> targets, String measurement) {
        try {
            targets.forEach(FlowsheetRuleValidator::validate);
            rules.forEach(rule -> FlowsheetRuleValidator.validate(rule, measurement));
            return true;
        } catch (InvalidRuleDefinitionException invalid) {
            logger.warn("Refused a rule of a flowsheet: {}", LogSafe.exceptionTrace(invalid));
            return false;
        }
    }

    private String answer(CascadeCheckResult result, String refusal, HttpServletRequest request, LoggedInInfo user,
                          FlowSheetChangeForm form, Model model, Integer authorizedPatient) {
        return result.isBlocked()
                ? refused(request, user, model, form.flowsheet(), refusal + " " + result.getBlockingLevel() + " level", authorizedPatient)
                : editor(form);
    }

    /** The editor reads the flowsheet and the patient from the request, which is the one that was refused. */
    private String refused(HttpServletRequest request, LoggedInInfo user, Model model,
                           String flowsheet, String message, Integer authorizedPatient) {
        String patientId = authorizedPatient == null ? null : authorizedPatient.toString();
        if (patientId != null) {
            model.addAttribute("patientHeader", patientHeaders.assemble(patientId));
        }
        model.addAttribute("errorMessage", message);
        CarlosHealthTrackerReturn.fromRequest(request);
        String resolvedFlowsheet = CarlosEditFlowsheetViewModelAssembler.resolveFlowsheet(request, flowsheet);
        String demographic = CarlosEditFlowsheetViewModelAssembler.resolveDemographic(request, patientId);
        boolean hasDemographic = demographic != null && !demographic.isEmpty();
        boolean demographicIsNumeric = !hasDemographic || demographic.matches("\\d+");
        MeasurementTemplateFlowSheetConfig templateConfig = null;
        MeasurementFlowSheet savedFlowsheet = null;
        MeasurementFlowSheet mFlowsheet = null;
        List<FlowSheetCustomization> custList = List.of();
        boolean forAllPatients = false;
        boolean forProvider = false;
        if (!resolvedFlowsheet.isEmpty()) {
            String providerNo = user.getLoggedInProviderNo();
            Integer flowsheetPatient = hasDemographic && demographicIsNumeric ? Integer.valueOf(demographic) : null;
            templateConfig = MeasurementTemplateFlowSheetConfig.getInstance();
            savedFlowsheet = templateConfig.getFlowSheet(resolvedFlowsheet, providerNo, flowsheetPatient);
            if (savedFlowsheet != null) {
                String scope = request.getParameter("scope");
                if ("clinic".equals(scope)) {
                    custList = flowSheetCustomizationDao.getFlowSheetCustomizations(resolvedFlowsheet);
                } else if (flowsheetPatient == null) {
                    custList = flowSheetCustomizationDao.getFlowSheetCustomizations(resolvedFlowsheet, providerNo);
                } else {
                    custList = flowSheetCustomizationDao.getFlowSheetCustomizations(resolvedFlowsheet, providerNo, flowsheetPatient);
                }
                if (custList == null) {
                    custList = List.of();
                }
                forAllPatients = templateConfig.getFlowSheet(resolvedFlowsheet) != null;
                forProvider = flowsheetPatient == null
                        || templateConfig.getFlowSheet(resolvedFlowsheet, providerNo, null) != null;
                mFlowsheet = templateConfig.getFlowSheet(resolvedFlowsheet, providerNo, flowsheetPatient, custList);
            }
        }
        model.addAttribute("page", editFlowsheetViewModels.assemble(
                request, user, flowsheet, patientId, message,
                savedFlowsheet, mFlowsheet, custList, forAllPatients, forProvider, templateConfig));
        return EDITOR;
    }

    /** After a change for the clinic the editor shows the clinic, also when the change came from the chart of a patient. */
    private static String editor(FlowSheetChangeForm form) {
        LocalAddress editor = LocalAddress.of("/encounter/oscarMeasurements/adminFlowsheet/FlowSheetCustomEditor")
                .with("flowsheet", form.flowsheet()).withOptional("demographic", form.isForClinic() ? null : form.patient())
                .withOptional("scope", form.scope());
        if (form.htracker() != null) {
            editor.with("htracker", form.htracker()).withOptional("appointmentNo", form.appointmentNo());
        }
        return "redirect:" + editor;
    }
}
