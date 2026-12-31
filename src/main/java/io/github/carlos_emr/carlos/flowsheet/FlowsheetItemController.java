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
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;

import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument.Flowsheet;
import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument.Flowsheet.Header;
import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument.Flowsheet.Header.Item;
import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument.Flowsheet.Measurement;
import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument.Flowsheet.Measurement.ValidationRule;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prevention.PreventionDisplayConfig;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;

/** The items of a flowsheet that a clinic made: the measurements and preventions that it shows for a patient. */
@Controller
public class FlowsheetItemController {

    private final FlowsheetDefinitionService definitions;
    private final MeasurementTypeDao measurementTypes;
    private final ValidationsDao validations;

    public FlowsheetItemController(FlowsheetDefinitionService definitions, MeasurementTypeDao measurementTypes,
                                   ValidationsDao validations) {
        this.definitions = definitions;
        this.measurementTypes = measurementTypes;
        this.validations = validations;
    }

    /** An entry of one of the lists from which the pages choose. */
    record Choice(Object id, String displayName) {
    }

    record ItemDetails(String displayName, String guideline, String graphable, String measuringInstruction,
                       Integer validationId) {
    }

    @GetMapping("/admin/FlowsheetMeasurementTypes")
    @RequiresPrivilege({"_admin", "_admin.flowsheet"})
    public void listMeasurementTypes(HttpServletResponse response) throws IOException {
        answer(response, measurementTypes.findAll().stream()
                .map(type -> new Choice(type.getId(), type.getTypeDisplayName())));
    }

    @GetMapping("/admin/FlowsheetPreventionTypes")
    @RequiresPrivilege({"_admin", "_admin.flowsheet"})
    public void listPreventionTypes(HttpServletResponse response) throws IOException {
        answer(response, preventions().map(name -> new Choice(name, name)));
    }

    @GetMapping("/admin/FlowsheetValidations")
    @RequiresPrivilege({"_admin", "_admin.flowsheet"})
    public void listValidations(HttpServletResponse response) throws IOException {
        answer(response, validations.findAll().stream()
                .map(validation -> new Choice(validation.getId(), validation.getName())));
    }

    @GetMapping("/admin/FlowsheetItemDetails")
    @RequiresPrivilege({"_admin", "_admin.flowsheet"})
    public void show(@RequestParam int flowsheetId, @RequestParam String measurementType, HttpServletResponse response)
            throws IOException {
        Flowsheet flowsheet = definitions.definition(flowsheetId);
        Item item = FlowsheetDefinitionService.item(flowsheet, measurementType);
        Optional<Measurement> measurement = FlowsheetDefinitionService.measurement(flowsheet, measurementType);
        Integer validationId = measurement.map(Measurement::getValidationRule).map(ValidationRule::getName)
                .flatMap(name -> validations.findByName(name).stream().findFirst()).map(Validations::getId)
                .orElse(null);
        JsonResponseWriter.write(response, new ItemDetails(item.getDisplayName(), item.getGuideline(),
                item.getGraphable(), measurement.map(Measurement::getMeasuringInstrc).orElse(null), validationId));
    }

    @PostMapping("/admin/FlowsheetAddMeasurement")
    @RequiresPrivilege(value = {"_admin", "_admin.flowsheet"}, level = SecurityInfoManager.WRITE)
    public void addMeasurement(@RequestParam int flowsheetId, @RequestParam int measurementTypeId,
                               HttpServletResponse response) throws IOException {
        MeasurementType type = measurementTypes.find(measurementTypeId);
        if (type == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        definitions.change(flowsheetId, flowsheet -> {
            if (has(flowsheet, Item::getMeasurementType, type.getType())) {
                return;
            }
            Item item = FlowsheetDefinitionService.header(flowsheet).addNewItem();
            item.setMeasurementType(type.getType());
            item.setDisplayName(type.getTypeDescription());
            item.setGuideline("todo");
            item.setGraphable("yes");
            item.setValueName(type.getTypeDescription());
            // An item that was removed has left the description of its measurement behind.
            if (FlowsheetDefinitionService.measurement(flowsheet, type.getType()).isEmpty()) {
                describe(flowsheet.addNewMeasurement(), type);
            }
        });
        confirm(response);
    }

    @PostMapping("/admin/FlowsheetAddPrevention")
    @RequiresPrivilege(value = {"_admin", "_admin.flowsheet"}, level = SecurityInfoManager.WRITE)
    public void addPrevention(@RequestParam int flowsheetId, @RequestParam String preventionType,
                              HttpServletResponse response) throws IOException {
        if (preventions().noneMatch(preventionType::equals)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        definitions.change(flowsheetId, flowsheet -> {
            if (has(flowsheet, Item::getPreventionType, preventionType)) {
                return;
            }
            Item item = FlowsheetDefinitionService.header(flowsheet).addNewItem();
            item.setPreventionType(preventionType);
            item.setDisplayName(preventionType);
            item.setGuideline("");
            item.setGraphable("no");
            item.setValueName("");
        });
        confirm(response);
    }

    @PostMapping("/admin/FlowsheetItemSave")
    @RequiresPrivilege(value = {"_admin", "_admin.flowsheet"}, level = SecurityInfoManager.WRITE)
    public void save(@RequestParam int flowsheetId, @ModelAttribute FlowsheetItemForm form,
                     HttpServletResponse response) throws IOException {
        definitions.change(flowsheetId, flowsheet -> {
            Item item = FlowsheetDefinitionService.item(flowsheet, form.measurementType());
            item.setDisplayName(form.displayName());
            item.setGuideline(form.guideline());
            item.setGraphable(form.graphable());
            FlowsheetDefinitionService.measurement(flowsheet, form.measurementType()).ifPresent(measurement -> {
                measurement.setMeasuringInstrc(form.measuringInstruction());
                if (form.validations() != null) {
                    setValidation(measurement, form.validations());
                }
            });
        });
        confirm(response);
    }

    /** @param type the code of the measurement or the name of the prevention */
    @PostMapping("/admin/FlowsheetItemRemove")
    @RequiresPrivilege(value = {"_admin", "_admin.flowsheet"}, level = SecurityInfoManager.WRITE)
    public void remove(@RequestParam int flowsheetId, @RequestParam("id") String type, HttpServletResponse response)
            throws IOException {
        definitions.change(flowsheetId, flowsheet -> {
            Header header = FlowsheetDefinitionService.header(flowsheet);
            for (int position = header.sizeOfItemArray() - 1; position >= 0; position--) {
                if (type.equals(FlowsheetDefinitionService.typeOf(header.getItemArray(position)))) {
                    header.removeItem(position);
                }
            }
        });
        confirm(response);
    }

    private static Stream<String> preventions() {
        return PreventionDisplayConfig.getInstance().getPreventions().stream()
                .map(prevention -> prevention.get("name"));
    }

    /** A flowsheet can show a measurement and a prevention of the same name, so only one kind is looked at. */
    private static boolean has(Flowsheet flowsheet, Function<Item, String> kind, String type) {
        return FlowsheetDefinitionService.items(flowsheet).map(kind).anyMatch(type::equals);
    }

    private void describe(Measurement measurement, MeasurementType type) {
        measurement.setType(type.getType());
        measurement.setTypeDesc(type.getTypeDescription());
        measurement.setTypeDisplayName(type.getTypeDisplayName());
        measurement.setMeasuringInstrc(type.getMeasuringInstruction());
        if (StringUtils.isNotEmpty(type.getValidation())) {
            setValidation(measurement, Integer.parseInt(type.getValidation()));
        }
    }

    /** Writes every part of a validation, so that the rule never carries one's name and another's limits. */
    private void setValidation(Measurement measurement, int validationId) {
        Validations validation = validations.find(validationId);
        if (validation == null) {
            return;
        }
        ValidationRule present = measurement.getValidationRule();
        ValidationRule rule = present == null ? measurement.addNewValidationRule() : present;
        rule.setName(validation.getName());
        rule.setMaxValue(text(validation.getMaxValue()));
        rule.setMinValue(text(validation.getMinValue()));
        rule.setIsDate(Boolean.TRUE.equals(validation.isDate()) ? "1" : "");
        rule.setIsNumeric(Boolean.TRUE.equals(validation.isNumeric()) ? "1" : "");
        rule.setRegularExp(StringUtils.trimToEmpty(validation.getRegularExp()));
        rule.setMaxLength(text(validation.getMaxLength()));
        rule.setMinLength(text(validation.getMinLength()));
    }

    private static String text(Number limit) {
        return limit == null ? "" : limit.toString();
    }

    private static void answer(HttpServletResponse response, Stream<Choice> choices) throws IOException {
        List<Choice> results = choices.toList();
        JsonResponseWriter.write(response, Map.of("results", results));
    }

    private static void confirm(HttpServletResponse response) throws IOException {
        JsonResponseWriter.write(response, Map.of("success", true));
    }
}
