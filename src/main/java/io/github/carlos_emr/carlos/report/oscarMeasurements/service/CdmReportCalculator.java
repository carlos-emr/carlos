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
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.report.oscarMeasurements.service.CdmReportRow.Frequency;
import io.github.carlos_emr.carlos.report.oscarMeasurements.service.CdmReportRow.Guideline;
import io.github.carlos_emr.carlos.report.oscarMeasurements.service.CdmReportRow.Range;
import io.github.carlos_emr.carlos.util.ConversionUtils;

/**
 * Counts the patients for the chronic disease reports. The reading of a patient that was observed last in the time
 * window decides, of several observed at that time the one that was entered last: once for each measuring instruction
 * that the user ticked and once for all readings of the type.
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
            case BLOOD_PRESSURE -> shares(row, false,
                    reading -> MeasurementGuideline.isBloodPressureMet(reading, value, comparator));
            case NUMBER -> shares(row, false,
                    reading -> MeasurementGuideline.isNumberMet(reading, value, comparator));
            case ANSWER -> shares(row, true, reading -> MeasurementGuideline.isAnswerMet(reading, value));
        };
    }

    public List<CdmReportShare> inRange(CdmReportRow<Range> row) {
        String lower = row.asked().lower();
        String upper = row.asked().upper();
        return switch (kind(row.type())) {
            case BLOOD_PRESSURE -> shares(row, false,
                    reading -> MeasurementGuideline.isBloodPressureMet(reading, upper, Guideline.BELOW)
                            && MeasurementGuideline.isBloodPressureMet(reading, lower, Guideline.ABOVE));
            case NUMBER -> shares(row, false,
                    reading -> MeasurementGuideline.isNumberMet(reading, upper, Guideline.BELOW)
                            && MeasurementGuideline.isNumberMet(reading, lower, Guideline.ABOVE));
            case ANSWER -> shares(row, true, reading -> MeasurementGuideline.isAnswerMet(reading, upper));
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

    private List<CdmReportShare> shares(CdmReportRow<?> row, boolean answers, Predicate<String> meets) {
        Date start = ConversionUtils.fromDateString(row.startDate());
        Date end = startOfTheDayAfter(row.endDate());
        List<CdmReportShare> shares = new ArrayList<>();
        for (String instruction : row.instructions()) {
            shares.add(share(instruction, answers, meets,
                    measurements.findObserved(start, end, row.type(), instruction)));
        }
        shares.add(share("", answers, meets, measurements.findObserved(start, end, row.type())));
        return shares;
    }

    /** @param readings patient and value, the reading that decides before the others of its patient */
    private static CdmReportShare share(String label, boolean answers, Predicate<String> meets, List<Object[]> readings) {
        Set<Object> patients = new HashSet<>();
        int met = 0;
        for (Object[] reading : readings) {
            if (patients.add(reading[0]) && meets.test((String) reading[1])) {
                met++;
            }
        }
        return new CdmReportShare(label, met, patients.size(), answers);
    }
}
