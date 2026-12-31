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
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.collections4.ListUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.DepartmentDao;
import io.github.carlos_emr.carlos.commn.dao.InstitutionDao;
import io.github.carlos_emr.carlos.commn.model.Department;
import io.github.carlos_emr.carlos.commn.model.Institution;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.phone.PhoneColumnForm;
import io.github.carlos_emr.carlos.phone.PhoneFormResult;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** The institutions and the departments of the consultation directory, and which institution has which departments. */
@Controller
public class ConsultationInstitutionController {

    private static final String INSTITUTION = "encounter/oscarConsultationRequest/config/AddInstitution";
    private static final String INSTITUTIONS = "encounter/oscarConsultationRequest/config/EditInstitutions";
    private static final String DEPARTMENT = "encounter/oscarConsultationRequest/config/AddDepartment";
    private static final String DEPARTMENTS = "encounter/oscarConsultationRequest/config/EditDepartments";

    private final InstitutionDao institutionDao;
    private final DepartmentDao departmentDao;
    private final ConsultationDirectoryPersister directory;
    private final InstitutionDepartmentPersister institutionDepartments;

    public ConsultationInstitutionController(InstitutionDao institutionDao, DepartmentDao departmentDao,
            ConsultationDirectoryPersister directory, InstitutionDepartmentPersister institutionDepartments) {
        this.institutionDao = institutionDao;
        this.departmentDao = departmentDao;
        this.directory = directory;
        this.institutionDepartments = institutionDepartments;
    }

    /** @param name the name of the institution, as the link has it */
    @GetMapping("/encounter/ShowAllInstitutions")
    @RequiresPrivilege({"_admin", "_admin.consult"})
    public String showDepartments(Model model, @RequestParam int id, @RequestParam(required = false) String name) {
        model.addAttribute("id", id);
        model.addAttribute("name", name);
        return "encounter/oscarConsultationRequest/config/DisplayInstitution";
    }

    /** @param departments the ticked ones, null if there is none; the pages call the boxes of departments "specialists" */
    @PostMapping("/encounter/UpdateInstitutionDepartment")
    @RequiresPrivilege(value = {"_admin", "_admin.consult"}, level = SecurityInfoManager.WRITE)
    public String updateDepartments(@RequestParam int id,
                                    @RequestParam(name = "specialists", required = false) List<Integer> departments) {
        if (!institutionDepartments.replace(id, ListUtils.emptyIfNull(departments))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return "encounter/oscarConsultationRequest/config/ShowAllInstitutions";
    }

    @GetMapping(path = "/encounter/EditInstitutions", params = "!delete")
    @RequiresPrivilege(value = {"_admin", "_admin.consult"}, level = SecurityInfoManager.WRITE)
    public String open(Model model, @RequestParam int id) {
        model.addAttribute("id", id);
        model.addAttribute("institution", ConsultationInstitutionForm.of(found(institutionDao.find(id))));
        return INSTITUTION;
    }

    @PostMapping(path = "/encounter/AddInstitution", params = "!whichType")
    @RequiresPrivilege(value = {"_admin", "_admin.consult"}, level = SecurityInfoManager.WRITE)
    public String add(HttpServletRequest request, HttpServletResponse response, Model model, PageMessages messages,
                      @ModelAttribute ConsultationInstitutionForm form) {
        return ConsultationDirectorySubmission.once(request, response,
                FormSubmissionGuard.Scope.CONSULTATION_INSTITUTION_ADD, claim -> {
                    if (isNameless(form.name(), messages)) {
                        model.addAttribute("institution", form);
                        return INSTITUTION;
                    }
                    Institution institution = new Institution();
                    if (!save(request, response, form, institution, () -> directory.add(institution, claim))) {
                        return "common/phoneFormError";
                    }
                    ConsultationDirectorySubmission.saved(claim, institution.getId());
                    return confirm(model, institution);
                }, id -> confirm(model, institutionDao.find(id)));
    }

    private static String confirm(Model model, Institution added) {
        if (added == null) {
            return null;
        }
        model.addAttribute("Added", added.getName());
        return INSTITUTION;
    }

    @PostMapping("/encounter/UpdateInstitution")
    @RequiresPrivilege(value = {"_admin", "_admin.consult"}, level = SecurityInfoManager.WRITE)
    public String update(HttpServletRequest request, HttpServletResponse response, Model model, PageMessages messages,
                         @ModelAttribute ConsultationInstitutionForm form, @RequestParam int id) {
        Institution institution = found(institutionDao.find(id));
        if (isNameless(form.name(), messages)) {
            model.addAttribute("id", id);
            model.addAttribute("institution", form);
            return INSTITUTION;
        }
        return save(request, response, form, institution, () -> directory.change(institution))
                ? INSTITUTIONS : "common/phoneFormError";
    }

    /** @param institutions the ticked ones, null if there is none */
    @PostMapping("/encounter/DeleteInstitutions")
    @RequiresPrivilege(value = {"_admin", "_admin.consult"}, level = SecurityInfoManager.WRITE)
    public String delete(LoggedInInfo user, @RequestParam(required = false) List<Integer> institutions) {
        directory.deleteInstitutions(user, ListUtils.emptyIfNull(institutions));
        return INSTITUTIONS;
    }

    @GetMapping(path = "/encounter/EditDepartments", params = "!delete")
    @RequiresPrivilege(value = {"_admin", "_admin.consult"}, level = SecurityInfoManager.WRITE)
    public String openDepartment(Model model, @RequestParam int id) {
        Department department = found(departmentDao.find(id));
        model.addAttribute("id", id);
        model.addAttribute("name", department.getName());
        model.addAttribute("annotation", department.getAnnotation());
        return DEPARTMENT;
    }

    @PostMapping(path = "/encounter/AddDepartment", params = "!whichType")
    @RequiresPrivilege(value = {"_admin", "_admin.consult"}, level = SecurityInfoManager.WRITE)
    public String addDepartment(HttpServletRequest request, HttpServletResponse response, Model model,
                                PageMessages messages, @RequestParam(required = false) String name,
                                @RequestParam(required = false) String annotation) {
        return ConsultationDirectorySubmission.once(request, response,
                FormSubmissionGuard.Scope.CONSULTATION_DEPARTMENT_ADD, claim -> {
                    if (isNameless(name, messages)) {
                        model.addAttribute("annotation", annotation);
                        return DEPARTMENT;
                    }
                    Department department = new Department();
                    department.setName(name);
                    department.setAnnotation(annotation);
                    directory.add(department, claim);
                    ConsultationDirectorySubmission.saved(claim, department.getId());
                    return confirm(model, department);
                }, id -> confirm(model, departmentDao.find(id)));
    }

    private static String confirm(Model model, Department added) {
        if (added == null) {
            return null;
        }
        model.addAttribute("Added", added.getName());
        return DEPARTMENT;
    }

    @PostMapping("/encounter/UpdateDepartment")
    @RequiresPrivilege(value = {"_admin", "_admin.consult"}, level = SecurityInfoManager.WRITE)
    public String updateDepartment(Model model, PageMessages messages, @RequestParam int id,
                                   @RequestParam(required = false) String name,
                                   @RequestParam(required = false) String annotation) {
        Department department = found(departmentDao.find(id));
        if (isNameless(name, messages)) {
            model.addAttribute("id", id);
            model.addAttribute("annotation", annotation);
            return DEPARTMENT;
        }
        department.setName(name);
        department.setAnnotation(annotation);
        directory.change(department);
        return DEPARTMENTS;
    }

    /** @param departments the ticked ones, null if there is none */
    @PostMapping("/encounter/DeleteDepartments")
    @RequiresPrivilege(value = {"_admin", "_admin.consult"}, level = SecurityInfoManager.WRITE)
    public String deleteDepartments(LoggedInInfo user,
                                    @RequestParam(name = "specialists", required = false) List<Integer> departments) {
        directory.deleteDepartments(user, ListUtils.emptyIfNull(departments));
        return DEPARTMENTS;
    }

    private static <T> T found(T entry) {
        if (entry == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return entry;
    }

    /** The lists show the name as the link to an entry, so one without a name could not be opened again. */
    private static boolean isNameless(String name, PageMessages messages) {
        if (StringUtils.isBlank(name)) {
            messages.addError("encounter.oscarConsultationRequest.config.msgNameRequired");
            return true;
        }
        return false;
    }

    /** Stores the form unless a new phone number is not readable; then the response is a refusal and nothing is stored. */
    private static boolean save(HttpServletRequest request, HttpServletResponse response,
                                ConsultationInstitutionForm form, Institution institution, Runnable write) {
        var phones = new PhoneColumnForm(request, "Institution",
                "encounter.oscarConsultationRequest.config.EditSpecialists.Annotation");
        phones.add("phone", "phone", "appointment.addappointment.msgPhone", institution.getPhone(),
                institution::setPhone, () -> institution.phoneAsNumber().stored());
        phones.add("fax", "fax", "admin.provider.formFax", institution.getFax(), institution::setFax,
                () -> institution.faxAsNumber().stored());
        PhoneFormResult checked = phones.check();
        if (checked.refused()) {
            phones.refuse(checked, response);
            return false;
        }
        phones.save(checked, () -> {
            form.copyTo(institution);
            write.run();
        }, institution::getId);
        return true;
    }
}
