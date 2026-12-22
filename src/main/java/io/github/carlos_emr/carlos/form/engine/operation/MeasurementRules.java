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
import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.data.MeasurementTypes;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** The clinic's measurement types and the rule that it configured for each of them. The rules are those of the measurement screens. */
@Component
class MeasurementRules {
    private static final Pattern DECIMAL = Pattern.compile("[-+]?(?:[0-9]+(?:[.][0-9]+)?|[.][0-9]+)");
    private static final Pattern PRESSURE = Pattern.compile("([0-9]{1,3})/([0-9]{1,3})");
    private static final int LONGEST = 255;
    private static final String ID = "[0-9]{1,9}";

    private final MeasurementTypeDao types;
    private final ValidationsDao rules;
    private final TransactionSynchronization refresh;

    @Autowired
    MeasurementRules(MeasurementTypeDao types, ValidationsDao rules) {
        this(types, rules, () -> MeasurementTypes.getInstance().reInit());
    }

    /** @param refresh reads the list of measurements again that the flowsheets keep in memory */
    MeasurementRules(MeasurementTypeDao types, ValidationsDao rules, Runnable refresh) {
        this.types = types;
        this.rules = rules;
        this.refresh = new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                refresh.run();
            }
        };
    }

    /**
     * What the clinic has of a measurement, oldest first. The instruction tells the unit, so no other one is taken instead.
     *
     * @throws OperationFailure when there is none, with what the clinic has instead
     */
    List<MeasurementType> types(MeasurementRead.Wanted wanted) throws OperationFailure {
        var found = ofType(wanted);
        if (found.isEmpty()) throw new OperationFailure("The clinic has no measurement " + wanted.type() + ". Nothing was saved.");
        for (var instruction : wanted.instructions()) {
            var matching = found.stream().filter(each -> MeasurementRead.isSame(instruction, each.getMeasuringInstruction())).sorted(Comparator.comparing(MeasurementType::getId)).toList();
            if (!matching.isEmpty()) return matching;
        }
        var type = found.getFirst().getType();
        var name = Row.blankToNull(found.getFirst().getTypeDisplayName());
        throw new OperationFailure("The clinic measures " + (name == null || name.equalsIgnoreCase(type) ? type : name + " (" + type + ")") + ' '
                + MeasurementRead.quoted(found.stream().map(MeasurementType::getMeasuringInstruction)) + ", but this form gives it "
                + MeasurementRead.quoted(wanted.instructions().getFirst()) + ". Nothing was saved, because the value could be read in the wrong unit.");
    }

    private List<MeasurementType> ofType(MeasurementRead.Wanted wanted) {
        return types.findByType(wanted.type()).stream().filter(each -> wanted.type().equalsIgnoreCase(each.getType())).toList();
    }

    /** What a rule asks for. Two rows with the same content are the same rule, as when two saves of an earlier release added it at once. */
    private List<Object> content(String validation) {
        var rule = validation != null && validation.matches(ID) ? rules.find(Integer.valueOf(validation)) : null;
        // A rule that is missing is only equal to itself.
        if (rule == null) return Collections.singletonList(validation);
        return Arrays.asList(rule.getRegularExp(), rule.getMinValue(), rule.getMaxValue(), rule.getMinLength(), rule.getMaxLength(), rule.isNumeric(), rule.isTrue(),
                rule.isDate(), isNamedPressure(rule));
    }

    /** Whether the clinic does not have this measurement. Then nobody else can add it before this save has ended. */
    boolean isMissing(MeasurementRead.Wanted wanted) {
        if (has(wanted)) return false;
        types.lockForAddition();
        // Another save can have added it while this one waited.
        return !has(wanted);
    }

    private boolean has(MeasurementRead.Wanted wanted) {
        return ofType(wanted).stream().anyMatch(each -> wanted.names(each.getMeasuringInstruction()));
    }

    /** Gives the clinic a measurement of the package. An equal rule is used again. */
    void add(MeasurementDefinition definition) {
        var measurement = definition.measurement();
        var rule = rules.findByDefinition(definition.rule()).stream().findFirst().orElse(definition.rule());
        if (rule.getId() == null) rules.persist(rule);
        measurement.setValidation(rule.getId().toString());
        types.persist(measurement);
        // The same object is only kept once, however many measurements this save adds.
        TransactionSynchronizationManager.registerSynchronization(refresh);
    }

    /** @throws OperationFailure when the clinic has the same measurement with different rules */
    Validations rule(List<MeasurementType> configured) throws OperationFailure {
        var type = configured.getFirst();
        var used = configured.stream().map(MeasurementType::getValidation).distinct().toList();
        if (used.size() > 1 && used.stream().map(this::content).distinct().count() > 1) {
            throw new OperationFailure("The clinic has more than one measurement " + type.getType() + ". Nothing was saved.");
        }
        return rule(type);
    }

    /** Configured rule, or null when the type accepts everything. */
    private Validations rule(MeasurementType type) throws OperationFailure {
        var id = Row.blankToNull(type.getValidation());
        if (id == null) return null;
        var rule = id.matches(ID) ? rules.find(Integer.valueOf(id)) : null;
        if (rule == null) throw new OperationFailure("The rule of the measurement " + type.getType() + " is missing. Nothing was saved.");
        return rule;
    }

    /** @throws OperationFailure with the limit that the value breaks, but without the value */
    void check(MeasurementType type, Validations rule, String value) throws OperationFailure {
        var name = Objects.requireNonNullElse(Row.blankToNull(type.getTypeDisplayName()), type.getType());
        int length = value.codePointCount(0, value.length());
        if (length > LONGEST) throw new OperationFailure(name + " is longer than " + LONGEST + " characters.");
        if (isPressure(type, rule) && !validPressure(value)) {
            throw new OperationFailure(name + " must be systolic/diastolic, for example 120/80, and not above 300.");
        }
        if (rule == null) return;
        if (rule.getMaxLength() != null && rule.getMaxLength() != 0 && length > rule.getMaxLength()) {
            throw new OperationFailure(name + " is longer than " + rule.getMaxLength() + " characters.");
        }
        if (rule.getMinLength() != null && length < rule.getMinLength()) {
            throw new OperationFailure(name + " is shorter than " + rule.getMinLength() + " characters.");
        }
        if (Row.blankToNull(rule.getRegularExp()) != null && !value.matches(rule.getRegularExp())) {
            throw new OperationFailure(name + " does not have the form that the clinic requires" + (Row.blankToNull(rule.getName()) == null ? "." : ": " + rule.getName() + "."));
        }
        if (Boolean.TRUE.equals(rule.isDate()) && !validDate(value)) throw new OperationFailure(name + " must be a date, year-month-day.");
        checkNumber(name, rule, value);
    }

    private static void checkNumber(String name, Validations rule, String value) throws OperationFailure {
        var least = least(rule);
        var most = most(rule);
        if (!Boolean.TRUE.equals(rule.isNumeric()) && least == null && most == null) return;
        if (!DECIMAL.matcher(value).matches()) throw new OperationFailure(name + " must be a number.");
        var number = new BigDecimal(value);
        if (least != null && number.compareTo(least) < 0 || most != null && number.compareTo(most) > 0) {
            throw new OperationFailure(least == null ? name + " must not be above " + most.toPlainString() + "."
                    : most == null ? name + " must not be below " + least.toPlainString() + "."
                    : name + " must be from " + least.toPlainString() + " to " + most.toPlainString() + ".");
        }
    }

    /** Limits of a rule. The stored pair 0 and 0 means that it has none, except that a numeric rule then refuses negative numbers. */
    static BigDecimal least(Validations rule) {
        return rule.getMinValue() == null || unlimited(rule) && !Boolean.TRUE.equals(rule.isNumeric()) ? null : plain(rule.getMinValue());
    }

    static BigDecimal most(Validations rule) {
        return unlimited(rule) || rule.getMaxValue() == null ? null : plain(rule.getMaxValue());
    }

    private static boolean unlimited(Validations rule) {
        return Objects.requireNonNullElse(rule.getMinValue(), 0d) == 0 && Objects.requireNonNullElse(rule.getMaxValue(), 0d) == 0;
    }

    private static BigDecimal plain(double limit) {
        return new BigDecimal(BigDecimal.valueOf(limit).stripTrailingZeros().toPlainString());
    }

    private static boolean isPressure(MeasurementType type, Validations rule) {
        return "BP".equalsIgnoreCase(type.getType()) || rule != null
                && (isNamedPressure(rule) || MeasurementDefinition.PRESSURE.equals(rule.getRegularExp()));
    }

    private static boolean isNamedPressure(Validations rule) {
        return "Blood Pressure".equalsIgnoreCase(Row.blankToNull(rule.getName()));
    }

    private static boolean validPressure(String value) {
        var parts = PRESSURE.matcher(value);
        return parts.matches() && Integer.parseInt(parts.group(1)) <= 300 && Integer.parseInt(parts.group(1)) >= Integer.parseInt(parts.group(2));
    }

    private static boolean validDate(String value) {
        try {
            return value.length() == 10 && LocalDate.parse(value) != null;
        } catch (DateTimeParseException _) {
            return false;
        }
    }
}
