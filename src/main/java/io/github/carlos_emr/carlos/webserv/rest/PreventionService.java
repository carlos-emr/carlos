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
 * Modifications made by CARLOS Contributors in 2026: enforce CDS maintenance and disclosure compatibility.
 */
package io.github.carlos_emr.carlos.webserv.rest;

import java.util.List;

import io.github.carlos_emr.carlos.managers.PreventionManager;
import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.webserv.rest.conversion.PreventionConverter;
import io.github.carlos_emr.carlos.webserv.rest.to.PreventionResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.model.PreventionTo1;
import io.github.carlos_emr.carlos.webserv.rest.util.RestHttpException;
import io.github.carlos_emr.carlos.prevention.PreventionDateService;
import io.github.carlos_emr.carlos.prevention.dto.PreventionDatePrecisionException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;


/**
 * Prevention reads with an additive precision protocol. Legacy Date-only operations return
 * HTTP 409 for affected history; /precision operations retain each record with native date info.
 */
@Component("preventionService")
@RequestMapping(value = "/preventions", consumes = MediaType.APPLICATION_JSON_VALUE)
public class PreventionService extends AbstractServiceImpl {

    private final PreventionManager preventionManager;
    private final PreventionDateService dateService;
    private final io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsLegacyProjectionService projections;

    public PreventionService(PreventionManager preventionManager, PreventionDateService dateService,
            io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsLegacyProjectionService projections) {
        this.preventionManager = preventionManager;
        this.dateService = dateService;
        this.projections = projections;
    }

    @GetMapping(value = "/active", produces = MediaType.APPLICATION_JSON_VALUE)
    public PreventionResponse getCurrentPreventions(
            @RequestParam(value = "demographicNo", required = false) Integer demographicNo) {
        List<Prevention> preventions = preventionManager.getPreventionsByDemographicNo(getLoggedInInfo(), demographicNo);

        projections.requireRestSupported(demographicNo, java.util.Set.of("Immunizations"));
        return response(preventions, false);
    }

    @GetMapping(value = "/immunizations/{demographicNo}", produces = MediaType.APPLICATION_JSON_VALUE)
    public PreventionResponse getImmunizations(@PathVariable("demographicNo") Integer demographicNo) {
        List<Prevention> immunizations = preventionManager.getImmunizationsByDemographic(getLoggedInInfo(), demographicNo);
        projections.requireRestSupported(demographicNo, java.util.Set.of("Immunizations"));
        return response(immunizations, false);
    }

    @GetMapping(value = "/active/precision", produces = MediaType.APPLICATION_JSON_VALUE)
    public PreventionResponse getCurrentPreventionsWithPrecision(
            @RequestParam(value = "demographicNo", required = false) Integer demographicNo) {
        List<Prevention> preventions = preventionManager.getPreventionsByDemographicNo(getLoggedInInfo(), demographicNo);
        projections.requireRestSupported(demographicNo, java.util.Set.of("Immunizations"));
        return response(preventions, true);
    }

    @GetMapping(value = "/immunizations/{demographicNo}/precision", produces = MediaType.APPLICATION_JSON_VALUE)
    public PreventionResponse getImmunizationsWithPrecision(@PathVariable("demographicNo") Integer demographicNo) {
        List<Prevention> preventions = preventionManager.getImmunizationsByDemographic(getLoggedInInfo(), demographicNo);
        projections.requireRestSupported(demographicNo, java.util.Set.of("Immunizations"));
        return response(preventions, true);
    }

    private PreventionResponse response(List<Prevention> preventions, boolean precisionAware) {
        List<PreventionTo1> preventionsT;
        try {
            preventionsT = new PreventionConverter(dateService, precisionAware)
                    .getAllAsTransferObjects(getLoggedInInfo(), preventions);
        } catch (PreventionDatePrecisionException unsafe) {
            throw new RestHttpException(ResponseEntity.status(HttpStatus.CONFLICT)
                    .contentType(MediaType.TEXT_PLAIN)
                    .body(unsafe.getMessage() + "; append /precision to this operation"));
        }
        PreventionResponse response = new PreventionResponse();
        response.setPreventions(preventionsT);
        return response;
    }

}
