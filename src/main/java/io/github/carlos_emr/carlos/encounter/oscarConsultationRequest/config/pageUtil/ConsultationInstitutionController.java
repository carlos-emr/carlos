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
import java.util.Objects;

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

import static io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.ConsultationDirectoryText.requireFits;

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
    private final CarlosConsultationConfigViewModelAssembler config;

    public ConsultationInstitutionController(InstitutionDao institutionDao, DepartmentDao departmentDao,
            ConsultationDirectoryPersister directory, InstitutionDepartmentPersister institutionDepartments,
            CarlosConsultationConfigViewModelAssembler config) {
        this.institutionDao = institutionDao;
        this.departmentDao = departmentDao;
        this.directory = directory;
        this.institutionDepartments = institutionDepartments;
        this.config = config;
    }

    @GetMapping("/encounter/ShowAllInstitutions")
    @RequiresPrivilege({"_admin", "_admin.consult"})
    public String showDepartments(HttpServletRequest request, Model model, @RequestParam int id) {
        model.addAttribute("page", config.assembleDisplayInstitution(request, id, found(institutionDao.find(id)).getName()));
        return "encounter/oscarConsultationRequest/config/DisplayInstitution";
    }

    /**
     * @param departments the ticked ones, and an empty value that the page always sends: a form without any was cut off
     *                    and must not remove every department. The pages call the boxes of departments "specialists"
     */
    @PostMapping("/encounter/UpdateInstitutionDepartment")
    @RequiresPrivilege(value = {"_admin", "_admin.consult"}, level = SecurityInfoManager.WRITE)
    public String updateDepartments(HttpServletRequest request, Model model, @RequestParam int id,
                                    @RequestParam("specialists") List<Integer> departments) {
        if (!institutionDepartments.replace(id, departments.stream().filter(Objects::nonNull).toList())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        model.addAttribute("page", config.assembleShowAllInstitutions(request));
        return "encounter/oscarConsultationRequest/config/ShowAllInstitutions";
    }

    @GetMapping(path = "/encounter/EditInstitutions", params = "!delete")
    @RequiresPrivilege(value = {"_admin", "_admin.consult"}, level = SecurityInfoManager.WRITE)
    public String open(HttpServletRequest request, Model model, @RequestParam int id) {
        model.addAttribute("page", config.assembleAddInstitution(request, id,
                ConsultationInstitutionForm.of(found(institutionDao.find(id))), null));
        return INSTITUTION;
    }

    @PostMapping(path = "/encounter/AddInstitution", params = "!whichType")
    @RequiresPrivilege(value = {"_admin", "_admin.consult"}, level = SecurityInfoManager.WRITE)
    public String add(HttpServletRequest request, HttpServletResponse response, Model model, PageMessages messages,
                      @ModelAttribute ConsultationInstitutionForm form) {
        return ConsultationDirectorySubmission.once(request, response,
                FormSubmissionGuard.Scope.CONSULTATION_INSTITUTION_ADD, claim -> {
                    if (!accepts(form, messages)) {
                        model.addAttribute("page", config.assembleAddInstitution(request, null, form, null));
                        return INSTITUTION;
                    }
                    Institution institution = new Institution();
                    if (!save(request, response, institution,
                            (phones, checked) -> directory.addInstitution(form, institution, phones, checked, claim))) {
                        return "common/phoneFormError";
                    }
                    ConsultationDirectorySubmission.saved(request, claim, institution.getId());
                    return confirm(request, model, institution, form);
                }, id -> confirm(request, model, institutionDao.find(id), form));
    }

    private String confirm(HttpServletRequest request, Model model, Institution added, ConsultationInstitutionForm form) {
        if (added == null) {
            return null;
        }
        model.addAttribute("page", config.assembleAddInstitution(request, null, form.forTheNextOne(), added.getName()));
        return INSTITUTION;
    }

    @PostMapping("/encounter/UpdateInstitution")
    @RequiresPrivilege(value = {"_admin", "_admin.consult"}, level = SecurityInfoManager.WRITE)
    public String update(HttpServletRequest request, HttpServletResponse response, Model model, PageMessages messages,
                         @ModelAttribute ConsultationInstitutionForm form, @RequestParam int id) {
        Institution institution = found(institutionDao.find(id));
        if (!accepts(form, messages)) {
            model.addAttribute("page", config.assembleAddInstitution(request, id, form, null));
            return INSTITUTION;
        }
        if (!save(request, response, institution,
                (phones, checked) -> directory.updateInstitution(form, institution, phones, checked))) {
            return "common/phoneFormError";
        }
        model.addAttribute("page", config.assembleEditInstitutions(request));
        return INSTITUTIONS;
    }

    /** @param institutions the ticked ones, null if there is none */
    @PostMapping("/encounter/DeleteInstitutions")
    @RequiresPrivilege(value = {"_admin", "_admin.consult"}, level = SecurityInfoManager.WRITE)
    public String delete(HttpServletRequest request, LoggedInInfo user, Model model,
                         @RequestParam(required = false) List<Integer> institutions) {
        directory.deleteInstitutions(user, ListUtils.emptyIfNull(institutions));
        model.addAttribute("page", config.assembleEditInstitutions(request));
        return INSTITUTIONS;
    }

    @GetMapping(path = "/encounter/EditDepartments", params = "!delete")
    @RequiresPrivilege(value = {"_admin", "_admin.consult"}, level = SecurityInfoManager.WRITE)
    public String openDepartment(HttpServletRequest request, Model model, @RequestParam int id) {
        Department department = found(departmentDao.find(id));
        model.addAttribute("page", config.assembleAddDepartment(request, id, department.getName(),
                department.getAnnotation(), null));
        return DEPARTMENT;
    }

    @PostMapping(path = "/encounter/AddDepartment", params = "!whichType")
    @RequiresPrivilege(value = {"_admin", "_admin.consult"}, level = SecurityInfoManager.WRITE)
    public String addDepartment(HttpServletRequest request, HttpServletResponse response, Model model,
                                PageMessages messages, @RequestParam(required = false) String name,
                                @RequestParam(required = false) String annotation) {
        return ConsultationDirectorySubmission.once(request, response,
                FormSubmissionGuard.Scope.CONSULTATION_DEPARTMENT_ADD, claim -> {
                    if (!accepts(name, messages)) {
                        model.addAttribute("page", config.assembleAddDepartment(request, null, name, annotation, null));
                        return DEPARTMENT;
                    }
                    Department department = new Department();
                    department.setName(name);
                    department.setAnnotation(annotation);
                    directory.add(department, claim);
                    ConsultationDirectorySubmission.saved(request, claim, department.getId());
                    return confirm(request, model, department, annotation);
                }, id -> confirm(request, model, departmentDao.find(id), annotation));
    }

    private String confirm(HttpServletRequest request, Model model, Department added, String annotation) {
        if (added == null) {
            return null;
        }
        model.addAttribute("page", config.assembleAddDepartment(request, null, null, annotation, added.getName()));
        return DEPARTMENT;
    }

    @PostMapping("/encounter/UpdateDepartment")
    @RequiresPrivilege(value = {"_admin", "_admin.consult"}, level = SecurityInfoManager.WRITE)
    public String updateDepartment(HttpServletRequest request, Model model, PageMessages messages, @RequestParam int id,
                                   @RequestParam(required = false) String name,
                                   @RequestParam(required = false) String annotation) {
        Department department = found(departmentDao.find(id));
        if (!accepts(name, messages)) {
            model.addAttribute("page", config.assembleAddDepartment(request, id, name, annotation, null));
            return DEPARTMENT;
        }
        department.setName(name);
        department.setAnnotation(annotation);
        directory.change(department);
        model.addAttribute("page", config.assembleEditDepartments(request));
        return DEPARTMENTS;
    }

    /** @param departments the ticked ones, null if there is none */
    @PostMapping("/encounter/DeleteDepartments")
    @RequiresPrivilege(value = {"_admin", "_admin.consult"}, level = SecurityInfoManager.WRITE)
    public String deleteDepartments(HttpServletRequest request, LoggedInInfo user, Model model,
                                    @RequestParam(name = "specialists", required = false) List<Integer> departments) {
        directory.deleteDepartments(user, ListUtils.emptyIfNull(departments));
        model.addAttribute("page", config.assembleEditDepartments(request));
        return DEPARTMENTS;
    }

    private static <T> T found(T entry) {
        if (entry == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return entry;
    }

    private static boolean accepts(ConsultationInstitutionForm form, PageMessages messages) {
        accepts(form.name(), messages);
        requireFits(messages, "encounter.oscarConsultationRequest.config.AddSpecialist.address", form.address(), 255);
        requireFits(messages, "demographic.demographiceditdemographic.formCity", form.city(), 100);
        requireFits(messages, "demographic.demographiceditdemographic.formProcvince", form.province(), 100);
        requireFits(messages, "demographic.demographiceditdemographic.formPostal", form.postal(), 10);
        requireFits(messages, "encounter.oscarConsultationRequest.config.AddSpecialist.website", form.website(), 100);
        requireFits(messages, "encounter.oscarConsultationRequest.config.AddSpecialist.email", form.email(), 50);
        return !messages.hasErrors();
    }

    private static boolean accepts(String name, PageMessages messages) {
        if (StringUtils.isBlank(name)) {
            // The lists show the name as the link to an entry, so one without a name could not be opened again.
            messages.addError("encounter.oscarConsultationRequest.config.msgNameRequired");
        }
        requireFits(messages, "Appointment.formName", name, 255);
        return !messages.hasErrors();
    }

    @FunctionalInterface
    private interface InstitutionWriter {
        void save(PhoneColumnForm phones, PhoneFormResult checked);
    }

    /** Stores the form unless a new phone number is not readable; then the response is a refusal and nothing is stored. */
    private static boolean save(HttpServletRequest request, HttpServletResponse response,
                                Institution institution, InstitutionWriter write) {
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
        write.save(phones, checked);
        return true;
    }
}
