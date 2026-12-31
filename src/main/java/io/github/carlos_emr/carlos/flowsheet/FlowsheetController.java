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
package io.github.carlos_emr.carlos.flowsheet;

import java.io.IOException;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.time.DateFormatUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetUserCreatedDao;
import io.github.carlos_emr.carlos.commn.dao.Icd9Dao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.FlowSheetUserCreated;
import io.github.carlos_emr.carlos.commn.model.Icd9;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig;
import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument.Flowsheet;
import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument.Flowsheet.Header.Item;
import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument.Flowsheet.Measurement;
import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument.Flowsheet.Measurement.ValidationRule;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * The flowsheets that a clinic makes for itself, for one provider or for one patient. The pages of the flowsheet
 * manager ask for them as JSON.
 */
@Controller
public class FlowsheetController {

    private final FlowSheetUserCreatedDao flowsheets;
    private final FlowsheetDefinitionService definitions;
    private final ProviderDao providers;
    private final DemographicDao patients;
    private final Icd9Dao diagnoses;

    public FlowsheetController(FlowSheetUserCreatedDao flowsheets, FlowsheetDefinitionService definitions,
                               ProviderDao providers, DemographicDao patients, Icd9Dao diagnoses) {
        this.flowsheets = flowsheets;
        this.definitions = definitions;
        this.providers = providers;
        this.patients = patients;
        this.diagnoses = diagnoses;
    }

    record SystemFlowsheet(String name, String displayName, List<String> triggers) {
    }

    record OwnFlowsheet(Integer id, String displayName, String template, List<String> triggers, String dateCreated,
                        String createdBy, String details) {
    }

    record TemplateDetails(String recommendationColour, String warningColour, String dxTriggers) {
    }

    record FlowsheetDetails(String name, String template, String createdBy, String createdDate, List<String> triggers,
                            String recommendationColour, String warningColour, List<ItemDetails> items) {
    }

    record ItemDetails(FlowsheetItemKind kind, String type, String displayName, String guideline, String graphable,
                       String measuringInstruction, String validation) {
    }

    record Stored(boolean success, Integer id, boolean refreshPending) {
    }

    @GetMapping("/admin/FlowsheetListSystem")
    @RequiresPrivilege({"_admin", "_admin.flowsheet"})
    public void listSystem(HttpServletResponse response) throws IOException {
        MeasurementTemplateFlowSheetConfig config = MeasurementTemplateFlowSheetConfig.getInstance();
        List<SystemFlowsheet> results = config.getFlowsheetDisplayNames().entrySet().stream()
                .filter(name -> !config.getFlowSheet(name.getKey()).isCustom())
                .map(name -> new SystemFlowsheet(name.getKey(), name.getValue(),
                        labels(config.getFlowSheet(name.getKey()).getDxTriggers())))
                .toList();
        JsonResponseWriter.write(response, Map.of("results", results));
    }

    @GetMapping("/admin/FlowsheetList")
    @RequiresPrivilege({"_admin", "_admin.flowsheet"})
    public void list(@RequestParam String scope, HttpServletResponse response) throws IOException {
        List<OwnFlowsheet> results = flowsheets.findActiveByScope(scope).stream()
                .map(flowsheet -> new OwnFlowsheet(flowsheet.getId(), flowsheet.getDisplayName(),
                        flowsheet.getTemplate(), labels(triggers(flowsheet)), createdDate(flowsheet),
                        providerName(flowsheet.getCreatedBy()), whomItIsFor(flowsheet)))
                .toList();
        JsonResponseWriter.write(response, Map.of("results", results));
    }

    /** What the form for a new flowsheet takes over when its user chooses a template. */
    @GetMapping("/admin/FlowsheetTemplateDetails")
    @RequiresPrivilege({"_admin", "_admin.flowsheet"})
    public void showTemplate(@RequestParam String template, HttpServletResponse response) throws IOException {
        MeasurementFlowSheet flowsheet = MeasurementTemplateFlowSheetConfig.getInstance().getFlowSheet(template);
        if (flowsheet == null) {
            throw new FlowsheetNotFoundException("no such template");
        }
        JsonResponseWriter.write(response, new TemplateDetails(flowsheet.getRecommendationColour(),
                flowsheet.getWarningColour(), flowsheet.getDxTriggersString()));
    }

    @GetMapping("/admin/FlowsheetDetails")
    @RequiresPrivilege({"_admin", "_admin.flowsheet"})
    public void show(@RequestParam int id, HttpServletResponse response) throws IOException {
        FlowSheetUserCreated flowsheet = definitions.find(id);
        Flowsheet definition = definitions.definition(flowsheet);
        JsonResponseWriter.write(response, new FlowsheetDetails(flowsheet.getName(), flowsheet.getTemplate(),
                providerName(flowsheet.getCreatedBy()), createdDate(flowsheet), labels(triggers(flowsheet)),
                flowsheet.getRecommendationColour(), flowsheet.getWarningColour(),
                FlowsheetDefinitionService.items(definition).map(item -> details(definition, item)).toList()));
    }

    @PostMapping("/admin/FlowsheetAdd")
    @RequiresPrivilege(value = {"_admin", "_admin.flowsheet"}, level = SecurityInfoManager.WRITE)
    public void add(@ModelAttribute FlowsheetForm form, LoggedInInfo user, HttpServletResponse response)
            throws IOException {
        if (!form.namesWhomItIsFor()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        FlowSheetUserCreated flowsheet = newFlowsheet(form, user);
        if (StringUtils.isNotBlank(form.template())) {
            flowsheet.setXmlContent(definitions.copyOf(form.template(), flowsheet)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST)));
        }
        flowsheets.persist(flowsheet);
        JsonResponseWriter.write(response, new Stored(true, flowsheet.getId(), isRefreshPending(null)));
    }

    @PostMapping("/admin/FlowsheetDelete")
    @RequiresPrivilege(value = {"_admin", "_admin.flowsheet"}, level = SecurityInfoManager.WRITE)
    public void delete(@RequestParam int id, HttpServletResponse response) throws IOException {
        flowsheets.remove(id);
        JsonResponseWriter.write(response, new Stored(true, id, isRefreshPending(id)));
    }

    /** Reads all flowsheets again, also those that were stored past this controller. */
    @PostMapping("/admin/FlowsheetReload")
    @RequiresPrivilege(value = {"_admin", "_admin.flowsheet"}, level = SecurityInfoManager.WRITE)
    public void reload(HttpServletResponse response) throws IOException {
        MeasurementTemplateFlowSheetConfig.getInstance().reloadFlowsheets();
        JsonResponseWriter.write(response, Map.of("success", true));
    }

    private static FlowSheetUserCreated newFlowsheet(FlowsheetForm form, LoggedInInfo user) {
        FlowSheetUserCreated flowsheet = new FlowSheetUserCreated();
        flowsheet.setName(UUID.randomUUID().toString().substring(0, 4));
        flowsheet.setDisplayName(form.name());
        flowsheet.setTemplate(form.template());
        if (FlowSheetUserCreated.isProviderScope(form.scope())) {
            flowsheet.setScope(FlowSheetUserCreated.SCOPE_PROVIDER);
            flowsheet.setScopeProviderNo(form.providerNo());
        } else {
            flowsheet.setScope(form.scope());
        }
        if (FlowSheetUserCreated.SCOPE_PATIENT.equals(form.scope())) {
            flowsheet.setScopeDemographicNo(form.demographicNo());
        }
        flowsheet.setDxcodeTriggers(form.triggers());
        flowsheet.setRecommendationColour(form.recommendationColour());
        flowsheet.setWarningColour(form.warningColour());
        flowsheet.setArchived(false);
        flowsheet.setTopHTML("");
        flowsheet.setCreatedDate(new Date());
        flowsheet.setCreatedBy(user.getLoggedInProviderNo());
        return flowsheet;
    }

    /**
     * Brings the flowsheets in memory up to date with a change that is stored already.
     *
     * @param deleted the flowsheet that was deleted, or {@code null}
     * @return whether that failed: the change is kept then, and the flowsheets are read again a little later
     */
    private static boolean isRefreshPending(Integer deleted) {
        try {
            MeasurementTemplateFlowSheetConfig config = MeasurementTemplateFlowSheetConfig.getInstance();
            if (deleted != null) {
                config.evictDeletedCustomFlowsheet(deleted);
            }
            config.reloadFlowsheets();
            return false;
        } catch (RuntimeException failure) {
            MiscUtils.getLogger().warn("Custom flowsheet saved, registry refresh pending: {}",
                    LogSafe.exceptionTrace(failure));
            return true;
        }
    }

    private static ItemDetails details(Flowsheet flowsheet, Item item) {
        Optional<Measurement> measurement = FlowsheetDefinitionService.measurement(flowsheet, item);
        return new ItemDetails(FlowsheetItemKind.of(item), FlowsheetDefinitionService.typeOf(item),
                item.getDisplayName(), item.getGuideline(), item.getGraphable(),
                measurement.map(Measurement::getMeasuringInstrc).orElse(null),
                measurement.map(Measurement::getValidationRule).map(ValidationRule::getName).orElse(null));
    }

    private static String createdDate(FlowSheetUserCreated flowsheet) {
        return DateFormatUtils.format(flowsheet.getCreatedDate(), "yyyy-MM-dd HH:mm");
    }

    private String whomItIsFor(FlowSheetUserCreated flowsheet) {
        if (FlowSheetUserCreated.isProviderScope(flowsheet.getScope())) {
            return providerName(flowsheet.getScopeProviderNo());
        }
        Demographic patient = FlowSheetUserCreated.SCOPE_PATIENT.equals(flowsheet.getScope())
                ? patients.getDemographicById(flowsheet.getScopeDemographicNo()) : null;
        return patient == null ? "" : patient.getFormattedName();
    }

    /** The name to show for a provider number, or an empty text when no such provider is known. */
    private String providerName(String providerNo) {
        Provider provider = StringUtils.isEmpty(providerNo) ? null : providers.getProvider(providerNo);
        return provider == null ? "" : provider.getFormattedName();
    }

    private static String[] triggers(FlowSheetUserCreated flowsheet) {
        return StringUtils.split(flowsheet.getDxcodeTriggers(), ',');
    }

    /** The diagnoses that offer a flowsheet, with the description of those that ICD-9 has. */
    private List<String> labels(String[] triggers) {
        return triggers == null ? List.of() : Arrays.stream(triggers).map(this::label).toList();
    }

    private String label(String trigger) {
        String[] parts = trigger.split(":");
        Icd9 diagnosis = parts.length == 2 && "icd9".equals(parts[0]) ? diagnoses.findByCode(parts[1]) : null;
        return diagnosis == null ? trigger : diagnosis.getDescription() + "(" + trigger + ")";
    }
}
