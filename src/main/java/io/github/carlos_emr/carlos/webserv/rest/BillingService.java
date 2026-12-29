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
package io.github.carlos_emr.carlos.webserv.rest;

import io.github.carlos_emr.carlos.managers.BillingManager;
import io.github.carlos_emr.carlos.webserv.rest.conversion.ServiceTypeConverter;
import io.github.carlos_emr.carlos.webserv.rest.to.AbstractSearchResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.RestResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.model.ServiceTypeTo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.CarlosProperties;

/**
 * REST service for billing configuration and service type lookups.
 *
 * <p>Provides endpoints for retrieving province-specific billing region,
 * default billing view, and unique service type codes used by the billing UI.</p>
 *
 * @since 2013-01-01
 */
@RequestMapping(value = "/billing", consumes = MediaType.APPLICATION_JSON_VALUE)
public class BillingService extends AbstractServiceImpl {

    @Autowired
    BillingManager billingManager;

    private CarlosProperties oscarProperties = CarlosProperties.getInstance();

    /**
     * Returns distinct billing service type codes, optionally filtered by type category.
     *
     * @param type String billing type filter (e.g. "MSP", "ICBC"), or {@code null} for all types
     * @return AbstractSearchResponse containing the matching {@link ServiceTypeTo} list with total count
     */
    @GetMapping(value = "/uniqueServiceTypes", produces = MediaType.APPLICATION_JSON_VALUE)
    public AbstractSearchResponse<ServiceTypeTo> getUniqueServiceTypes(
            @RequestParam(value = "type", required = false) String type) {
        AbstractSearchResponse<ServiceTypeTo> response = new AbstractSearchResponse<ServiceTypeTo>();
        ServiceTypeConverter converter = new ServiceTypeConverter();
        if (type == null) {
            response.setContent(converter.getAllAsTransferObjects(getLoggedInInfo(), billingManager.getUniqueServiceTypes(getLoggedInInfo())));
        } else {
            response.setContent(converter.getAllAsTransferObjects(getLoggedInInfo(), billingManager.getUniqueServiceTypes(getLoggedInInfo(), type)));
        }
        response.setTotal(response.getContent().size());
        return response;

    }

    /**
     * Returns the configured billing region code (e.g. "BC", "ON") from system properties.
     *
     * @return RestResponse containing the uppercase region code, or an error if not configured
     */
    @GetMapping(value = "/billingRegion", produces = MediaType.APPLICATION_JSON_VALUE)
    public RestResponse<String> billingRegion() {
        String billRegion = oscarProperties.getProperty("billregion", "").trim().toUpperCase();
        if (billRegion.isEmpty()) {
            return RestResponse.errorResponse("Billing region not configured");
        }
        return RestResponse.successResponse(billRegion);
    }

    /**
     * Returns the configured default billing view name from system properties.
     *
     * @return RestResponse containing the view name, or an error if not configured
     */
    @GetMapping(value = "/defaultView", produces = MediaType.APPLICATION_JSON_VALUE)
    public RestResponse<String> defaultView() {
        String defaultView = oscarProperties.getProperty("default_view", "").trim();
        if (defaultView.isEmpty()) {
            return RestResponse.errorResponse("Default view not configured");
        }
        return RestResponse.successResponse(defaultView);
    }
}
