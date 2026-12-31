/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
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
 * Modifications made by Magenta Health in 2024.
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.ConsultationServiceDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceSpecialistsDao;
import io.github.carlos_emr.carlos.commn.model.ConsultationServices;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;

/**
 * The services and the specialists that the form of a consultation request offers.
 *
 * @since 2025-11-20
 */
@Controller
@RequiresPrivilege("_con")
public class ConsultationLookupController {

    record Service(Integer serviceId, String serviceDesc) {
    }

    record Specialist(Integer specId, String name, String phone, String fax, String address, String annotation) {

        static Specialist of(ProfessionalSpecialist specialist) {
            String letters = specialist.getProfessionalLetters();
            return new Specialist(specialist.getId(),
                    specialist.getFormattedName() + (StringUtils.isEmpty(letters) ? "" : " " + letters),
                    StringUtils.defaultString(specialist.getPhoneNumber()),
                    StringUtils.defaultString(specialist.getFaxNumber()), specialist.getStreetAddress(),
                    StringUtils.defaultString(specialist.getAnnotation()));
        }
    }

    record SpecialistOfServices(@JsonUnwrapped Specialist specialist, List<Integer> serviceIds,
                                List<String> serviceNames) {
    }

    private final ConsultationServiceDao consultationServiceDao;
    private final ServiceSpecialistsDao serviceSpecialistsDao;

    public ConsultationLookupController(ConsultationServiceDao consultationServiceDao,
            ServiceSpecialistsDao serviceSpecialistsDao) {
        this.consultationServiceDao = consultationServiceDao;
        this.serviceSpecialistsDao = serviceSpecialistsDao;
    }

    @GetMapping("/encounter/ConsultationLookupServices")
    public void listServices(HttpServletResponse response) throws IOException {
        JsonResponseWriter.write(response, consultationServiceDao.findActive().stream()
                .map(service -> new Service(service.getServiceId(), service.getServiceDesc())).toList());
    }

    @GetMapping("/encounter/ConsultationLookupSpecialists")
    public void listSpecialists(HttpServletResponse response, @RequestParam int serviceId) throws IOException {
        JsonResponseWriter.write(response, serviceSpecialistsDao.findSpecialists(serviceId).stream()
                .map(row -> Specialist.of((ProfessionalSpecialist) row[1])).toList());
    }

    /**
     * Every specialist once, with all services they offer.
     *
     * @param savedServiceId the service of a saved request: its specialists stay on the list when it is out of use
     */
    @GetMapping("/encounter/ConsultationLookupAllSpecialists")
    public void listAllSpecialists(HttpServletResponse response,
                                   @RequestParam(required = false) Integer savedServiceId) throws IOException {
        Map<Integer, SpecialistOfServices> specialists = new LinkedHashMap<>();
        for (Object[] row : serviceSpecialistsDao.findAllSpecialistsWithService(savedServiceId)) {
            Specialist specialist = Specialist.of((ProfessionalSpecialist) row[1]);
            ConsultationServices service = (ConsultationServices) row[2];
            SpecialistOfServices entry = specialists.computeIfAbsent(specialist.specId(),
                    id -> new SpecialistOfServices(specialist, new ArrayList<>(), new ArrayList<>()));
            entry.serviceIds().add(service.getServiceId());
            entry.serviceNames().add(StringUtils.defaultString(service.getServiceDesc()));
        }
        JsonResponseWriter.write(response, specialists.values());
    }
}
