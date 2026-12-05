/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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

package io.github.carlos_emr.carlos.webserv;

import java.util.Calendar;
import java.util.Date;
import java.util.List;

import jakarta.jws.WebParam;
import jakarta.jws.WebService;

import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.apache.cxf.annotations.GZIP;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.managers.AllergyManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.transfer_objects.AllergyTransfer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@WebService(targetNamespace = "http://ws.oscarehr.org/")
@Component
@GZIP(threshold = AbstractWs.GZIP_THRESHOLD)
public class AllergyWs extends AbstractWs {
    @Autowired
    private AllergyManager allergyManager;

    @Autowired
    private SecurityInfoManager securityInfoManager;

    private io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsLegacyProjectionService projections;

    /** Keeps the framework's public no-argument endpoint lifecycle and requires its projection guard. */
    @Autowired
    @jakarta.jws.WebMethod(exclude = true)
    public void setCdsLegacyProjectionService(io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsLegacyProjectionService service) {
        this.projections = java.util.Objects.requireNonNull(service);
    }

    public AllergyTransfer getAllergy(Integer allergyId) {
        requirePrivilege("_allergy", "r");
        Allergy allergy = allergyManager.getAllergy(getLoggedInInfo(), allergyId);
        if (allergy != null) {
            if (!checkPatientAccess("_allergy", "r", allergy.getDemographicNo())) {
                return null;
            }
            projections.requireSoapSupported(allergy.getDemographicNo(), java.util.Set.of("AllergiesAndAdverseReactions"));
        }
        return (AllergyTransfer.toTransfer(allergy));
    }

    public AllergyTransfer[] getAllergiesUpdatedAfterDate(Date updatedAfterThisDateInclusive, int itemsToReturn) {
        requirePrivilege("_allergy", "r");
        LoggedInInfo caller = getLoggedInInfo();
        List<Allergy> allergies = allergyManager.getUpdatedAfterDateForSync(caller,
                updatedAfterThisDateInclusive, itemsToReturn, rows -> readableRows("_allergy", rows, Allergy::getDemographicNo));
        projections.requireSoapFeedSupported(java.util.Set.of("AllergiesAndAdverseReactions"));
        return (AllergyTransfer.toTransfers(allergies));
    }

    public AllergyTransfer[] getAllergiesByProgramProviderDemographicDate(Integer programId, String providerNo, Integer demographicId, Calendar updatedAfterThisDateInclusive, int itemsToReturn) {
        requirePrivilege("_allergy", "r");
        if (demographicId != null) {
            requirePatientAccess("_allergy", "r", demographicId);
        }
        List<Allergy> allergies = allergyManager.getAllergiesByProgramProviderDemographicDate(getLoggedInInfo(), programId, providerNo, demographicId, updatedAfterThisDateInclusive, itemsToReturn);
        if (demographicId == null) {
            projections.requireSoapFeedSupported(java.util.Set.of("AllergiesAndAdverseReactions"));
            allergies = readableRows("_allergy", allergies, Allergy::getDemographicNo);
        } else {
            projections.requireSoapSupported(demographicId, java.util.Set.of("AllergiesAndAdverseReactions"));
        }
        return (AllergyTransfer.toTransfers(allergies));
    }

    public AllergyTransfer[] getAllergiesByDemographicIdAfter(@WebParam(name = "lastUpdate") Calendar lastUpdate, @WebParam(name = "demographicId") Integer demographicId) {
        requirePrivilege("_allergy", "r");
        if (demographicId == null || demographicId <= 0) {
            return new AllergyTransfer[0];
        }
        requirePatientAccess("_allergy", "r", demographicId);
        List<Allergy> allergies = allergyManager.getByDemographicIdUpdatedAfterDate(getLoggedInInfo(), demographicId, lastUpdate.getTime());
        projections.requireSoapSupported(demographicId, java.util.Set.of("AllergiesAndAdverseReactions"));
        return (AllergyTransfer.toTransfers(allergies));
    }

    private void requireAllergyReadPrivilege(LoggedInInfo loggedInInfo) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_allergy", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_allergy)");
        }
    }
}
