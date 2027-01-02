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
 * <p>
 * Modifications by CARLOS Contributors, 2026.
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.data.MeasurementTypes;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementTypeLoader;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementTypePersister;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import jakarta.validation.Valid;
import org.apache.commons.collections4.ListUtils;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/** The types of measurements that the charts offer, and their measuring instructions: Administration, Customize Measurements. */
@Controller
public class MeasurementTypeController {

    private static final String LIST = "/encounter/oscarMeasurements/SetupDisplayMeasurementTypes";

    private final MeasurementTypeLoader types;
    private final MeasurementTypePersister persister;

    public MeasurementTypeController(MeasurementTypeLoader types, MeasurementTypePersister persister) {
        this.types = types;
        this.persister = persister;
    }

    @GetMapping(LIST)
    @RequiresPrivilege(value = {"_admin", "_admin.measurements"}, level = SecurityInfoManager.WRITE)
    public String list(Model model) {
        model.addAttribute("page", new MeasurementTypesViewModel(types.all()));
        return "encounter/oscarMeasurements/DisplayMeasurementTypes";
    }

    @GetMapping("/encounter/oscarMeasurements/SetupAddMeasurementType")
    @RequiresPrivilege(value = "_admin.measurements", level = SecurityInfoManager.WRITE)
    public String showAddForm(Model model) {
        model.addAttribute("page", new MeasurementTypeFormViewModel(List.of(), types.rules()));
        return "encounter/oscarMeasurements/AddMeasurementType";
    }

    @GetMapping("/encounter/oscarMeasurements/SetupAddMeasuringInstruction")
    @RequiresPrivilege(value = "_admin.measurements", level = SecurityInfoManager.WRITE)
    public String showInstructionForm(Model model) {
        model.addAttribute("page", new MeasurementTypeFormViewModel(types.names(), types.rules()));
        return "encounter/oscarMeasurements/AddMeasuringInstruction";
    }

    /** Stores a type or says what is wrong with it. The form is shown again either way, for the next type. */
    @PostMapping("/encounter/oscarMeasurements/AddMeasurementType")
    @RequiresPrivilege(value = {"_admin", "_admin.measurements"}, level = SecurityInfoManager.WRITE)
    public String add(@Valid @ModelAttribute MeasurementTypeForm form, BindingResult problems, Model model,
            PageMessages messages) {
        if (problems.hasErrors()) {
            addActionErrors(messages, problems);
            return showAddForm(model);
        }
        if (persister.add(form.toType())) {
            useInCharts();
            messages.addNote("encounter.oscarMeasurements.AddMeasurementType.successful");
        } else {
            messages.addError("error.encounter.Measurements.duplicateTypeName");
        }
        return showAddForm(model);
    }

    /** Stores one more instruction for a type or says what is wrong with it. The form is shown again either way. */
    @PostMapping("/encounter/oscarMeasurements/AddMeasuringInstruction")
    @RequiresPrivilege(value = {"_admin", "_admin.measurements"}, level = SecurityInfoManager.WRITE)
    public String addInstruction(@Valid @ModelAttribute MeasuringInstructionForm form, BindingResult problems,
            Model model, PageMessages messages) {
        if (problems.hasErrors()) {
            addActionErrors(messages, problems);
            return showInstructionForm(model);
        }
        switch (persister.addInstruction(form.typeDisplayName(), form.measuringInstrc(), form.validation())) {
            case ADDED -> {
                useInCharts();
                messages.addNote("encounter.oscarMeasurements.AddMeasuringInstruction.successful", "!");
            }
            case EXISTS -> messages.addError("error.encounter.Measurements.duplicateTypeName");
            default -> messages.addError("errors.invalid",
                    messages.text("encounter.oscarMeasurements.Measurements.headingDisplayName"));
        }
        return showInstructionForm(model);
    }

    /** Deletes the ticked types. Without any it only reads the types for the charts anew. */
    @PostMapping("/encounter/oscarMeasurements/DeleteMeasurementTypes")
    @RequiresPrivilege(value = {"_admin", "_admin.measurements"}, level = SecurityInfoManager.WRITE)
    public String delete(@RequestParam(required = false) List<Integer> deleteCheckbox) {
        persister.delete(ListUtils.emptyIfNull(deleteCheckbox));
        useInCharts();
        return "redirect:" + LIST;
    }

    /** Mirrors resolved field errors into actionErrors because the measurement type JSPs render only actionErrors. */
    private static void addActionErrors(PageMessages messages, BindingResult problems) {
        messages.addErrors(problems);
        messages.fieldErrors().values().forEach(texts -> texts.forEach(messages::addErrorText));
    }

    /** The charts read the types from a list in memory. */
    private static void useInCharts() {
        MeasurementTypes.getInstance().reInit();
    }
}
