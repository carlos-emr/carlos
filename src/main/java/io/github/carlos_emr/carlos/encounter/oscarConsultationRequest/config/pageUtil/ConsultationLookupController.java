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

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.fasterxml.jackson.databind.ObjectMapper;

import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.ConsultationServiceDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceSpecialistsDao;
import io.github.carlos_emr.carlos.commn.model.ConsultationServices;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.commn.model.ServiceSpecialists;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.data.ConsultationServiceDto;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.data.SpecialistDto;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.data.SpecialistWithServiceDto;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Struts2 action providing AJAX endpoints for consultation service and specialist lookups.
 *
 * This action replaces the legacy JavaScript generation approach where JavaScript code
 * was dynamically generated and stored in the specialistsJavascript database table.
 * Instead, this action provides real-time data access to consultation services and
 * their associated specialists via AJAX calls. The generator and its writes from the
 * consultation configuration actions were removed (issue #4617). The table stays in the
 * schema, where the OSCAR 19 import manifests still classify it, but nothing reads or
 * writes it.
 *
 * Endpoints:
 * - ConsultationLookup2Action?method=getServices - Returns all active consultation services
 * - ConsultationLookup2Action?method=getSpecialists&amp;serviceId=X - Returns specialists for a service
 *
 * @since 2025-11-20
 */
@PageController
public class ConsultationLookupController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;
    private final ConsultationServiceDao consultationServiceDao;
    private final ServiceSpecialistsDao serviceSpecialistsDao;

    private ObjectMapper objectMapper = new ObjectMapper();

    public ConsultationLookupController(SecurityInfoManager securityInfoManager,
            ConsultationServiceDao consultationServiceDao, ServiceSpecialistsDao serviceSpecialistsDao) {
        this.securityInfoManager = securityInfoManager;
        this.consultationServiceDao = consultationServiceDao;
        this.serviceSpecialistsDao = serviceSpecialistsDao;
    }

    /**
     * Main dispatcher that routes to appropriate method based on 'method' parameter.
     *
     * @return String action result (null if response already written, ERROR on failure)
     */
    @RequestMapping(path = "/encounter/ConsultationLookup2Action", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute(HttpServletRequest request, HttpServletResponse response) {
        // Security check - user must have consultation read access
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_con", "r", null)) {
            throw new SecurityException("missing required security object");
        }

        String method = request.getParameter("method");

        if ("getServices".equals(method)) {
            return getServices(response);
        } else if ("getSpecialists".equals(method)) {
            return getSpecialists(request, response);
        } else if ("getAllSpecialists".equals(method)) {
            return getAllSpecialists(request, response);
        }

        MiscUtils.getLogger().warn("Invalid method parameter");
        return NONE;
    }

    /**
     * Returns all active consultation services as JSON.
     *
     * URL: ConsultationLookup2Action?method=getServices
     *
     * Response format:
     * [
     *   {"serviceId": 53, "serviceDesc": "Cardiology"},
     *   {"serviceId": 54, "serviceDesc": "Dermatology"}
     * ]
     *
     * @return null (response written directly to output stream)
     */
    private String getServices(HttpServletResponse response) {
        try {
            List<ConsultationServices> services = consultationServiceDao.findActive();
            List<ConsultationServiceDto> serviceList = new ArrayList<>();

            for (ConsultationServices service : services) {
                serviceList.add(new ConsultationServiceDto(
                    service.getServiceId(),
                    service.getServiceDesc()
                ));
            }

            writeJsonResponse(response, serviceList);
            return null; // Response already written

        } catch (Exception e) {
           return handleServerError(
                response, "Error retrieving consultation services",
                "Error retrieving services",
                e
            );
        }
    }

    /**
     * Returns specialists for a specific consultation service as JSON.
     *
     * URL: ConsultationLookup2Action?method=getSpecialists&serviceId=53
     *
     * Response format:
     * [
     *   {
     *     "specId": 297,
     *     "name": "Smith, John MD",
     *     "phone": "555-1234",
     *     "fax": "555-5678",
     *     "address": "123 Main St"
     *   }
     * ]
     *
     * @return null (response written directly to output stream)
     */
    private String getSpecialists(HttpServletRequest request, HttpServletResponse response) {
        try {
            String serviceIdParam = request.getParameter("serviceId");
            Integer serviceId = ConversionUtils.fromIntString(serviceIdParam);

            if (serviceId == null) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Missing or invalid serviceId parameter");
                return null;
            }

            List<Object[]> results = serviceSpecialistsDao.findSpecialists(serviceId);
            List<SpecialistDto> specialistList = new ArrayList<>();

            for (Object[] result : results) {
                ServiceSpecialists serviceSpec = (ServiceSpecialists) result[0];
                ProfessionalSpecialist specialist = (ProfessionalSpecialist) result[1];

                specialistList.add(new SpecialistDto(
                    serviceSpec.getId().getSpecId(),
                    formatSpecialistName(specialist),
                    nullSafe(specialist.getPhoneNumber()),
                    nullSafe(specialist.getFaxNumber()),
                    nullSafe(specialist.getStreetAddress()),
                    nullSafe(specialist.getAnnotation())
                ));
            }

            writeJsonResponse(response, specialistList);
            return null; // Response already written

        } catch (Exception e) {
            return handleServerError(
                response, "Error retrieving specialists",
                "Error retrieving specialists",
                e
            );
        }
    }

    /**
     * Returns all specialists across all services as JSON, grouped by specialist.
     * Each entry includes the list of service IDs and service names the specialist belongs to.
     *
     * URL: ConsultationLookup2Action?method=getAllSpecialists
     * A saved request adds &savedServiceId=53, which keeps the specialists of its own service in the list
     * when that service is no longer in use.
     *
     * Response format:
     * [
     *   {
     *     "specId": 297,
     *     "name": "Smith, John MD",
     *     "phone": "555-1234",
     *     "fax": "555-5678",
     *     "address": "123 Main St",
     *     "annotation": "",
     *     "serviceIds": [53, 57],
     *     "serviceNames": ["Cardiology", "Internal Medicine"]
     *   }
     * ]
     *
     * @return null (response written directly to output stream)
     */
    private String getAllSpecialists(HttpServletRequest request, HttpServletResponse response) {
        try {
            List<Object[]> results = serviceSpecialistsDao.findAllSpecialistsWithService(
                    ConversionUtils.fromIntString(request.getParameter("savedServiceId")));

            // Group by specId using a LinkedHashMap to preserve insertion order (already sorted by lastName)
            Map<Integer, SpecialistWithServiceDto> grouped = new LinkedHashMap<>();

            for (Object[] row : results) {
                ServiceSpecialists serviceSpec = (ServiceSpecialists) row[0];
                ProfessionalSpecialist specialist = (ProfessionalSpecialist) row[1];
                ConsultationServices service = (ConsultationServices) row[2];

                Integer specId = serviceSpec.getId().getSpecId();
                Integer serviceId = serviceSpec.getId().getServiceId();
                String serviceName = nullSafe(service.getServiceDesc());

                if (grouped.containsKey(specId)) {
                    grouped.get(specId).addService(serviceId, serviceName);
                } else {
                    List<Integer> serviceIds = new ArrayList<>();
                    serviceIds.add(serviceId);
                    List<String> serviceNames = new ArrayList<>();
                    serviceNames.add(serviceName);
                    grouped.put(specId, new SpecialistWithServiceDto(
                        specId,
                        formatSpecialistName(specialist),
                        nullSafe(specialist.getPhoneNumber()),
                        nullSafe(specialist.getFaxNumber()),
                        nullSafe(specialist.getStreetAddress()),
                        nullSafe(specialist.getAnnotation()),
                        serviceIds,
                        serviceNames
                    ));
                }
            }

            writeJsonResponse(response, new ArrayList<>(grouped.values()));
            return null;

        } catch (Exception e) {
            return handleServerError(
                response, "Error retrieving all specialists",
                "Error retrieving all specialists",
                e
            );
        }
    }

    /**
     * Handles server errors by logging and sending an error response.
     *
     * @param logMessage   Message to log
     * @param clientMessage Message to send to client
     * @param e            Exception that occurred
     * @return null (response written directly to output stream)
     */
    private String handleServerError(HttpServletResponse response,
            String logMessage, String clientMessage, Exception e) {
        MiscUtils.getLogger().error(logMessage, e);
        try {
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, clientMessage);
        } catch (IOException ioException) {
            MiscUtils.getLogger().error("Error sending error response", ioException);
        }
        return null;
    }

    /**
     * Formats specialist name with professional letters.
     *
     * @param specialist ProfessionalSpecialist object
     * @return String formatted name (e.g., "Smith, John MD")
     */
    private String formatSpecialistName(ProfessionalSpecialist specialist) {
        StringBuilder name = new StringBuilder();
        name.append(specialist.getLastName()).append(", ").append(specialist.getFirstName());

        if (specialist.getProfessionalLetters() != null && !specialist.getProfessionalLetters().isEmpty()) {
            name.append(" ").append(specialist.getProfessionalLetters());
        }

        return name.toString();
    }

    /**
     * Returns empty string for null values to avoid JSON null issues.
     *
     * @param value String value (may be null)
     * @return String value or empty string if null
     */
    private String nullSafe(String value) {
        return value != null ? value : "";
    }

    /**
     * Writes JSON response to the output stream.
     *
     * @param data Object to serialize as JSON
     * @throws IOException if writing to response fails
     */
    private void writeJsonResponse(HttpServletResponse response, Object data) throws IOException {
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        objectMapper.writeValue(response.getWriter(), data);
    }
}
