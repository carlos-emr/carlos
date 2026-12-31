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
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import java.io.Serializable;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.time.temporal.ChronoField;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.demographic.data.DemographicNameAgeString;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBeanHandler;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.MeasurementChart.Day;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.MeasurementChart.ReferenceRange;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.MeasurementChart.Series;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.MeasurementChart.SeriesCollection;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.A1cPercent;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabTestValues;
import io.github.carlos_emr.carlos.prescript.data.MedicationTimeline;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Reads the stored measurements, prescriptions and laboratory results of a patient into charts. A stored value that
 * cannot be drawn ends in a {@link GraphDataException}, which names the kind of value and never the value.
 */
@Service
public class MeasurementChartLoader {
    private static final Logger log = MiscUtils.getLogger();

    /** The readings of one type; those of {@code secondType}, when there is one, get an axis of their own. */
    public MeasurementChart measurements(LoggedInInfo user, int patient, String type, String secondType) {
        List<EctMeasurementsDataBean> readings = readings(patient, type);
        MeasurementChart chart = MeasurementChart.lines(title(user, patient), "Days", units(readings),
                series(readings, type));
        if (secondType != null) {
            List<EctMeasurementsDataBean> second = readings(patient, secondType);
            chart.withSecondAxis(units(second), numericSeries(second));
        }
        return chart;
    }

    /**
     * The prescriptions of the chosen drugs.
     *
     * @param timeline the version of the drug profile that the drugs were chosen in; without it they are DINs
     */
    public MeasurementChart medications(LoggedInInfo user, int patient, String[] drugs, String timeline) {
        return MeasurementChart.lines(title(user, patient), "Days", "MEDS", new SeriesCollection())
                .withMedications(timeline == null ? prescriptions(patient, drugs)
                        : courses(MedicationTimeline.load(user, patient, drugs), timeline));
    }

    public MeasurementChart labResults(LoggedInInfo user, int patient, String labType, String identifier,
                                       String testName) {
        return labChart(title(user, patient),
                CommonLabTestValues.findValuesForTest(labType, patient, testName, identifier), null, 10);
    }

    /** The results of a laboratory test above the prescriptions of the drugs with these DINs. */
    public MeasurementChart labResultsWithMedications(LoggedInInfo user, int patient, String labType,
                                                      String identifier, String testName, String[] drugs) {
        List<Map<String, Serializable>> values = null;
        if ("loinc".equals(labType)) {
            try {
                values = CommonLabTestValues.findValuesByLoinc2(String.valueOf(patient), identifier);
            } catch (RuntimeException lookup) {
                // The medications are still worth showing.
                log.warn("LOINC lab values unavailable for the medication chart: {}", LogSafe.exceptionTrace(lookup));
            }
        } else {
            values = CommonLabTestValues.findValuesForTest(labType, patient, testName, identifier);
        }
        return labChart(title(user, patient), Objects.requireNonNullElse(values, List.of()), testName, 6)
                .withMedications(prescriptions(patient, drugs));
    }

    private static String title(LoggedInInfo user, int patient) {
        return "Data Graph for " + DemographicNameAgeString.getInstance().getNameAgeString(user, patient);
    }

    private static List<EctMeasurementsDataBean> readings(int patient, String type) {
        return List.copyOf(new EctMeasurementsDataBeanHandler(patient, type).getMeasurementsDataVector());
    }

    private static String units(List<EctMeasurementsDataBean> measurements) {
        return measurements.isEmpty() ? "" : measurements.getFirst().getTypeDescription();
    }

    private static SeriesCollection series(List<EctMeasurementsDataBean> measurements, String type) {
        if (!"BP".equals(type)) {
            return numericSeries(measurements);
        }
        Series systolic = new Series("Systolic");
        Series diastolic = new Series("Diastolic");
        for (EctMeasurementsDataBean measurement : measurements) {
            if (StringUtils.isNotEmpty(measurement.getDataField())) {
                String[] values = measurement.getDataField().split("/");
                if (values.length != 2) {
                    throw new GraphDataException(GraphDataException.Problem.BLOOD_PRESSURE_FORMAT,
                            typeName(measurement), "Invalid blood pressure measurement");
                }
                Day day = observedDay(measurement);
                try {
                    systolic.addOrUpdate(day, Double.parseDouble(values[0]));
                    diastolic.addOrUpdate(day, Double.parseDouble(values[1]));
                } catch (NumberFormatException notANumber) {
                    throw new GraphDataException(GraphDataException.Problem.BLOOD_PRESSURE_FORMAT,
                            typeName(measurement), "Invalid blood pressure measurement", notANumber);
                }
            }
        }
        SeriesCollection dataset = new SeriesCollection();
        dataset.addSeries(diastolic);
        dataset.addSeries(systolic);
        return dataset;
    }

    /** The name the graph window shows for a measurement's type: its display name, else its code. */
    private static String typeName(EctMeasurementsDataBean measurement) {
        return StringUtils.defaultIfBlank(measurement.getTypeDisplayName(), measurement.getType());
    }

    /** The day a measurement was observed; a measurement without one cannot be placed on the graph. */
    private static Day observedDay(EctMeasurementsDataBean measurement) {
        Date observed = measurement.getDateObservedAsDate();
        if (observed == null) {
            throw new GraphDataException(GraphDataException.Problem.NO_DATE, typeName(measurement),
                    "Measurement has no observation date");
        }
        return new Day(observed.toInstant());
    }

    private static SeriesCollection numericSeries(List<EctMeasurementsDataBean> measurements) {
        SeriesCollection dataset = new SeriesCollection();
        if (measurements.isEmpty()) {
            return dataset;
        }
        Series series = new Series(measurements.getFirst().getTypeDisplayName());
        for (EctMeasurementsDataBean measurement : measurements) {
            String result = ResultNumber.of(measurement.getDataField());
            if (result != null) {
                series.addOrUpdate(observedDay(measurement), plottedValue(measurement.getType(), result));
            }
        }
        dataset.addSeries(series);
        return dataset;
    }

    /**
     * Parses a measurement result for plotting. An A1C reported as a fraction (0.095) is plotted
     * as percent (9.5) so labs that report either form share one axis (issue #4614).
     */
    private static double plottedValue(String measurementType, String result) {
        double value = Double.parseDouble(result);
        return A1cPercent.appliesTo(measurementType) ? A1cPercent.toPercent(value) : value;
    }

    /** @param labelBand see {@link MeasurementChart#labItemLabels(int, int)} */
    private static MeasurementChart labChart(String title, List<Map<String, Serializable>> values,
                                             String fallbackName, int labelBand) {
        String units = "type Y";
        String name = "Lab Value";
        if (!values.isEmpty()) {
            units = (String) values.getFirst().get("units");
            name = (String) values.getFirst().get("testName");
            if (name == null) {
                name = fallbackName;
            }
        }
        Series series = new Series(name);
        List<ReferenceRange> ranges = new ArrayList<>();
        for (Map<String, Serializable> value : values) {
            Instant collected = collectionTime(value, name);
            if (collected == null) {
                continue;
            }
            // The lookup has already resolved revisions. Separate observations stay separate, even when a source
            // supplies only the date or two accessions share a timestamp.
            String result = ResultNumber.of((String) value.get("result"));
            if (result != null) {
                series.add(collected.toEpochMilli(), Double.parseDouble(result));
            }
            addLabReferenceRange(ranges, (String) value.get("range"), collected, name);
        }
        ranges.sort(Comparator.comparing(ReferenceRange::date));
        SeriesCollection dataset = new SeriesCollection();
        dataset.addSeries(series);
        return MeasurementChart.lines(title, "Days", units, dataset)
                .withDomainMargins(0.9, 0.9).withRangeUpperMargin(0.34)
                .withPlotBackground("#ffffff").withGridlines("#c0c0c0")
                .withShapes().withItemLabels(MeasurementChart.labItemLabels(series.getItemCount(), labelBand))
                .withReferenceRanges("Normal Reference Range", ranges);
    }

    private static void addLabReferenceRange(List<ReferenceRange> ranges, String range, Instant collected,
                                             String testName) {
        if (range == null || !range.contains("-")) {
            return;
        }
        // A comparison operator marks a single threshold.
        if ("<>≤≥".indexOf(range.stripLeading().charAt(0)) >= 0) {
            return;
        }
        int separator = labReferenceSeparator(range);
        if (separator < 0) {
            throw new GraphDataException(GraphDataException.Problem.REFERENCE_RANGE, testName,
                    "Invalid laboratory reference range");
        }
        double low;
        double high;
        try {
            low = Double.parseDouble(range.substring(0, separator).replace("%", "").trim());
            high = Double.parseDouble(range.substring(separator + 1).replace("%", "").trim());
        } catch (NumberFormatException notANumber) {
            throw new GraphDataException(GraphDataException.Problem.REFERENCE_RANGE, testName,
                    "Invalid laboratory reference range", notANumber);
        }
        ranges.add(new ReferenceRange(collected, low, high));
    }

    /** Finds the sole separator in one pass, keeping a bound's leading sign and exponent sign. */
    private static int labReferenceSeparator(String range) {
        int separator = -1;
        char previous = '-';
        for (int i = 0; i < range.length(); i++) {
            char current = range.charAt(i);
            if (current == '-' && "+-eEpP".indexOf(previous) < 0) {
                if (separator >= 0) {
                    return -1;
                }
                separator = i;
            }
            if (" \t\n\r\f\u000B".indexOf(current) < 0) {
                previous = current;
            }
        }
        return separator;
    }

    /** When a result was collected; null if the laboratory gave no date. */
    static Instant collectionTime(Map<String, Serializable> value, String testName) {
        // CML and HL7 already supply a normalized Date; LOINC supplies its timestamp as text.
        // Prefer the typed date because the provider's display date may use a different format.
        Serializable normalized = value.get("collDateDate");
        if (normalized instanceof Date observed) {
            return observed.toInstant();
        }
        String collectionDate = (String) value.get("collDate");
        if (collectionDate == null && normalized instanceof String observed) {
            // LOINC values carry the observed timestamp as text, "null" when the column was empty.
            if ("null".equals(observed)) return null;
            collectionDate = observed;
        }
        if (collectionDate == null) return null;
        try {
            // CDS timestamps can carry explicit offsets and nanosecond fractions.
            // Use their instant, just as for a normalized Date supplied by a handler.
            return OffsetDateTime.parse(collectionDate.replace(' ', 'T'),
                    DateTimeFormatter.ISO_OFFSET_DATE_TIME).toInstant();
        } catch (DateTimeParseException ignored) {
            // Offset-free producer formats below still require a strict, full-input match.
        }
        try {
            var format = new DateTimeFormatterBuilder()
                    .appendPattern("uuuu-MM-dd")
                    .optionalStart().appendLiteral('T').appendPattern("HH")
                    .optionalStart().appendPattern(":mm")
                    .optionalStart().appendPattern(":ss")
                    .optionalStart().appendFraction(ChronoField.NANO_OF_SECOND, 1, 9, true)
                    .optionalEnd().optionalEnd().optionalEnd().optionalEnd()
                    .parseDefaulting(ChronoField.HOUR_OF_DAY, 0)
                    .parseDefaulting(ChronoField.MINUTE_OF_HOUR, 0)
                    .parseDefaulting(ChronoField.SECOND_OF_MINUTE, 0)
                    .toFormatter(Locale.ROOT).withResolverStyle(ResolverStyle.STRICT);
            // Resolve offset-free wall times with the server zone, including DST gaps as before.
            return LocalDateTime.parse(collectionDate.replace(' ', 'T'), format)
                    .atZone(ZoneId.systemDefault()).toInstant();
        } catch (DateTimeParseException invalid) {
            throw new GraphDataException(GraphDataException.Problem.UNREADABLE_DATE, testName,
                    "Unsupported observation date", invalid);
        }
    }

    private static List<Map<String, Object>> prescriptions(int patient, String[] drugs) {
        List<Map<String, Object>> values = new ArrayList<>();
        RxPrescriptionData prescriptions = new RxPrescriptionData();
        for (int row = 0; row < drugs.length; row++) {
            addPrescriptionIntervals(values, String.valueOf(row),
                    prescriptions.getPrescriptionScriptsByPatientRegionalIdentifier(patient, drugs[row]));
        }
        return values;
    }

    /**
     * One medication row per requested DIN. It has the name of the DIN's first prescription, so a DIN whose
     * brand text changed stays on one row and two DINs sharing a brand name keep two rows.
     */
    private static void addPrescriptionIntervals(List<Map<String, Object>> values, String row,
                                                 RxPrescriptionData.Prescription[] prescriptions) {
        if (prescriptions == null || prescriptions.length == 0) {
            return;
        }
        String name = Objects.toString(prescriptions[0].getBrandName(), "Medication");
        for (RxPrescriptionData.Prescription prescription : prescriptions) {
            Date start = prescription.getRxDate() != null ? prescription.getRxDate() : prescription.getWrittenDate();
            if (start == null) {
                throw new GraphDataException(GraphDataException.Problem.PRESCRIPTION_START, null,
                        "Prescription has no interval start date");
            }
            Date end = prescription.getEndDate() != null ? prescription.getEndDate() : new Date();
            values.add(Map.of("row", row, "name", name, "start", start.getTime(), "end", end.getTime()));
        }
    }

    private static List<Map<String, Object>> courses(MedicationTimeline timeline, String version) {
        if (!timeline.version().equals(version)) {
            throw new IllegalArgumentException("The medication timeline changed. Reload the profile.");
        }
        var zone = ZoneId.systemDefault();
        var values = new ArrayList<Map<String, Object>>();
        int row = 0;
        for (String key : timeline.selected()) {
            var courses = timeline.products().get(key);
            for (var course : courses) {
                values.add(Map.of("row", Integer.toString(row), "name", courses.getFirst().name(),
                        "start", course.first().atStartOfDay(zone).toInstant().toEpochMilli(),
                        "end", course.last().atStartOfDay(zone).toInstant().toEpochMilli(),
                        "point", course.kind() != MedicationTimeline.Kind.INTERVAL));
            }
            row++;
        }
        return values;
    }
}
