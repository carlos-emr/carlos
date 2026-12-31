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
import java.util.List;
import java.util.function.Predicate;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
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

    private final MeasurementDao measurements;
    private final CdmReportDefinitionLoader definitions;

    public CdmReportCalculator(MeasurementDao measurements, CdmReportDefinitionLoader definitions) {
        this.measurements = measurements;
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
            case BLOOD_PRESSURE -> shares(row, false, (reading, instruction) ->
                    first(readings(row, reading, instruction),
                            v -> MeasurementGuideline.isBloodPressureMet(v, value, comparator)));
            case NUMBER -> shares(row, false, (reading, instruction) ->
                    first(readings(row, reading, instruction),
                            v -> MeasurementGuideline.isNumberMet(v, value, comparator)));
            case ANSWER -> shares(row, true, (reading, instruction) ->
                    first(readings(row, reading, instruction), v -> MeasurementGuideline.isAnswerMet(v, value)));
        };
    }

    public List<CdmReportShare> inRange(CdmReportRow<Range> row) {
        String lower = row.asked().lower();
        String upper = row.asked().upper();
        return switch (kind(row.type())) {
            case BLOOD_PRESSURE -> shares(row, false, (reading, instruction) ->
                    first(readings(row, reading, instruction), v ->
                            MeasurementGuideline.isBloodPressureMet(v, upper, Guideline.BELOW)
                                    && MeasurementGuideline.isBloodPressureMet(v, lower, Guideline.ABOVE)));
            case NUMBER -> shares(row, false, (reading, instruction) ->
                    first(readings(row, reading, instruction), v ->
                            MeasurementGuideline.isNumberMet(v, upper, Guideline.BELOW)
                                    && MeasurementGuideline.isNumberMet(v, lower, Guideline.ABOVE)));
            case ANSWER -> shares(row, true, (reading, instruction) ->
                    first(readings(row, reading, instruction), v -> MeasurementGuideline.isAnswerMet(v, upper)));
        };
    }

    public List<CdmTestFrequency> frequency(CdmReportRow<Frequency> row) {
        Date start = ConversionUtils.fromDateString(row.startDate());
        Date end = startOfTheDayAfter(row.endDate());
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

    private List<Integer> patients(String startDate, String endDate) {
        return measurements.findByCreateDate(ConversionUtils.fromDateString(startDate), startOfTheDayAfter(endDate));
    }

    /**
     * The end date of a report is a whole day, but readings carry a time of day; every query therefore asks for what
     * lies before midnight of the day after (#4549).
     */
    private static Date startOfTheDayAfter(String endDate) {
        Date end = ConversionUtils.fromDateString(endDate);
        return end == null ? null
                : Timestamp.valueOf(LocalDate.ofInstant(end.toInstant(), ZoneId.systemDefault()).plusDays(1).atStartOfDay());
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

    /** Whether the readings of that time meet what the report asks; without an instruction all of them are read. */
    private interface Condition {
        boolean holds(LastEntry reading, String instruction);
    }

    private List<CdmReportShare> shares(CdmReportRow<?> row, boolean answers, Condition met) {
        Date start = ConversionUtils.fromDateString(row.startDate());
        Date end = startOfTheDayAfter(row.endDate());
        List<CdmReportShare> shares = new ArrayList<>();
        for (String instruction : row.instructions()) {
            shares.add(share(instruction, answers, met, instruction,
                    measurements.findLastEntered(start, end, row.type(), instruction)));
        }
        shares.add(share("", answers, met, null, measurements.findLastEntered(start, end, row.type())));
        return shares;
    }

    private static CdmReportShare share(String label, boolean answers, Condition met, String instruction,
                                        List<Object[]> latest) {
        int count = 0;
        for (Object[] entry : latest) {
            if (met.holds(new LastEntry((Integer) entry[0], (Date) entry[1]), instruction)) {
                count++;
            }
        }
        return new CdmReportShare(label, count, latest.size(), answers);
    }

    private List<Measurement> readings(CdmReportRow<?> row, LastEntry last, String instruction) {
        return instruction == null ? measurements.findByDemoNoDateAndType(last.patient(), last.entered(), row.type())
                : measurements.findByDemographicNoTypeAndDate(last.patient(), last.entered(), row.type(), instruction);
    }

    /** Of several readings that were entered at the same time the first one decides, so a patient counts once. */
    private static boolean first(List<Measurement> readings, Predicate<String> meets) {
        return !readings.isEmpty() && meets.test(readings.getFirst().getDataField());
    }
}
