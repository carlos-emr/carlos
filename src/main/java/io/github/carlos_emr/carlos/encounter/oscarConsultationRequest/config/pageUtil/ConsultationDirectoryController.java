/**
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 * Modifications by CARLOS Contributors, 2026: rewritten from ViewClinical2Action.java.
 */

package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil;

import java.util.Locale;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.demographic.NamedPatientAccess;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** The pages that open the directory of consultants: services, specialists, institutions and departments. */
@Controller
public class ConsultationDirectoryController {

    private static final String PAGES = "encounter/oscarConsultationRequest/config/";

    private final NamedPatientAccess patients;
    private final CarlosConsultationConfigViewModelAssembler config;

    public ConsultationDirectoryController(NamedPatientAccess patients,
            CarlosConsultationConfigViewModelAssembler config) {
        this.patients = patients;
        this.config = config;
    }

    @GetMapping("/encounter/oscarConsultationRequest/config/ViewAddDepartment")
    @RequiresPrivilege(value = {"_admin", "_admin.consult"}, level = SecurityInfoManager.WRITE)
    public String newDepartment(HttpServletRequest request, LoggedInInfo user, Model model) {
        patients.require(request, user);
        model.addAttribute("page", config.assembleAddDepartment(request, null, null, null, null));
        return PAGES + "AddDepartment";
    }

    @GetMapping("/encounter/oscarConsultationRequest/config/ViewAddInstitution")
    @RequiresPrivilege(value = {"_admin", "_admin.consult"}, level = SecurityInfoManager.WRITE)
    public String newInstitution(HttpServletRequest request, LoggedInInfo user, Model model) {
        patients.require(request, user);
        model.addAttribute("page", config.assembleAddInstitution(request, null, null, null));
        return PAGES + "AddInstitution";
    }

    @GetMapping("/encounter/oscarConsultationRequest/config/ViewAddService")
    @RequiresPrivilege(value = {"_admin", "_admin.consult"}, level = SecurityInfoManager.WRITE)
    public String newService(HttpServletRequest request, LoggedInInfo user, Model model) {
        patients.require(request, user);
        model.addAttribute("page", config.assembleAddService(request, null, null));
        return PAGES + "AddService";
    }

    @GetMapping("/encounter/oscarConsultationRequest/config/ViewAddSpecialist")
    @RequiresPrivilege(value = {"_admin", "_admin.consult"}, level = SecurityInfoManager.WRITE)
    public String newSpecialist(HttpServletRequest request, LoggedInInfo user, Locale locale, Model model) {
        patients.require(request, user);
        model.addAttribute("page", config.assembleAddSpecialist(request, locale, null, null, null, false, false));
        return PAGES + "AddSpecialist";
    }

    @GetMapping("/encounter/oscarConsultationRequest/config/ViewDeleteServices")
    @RequiresPrivilege(value = {"_admin", "_admin.consult"}, level = SecurityInfoManager.WRITE)
    public String servicesToDelete(HttpServletRequest request, LoggedInInfo user, Model model) {
        patients.require(request, user);
        model.addAttribute("page", config.assembleDeleteServices(request));
        return PAGES + "DeleteServices";
    }

    @GetMapping("/encounter/oscarConsultationRequest/config/ViewEditDepartments")
    @RequiresPrivilege(value = {"_admin", "_admin.consult"}, level = SecurityInfoManager.WRITE)
    public String departments(HttpServletRequest request, LoggedInInfo user, Model model) {
        patients.require(request, user);
        model.addAttribute("page", config.assembleEditDepartments(request));
        return PAGES + "EditDepartments";
    }

    @GetMapping("/encounter/oscarConsultationRequest/config/ViewEditInstitutions")
    @RequiresPrivilege(value = {"_admin", "_admin.consult"}, level = SecurityInfoManager.WRITE)
    public String institutions(HttpServletRequest request, LoggedInInfo user, Model model) {
        patients.require(request, user);
        model.addAttribute("page", config.assembleEditInstitutions(request));
        return PAGES + "EditInstitutions";
    }

    @GetMapping("/encounter/oscarConsultationRequest/config/ViewEditSpecialists")
    @RequiresPrivilege(value = {"_admin", "_admin.consult"}, level = SecurityInfoManager.WRITE)
    public String specialists(HttpServletRequest request, LoggedInInfo user, Model model) {
        patients.require(request, user);
        model.addAttribute("page", config.assembleEditSpecialists(request, null));
        return PAGES + "EditSpecialists";
    }

    @GetMapping("/encounter/oscarConsultationRequest/config/ViewEnableRequestResponse")
    @RequiresPrivilege(value = {"_admin", "_admin.consult"}, level = SecurityInfoManager.WRITE)
    public String requestResponse(HttpServletRequest request, LoggedInInfo user, Model model) {
        patients.require(request, user);
        model.addAttribute("page", config.assembleEnableRequestResponse(request, false));
        return PAGES + "EnableRequestResponse";
    }

    @GetMapping("/encounter/oscarConsultationRequest/config/ViewShowAllInstitutions")
    @RequiresPrivilege({"_admin", "_admin.consult"})
    public String institutionsAndDepartments(HttpServletRequest request, LoggedInInfo user, Model model) {
        patients.require(request, user);
        model.addAttribute("page", config.assembleShowAllInstitutions(request));
        return PAGES + "ShowAllInstitutions";
    }

    @GetMapping("/encounter/oscarConsultationRequest/config/ViewShowAllServices")
    @RequiresPrivilege({"_admin", "_admin.consult"})
    public String servicesAndSpecialists(HttpServletRequest request, LoggedInInfo user, Model model) {
        patients.require(request, user);
        model.addAttribute("page", config.assembleShowAllServices(request));
        return PAGES + "ShowAllServices";
    }
}
