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

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.demographic.NamedPatientAccess;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** The pages that open the directory of consultants: services, specialists, institutions and departments. */
@Controller
@RequiresPrivilege("_eChart")
public class ConsultationDirectoryController {

    private final NamedPatientAccess patients;

    public ConsultationDirectoryController(NamedPatientAccess patients) {
        this.patients = patients;
    }

    @GetMapping("/encounter/oscarConsultationRequest/config/ViewAddDepartment")
    public String newDepartment(HttpServletRequest request, LoggedInInfo user) {
        patients.require(request, user);
        return "encounter/oscarConsultationRequest/config/AddDepartment";
    }

    @GetMapping("/encounter/oscarConsultationRequest/config/ViewAddInstitution")
    public String newInstitution(HttpServletRequest request, LoggedInInfo user) {
        patients.require(request, user);
        return "encounter/oscarConsultationRequest/config/AddInstitution";
    }

    @GetMapping("/encounter/oscarConsultationRequest/config/ViewAddService")
    public String newService(HttpServletRequest request, LoggedInInfo user) {
        patients.require(request, user);
        return "encounter/oscarConsultationRequest/config/AddService";
    }

    @GetMapping("/encounter/oscarConsultationRequest/config/ViewAddSpecialist")
    public String newSpecialist(HttpServletRequest request, LoggedInInfo user) {
        patients.require(request, user);
        return "encounter/oscarConsultationRequest/config/AddSpecialist";
    }

    @GetMapping("/encounter/oscarConsultationRequest/config/ViewDeleteServices")
    public String servicesToDelete(HttpServletRequest request, LoggedInInfo user) {
        patients.require(request, user);
        return "encounter/oscarConsultationRequest/config/DeleteServices";
    }

    @GetMapping("/encounter/oscarConsultationRequest/config/ViewEditDepartments")
    public String departments(HttpServletRequest request, LoggedInInfo user) {
        patients.require(request, user);
        return "encounter/oscarConsultationRequest/config/EditDepartments";
    }

    @GetMapping("/encounter/oscarConsultationRequest/config/ViewEditInstitutions")
    public String institutions(HttpServletRequest request, LoggedInInfo user) {
        patients.require(request, user);
        return "encounter/oscarConsultationRequest/config/EditInstitutions";
    }

    @GetMapping("/encounter/oscarConsultationRequest/config/ViewEditSpecialists")
    public String specialists(HttpServletRequest request, LoggedInInfo user) {
        patients.require(request, user);
        return "encounter/oscarConsultationRequest/config/EditSpecialists";
    }

    @GetMapping("/encounter/oscarConsultationRequest/config/ViewEnableRequestResponse")
    public String requestResponse(HttpServletRequest request, LoggedInInfo user) {
        patients.require(request, user);
        return "encounter/oscarConsultationRequest/config/EnableRequestResponse";
    }

    @GetMapping("/encounter/oscarConsultationRequest/config/ViewShowAllInstitutions")
    public String institutionsAndDepartments(HttpServletRequest request, LoggedInInfo user) {
        patients.require(request, user);
        return "encounter/oscarConsultationRequest/config/ShowAllInstitutions";
    }

    @GetMapping("/encounter/oscarConsultationRequest/config/ViewShowAllServices")
    public String servicesAndSpecialists(HttpServletRequest request, LoggedInInfo user) {
        patients.require(request, user);
        return "encounter/oscarConsultationRequest/config/ShowAllServices";
    }
}
