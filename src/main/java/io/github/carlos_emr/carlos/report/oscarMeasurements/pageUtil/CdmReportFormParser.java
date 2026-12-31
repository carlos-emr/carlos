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
package io.github.carlos_emr.carlos.report.oscarMeasurements.pageUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctValidation;
import io.github.carlos_emr.carlos.report.oscarMeasurements.service.CdmReportDefinitionLoader;
import io.github.carlos_emr.carlos.report.oscarMeasurements.service.CdmReportRow;
import io.github.carlos_emr.carlos.report.oscarMeasurements.service.CdmReportRow.Frequency;
import io.github.carlos_emr.carlos.report.oscarMeasurements.service.CdmReportRow.Guideline;
import io.github.carlos_emr.carlos.report.oscarMeasurements.service.CdmReportRow.Range;
import io.github.carlos_emr.carlos.report.oscarMeasurements.service.MeasurementGuideline;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Reads the ticked rows from the forms of the chronic disease reports and tells the user what is wrong with them.
 * The rows are complete only if no error was added.
 *
 * <p>The number of a row, its type and its instructions are sent by the browser. {@link CdmReportSelectionValidator}
 * takes only those that the server put on this form, and the number of instructions is that of the form, not the one
 * that is sent.</p>
 */
@Component
public class CdmReportFormParser {

    private static final String INVALID_VALUE = "oscarReport.CDMReport.msgInvalidValue";
    private static final String OUT_OF_RANGE = "oscarReport.CDMReport.msgOutOfRange";

    private final CdmReportDefinitionLoader definitions;
    private final EctValidation rules = new EctValidation();

    public CdmReportFormParser(CdmReportDefinitionLoader definitions) {
        this.definitions = definitions;
    }

    public List<CdmReportRow<Guideline>> rows(PatientsMetGuidelineForm form, HttpServletRequest request,
                                              PageMessages messages) {
        List<CdmReportRow<Guideline>> rows = new ArrayList<>();
        for (Ticked row : ticked("", form.guidelineCheckbox(), form.startDateB(), form.endDateB(), request, messages,
                form.guidelineB())) {
            String guideline = form.guidelineB().get(row.index());
            checkDates(row, messages);
            // The line for all readings of the type needs the value too, also if no instruction is ticked.
            if (definitions.isNumeric(row.type()) && MeasurementGuideline.number(guideline) == null) {
                messages.addError(INVALID_VALUE, row.type());
                continue;
            }
            for (String instruction : row.instructions()) {
                checkValues(row.type(), instruction, messages, new Value(row.type(), guideline));
            }
            String comparator = MappedFormValues.get(request, "aboveBelow" + row.index());
            // Each of the two selects a statement of its own; anything else is not from the page.
            if (Guideline.ABOVE.equals(comparator) || Guideline.BELOW.equals(comparator)) {
                rows.add(row.asking(new Guideline(comparator, guideline)));
            } else {
                MiscUtils.getLogger().warn("CDM met-guideline report: rejected an unsupported guideline comparator");
            }
        }
        return rows;
    }

    public List<CdmReportRow<Range>> rows(PatientsInAbnormalRangeForm form, HttpServletRequest request,
                                          PageMessages messages) {
        List<CdmReportRow<Range>> rows = new ArrayList<>();
        for (Ticked row : ticked("C", form.abnormalCheckbox(), form.startDateC(), form.endDateC(), request, messages,
                form.upperBound(), form.lowerBound())) {
            String upper = form.upperBound().get(row.index());
            String lower = form.lowerBound().get(row.index());
            if (definitions.isNumeric(row.type()) && (MeasurementGuideline.number(upper) == null
                    || MeasurementGuideline.number(lower) == null)) {
                messages.addError(INVALID_VALUE, row.type());
                continue;
            }
            checkDates(row, messages);
            for (String instruction : row.instructions()) {
                checkValues(row.type(), instruction, messages,
                        new Value(messages.text("oscarReport.CDMReport.msgUpperBoundValue", row.type()), upper),
                        new Value(messages.text("oscarReport.CDMReport.msgLowerBoundValue", row.type()), lower));
            }
            rows.add(row.asking(new Range(lower, upper)));
        }
        return rows;
    }

    public List<CdmReportRow<Frequency>> rows(FrequencyOfRelevantTestsForm form, HttpServletRequest request,
                                              PageMessages messages) {
        List<CdmReportRow<Frequency>> rows = new ArrayList<>();
        for (Ticked row : ticked("D", form.frequencyCheckbox(), form.startDateD(), form.endDateD(), request,
                messages)) {
            Integer exactly = times(form.exactly(), row);
            Integer moreThan = times(form.moreThan(), row);
            Integer lessThan = times(form.lessThan(), row);
            boolean complete = exactly != null && moreThan != null && lessThan != null;
            if (!complete) {
                messages.addError(INVALID_VALUE, row.type());
            }
            checkDates(row, messages);
            if (complete) {
                rows.add(row.asking(new Frequency(exactly, moreThan, lessThan)));
            }
        }
        return rows;
    }

    /** The number of times for a row; {@code null} if there is none or it is negative. */
    private static Integer times(List<Integer> numbers, Ticked row) {
        Integer number = numbers == null || row.index() >= numbers.size() ? null : numbers.get(row.index());
        return number == null || number < 0 ? null : number;
    }

    private record Ticked(int index, String type, List<String> instructions, String startDate, String endDate) {
        <T> CdmReportRow<T> asking(T asked) {
            return new CdmReportRow<>(type, instructions, startDate, endDate, asked);
        }
    }

    private static List<Ticked> ticked(String group, List<String> numbers, List<String> startDates,
                                       List<String> endDates, HttpServletRequest request, PageMessages messages,
                                       List<?>... others) {
        CdmReportSelectionValidator selection = CdmReportSelectionValidator.of(request);
        int[] sizes = Stream.concat(Stream.of(startDates, endDates), Stream.of(others))
                .mapToInt(list -> list == null ? 0 : list.size()).toArray();
        List<Ticked> rows = new ArrayList<>();
        for (String number : numbers == null ? List.<String>of() : numbers) {
            int index = selection.acceptedRow(number, sizes);
            String type = index < 0 ? null : selection.acceptedMeasurementType(index,
                    MappedFormValues.get(request, "measurementType" + group + index));
            if (type != null) {
                List<String> instructions = IntStream.range(0, selection.instructionCount(index))
                        .mapToObj(column -> selection.acceptedMeasuringInstruction(index,
                                MappedFormValues.get(request, "mInstrcsCheckbox" + group + index + column)))
                        .filter(instruction -> instruction != null).toList();
                rows.add(new Ticked(index, type, instructions, startDates.get(index), endDates.get(index)));
            }
        }
        if (!selection.isValid()) {
            messages.addError("oscarReport.CDMReport.msgInvalidSelection");
        }
        return rows;
    }

    private void checkDates(Ticked row, PageMessages messages) {
        for (String date : List.of(row.startDate(), row.endDate())) {
            if (!rules.isDate(date)) {
                messages.addError("oscarReport.CDMReport.msgInvalidDate", row.type());
            }
        }
    }

    /** A value to check and how a message calls it. */
    private record Value(String name, String text) {
    }

    /** Adds the first thing that is wrong with the values, by the rule for readings that are taken in this way. */
    private void checkValues(String type, String instruction, PageMessages messages, Value... values) {
        Validations rule = definitions.rule(type, instruction).orElseGet(Validations::new);
        // A rule without numbers (Yes/No/NA, Provided/Revised/Reviewed) stores no bounds.
        double max = rule.getMaxValue() == null ? 0 : rule.getMaxValue();
        double min = rule.getMinValue() == null ? 0 : rule.getMinValue();
        for (Value value : values) {
            if (!rules.isInRange(max, min, value.text())) {
                messages.addError(OUT_OF_RANGE, value.name(), Double.toString(min), Double.toString(max));
                return;
            }
        }
        for (Value value : values) {
            if (!rules.matchRegExp(rule.getRegularExp(), value.text())) {
                messages.addError(INVALID_VALUE, value.name());
                return;
            }
        }
        for (Value value : values) {
            if (!rules.isValidBloodPressure(rule.getRegularExp(), value.text())) {
                messages.addError("errors.bloodPressure");
                return;
            }
        }
    }
}
