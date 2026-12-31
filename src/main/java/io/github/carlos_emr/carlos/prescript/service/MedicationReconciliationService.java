/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.prescript.service;

import java.util.Date;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.managers.MeasurementManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Medication reconciliation: the drugs in the chart have been compared with what the patient takes. The chart keeps it
 * as a measurement of type {@code medr}.
 *
 * @since 2026-12-31
 */
@Service
public class MedicationReconciliationService {

    private final MeasurementManager measurements;

    public MedicationReconciliationService(MeasurementManager measurements) {
        this.measurements = measurements;
    }

    @Transactional
    public void recordCompletion(LoggedInInfo user, int demographicNo) {
        Date now = new Date();
        Measurement completed = new Measurement();
        completed.setDemographicId(demographicNo);
        completed.setProviderNo(user.getLoggedInProviderNo());
        completed.setType("medr");
        completed.setDataField("Yes");
        completed.setMeasuringInstruction("");
        completed.setComments("");
        completed.setAppointmentNo(0);
        completed.setDateObserved(now);
        completed.setCreateDate(now);
        measurements.addMeasurement(user, completed);
    }
}
