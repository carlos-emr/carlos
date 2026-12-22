/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.operation;

import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.managers.MeasurementManager;
import io.github.carlos_emr.carlos.managers.MeasurementManagerImpl;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * Adds one reading to the chart. The clinic's own rule for the type decides what is accepted. A reading that the chart
 * already has is not added again.
 */
@Component
class MeasurementAppendOperation extends ClinicalOperation {
    static final Contract CONTRACT = Contract.of(Kind.WRITE, "measurement.append@1").needs("_measurement", "w")
            .required(ValueType.TEXT, "type", "value").optional(ValueType.TEXT, "instruction", "comments").optional(ValueType.DATE, "date")
            .gives(ValueType.TEXT, "id").single();

    private final MeasurementManager measurements;
    private final MeasurementTypeDao types;
    private final MeasurementRules rules;

    MeasurementAppendOperation(SecurityInfoManager security, MeasurementManager measurements, MeasurementTypeDao types, MeasurementRules rules) {
        super(CONTRACT, security);
        this.measurements = measurements;
        this.types = types;
        this.rules = rules;
    }

    @Override
    List<Map<String, Object>> run(OperationContext context, Input input) throws OperationFailure {
        var value = input.text("value");
        if (value == null || input.text("type") == null) throw new OperationFailure("A measurement without a value cannot be saved.");
        var type = rules.type(input.text("type"), input.text("instruction"));
        // The rule must not change between the check and the reading that it allowed.
        types.lockForMeasurementEntry(type.getId());
        rules.check(type, value);
        var comments = Objects.requireNonNullElse(input.text("comments"), "");
        if (comments.length() > Measurement.COMMENTS_MAX_LENGTH) {
            throw new OperationFailure("A comment to a measurement is longer than " + Measurement.COMMENTS_MAX_LENGTH + " characters.");
        }
        var date = Objects.requireNonNullElse(input.date("date"), context.today());
        if (date.getYear() < 1900 || date.getYear() > 9999) throw new OperationFailure("The date of a measurement is not valid.");

        var reading = new Measurement();
        reading.setType(type.getType());
        reading.setMeasuringInstruction(Objects.requireNonNullElse(type.getMeasuringInstruction(), ""));
        reading.setDemographicId(context.demographicNo());
        reading.setProviderNo(context.user().getLoggedInProviderNo());
        reading.setDataField(value);
        reading.setComments(comments);
        reading.setAppointmentNo(Objects.requireNonNullElse(context.appointmentNo(), 0));
        MeasurementManagerImpl.populateWriteTimestamps(reading, Row.stored(date).getTime(), System.currentTimeMillis(), measurements);
        try {
            return List.of(new Row().text("id", measurements.addMeasurementUnlessStored(context.user(), reading).getId().toString()).map());
        } catch (MeasurementManager.ArchivedReadingConflict _) {
            throw new OperationFailure("The chart had the same reading and it was removed. Look at the measurement history before you save it again.");
        }
    }
}
