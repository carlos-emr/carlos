/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.chartspace;

import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBeanHandler;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The measurement reads of the ChartSpace measurement widgets (#4349): the clinic's measurement
 * types, and a patient's newest reading of one type, read as the legacy Measurements box reads them
 * ({@code EctMeasurementsDataBeanHandler}, newest first). Callers check {@code _measurement} first.
 *
 * @since 2026-12-03
 */
@Component
public class MeasurementReadingLoader {

    /**
     * A clinic measurement type, as offered in "Add a widget".
     *
     * @param code        the type code stored with each reading ({@code ECG}, {@code HOLT})
     * @param displayName the type's display name
     */
    public record TypeOption(String code, String displayName) {
    }

    /**
     * A patient's newest reading of one type.
     *
     * @param code        the type code
     * @param displayName the type's display name
     * @param value       the reading, possibly several lines of findings
     * @param comments    the reading's comments, else empty
     * @param date        when it was observed, else entered; may be {@code null}
     */
    public record Reading(String code, String displayName, String value, String comments, Date date) {
    }

    private final MeasurementTypeDao measurementTypes;
    private final ReadingSource readings;

    @Autowired
    public MeasurementReadingLoader(MeasurementTypeDao measurementTypes) {
        // Only the newest reading is ever shown, so only it is read.
        this(measurementTypes, (demographicNo, type) ->
                EctMeasurementsDataBeanHandler.newest(demographicNo, type).map(List::of).orElse(List.of()));
    }

    /** Test seam: {@code readings} replaces the legacy reads of one type's readings, newest first. */
    MeasurementReadingLoader(MeasurementTypeDao measurementTypes, ReadingSource readings) {
        this.measurementTypes = measurementTypes;
        this.readings = readings;
    }

    /** @return the clinic's measurement types by display name, one per code */
    public List<TypeOption> types() {
        Map<String, TypeOption> byCode = new LinkedHashMap<>();
        for (MeasurementType type : measurementTypes.findAllOrderByName()) {
            String code = type.getType();
            if (code != null && !code.isBlank()) {
                byCode.putIfAbsent(code, new TypeOption(code, displayName(type)));
            }
        }
        return List.copyOf(byCode.values());
    }

    /**
     * @param code a type code, as submitted or stored
     * @return the type's display name, or empty when the clinic has no such type
     */
    public Optional<String> typeName(String code) {
        if (code == null || code.isBlank()) {
            return Optional.empty();
        }
        List<MeasurementType> found = measurementTypes.findByType(code);
        return found == null || found.isEmpty() ? Optional.empty() : Optional.of(displayName(found.get(0)));
    }

    /**
     * @param demographicNo the patient
     * @param code          a type code the clinic has
     * @return the patient's newest reading of that type, or empty
     */
    public Optional<Reading> latest(int demographicNo, String code) {
        List<EctMeasurementsDataBean> found = readings.newestFirst(demographicNo, code);
        if (found == null || found.isEmpty()) {
            return Optional.empty();
        }
        EctMeasurementsDataBean newest = found.get(0);
        Date date = newest.getDateObservedAsDate() != null ? newest.getDateObservedAsDate() : newest.getDateEnteredAsDate();
        return Optional.of(new Reading(code, newest.getTypeDisplayName() == null ? code : newest.getTypeDisplayName(),
                newest.getDataField() == null ? "" : newest.getDataField(),
                newest.getComments() == null ? "" : newest.getComments(), date));
    }

    private static String displayName(MeasurementType type) {
        String name = type.getTypeDisplayName();
        return name == null || name.isBlank() ? type.getType() : name;
    }

    /** One type's readings for a patient, newest first. */
    interface ReadingSource {
        List<EctMeasurementsDataBean> newestFirst(int demographicNo, String code);
    }
}
