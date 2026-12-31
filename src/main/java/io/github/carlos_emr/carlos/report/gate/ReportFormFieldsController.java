/**
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.report.gate;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.ReportConfigDao;
import io.github.carlos_emr.carlos.commn.dao.ReportItemDao;
import io.github.carlos_emr.carlos.commn.model.ReportConfig;
import io.github.carlos_emr.carlos.commn.model.ReportItem;
import io.github.carlos_emr.carlos.commn.service.ReportConfigurationService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.service.ReportFieldService;
import io.github.carlos_emr.carlos.report.service.ReportFieldService.Field;

/**
 * The fields of a configured report: those of an encounter form, those of the patient, their captions and their order.
 * A field is one of the columns that {@link ReportFieldService} offers for its table, never a name that was only sent.
 */
@Controller
public class ReportFormFieldsController {

    /** The name under which the two pages with the fields store and read them. */
    private static final String SAVED_AS = "default";

    private final ReportItemDao reports;
    private final ReportConfigDao configuredFields;
    private final ReportConfigurationService configuration;
    private final ReportFieldService fields;

    public ReportFormFieldsController(ReportItemDao reports, ReportConfigDao configuredFields,
            ReportConfigurationService configuration, ReportFieldService fields) {
        this.reports = reports;
        this.configuredFields = configuredFields;
        this.configuration = configuration;
        this.fields = fields;
    }

    /** Shows the fields of a form: of the one that is named, or of the first one that the report uses already. */
    @GetMapping(path = "/report/ViewReportFormConfig", params = "!submit")
    @RequiresPrivilege({"_report", "_admin.reporting"})
    public String showFormFields(@RequestParam int id, @RequestParam(required = false) String tableName, Model model) {
        return formFields(id, tableName != null ? tableName
                : configuredFields.findFormTableNames(id).stream().findFirst().orElse(""), model);
    }

    @GetOrPostMapping("/report/ReportFormConfigSelectTable")
    @RequiresPrivilege({"_report", "_admin.reporting"})
    public String selectForm(@RequestParam int id, @RequestParam String selTable, Model model) {
        return formFields(id, fields.isReportTable(selTable) ? selTable : "", model);
    }

    @PostMapping("/report/ReportFormConfigAddField")
    @RequiresPrivilege(value = {"_report", "_admin.reporting"}, level = SecurityInfoManager.WRITE)
    public String addFormField(@RequestParam int id, @RequestParam String tableName,
            @RequestParam(required = false) List<String> selField, Model model) {
        add(id, tableName, selField);
        return formFields(id, tableName, model);
    }

    @PostMapping("/report/ReportFormConfigDeleteField")
    @RequiresPrivilege(value = {"_report", "_admin.reporting"}, level = SecurityInfoManager.WRITE)
    public String removeFormField(@RequestParam int id, @RequestParam String tableName,
            @RequestParam(required = false) Integer selConfig, Model model) {
        remove(id, selConfig);
        return formFields(id, tableName, model);
    }

    @GetMapping(path = "/report/ViewReportFormDemoConfig", params = "!submit")
    @RequiresPrivilege({"_report", "_admin.reporting"})
    public String showPatientFields(@RequestParam int id, Model model) {
        return patientFields(id, model);
    }

    @PostMapping("/report/ReportFormDemoConfigAddField")
    @RequiresPrivilege(value = {"_report", "_admin.reporting"}, level = SecurityInfoManager.WRITE)
    public String addPatientField(@RequestParam int id, @RequestParam(required = false) List<String> selField, Model model) {
        add(id, ReportFieldService.PATIENT_TABLE, selField);
        return patientFields(id, model);
    }

    @PostMapping("/report/ReportFormDemoConfigDeleteField")
    @RequiresPrivilege(value = {"_report", "_admin.reporting"}, level = SecurityInfoManager.WRITE)
    public String removePatientField(@RequestParam int id, @RequestParam(required = false) Integer selConfig, Model model) {
        remove(id, selConfig);
        return patientFields(id, model);
    }

    @GetMapping(path = "/report/ViewReportFormCaption", params = "!submit")
    @RequiresPrivilege({"_report", "_admin.reporting"})
    public String showCaptions(@RequestParam int id, @RequestParam String tableName, Model model) {
        addReport(id, tableName, model);
        model.addAttribute("fields", fields.fields(tableName));
        return "report/reportFormCaption";
    }

    /** Stores the caption of a field for all reports; fields that a report has already keep theirs. */
    @PostMapping("/report/ReportFormCaptionSave")
    @RequiresPrivilege(value = {"_report", "_admin.reporting"}, level = SecurityInfoManager.WRITE)
    public String saveCaption(@RequestParam int id, @RequestParam String tableName, @RequestParam String name,
            @RequestParam String caption, Model model) {
        configuration.saveCaption(tableName, field(tableName, name).name(), caption);
        return showCaptions(id, tableName, model);
    }

    @GetMapping(path = "/report/ViewReportFormOrder", params = "!submit")
    @RequiresPrivilege({"_report", "_admin.reporting"})
    public String showOrder(@RequestParam int id, @RequestParam(defaultValue = SAVED_AS) String save,
            @RequestParam(defaultValue = "") String tableName, Model model) {
        addReport(id, tableName, model);
        model.addAttribute("savedAs", save);
        model.addAttribute("configuredFields", configuredFields.findByReportIdAndSave(id, save));
        return "report/reportFormOrder";
    }

    /** Moves the field {@code nameSelected} before the field {@code target}. */
    @PostMapping("/report/ReportFormOrderMove")
    @RequiresPrivilege(value = {"_report", "_admin.reporting"}, level = SecurityInfoManager.WRITE)
    public String move(@RequestParam int id, @RequestParam(defaultValue = SAVED_AS) String save,
            @RequestParam(defaultValue = "") String tableName, @RequestParam int nameSelected, @RequestParam int target,
            Model model) {
        configuration.moveBefore(id, save, nameSelected, target);
        return showOrder(id, save, tableName, model);
    }

    private String formFields(int reportId, String table, Model model) {
        addReport(reportId, table, model);
        if (table.isEmpty()) {
            model.addAttribute("forms", fields.forms());
        } else {
            addFields(reportId, table, model);
        }
        return "report/reportFormConfig";
    }

    private String patientFields(int reportId, Model model) {
        addReport(reportId, ReportFieldService.PATIENT_TABLE, model);
        addFields(reportId, ReportFieldService.PATIENT_TABLE, model);
        return "report/reportFormDemoConfig";
    }

    /** The fields that the report has, and those of the table that it can have as well. */
    private void addFields(int reportId, String table, Model model) {
        List<ReportConfig> configured = configuredFields.findByReportIdAndSave(reportId, SAVED_AS);
        Set<Field> taken = configured.stream()
                .map(each -> new Field(StringUtils.trimToEmpty(each.getName()), StringUtils.trimToEmpty(each.getCaption())))
                .collect(Collectors.toSet());
        model.addAttribute("configuredFields", configured);
        model.addAttribute("availableFields", fields.fields(table).stream().filter(each -> !taken.contains(each)).toList());
    }

    private void addReport(int reportId, String table, Model model) {
        model.addAttribute("report", report(reportId));
        model.addAttribute("tableName", table);
    }

    /** Adds nothing if the table does not offer one of the columns. */
    private void add(int reportId, String table, List<String> columns) {
        ReportItem report = report(reportId);
        if (columns == null) {
            return;
        }
        List<Field> chosen = columns.stream().map(column -> field(table, column)).toList();
        for (Field field : chosen) {
            ReportConfig added = new ReportConfig();
            added.setReportId(report.getId());
            added.setTableName(table);
            added.setName(field.name());
            added.setCaption(field.caption());
            added.setSave(SAVED_AS);
            configuration.insertWithOrder(added);
        }
    }

    /** Takes out a field of the list, whichever table it belongs to. One that is gone already needs no more. */
    private void remove(int reportId, Integer fieldId) {
        configuredFields.findByReportIdAndSave(reportId, SAVED_AS).stream().filter(each -> each.getId().equals(fieldId)).findFirst()
                .ifPresent(each -> configuration.deleteMatching(reportId, each.getName(), each.getCaption(), each.getTableName(), SAVED_AS));
    }

    private Field field(String table, String column) {
        return fields.fields(table).stream().filter(each -> each.name().equals(column)).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST));
    }

    private ReportItem report(int reportId) {
        ReportItem report = reports.find(reportId);
        if (report == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return report;
    }
}
