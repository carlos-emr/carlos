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

package io.github.carlos_emr.carlos.webserv;

import java.util.Calendar;
import java.util.Date;
import java.util.List;

import jakarta.jws.WebParam;
import jakarta.jws.WebService;

import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementMap;
import io.github.carlos_emr.carlos.managers.AppointmentUpdatePages;
import io.github.carlos_emr.carlos.managers.MeasurementManager;
import io.github.carlos_emr.carlos.webserv.transfer_objects.MeasurementMapTransfer;
import io.github.carlos_emr.carlos.webserv.transfer_objects.MeasurementTransfer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@WebService(targetNamespace = "http://ws.oscarehr.org/")
@Component
public class MeasurementWs extends AbstractWs {
    private static final String MEASUREMENT_OBJECT = "_measurement";

    @Autowired
    private MeasurementManager measurementManager;

    private io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsLegacyProjectionService projections;

    /** Keeps the framework's public no-argument endpoint lifecycle and requires its projection guard. */
    @Autowired
    @jakarta.jws.WebMethod(exclude = true)
    public void setCdsLegacyProjectionService(io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsLegacyProjectionService service) {
        this.projections = java.util.Objects.requireNonNull(service);
    }

    /**
     * Unscoped gate first, then the loaded record's own patient scope.
     *
     * <p>The patient is not knowable before the load, and the manager performs no privilege check
     * of its own, so a caller holding general {@code _measurement r} plus a per-patient denial could
     * otherwise read any measurement by id.</p>
     */
    public MeasurementTransfer getMeasurement(Integer measurementId) {
        requirePrivilege(MEASUREMENT_OBJECT, "r");
        Measurement measurement = measurementManager.getMeasurement(getLoggedInInfo(), measurementId);
        if (measurement != null) {
            if (!checkPatientAccess(MEASUREMENT_OBJECT, "r", measurement.getDemographicId())) {
                return null;
            }
            projections.requireSoapSupported(measurement.getDemographicId(), java.util.Set.of("CareElements"));
        }
        return (MeasurementTransfer.toTransfer(measurement));
    }

    public MeasurementTransfer[] getMeasurementsCreatedAfterDate(Date updatedAfterThisDateExclusive, int itemsToReturn) {
        requirePrivilege(MEASUREMENT_OBJECT, "r");
        LoggedInInfo caller = getLoggedInInfo();
        List<Measurement> results = measurementManager.getCreatedAfterDateForSync(caller,
                updatedAfterThisDateExclusive, itemsToReturn,
                rows -> readableRows(MEASUREMENT_OBJECT, rows, Measurement::getDemographicId));
        projections.requireSoapFeedSupported(java.util.Set.of("CareElements"));
        return (MeasurementTransfer.toTransfers(results));
    }

    public MeasurementMapTransfer[] getMeasurementMaps() {
        requirePrivilege(MEASUREMENT_OBJECT, "r");
        List<MeasurementMap> measurementMaps = measurementManager.getMeasurementMaps();
        return (MeasurementMapTransfer.toTransfers(measurementMaps));
    }

    /**
     * @return the ID of the added measurement
     */
    public Integer addMeasurement(MeasurementTransfer measurementTransfer) {
        requirePrivilege(MEASUREMENT_OBJECT, "w");
        requirePatientAccess(MEASUREMENT_OBJECT, "w",
                measurementTransfer == null ? null : measurementTransfer.getDemographicId());
        Measurement measurement = new Measurement();
        measurementTransfer.copyTo(measurement);
        LoggedInInfo actor = getLoggedInInfo();
        String provider = actor.getLoggedInProviderNo();
        if (provider == null || provider.isBlank()
                || (measurement.getProviderNo() != null && !provider.equals(measurement.getProviderNo()))) {
            throw SoapServiceFaults.server("Invalid measurement providerNo");
        }
        measurement.setProviderNo(provider);
        try {
            measurementManager.addMeasurement(actor, measurement);
        } catch (IllegalArgumentException invalid) {
            // The legacy manager has no distinct exception type for input validation.
            // Keep only its fixed provider and observation date refusals on the wire.
            String reason = invalid.getMessage();
            switch (reason) {
                case "Invalid measurement providerNo",
                     "Timestamp is outside the supported database DATETIME range",
                     "Timestamp cannot be represented as a database DATETIME" ->
                        throw SoapServiceFaults.server(reason);
                case null, default -> throw invalid;
            }
        }
        return (measurement.getId());
    }

    public MeasurementTransfer[] getMeasurementsByProgramProviderDemographicDate(Integer programId, String providerNo, Integer demographicId, Calendar updatedAfterThisDateExclusive, int itemsToReturn) {
        requirePrivilege(MEASUREMENT_OBJECT, "r");
        if (demographicId != null) {
            requirePatientAccess(MEASUREMENT_OBJECT, "r", demographicId);
        }
        AppointmentUpdatePages.checkSoapFeedLimit(itemsToReturn);
        List<Measurement> measurements = measurementManager.getMeasurementsByProgramProviderDemographicDate(getLoggedInInfo(), programId, providerNo, demographicId, updatedAfterThisDateExclusive, itemsToReturn);
        if (demographicId == null) {
            projections.requireSoapFeedSupported(java.util.Set.of("CareElements"));
            measurements = readableRows(MEASUREMENT_OBJECT, measurements, Measurement::getDemographicId);
        } else {
            projections.requireSoapSupported(demographicId, java.util.Set.of("CareElements"));
        }
        return (MeasurementTransfer.toTransfers(measurements));
    }

    public MeasurementTransfer[] getMeasurementsByDemographicIdAfter(@WebParam(name = "lastUpdate") Calendar lastUpdate, @WebParam(name = "demographicId") Integer demographicId) {
        requirePrivilege(MEASUREMENT_OBJECT, "r");
        if (demographicId == null || demographicId <= 0) {
            return new MeasurementTransfer[0];
        }
        requirePatientAccess(MEASUREMENT_OBJECT, "r", demographicId);
        List<Measurement> measurements = measurementManager.getMeasurementByDemographicIdAfter(getLoggedInInfo(), demographicId, lastUpdate.getTime());
        projections.requireSoapSupported(demographicId, java.util.Set.of("CareElements"));
        return (MeasurementTransfer.toTransfers(measurements));
    }
}
