/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.eform.actions;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.healthtracker.HealthTrackerEntry;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.healthtracker.HealthTrackerMeasurementPersister;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctValidation;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/** Measurement exports explicitly named by the rendered eForm. An oscarDB lookup alone is read-only. */
record EFormMeasurement(String type, String value, String comments, String dateObserved) {
    private static final String VALUE = "#value";

    /** Carries only the field identifier, never the rejected reading. */
    static final class InvalidReading extends RuntimeException {
        InvalidReading(String type) {
            super(type);
        }
    }

    /** Uses the same restored values as the saved form. Only an edit to a value creates a new observation. */
    static List<EFormMeasurement> changes(Map<String, String> shown, List<String> names, List<String> values,
                                            Map<String, List<String>> repeated) {
        if (shown.isEmpty()) return List.of();
        Map<String, String> posted = new LinkedHashMap<>();
        List<EFormMeasurement> readings = new ArrayList<>();
        for (int i = 0; i < names.size(); i++) {
            String name = names.get(i);
            if (shown.containsKey(name) && name.startsWith("m$")) posted.put(name, values.get(i).trim());
        }
        String today = LocalDate.now().toString();
        for (String name : posted.keySet()) {
            if (!name.endsWith(VALUE)) continue;
            String prefix = name.substring(0, name.length() - VALUE.length());
            String type = prefix.substring(2);
            String date = prefix + "#dateObserved";
            String comments = prefix + "#comments";
            if (repeated.containsKey(name) || repeated.containsKey(date) || repeated.containsKey(comments)) {
                throw new InvalidReading(type);
            }
            String value = posted.get(name);
            if (value.isBlank() || value.equals(shown.get(name))) continue;
            // Export forms can carry the previous reading's timestamp in a hidden prefilled control.
            String observed = posted.getOrDefault(date, "");
            if (observed.isBlank() || observed.equals(shown.get(date))) observed = today;
            readings.add(new EFormMeasurement(type, value, posted.getOrDefault(comments, ""), observed));
        }
        return readings;
    }

    /** Runs inside the form transaction. Never guess units or accept a reading without its catalogue rule. */
    void persist(int patient, String provider) {
        if (type.isBlank() || !dateObserved.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) {
            throw new InvalidReading(type);
        }
        var rows = SpringUtils.getBean(MeasurementTypeDao.class).findByType(type);
        if (rows.size() != 1) {
            throw new InvalidReading(type);
        }
        var row = rows.getFirst();
        var validation = new EctValidation();
        var rules = validation.rulesOf(rows);
        if (rules.isEmpty()) throw new InvalidReading(type);
        var entry = new HealthTrackerEntry(row.getType(), type, type, Objects.toString(row.getMeasuringInstruction(), ""),
                value, comments, dateObserved, false);
        var writer = new HealthTrackerMeasurementPersister(SpringUtils.getBean(MeasurementDao.class), validation);
        if (!writer.persist(entry, patient, provider, 0, rules).valid()) throw new InvalidReading(type);
    }
}
