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
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.ConsultationServiceDao;
import io.github.carlos_emr.carlos.commn.model.ConsultationServices;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;

/**
 * The services that consultation requests go to, the specialists of each, and whether the clinic uses requests and
 * responses at all.
 */
@Controller
public class ConsultationServiceController {

    private static final String PAGES = "encounter/oscarConsultationRequest/config/";

    private final ConsultationServiceDao services;
    private final ConsultationDirectoryPersister directory;
    private final ConsultationManager consultations;

    public ConsultationServiceController(ConsultationServiceDao services, ConsultationDirectoryPersister directory,
            ConsultationManager consultations) {
        this.services = services;
        this.directory = directory;
        this.consultations = consultations;
    }

    /** @param serviceId null for the list of all services */
    @GetMapping("/encounter/ShowAllServices")
    @RequiresPrivilege("_con")
    public String show(Model model, @RequestParam(required = false) Integer serviceId) {
        if (serviceId == null) {
            return PAGES + "ShowAllServices";
        }
        if (services.find(serviceId) == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        model.addAttribute("serviceId", serviceId.toString());
        return PAGES + "DisplayService";
    }

    /**
     * @param specialists the ticked ones, and an empty value that the page always sends: a form without any was cut off
     *                    and must not remove every specialist
     */
    @PostMapping("/encounter/UpdateServiceSpecialists")
    @RequiresPrivilege(value = {"_admin", "_admin.consult"}, level = SecurityInfoManager.WRITE)
    public String updateSpecialists(@RequestParam int serviceId,
                                    @RequestParam List<Integer> specialists) {
        if (!directory.assign(serviceId, specialists.stream().filter(Objects::nonNull).toList())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return PAGES + "ShowAllServices";
    }

    /** @param service the name */
    @PostMapping("/encounter/AddService")
    @RequiresPrivilege(value = {"_admin", "_admin.consult"}, level = SecurityInfoManager.WRITE)
    public String add(HttpServletRequest request, HttpServletResponse response, Model model, PageMessages messages,
                      @RequestParam(required = false) String service) {
        return ConsultationDirectorySubmission.once(request, response,
                FormSubmissionGuard.Scope.CONSULTATION_SERVICE_ADD, claim -> {
                    ConsultationDirectoryText.requireFits(messages,
                            "encounter.oscarConsultationRequest.config.AddService.service", service, 255);
                    if (messages.hasErrors()) {
                        model.addAttribute("service", service);
                        return PAGES + "AddService";
                    }
                    ConsultationServices added = new ConsultationServices();
                    added.setActive(ConsultationServiceDao.ACTIVE);
                    added.setServiceDesc(service);
                    directory.add(added, claim);
                    ConsultationDirectorySubmission.saved(request, claim, added.getId());
                    return confirm(model, added);
                }, id -> confirm(model, services.find(id)));
    }

    private static String confirm(Model model, ConsultationServices service) {
        if (service == null) {
            return null;
        }
        model.addAttribute("SERVADD", service.getServiceDesc());
        return PAGES + "AddService";
    }

    /** @param services the numbers of the ticked ones, null if there is none */
    @PostMapping("/encounter/DelService")
    @RequiresPrivilege(value = {"_admin", "_admin.consult"}, level = SecurityInfoManager.WRITE)
    public String delete(@RequestParam(name = "service", required = false) List<Integer> services) {
        directory.withdrawServices(ListUtils.emptyIfNull(services));
        return PAGES + "DeleteServices";
    }

    @PostMapping("/encounter/EnableConRequestResponse")
    @RequiresPrivilege(value = {"_admin", "_admin.consult"}, level = SecurityInfoManager.WRITE)
    public String enable(Model model, @RequestParam(defaultValue = "false") boolean consultRequestEnabled,
                         @RequestParam(defaultValue = "false") boolean consultResponseEnabled) {
        consultations.enableConsultRequestResponse(consultRequestEnabled, consultResponseEnabled);
        model.addAttribute("ENABLE_REQUEST_RESPONSE_UPDATED", "updated");
        return PAGES + "EnableRequestResponse";
    }
}
