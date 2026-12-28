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


package io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean;

import java.util.Comparator;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.encounter.oscarMeasurements.data.MeasurementTypes;
import io.github.carlos_emr.carlos.util.ConversionUtils;

/**
 * @author jay
 */
public class EctMeasurementTypeBeanHandler {
    private static Logger log = MiscUtils.getLogger();

    /**
     * Creates a new instance of EctMeasurementTypeBeanHandler
     */
    public EctMeasurementTypeBeanHandler() {
    }

    /**
     * A missing rule can hide its row, but must not take away unrelated prevention reminders.
     * Submission and export callers use getMeasurementType so a failed lookup still propagates.
     */
    public EctMeasurementTypesBean getMeasurementTypeForDisplay(String type) {
        try {
            return getMeasurementType(type);
        } catch (org.springframework.dao.DataAccessException | org.springframework.transaction.TransactionException
                | jakarta.persistence.PersistenceException unavailable) {
            log.warn("Unable to display measurement type and rule ({})", unavailable.getClass().getSimpleName());
            return null;
        }
    }

    public EctMeasurementTypesBean getMeasurementType(String mType) {
        log.debug(" calling get MeasurementType");
        try {
            MeasurementTypes types = MeasurementTypes.getInstance();
            if (!types.isLookupDeferred()) {
                // Check staleness first so a concurrent recovery cannot turn a miss
                // from the old catalog into a definitive "unknown type" result.
                boolean stale = types.isStale();
                EctMeasurementTypesBean cached = types.getByType(mType);
                if (cached != null || !stale) {
                    return cached;
                }
            }
        } catch (RuntimeException unavailable) {
            // A failed bulk read need not hide a measurement or the rest of its sheet.
            // Look up just this type and its rule without publishing a partial catalog.
            log.warn("Measurement catalog unavailable, reading stored type and rule ({})",
                    unavailable.getClass().getSimpleName());
        }
        return SpringUtils.getBean(MeasurementTypeDao.class).findByType(mType).stream()
                .filter(row -> row.getType().equals(mType))
                .max(Comparator.comparing(MeasurementType::getId))
                .map(this::withValidation)
                .orElse(null);
    }

    private EctMeasurementTypesBean withValidation(MeasurementType row) {
        var bean = new EctMeasurementTypesBean(row.getId(), row.getType(), row.getTypeDisplayName(),
                row.getTypeDescription(), row.getMeasuringInstruction(), row.getValidation());
        bean.setValidationName(getValidation(row.getValidation()));
        return bean;
    }

    public String getValidation(String val) {
        ValidationsDao dao = SpringUtils.getBean(ValidationsDao.class);
        Validations v = dao.find(ConversionUtils.fromIntString(val));
        if (v != null) {
            return v.getName();
        }
        return null;
    }
}
