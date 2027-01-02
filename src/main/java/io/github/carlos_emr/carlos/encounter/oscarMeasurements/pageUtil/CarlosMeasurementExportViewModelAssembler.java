/**
 * Copyright (c) 2026 CARLOS EMR Project. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import java.util.Comparator;
import java.util.List;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.util.ConversionUtils;

/**
 * Assembles the XML export model for a single measurement type using direct DAO lookups
 * so exported definitions always reflect current stored values.
 *
 * @since 2027-01-01
 */
@Component
public class CarlosMeasurementExportViewModelAssembler {

    private final MeasurementTypeDao measurementTypeDao;
    private final ValidationsDao validationsDao;

    public CarlosMeasurementExportViewModelAssembler(MeasurementTypeDao measurementTypeDao,
                                                     ValidationsDao validationsDao) {
        this.measurementTypeDao = measurementTypeDao;
        this.validationsDao = validationsDao;
    }

    /**
     * Loads the latest measurement type row matching {@code mType} and its validation rule.
     *
     * @param mType String requested measurement type code
     * @return CarlosMeasurementExportViewModel structured XML export model
     */
    public CarlosMeasurementExportViewModel assemble(String mType) {
        String requestedType = StringUtils.trimToEmpty(mType);
        if (requestedType.isEmpty()) {
            return CarlosMeasurementExportViewModel.missing("");
        }
        MeasurementType row = measurementTypeDao.findByType(requestedType).stream()
                .filter(candidate -> candidate != null && requestedType.equals(candidate.getType()))
                .max(Comparator.comparing(MeasurementType::getId))
                .orElse(null);
        if (row == null) {
            return CarlosMeasurementExportViewModel.missing(requestedType);
        }
        Validations validation = resolveValidation(row.getValidation());
        return new CarlosMeasurementExportViewModel(
                true,
                requestedType,
                row.getType(),
                row.getTypeDescription(),
                row.getTypeDisplayName(),
                row.getMeasuringInstruction(),
                validation != null ? validation.getName() : null,
                stringify(validation != null ? validation.getMaxValue() : null),
                stringify(validation != null ? validation.getMinValue() : null),
                stringify(validation != null ? validation.isDate() : null),
                stringify(validation != null ? validation.isNumeric() : null),
                validation != null ? validation.getRegularExp() : null,
                stringify(validation != null ? validation.getMaxLength() : null),
                stringify(validation != null ? validation.getMinLength() : null));
    }

    private Validations resolveValidation(String validationId) {
        Validations byId = validationsDao.find(ConversionUtils.fromIntString(validationId));
        if (byId == null || byId.getName() == null) {
            return null;
        }
        // Match EctValidationsBeanHandler.getValidation(name), which returns the first match by name.
        List<Validations> matches = validationsDao.findByName(byId.getName());
        return matches.isEmpty() ? null : matches.get(0);
    }

    private static String stringify(Object value) {
        return value != null ? value.toString() : null;
    }
}
