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

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDaoImpl.SearchCriteria;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.managers.MeasurementManager;
import io.github.carlos_emr.carlos.managers.MeasurementManagerImpl;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * Adds one reading to the chart. The clinic's own rule for the type decides what is accepted, or the package's rule when the
 * clinic does not have the measurement or the package replaces its rule. The unit of a value is in the measuring instruction, so
 * a reading is never filed under another one than the package names. A form is often saved again with the readings of an
 * earlier visit, also by someone else, so the chart keeps each reading once, and one that was removed does not come back with
 * it. What the clinician enters or changes in this window is a new decision and is added.
 */
@Component
class MeasurementAppendOperation extends ClinicalOperation {
    /** Name of the measurement whose removed reading was not added again. */
    private static final String LEFT_OUT = "leftOut";
    static final Contract CONTRACT = Contract.of(Kind.WRITE, "measurement.append@1").needs("_measurement", "w")
            .required(ValueType.TEXT, "type", "value").required(ValueType.DATE, "date").stated(ValueType.TEXT, "instruction").detail(ValueType.TEXT, "comments")
            .option(ValueType.ROWS, MeasurementRead.WORDINGS, MeasurementDefinition.INPUT).agreeing(MeasurementAppendOperation::requireTables)
            .gives(ValueType.TEXT, "id", LEFT_OUT).changes("measurement.latest@1", "measurement.history@1", "measurement.type@1").single();

    private final MeasurementManager measurements;
    private final MeasurementDao readings;
    private final MeasurementTypeDao types;
    private final MeasurementRules rules;
    private final ChartDetailLoader details;
    private final DemographicDao patients;

    MeasurementAppendOperation(SecurityInfoManager security, MeasurementManager measurements, MeasurementDao readings, MeasurementTypeDao types,
                               MeasurementRules rules, ChartDetailLoader details, DemographicDao patients) {
        super(CONTRACT, security);
        this.measurements = measurements;
        this.readings = readings;
        this.types = types;
        this.rules = rules;
        this.details = details;
        this.patients = patients;
    }

    @Override
    List<Map<String, Object>> run(OperationContext context, Input input) throws OperationFailure {
        var value = input.needed("value");
        var wanted = MeasurementRead.Wanted.of(input.needed("type"), input.text("instruction"), input);
        var definition = MeasurementDefinition.find(input, wanted);
        boolean isMissing = definition != null && rules.isMissing(wanted);
        var configured = isMissing ? List.of(definition.measurement()) : rules.types(wanted);
        var type = configured.getFirst();
        // The clinic's rule must not change between the check and the reading that it allowed.
        if (!isMissing) types.lockForMeasurementEntry(type.getId());
        rules.check(type, isMissing || definition != null && definition.replaces() ? definition.rule() : rules.rule(configured), value);
        var comments = Objects.requireNonNullElse(input.text("comments"), "");
        if (comments.length() > Measurement.COMMENTS_MAX_LENGTH) {
            throw new OperationFailure("A comment to a measurement is longer than " + Measurement.COMMENTS_MAX_LENGTH + " characters.");
        }
        var date = input.neededDate("date");
        checkDay(context, date, type);

        var reading = new Measurement();
        reading.setType(type.getType());
        reading.setMeasuringInstruction(MeasurementRead.instruction(type.getMeasuringInstruction()));
        reading.setDemographicId(context.demographicNo());
        reading.setProviderNo(context.user().getLoggedInProviderNo());
        reading.setDataField(value);
        reading.setComments(comments);
        reading.setAppointmentNo(Objects.requireNonNullElse(context.appointmentNo(), 0));
        MeasurementManagerImpl.populateWriteTimestamps(reading, Row.stored(date).getTime(), System.currentTimeMillis(), measurements);

        // The database does not tell capital letters apart, so the found ones are compared again.
        var known = readings.find(new SearchCriteria(reading.getDemographicId(), reading.getType(), value, reading.getMeasuringInstruction(), null, reading.getDateObserved()))
                .stream().filter(each -> isSame(reading, each.getDataField(), each.getMeasuringInstruction(), each.getComments())).map(Measurement::getId).min(Comparator.naturalOrder());
        if (known.isPresent()) return List.of(new Row().text("id", known.get().toString()).map());
        if (!context.isEntered() && details.isRemoved(reading)) {
            return List.of(new Row().text(LEFT_OUT, Objects.requireNonNullElse(Row.blankToNull(type.getTypeDisplayName()), type.getType())).map());
        }
        if (isMissing) rules.add(definition);
        return List.of(new Row().text("id", measurements.addMeasurement(context.user(), reading).getId().toString()).map());
    }

    private void checkDay(OperationContext context, LocalDate date, MeasurementType type) throws OperationFailure {
        if (date.getYear() < 1900 || date.getYear() > 9999) throw new OperationFailure("The date of a measurement is not valid.");
        var name = Objects.requireNonNullElse(Row.blankToNull(type.getTypeDisplayName()), type.getType());
        if (date.isAfter(context.today())) throw new OperationFailure(name + " has a date in the future. Enter the day on which it was measured.");
        // Only compared, so somebody who may write measurements and not read the demographic data can go on saving.
        var born = ChartFacts.birthDate(patients.getDemographicById(context.demographicNo()));
        if (born != null && date.isBefore(born)) {
            throw new OperationFailure(name + " has a date before the birth of the patient. Enter the day on which it was measured.");
        }
    }

    /** A form only adds readings, so the earlier one stays until somebody corrects or removes it in the measurements. */
    @Override
    OperationResult.Remark earlierEntry(OperationContext context, Input before, Input now) {
        var fields = List.of("type", "value", "date", "instruction", "comments");
        if (now != null && fields.stream().allMatch(name -> Objects.equals(before.values().get(name), now.values().get(name)))) return null;
        var value = before.text("value");
        var date = before.date("date");
        if (value == null || date == null) return null;
        var wanted = MeasurementRead.Wanted.of(before.text("type"), before.text("instruction"), before);
        var comments = Objects.requireNonNullElse(before.text("comments"), "");
        boolean isThere = readings.find(new SearchCriteria(context.demographicNo(), wanted.type(), value, null, null, Row.stored(date))).stream()
                .anyMatch(each -> value.equals(each.getDataField()) && wanted.fits(each.getMeasuringInstruction()) && comments.equals(Objects.requireNonNullElse(each.getComments(), "")));
        if (!isThere) return null;
        var name = types.findByType(wanted.type()).stream().map(MeasurementType::getTypeDisplayName).map(Row::blankToNull).filter(Objects::nonNull).findFirst().orElse(wanted.type());
        return new OperationResult.Remark("measurementStays", name, value, date);
    }

    private static void requireTables(Map<String, Object> values) {
        MeasurementDefinition.all(values);
        MeasurementRead.requireWordings(values);
    }

    static boolean isSame(Measurement reading, String value, String instruction, String comments) {
        return reading.getDataField().equals(value) && reading.getMeasuringInstruction().equals(Objects.requireNonNullElse(instruction, ""))
                && reading.getComments().equals(Objects.requireNonNullElse(comments, ""));
    }

    @Override
    OperationResult.Remark remark(Input input, List<Map<String, Object>> rows) {
        var name = rows.getFirst().get(LEFT_OUT);
        return name == null ? null : new OperationResult.Remark("measurementRemoved", name, input.date("date"));
    }
}
