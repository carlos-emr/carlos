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
package io.github.carlos_emr.carlos.report.oscarMeasurements.service;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormsDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.report.oscarMeasurements.service.CdmReportRow.Frequency;
import io.github.carlos_emr.carlos.report.oscarMeasurements.service.CdmReportRow.Guideline;
import io.github.carlos_emr.carlos.report.oscarMeasurements.service.CdmReportRow.Range;
import io.github.carlos_emr.carlos.util.ConversionUtils;

/**
 * Counts the patients for the chronic disease reports. The latest reading of a patient in the time window decides,
 * once for each measuring instruction that the user ticked and once for all readings of the type.
 */
@Service
public class CdmReportCalculator {

    private static final String BLOOD_PRESSURE = "BP";

    private static final String MET_PREFIX = "SELECT dataField FROM measurements WHERE dateEntered = :dateEntered"
            + " AND demographicNo = :demographicNo AND type = :measurementType";
    private static final String WITH_INSTRUCTION = " AND measuringInstruction = :measuringInstruction";
    // Constant SQL per operator: the operator can't be a bind parameter, and request data must
    // never be concatenated into the statement.
    static final String SQL_MET_ABOVE_WITH_INSTRUCTION = MET_PREFIX + WITH_INSTRUCTION + " AND dataField > :guideline";
    static final String SQL_MET_BELOW_WITH_INSTRUCTION = MET_PREFIX + WITH_INSTRUCTION + " AND dataField < :guideline";
    static final String SQL_MET_ABOVE = MET_PREFIX + " AND dataField > :guideline";
    static final String SQL_MET_BELOW = MET_PREFIX + " AND dataField < :guideline";

    private final MeasurementDao measurements;
    private final FormsDao queries;
    private final CdmReportDefinitionLoader definitions;

    public CdmReportCalculator(MeasurementDao measurements, FormsDao queries, CdmReportDefinitionLoader definitions) {
        this.measurements = measurements;
        this.queries = queries;
        this.definitions = definitions;
    }

    /** The number of patients with a reading that was entered from the first to the last day. */
    public int patientsSeen(String startDate, String endDate) {
        return patients(startDate, endDate).size();
    }

    public List<CdmReportShare> metGuideline(CdmReportRow<Guideline> row) {
        String value = row.asked().value();
        String comparator = row.asked().comparator();
        return switch (kind(row.type())) {
            case BLOOD_PRESSURE -> shares(row, false, (reading, instruction) -> instruction == null
                    ? first(readings(row, reading, null), v -> MeasurementGuideline.isBloodPressureMet(v, value, comparator))
                    : each(readings(row, reading, instruction),
                            v -> MeasurementGuideline.isBloodPressureMet(v, value, comparator)));
            case NUMBER -> shares(row, false, (reading, instruction) ->
                    numberMeets(row.type(), reading, instruction, row.asked()) ? 1 : 0);
            case ANSWER -> shares(row, true, (reading, instruction) ->
                    first(readings(row, reading, instruction), v -> MeasurementGuideline.isAnswerMet(v, value)));
        };
    }

    public List<CdmReportShare> inRange(CdmReportRow<Range> row) {
        String lower = row.asked().lower();
        String upper = row.asked().upper();
        return switch (kind(row.type())) {
            case BLOOD_PRESSURE -> shares(row, false, (reading, instruction) ->
                    each(readings(row, reading, instruction), v ->
                            MeasurementGuideline.isBloodPressureMet(v, upper, Guideline.BELOW)
                                    && MeasurementGuideline.isBloodPressureMet(v, lower, Guideline.ABOVE)));
            case NUMBER -> shares(row, false, (reading, instruction) -> (instruction == null
                    ? measurements.findByDemoNoDateTypeAndDataField(reading.patient(), reading.entered(), row.type(),
                            upper, lower)
                    : measurements.findByDemoNoDateTypeMeasuringInstrAndDataField(reading.patient(),
                            reading.entered(), row.type(), instruction, upper, lower)).isEmpty() ? 0 : 1);
            case ANSWER -> shares(row, true, (reading, instruction) -> instruction == null
                    ? each(readings(row, reading, null), v -> MeasurementGuideline.isAnswerMet(v, upper))
                    : first(readings(row, reading, instruction), v -> MeasurementGuideline.isAnswerMet(v, upper)));
        };
    }

    public List<CdmTestFrequency> frequency(CdmReportRow<Frequency> row) {
        Date start = ConversionUtils.fromDateString(row.startDate());
        Date end = ConversionUtils.fromDateString(row.endDate());
        List<Integer> patients = patients(row.startDate(), row.endDate());
        List<CdmTestFrequency> result = new ArrayList<>();
        for (String instruction : row.instructions()) {
            int exactly = 0;
            int moreThan = 0;
            int lessThan = 0;
            for (Integer patient : patients) {
                int tests = measurements.findByDemoNoTypeDateAndMeasuringInstruction(patient, start, end, row.type(),
                        instruction).size();
                exactly += tests == row.asked().exactly() ? 1 : 0;
                moreThan += tests > row.asked().moreThan() ? 1 : 0;
                lessThan += tests < row.asked().lessThan() ? 1 : 0;
            }
            result.add(new CdmTestFrequency(instruction, patients.size(), exactly, moreThan, lessThan));
        }
        return result;
    }

    /**
     * The report's end date is a whole day, but measurements carry a creation timestamp; the DAO's
     * exclusive upper bound is therefore midnight of the day after the end date (#4549).
     */
    private List<Integer> patients(String startDate, String endDate) {
        Date end = ConversionUtils.fromDateString(endDate);
        return measurements.findByCreateDate(ConversionUtils.fromDateString(startDate), end == null ? null
                : Timestamp.valueOf(LocalDate.ofInstant(end.toInstant(), ZoneId.systemDefault()).plusDays(1).atStartOfDay()));
    }

    private enum Kind { BLOOD_PRESSURE, NUMBER, ANSWER }

    private Kind kind(String type) {
        if (BLOOD_PRESSURE.equals(type)) {
            return Kind.BLOOD_PRESSURE;
        }
        return definitions.isNumeric(type) ? Kind.NUMBER : Kind.ANSWER;
    }

    /** The last time that something was entered for a patient. */
    private record LastEntry(Integer patient, Date entered) {
    }

    /** How often the readings of that time meet what the report asks; without an instruction all of them count. */
    private interface Count {
        int of(LastEntry reading, String instruction);
    }

    private List<CdmReportShare> shares(CdmReportRow<?> row, boolean answers, Count met) {
        Date start = ConversionUtils.fromDateString(row.startDate());
        Date end = ConversionUtils.fromDateString(row.endDate());
        List<CdmReportShare> shares = new ArrayList<>();
        for (String instruction : row.instructions()) {
            shares.add(share(instruction, answers, met, instruction,
                    measurements.findLastEntered(start, end, row.type(), instruction)));
        }
        shares.add(share("", answers, met, null, measurements.findLastEntered(start, end, row.type())));
        return shares;
    }

    private static CdmReportShare share(String label, boolean answers, Count met, String instruction,
                                        List<Object[]> latest) {
        int count = 0;
        for (Object[] entry : latest) {
            count += met.of(new LastEntry((Integer) entry[0], (Date) entry[1]), instruction);
        }
        return new CdmReportShare(label, count, latest.size(), answers);
    }

    private List<Measurement> readings(CdmReportRow<?> row, LastEntry last, String instruction) {
        return instruction == null ? measurements.findByDemoNoDateAndType(last.patient(), last.entered(), row.type())
                : measurements.findByDemographicNoTypeAndDate(last.patient(), last.entered(), row.type(), instruction);
    }

    private static int first(List<Measurement> readings, Predicate<String> meets) {
        return !readings.isEmpty() && meets.test(readings.get(0).getDataField()) ? 1 : 0;
    }

    private static int each(List<Measurement> readings, Predicate<String> meets) {
        return (int) readings.stream().map(Measurement::getDataField).filter(meets).count();
    }

    private boolean numberMeets(String type, LastEntry last, String instruction, Guideline asked) {
        boolean above = Guideline.ABOVE.equals(asked.comparator());
        // Keep the full entry timestamp; formatting it as a date loses readings that were not taken at midnight.
        Map<String, Object> values = new HashMap<>(Map.of("dateEntered", last.entered(),
                "demographicNo", last.patient(), "measurementType", type,
                "guideline", MeasurementGuideline.number(asked.value())));
        String sql = above ? SQL_MET_ABOVE : SQL_MET_BELOW;
        if (instruction != null) {
            values.put("measuringInstruction", instruction);
            sql = above ? SQL_MET_ABOVE_WITH_INSTRUCTION : SQL_MET_BELOW_WITH_INSTRUCTION;
        }
        return !queries.runParameterizedNativeQuery(sql, values).isEmpty();
    }
}
