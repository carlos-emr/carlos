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


package io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collection;
import java.util.Comparator;
import java.util.Hashtable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Vector;

import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao;
import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementsExt;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.lab.service.LabPatientAccess;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.data.MeasurementTypes;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class EctMeasurementsDataBeanHandler {

    Vector<EctMeasurementsDataBean> measurementsDataVector = new Vector<EctMeasurementsDataBean>();

    public static final int HISTORY_PAGE_SIZE = 50;
    private boolean moreReadings;

    /** The chart box displays one reading. History pages include provenance and a next-page indicator. */
    public EctMeasurementsDataBeanHandler(Integer demo, String type, int offset, boolean preview) {
        init(demo, type, !preview, offset, preview ? 1 : HISTORY_PAGE_SIZE);
    }

    public boolean isMoreReadings() {
        return moreReadings;
    }

    public EctMeasurementsDataBeanHandler(Integer demo) {
        init(demo);
    }

    public EctMeasurementsDataBeanHandler(Integer demo, String type) {
        init(demo, type);
    }

    /** A flowsheet defers provenance loading until it has collected readings from all its types. */
    public EctMeasurementsDataBeanHandler(Integer demo, String type, boolean loadSourceLabs) {
        init(demo, type, loadSourceLabs, 0, 0);
    }

    public boolean init(Integer demo) {
        MeasurementDao dao = SpringUtils.getBean(MeasurementDao.class);
        for (MeasurementType mt : dao.findMeasurementsTypes(demo)) {
            EctMeasurementsDataBean data = new EctMeasurementsDataBean();
            data.setType(mt.getType());
            data.setTypeDisplayName(mt.getTypeDisplayName());
            data.setTypeDescription(mt.getTypeDescription());
            data.setMeasuringInstrc(mt.getMeasuringInstruction());

            measurementsDataVector.add(data);

        }
        return true;
    }

    public boolean init(Integer demo, String type) {
        return init(demo, type, true, 0, 0);
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private boolean init(Integer demo, String type, boolean loadSourceLabs, int offset, int pageSize) {
        boolean readOnlyHistory = pageSize == 0 && !loadSourceLabs;
        TypeLabels labels = typeLabels(type, readOnlyHistory);
        if (labels != null) {
            int validationId = ConversionUtils.fromIntString(labels.validation());
            Validations rule = null;
            List<Measurement> readings = new ArrayList<>();
            if (pageSize > 0) {
                // A preview needs no lookahead. A history page requests one extra row to avoid a count query.
                int limit = loadSourceLabs ? pageSize + 1 : pageSize;
                var page = SpringUtils.getBean(MeasurementDao.class).findHistoryPage(demo, type, offset, limit);
                moreReadings = page.size() > pageSize;
                readings.addAll(page.subList(0, Math.min(pageSize, page.size())));
                if (loadSourceLabs && validationId > 0) {
                    rule = SpringUtils.getBean(ValidationsDao.class).find(validationId);
                }
            } else {
                // Reports and flowsheets require the complete series, including types without a rule.
                if (validationId > 0) {
                    for (Object[] row : validatedReadings(demo, type, validationId, readOnlyHistory)) {
                        rule = (Validations) row[0];
                        readings.add((Measurement) row[1]);
                    }
                }
                if (readings.isEmpty()) {
                    readings.addAll(SpringUtils.getBean(MeasurementDao.class).findByType(demo, type));
                    readings.sort(NEWEST_FIRST);
                }
            }

            String canPlot = null;
            if (rule != null && ((rule.isNumeric() != null && rule.isNumeric())
                    || "Blood Pressure".equalsIgnoreCase(rule.getName()))) {
                canPlot = "true";
            }

            Map<String, Provider> providers = pageSize == 1 && !loadSourceLabs
                    ? java.util.Collections.emptyMap() : providersFor(readings);
            for (Measurement m : readings) {
                Provider provider = providers.get(m.getProviderNo());

                String firstName = null;
                String lastName = null;

                if (provider != null) {
                    firstName = provider.getFirstName();
                    lastName = provider.getLastName();
                }

                if (firstName == null && lastName == null) {
                    firstName = "Automatic";
                    lastName = "";
                }
                //log.debug("canPlot value: " + canPlot);
                EctMeasurementsDataBean data = new EctMeasurementsDataBean(
                        m.getId().intValue(),
                        m.getType(),
                        labels.displayName(),
                        labels.description(),
                        "" + m.getDemographicId(),
                        firstName, lastName,
                        m.getDataField(),
                        m.getMeasuringInstruction(),
                        m.getComments(),
                        ConversionUtils.toDateString(m.getDateObserved()),
                        ConversionUtils.toDateString(m.getCreateDate()),
                        canPlot,
                        m.getDateObserved(),
                        m.getCreateDate());

                measurementsDataVector.add(data);

            }
            if (loadSourceLabs) {
                populateSourceLabs(measurementsDataVector);
            }
        }
        return true;
    }

    /** A timed-out validation join can use the same history query as a type without a rule. */
    private static List<Object[]> validatedReadings(Integer demo, String type, int validationId, boolean readOnlyHistory) {
        try {
            return SpringUtils.getBean(ValidationsDao.class).findValidationsBy(demo, type, validationId);
        } catch (org.springframework.dao.QueryTimeoutException | jakarta.persistence.QueryTimeoutException timeout) {
            if (!readOnlyHistory) {
                throw timeout;
            }
            MiscUtils.getLogger().warn("Measurement validation lookup timed out, loading readings without a rule");
            return List.of();
        }
    }

    private static Map<String, Provider> providersFor(List<Measurement> readings) {
        var ids = readings.stream().map(Measurement::getProviderNo).filter(id -> id != null && !id.isBlank())
                .distinct().toList();
        Map<String, Provider> providers = new HashMap<>();
        for (int i = 0; i < ids.size(); i += HISTORY_PAGE_SIZE) {
            List<String> batch = ids.subList(i, Math.min(i + HISTORY_PAGE_SIZE, ids.size()));
            for (Provider provider : SpringUtils.getBean(ProviderDao.class).getProvidersByIds(batch)) {
                providers.put(provider.getProviderNo(), provider);
            }
        }
        return providers;
    }

    /** Newest first, as the validations query orders them: observed date, then entered date; nulls last. */
    private static final Comparator<Measurement> NEWEST_FIRST = Comparator
            .comparing(Measurement::getDateObserved, Comparator.nullsFirst(Comparator.<java.util.Date>naturalOrder()))
            .thenComparing(Measurement::getCreateDate, Comparator.nullsFirst(Comparator.<java.util.Date>naturalOrder()))
            // Both timestamps have second precision. Show the last inserted reading on ties.
            .thenComparing(Measurement::getId, Comparator.nullsFirst(Comparator.naturalOrder()))
            .reversed();

    /** The names and rule id a history shows for a measurement type. */
    private record TypeLabels(String displayName, String description, String validation) {
    }

    /**
     * Read a type directly if the catalog is unavailable or predates its insertion.
     * A chart preview can still show the reading without loading validation rules.
     */
    private static TypeLabels typeLabels(String type, boolean readOnlyHistory) {
        EctMeasurementTypesBean cached = null;
        try {
            MeasurementTypes types = MeasurementTypes.getInstance();
            if (!types.shouldUseDirectLookup()) {
                cached = types.getByType(type);
            }
        } catch (RuntimeException unavailable) {
            if (readOnlyHistory && (unavailable instanceof org.springframework.transaction.UnexpectedRollbackException
                    || unavailable instanceof jakarta.persistence.RollbackException)) {
                throw unavailable;
            }
            MiscUtils.getLogger().warn("Measurement catalog unavailable, reading stored type ({})",
                    unavailable.getClass().getSimpleName());
        }
        if (cached != null) {
            return new TypeLabels(cached.getTypeDisplayName(), cached.getTypeDesc(), cached.getValidation());
        }
        if (type == null || type.isBlank()) {
            return null;
        }
        List<MeasurementType> definitions;
        try {
            definitions = SpringUtils.getBean(MeasurementTypeDao.class).findByType(type);
        } catch (org.springframework.dao.QueryTimeoutException | jakarta.persistence.QueryTimeoutException timeout) {
            if (!readOnlyHistory) {
                throw timeout;
            }
            MiscUtils.getLogger().warn("Measurement type lookup timed out, showing readings under the code");
            return new TypeLabels(type, type, null);
        }
        // The newest definition, as the patient's type list (findMeasurementsTypes) picks it.
        MeasurementType stored = null;
        for (MeasurementType candidate : definitions) {
            if (stored == null || (candidate.getId() != null && stored.getId() != null
                    && candidate.getId() > stored.getId())) {
                stored = candidate;
            }
        }
        return stored == null ? null
                : new TypeLabels(stored.getTypeDisplayName(), stored.getTypeDescription(), stored.getValidation());
    }

    public Collection<EctMeasurementsDataBean> getMeasurementsDataVector() {
        return measurementsDataVector;
    }

    public Collection<EctMeasurementsDataBean> getMeasurementsDataCollection() {
        return measurementsDataVector;
    }

    /** The form numbers only usable entries. The source index locates any submitted values. */
    public record EntryRow(int sourceIndex, EctMeasurementTypesBean type, Validations validations) { }

    public record EntryForm(List<EntryRow> rows, List<String> unavailable) { }

    /** Resolve each row independently so one failed lookup cannot disable Add All. */
    public static EntryForm getEntryForm(String[] codes) {
        if (codes == null || codes.length == 0) {
            return new EntryForm(List.of(), List.of());
        }
        List<EntryRow> rows = new ArrayList<>();
        List<String> unavailable = new ArrayList<>();
        EctMeasurementTypeBeanHandler types = new EctMeasurementTypeBeanHandler();
        ValidationsDao validations = SpringUtils.getBean(ValidationsDao.class);
        for (int i = 0; i < codes.length; i++) {
            var entry = types.getEntryType(codes[i]);
            if (entry.unavailable()) {
                unavailable.add(codes[i]);
            } else if (entry.type() != null) {
                // Dropdowns also need the full rule. A type with no validation uses a text field.
                String rule = entry.type().getValidation();
                try {
                    Validations validation = rule == null || rule.isEmpty() ? null : validations.find(Integer.parseInt(rule));
                    rows.add(new EntryRow(i, entry.type(), validation));
                } catch (org.springframework.dao.DataAccessException | org.springframework.transaction.TransactionException
                        | jakarta.persistence.PersistenceException failure) {
                    MiscUtils.getLogger().warn("Unable to load measurement validation ({})", failure.getClass().getSimpleName());
                    unavailable.add(codes[i]);
                }
            }
        }
        return new EntryForm(List.copyOf(rows), List.copyOf(unavailable));
    }

    /**
     * Load the reading even when the provider or type definition is unavailable.
     * Automatic lab readings use provider number 0, which need not have a provider row.
     */
    public static Measurement getSavedReading(String id, int demographicNo, String typeCode) {
        MeasurementDao dao = SpringUtils.getBean(MeasurementDao.class);
        Measurement reading = dao.find(ConversionUtils.fromIntString(id));
        if (reading == null || !Integer.valueOf(demographicNo).equals(reading.getDemographicId())
                || typeCode == null || !typeCode.equals(reading.getType())) {
            return null;
        }
        return reading;
    }

    public static Hashtable<String, Object> getMeasurementDataById(String id) {
        MeasurementDao dao = SpringUtils.getBean(MeasurementDao.class);
        for (Object[] i : dao.findMeasurementsAndProviders(ConversionUtils.fromIntString(id))) {
            Measurement m = (Measurement) i[0];
            MeasurementType mt = (MeasurementType) i[1];
            Provider p = (Provider) i[2];
            return toHashTable(m, mt, p);
        }
        return new Hashtable<String, Object>();
    }

    public static List<EctMeasurementsDataBean> getMeasurementObjectByType(String type, Integer demographicNo) {
        List<EctMeasurementsDataBean> measurements = new ArrayList<EctMeasurementsDataBean>();

        MeasurementDao dao = SpringUtils.getBean(MeasurementDao.class);
        for (Object[] i : dao.findMeasurementsAndProvidersByType(type, demographicNo)) {
            Measurement m = (Measurement) i[0];
            Provider p = (Provider) i[2];

            EctMeasurementsDataBean measurement = new EctMeasurementsDataBean();
            measurement.setId(m.getId());
            measurement.setMeasuringInstrc(m.getMeasuringInstruction());
            measurement.setType(m.getType());
            measurement.setProviderFirstName(p.getFirstName());
            measurement.setProviderLastName(p.getLastName());
            measurement.setDataField(m.getDataField());
            measurement.setComments(m.getComments());
            measurement.setDateObservedAsDate(m.getDateObserved());
            measurement.setDateEnteredAsDate(m.getCreateDate());
            measurements.add(measurement);
        }

        populateSourceLabs(measurements);
        return measurements;
    }

    /** Load provenance once per history, rather than querying extensions for each rendered reading. */
    public static void populateSourceLabs(Collection<EctMeasurementsDataBean> measurements) {
        if (measurements.isEmpty()) {
            return;
        }
        Map<Integer, Integer> sourceLabs = new HashMap<>();
        for (EctMeasurementsDataBean measurement : measurements) {
            sourceLabs.put(measurement.getId(), null);
        }
        MeasurementsExtDao extensions = SpringUtils.getBean(MeasurementsExtDao.class);
        for (MeasurementsExt extension : extensions.findByMeasurementIdsAndKey(new ArrayList<>(sourceLabs.keySet()), "lab_no")) {
            if (sourceLabs.containsKey(extension.getMeasurementId()) && "lab_no".equals(extension.getKeyVal())) {
                // Never put an unchecked extension string into a URL or JavaScript context.
                sourceLabs.put(extension.getMeasurementId(), LabPatientAccess.positiveIdentity(extension.getVal()));
            }
        }
        for (EctMeasurementsDataBean measurement : measurements) {
            measurement.setSourceLabNo(sourceLabs.get(measurement.getId()));
        }
    }

    public static Hashtable<String, Object> getLast(String demo, String type) {
        MeasurementDao dao = SpringUtils.getBean(MeasurementDao.class);
        Object[] i = dao.findMeasurementsAndProvidersByDemoAndType(ConversionUtils.fromIntString(demo), type);
        if (i == null) {
            return new Hashtable<String, Object>();
        }

        Measurement m = (Measurement) i[0];
        Provider p = (Provider) i[1];
        MeasurementType mt = (MeasurementType) i[2];
        return toHashTable(m, mt, p);
    }

    /**
     * Flattens one reading for the legacy Hashtable callers (the add/edit measurement page, eForm
     * measurement prefill, renal dosing, the Rh immune globulin form).
     *
     * <p>{@code measurements.comments} and {@code dateObserved} are nullable columns, and
     * {@code Hashtable} rejects null values, so a reading with no comment used to make these
     * callers fail with a 500. A null value is now left out, which is what every caller already
     * reads back through {@code get(...)}: {@code null}.
     */
    private static Hashtable<String, Object> toHashTable(Measurement m, MeasurementType mt, Provider p) {
        Hashtable<String, Object> data = new Hashtable<String, Object>();
        putIfPresent(data, "type", mt.getTypeDisplayName());
        putIfPresent(data, "typeDisplayName", mt.getTypeDisplayName());
        putIfPresent(data, "typeDescription", mt.getTypeDescription());
        putIfPresent(data, "value", m.getDataField());
        putIfPresent(data, "measuringInstruction", m.getMeasuringInstruction());
        putIfPresent(data, "comments", m.getComments());
        putIfPresent(data, "dateObserved", ConversionUtils.toTimestampString(m.getDateObserved()));
        putIfPresent(data, "dateObserved_date", m.getDateObserved());
        putIfPresent(data, "dateEntered", ConversionUtils.toTimestampString(m.getCreateDate()));
        putIfPresent(data, "dateEntered_date", m.getCreateDate());
        putIfPresent(data, "provider_first", p.getFirstName());
        putIfPresent(data, "provider_last", p.getLastName());
        return data;
    }

    private static void putIfPresent(Hashtable<String, Object> data, String key, Object value) {
        if (value != null) {
            data.put(key, value);
        }
    }

    public static class EctMeasurementsDataBeanComparator implements Comparator<EctMeasurementsDataBean> {
        public int compare(EctMeasurementsDataBean o1, EctMeasurementsDataBean o2) {
            Comparable date1 = o1.getDateObservedAsDate();
            Comparable date2 = o2.getDateObservedAsDate();

            if (date1 != null && date2 != null) {
                if (date1 instanceof Calendar) {
                    date1 = ((Calendar) date1).getTime();
                }

                if (date2 instanceof Calendar) {
                    date2 = ((Calendar) date2).getTime();
                }

                return (date2.compareTo(date1));
            } else {
                return (0);
            }
        }
    }


}
