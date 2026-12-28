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
 * Modifications made by CARLOS Contributors in 2026: provide precision-aware allergy reads.
 */
package io.github.carlos_emr.carlos.webserv.rest;

import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsTemporalReadService;

import java.util.List;

import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.managers.AllergyManager;
import io.github.carlos_emr.carlos.webserv.rest.conversion.AllergyConverter;
import io.github.carlos_emr.carlos.webserv.rest.to.AllergyResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.model.AllergyTo1;
import io.github.carlos_emr.carlos.webserv.rest.util.RestBadRequestException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;


@Component("allergyService")
@RequestMapping(value = "/allergies", consumes = MediaType.APPLICATION_JSON_VALUE)
public class AllergyService extends AbstractServiceImpl {

    @Autowired
    private AllergyManager allergyManager;

    @Autowired
    private CdsTemporalReadService dates;

    private io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsLegacyProjectionService legacyProjection;

    /** Keeps the framework's public no-argument endpoint lifecycle and requires its projection guard. */
    @Autowired
    public void setCdsLegacyProjectionService(io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsLegacyProjectionService service) {
        this.legacyProjection = java.util.Objects.requireNonNull(service);
    }

    @GetMapping(value = "/active", produces = MediaType.APPLICATION_JSON_VALUE)
    public AllergyResponse getCurrentAllergies(
            @RequestParam(value = "demographicNo", required = false) Integer demographicNo) {
        return active(demographicNo, false);
    }

    @GetMapping(value = "/active/precision", produces = MediaType.APPLICATION_JSON_VALUE)
    public AllergyResponse getCurrentAllergiesWithPrecision(
            @RequestParam(value = "demographicNo", required = false) Integer demographicNo) {
        return active(demographicNo, true);
    }

    private AllergyResponse active(Integer demographicNo, boolean precisionAware) {
        if (demographicNo == null || demographicNo < 1) throw new RestBadRequestException("demographicNo is required");
        List<Allergy> allergies = allergyManager.getActiveAllergies(getLoggedInInfo(), demographicNo);
        legacyProjection.requireRestSupported(demographicNo, java.util.Set.of("AllergiesAndAdverseReactions"));
        List<AllergyTo1> allergiesT = new AllergyConverter(dates, precisionAware)
                .getAllAsTransferObjects(getLoggedInInfo(), allergies);

        AllergyResponse response = new AllergyResponse();
        response.setAllergies(allergiesT);

        return response;
    }
}
