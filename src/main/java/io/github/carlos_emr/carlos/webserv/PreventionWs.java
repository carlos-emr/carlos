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

import org.apache.cxf.annotations.GZIP;
import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.commn.model.PreventionExt;
import io.github.carlos_emr.carlos.managers.PreventionManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.transfer_objects.PreventionTransfer;
import io.github.carlos_emr.carlos.prevention.PreventionDateService;
import org.springframework.stereotype.Component;

/**
 * Legacy Date-only SOAP reads. Uncertain imported dates fault the operation;
 * native records retain their established Date payloads.
 */
@WebService(targetNamespace = "http://ws.oscarehr.org/")
@Component
@GZIP(threshold = AbstractWs.GZIP_THRESHOLD)
public class PreventionWs extends AbstractWs {
    private final PreventionManager preventionManager;
    private final PreventionDateService dateService;
    private final io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsLegacyProjectionService projections;

    public PreventionWs(PreventionManager preventionManager, PreventionDateService dateService, io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsLegacyProjectionService projections) {
        this.preventionManager = preventionManager;
        this.dateService = dateService;
        this.projections = projections;
    }

    public PreventionTransfer getPrevention(Integer preventionId) {
        requirePrivilege("_prevention", "r");
        LoggedInInfo loggedInInfo = getLoggedInInfo();

        Prevention prevention = preventionManager.getPrevention(loggedInInfo, preventionId);

        if (prevention != null) {
            requirePatientAccess("_prevention", "r", prevention.getDemographicId());
            projections.requireSoapSupported(prevention.getDemographicId(), java.util.Set.of("Immunizations"));
            List<PreventionExt> preventionExts = preventionManager.getPreventionExtByPrevention(loggedInInfo, prevention.getId());
            return (PreventionTransfer.toTransfer(prevention, preventionExts, dateService.getDate(prevention)));
        }

        return (null);
    }

    public PreventionTransfer[] getPreventionsUpdatedAfterDate(Date updatedAfterThisDateExclusive, int itemsToReturn) {
        requirePrivilege("_prevention", "r");
        LoggedInInfo loggedInInfo = getLoggedInInfo();
        List<Prevention> preventions = readablePage(updatedAfterThisDateExclusive, false, itemsToReturn,
                (after, limit) -> preventionManager.getUpdatedAfterDate(loggedInInfo, after, limit),
                patientRows("_prevention", Prevention::getDemographicId), Prevention::getLastUpdateDate);
        projections.requireSoapFeedSupported(java.util.Set.of("Immunizations"));
        return (PreventionTransfer.getTransfers(loggedInInfo, preventions, preventionManager, dateService));
    }

    public PreventionTransfer[] getPreventionsByProgramProviderDemographicDate(Integer programId, String providerNo, Integer demographicId, Calendar updatedAfterThisDateExclusive, int itemsToReturn) {
        requirePrivilege("_prevention", "r");
        if (demographicId != null) {
            requirePatientAccess("_prevention", "r", demographicId);
        }
        LoggedInInfo loggedInInfo = getLoggedInInfo();
        List<Prevention> preventions = preventionManager.getPreventionsByProgramProviderDemographicDate(loggedInInfo, programId, providerNo, demographicId, updatedAfterThisDateExclusive, itemsToReturn);
        if (demographicId == null) {
            projections.requireSoapFeedSupported(java.util.Set.of("Immunizations"));
            preventions = readableRows("_prevention", preventions, Prevention::getDemographicId);
        } else {
            projections.requireSoapSupported(demographicId, java.util.Set.of("Immunizations"));
        }
        return (PreventionTransfer.getTransfers(loggedInInfo, preventions, preventionManager, dateService));
    }

    public PreventionTransfer[] getPreventionsByDemographicIdAfter(@WebParam(name = "lastUpdate") Calendar lastUpdate, @WebParam(name = "demographicId") Integer demographicId) {
        requirePrivilege("_prevention", "r");
        if (demographicId == null || demographicId <= 0) {
            return new PreventionTransfer[0];
        }
        requirePatientAccess("_prevention", "r", demographicId);
        LoggedInInfo loggedInInfo = getLoggedInInfo();
        List<Prevention> preventions = preventionManager.getByDemographicIdUpdatedAfterDate(loggedInInfo, demographicId, lastUpdate.getTime());
        projections.requireSoapSupported(demographicId, java.util.Set.of("Immunizations"));
        return (PreventionTransfer.getTransfers(loggedInInfo, preventions, preventionManager, dateService));
    }

}
