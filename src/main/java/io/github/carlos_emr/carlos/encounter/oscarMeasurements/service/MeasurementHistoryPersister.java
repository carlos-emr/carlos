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

package io.github.carlos_emr.carlos.encounter.oscarMeasurements.service;

import java.util.List;
import java.util.Objects;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsDeletedDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementsDeleted;

/** Deletes readings of a patient. A copy of each is kept. */
@Service
@Transactional
public class MeasurementHistoryPersister {

    private final MeasurementDao measurementDao;
    private final MeasurementsDeletedDao measurementsDeletedDao;

    public MeasurementHistoryPersister(MeasurementDao measurementDao, MeasurementsDeletedDao measurementsDeletedDao) {
        this.measurementDao = measurementDao;
        this.measurementsDeletedDao = measurementsDeletedDao;
    }

    /**
     * Deletes all of these readings or none.
     *
     * @param numbers readings of this patient; a number that no reading has is left out, a reading of somebody else is
     *                refused with 400
     * @return the numbers of the readings that were deleted
     */
    public List<Integer> delete(int patient, List<Integer> numbers) {
        List<Measurement> readings = numbers.stream().map(measurementDao::find).filter(Objects::nonNull).toList();
        if (readings.stream().anyMatch(reading -> !Objects.equals(reading.getDemographicId(), patient))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        for (Measurement reading : readings) {
            measurementsDeletedDao.persist(new MeasurementsDeleted(reading));
            measurementDao.remove(reading.getId());
        }
        return readings.stream().map(Measurement::getId).toList();
    }
}
