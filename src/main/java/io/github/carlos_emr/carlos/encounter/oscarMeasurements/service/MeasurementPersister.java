/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** Stores readings that somebody entered, each with its entry in the audit log. */
@Service
@Transactional
public class MeasurementPersister {

    private final MeasurementDao measurementDao;

    public MeasurementPersister(MeasurementDao measurementDao) {
        this.measurementDao = measurementDao;
    }

    /** Stores all of these readings or none. The caller has checked the rights of the user for each patient. */
    public void add(LoggedInInfo user, List<Measurement> readings) {
        for (Measurement reading : readings) {
            measurementDao.persist(reading);
            LogAction.addLogStrict(user, LogConst.ADD, LogConst.CON_MEASUREMENT, String.valueOf(reading.getId()),
                    String.valueOf(reading.getDemographicId()), null);
        }
    }
}
