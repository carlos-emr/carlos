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
import org.springframework.stereotype.Component;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import io.github.carlos_emr.carlos.encounter.oscarMeasurements.data.MeasurementTypes;
import io.github.carlos_emr.carlos.util.ConversionUtils;

/**
 * @author jay
 */
@Component
public class EctMeasurementTypeBeanHandler {
    private static Logger log = MiscUtils.getLogger();

    private final MeasurementTypeDao measurementTypeDao;
    private final ValidationsDao validationsDao;

    /**
     * Creates a new instance of EctMeasurementTypeBeanHandler
     */
    public EctMeasurementTypeBeanHandler(MeasurementTypeDao measurementTypeDao, ValidationsDao validationsDao) {
        this.measurementTypeDao = measurementTypeDao;
        this.validationsDao = validationsDao;
    }

    /** A missing clinic type is expected. A failed lookup needs a visible warning in Health Tracker. */
    public record EntryType(EctMeasurementTypesBean type, boolean unavailable) { }

    public EntryType getEntryType(String type) {
        try {
            return new EntryType(getMeasurementType(type), false);
        } catch (org.springframework.dao.DataAccessException | org.springframework.transaction.TransactionException
                | jakarta.persistence.PersistenceException unavailable) {
            log.warn("Unable to load measurement entry rule ({})", unavailable.getClass().getSimpleName());
            return new EntryType(null, true);
        }
    }

    /**
     * Chart and print views need only a label. A confirmed missing type is omitted,
     * while a lookup outage leaves existing readings visible under the measurement code.
     */
    public String getMeasurementDisplayName(String type) {
        try {
            EctMeasurementTypesBean bean = lookup(type, false);
            if (bean == null) {
                return null;
            }
            String label = bean.getTypeDisplayName();
            return label == null || label.isBlank() ? type : label;
        } catch (org.springframework.dao.DataAccessException | org.springframework.transaction.TransactionException
                | jakarta.persistence.PersistenceException unavailable) {
            log.warn("Unable to load measurement label ({})", unavailable.getClass().getSimpleName());
            return type;
        }
    }

    public EctMeasurementTypesBean getMeasurementType(String mType) {
        return lookup(mType, true);
    }

    private EctMeasurementTypesBean lookup(String mType, boolean includeValidationName) {
        try {
            MeasurementTypes types = MeasurementTypes.getInstance();
            if (!types.shouldUseDirectLookup()) {
                // Only a read-only label may use a stale hit. Entry and export must
                // recheck even hits because the type or its instruction may have changed.
                boolean stale = types.isStale();
                EctMeasurementTypesBean cached = types.getByType(mType);
                if (!stale || (!includeValidationName && cached != null)) {
                    return cached;
                }
            }
        } catch (RuntimeException unavailable) {
            // A failed bulk read need not hide a measurement or the rest of its sheet.
            // Look up just this type without publishing a partial catalog.
            log.warn("Measurement catalog unavailable, reading stored type ({})",
                    unavailable.getClass().getSimpleName());
        }
        return measurementTypeDao.findByType(mType).stream()
                .filter(row -> row.getType().equals(mType))
                .max(Comparator.comparing(MeasurementType::getId))
                .map(row -> toBean(row, includeValidationName))
                .orElse(null);
    }

    private EctMeasurementTypesBean toBean(MeasurementType row, boolean includeValidationName) {
        var bean = new EctMeasurementTypesBean(row.getId(), row.getType(), row.getTypeDisplayName(),
                row.getTypeDescription(), row.getMeasuringInstruction(), row.getValidation());
        if (includeValidationName) {
            bean.setValidationName(getValidation(row.getValidation()));
        }
        return bean;
    }

    public String getValidation(String val) {
        Validations v = validationsDao.find(ConversionUtils.fromIntString(val));
        if (v != null) {
            return v.getName();
        }
        return null;
    }
}
