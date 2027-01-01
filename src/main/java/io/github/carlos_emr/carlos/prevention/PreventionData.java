/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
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

package io.github.carlos_emr.carlos.prevention;

import java.util.*;
import java.util.function.Function;

import jakarta.annotation.Nonnull;

import io.github.carlos_emr.carlos.commn.model.*;
import io.github.carlos_emr.carlos.commn.model.Prevention;
import org.apache.commons.lang3.StringUtils;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionExtDao;
import io.github.carlos_emr.carlos.prevention.dto.PreventionDateDTO;
import io.github.carlos_emr.carlos.prevention.dto.PreventionDatePrecisionException;
import io.github.carlos_emr.carlos.prevention.dto.PreventionSourceUnavailableException;
import io.github.carlos_emr.carlos.managers.DHIRSubmissionManager;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.providers.data.ProviderData;

import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class PreventionData {

    private static Logger log = MiscUtils.getLogger();
    private static PreventionDao preventionDao = (PreventionDao) SpringUtils.getBean(PreventionDao.class);
    private static PreventionExtDao preventionExtDao = (PreventionExtDao) SpringUtils.getBean(PreventionExtDao.class);
    private static PartialDateDao partialDateDao = SpringUtils.getBean(PartialDateDao.class);

    private PreventionData() {
        // prevent instantiation
    }

    static PreventionSourceUnavailableException sourceUnavailable(Exception failure) {
        if (failure instanceof PreventionSourceUnavailableException alreadyReported) {
            // One reader calling another (the extension lookup reads each record by id): the
            // failure was wrapped and logged where it happened, so it is passed on as it is.
            return alreadyReported;
        }
        log.error("{} {}", PreventionSourceUnavailableException.MESSAGE,
                io.github.carlos_emr.carlos.utility.LogSafe.exceptionTrace(failure));
        return new PreventionSourceUnavailableException(failure);
    }

    /**
     * Records which caller answered a failed prevention read with its "could not be read" result,
     * and for which chart. The failure and its stack trace are logged once where the read failed
     * (see {@link PreventionSourceUnavailableException}), so this line carries identifiers only.
     *
     * @param caller        a fixed name for the page, report or service that shows the result
     * @param demographicNo the chart the read was for, or {@code null} when the caller has none
     */
    public static void logUnreadable(String caller, Object demographicNo) {
        log.warn("{} shown as unreadable by {} for demographicNo={}", PreventionSourceUnavailableException.MESSAGE,
                io.github.carlos_emr.carlos.utility.LogSafe.sanitize(caller),
                io.github.carlos_emr.carlos.utility.LogSafe.sanitizeObject(demographicNo));
    }

    private static PreventionDateDTO dateOf(Prevention prevention) {
        return PreventionDateDTO.from(prevention.getPreventionDate(), prevention.getId() == null ? null
                : partialDateDao.getFormat(PartialDate.PREVENTION, prevention.getId(), PartialDate.PREVENTION_PREVENTIONDATE));
    }

    static Map<Integer, String> formatsOf(List<Prevention> preventions) {
        if (preventions == null || preventions.isEmpty()) {
            return Map.of();
        }
        List<Integer> ids = new ArrayList<>(preventions.size());
        for (Prevention prevention : preventions) {
            if (prevention != null && prevention.getId() != null) {
                ids.add(prevention.getId());
            }
        }
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<Integer, String> found = partialDateDao.findFormatsByTableFieldAndIds(
                PartialDate.PREVENTION, PartialDate.PREVENTION_PREVENTIONDATE, ids);
        // An unavailable lookup must not turn a partial date into an exact date.
        return Objects.requireNonNull(found, "Partial-date lookup returned no result map");
    }

    private static PreventionDateDTO dateOf(Prevention prevention, Map<Integer, String> formats) {
        return PreventionDateDTO.from(prevention.getPreventionDate(),
                prevention.getId() == null ? null : formats.get(prevention.getId()));
    }

    /** Legacy authorized patient boundary; population SQL does not gate unrelated charts. */
    public static void requireExactDates(Integer demographicNo) {
        if (demographicNo != null && preventionDao.hasUncertainPreventionDates(demographicNo)) throw new PreventionDatePrecisionException();
    }

    /** Date-only callers must opt into refusal before parsing the list's display text. */
    public static void requireExactDateMaps(List<Map<String, Object>> rows) {
        for (Map<String, Object> row : rows) {
            if (Boolean.TRUE.equals(row.get("cds_imported"))
                    && row.get("prevention_date_info") instanceof PreventionDateDTO date) date.requireExact();
        }
    }

    private static Date stringToDate(String date) {
        if (date == null || date.isBlank()) return null;
        try {
            java.time.LocalDateTime value = date.length() == 10
                    ? java.time.LocalDate.parse(date).atStartOfDay()
                    : java.time.LocalDateTime.parse(date, java.time.format.DateTimeFormatter
                        .ofPattern("uuuu-MM-dd HH:mm").withResolverStyle(java.time.format.ResolverStyle.STRICT));
            return Date.from(value.atZone(java.time.ZoneId.systemDefault()).toInstant());
        } catch (java.time.format.DateTimeParseException invalidDate) {
            throw new IllegalArgumentException("Invalid prevention date", invalidDate);
        }
    }

    private static PartialDate setPreventionDate(Prevention prevention, String date) {
        // CDS imports may explicitly omit an unknown clinical date. The interactive action
        // separately requires a date; preserve undated imports without inventing one.
        if (date == null || date.isBlank()) {
            prevention.setPreventionDate(null);
            return null;
        }
        PartialDate pd = null;
        if (date.length() == 4) {
            pd = new PartialDate();
            pd.setTableName(PartialDate.PREVENTION);
            pd.setTableId(prevention.getId());
            pd.setFieldName(PartialDate.PREVENTION_PREVENTIONDATE);
            pd.setFormat("YYYY");
            //partialDateDao.persist(pd);
            date = date + "-01-01 00:00";
        } else if (date.length() == 7) {
            pd = new PartialDate();
            pd.setTableName(PartialDate.PREVENTION);
            pd.setTableId(prevention.getId());
            pd.setFieldName(PartialDate.PREVENTION_PREVENTIONDATE);
            pd.setFormat("YYYY-MM");
            //partialDateDao.persist(pd);
            date = date + "-01 00:00";
        }
        prevention.setPreventionDate(stringToDate(date));
        return pd;
    }

    public static Integer insertPreventionData(String creator, String demoNo, String date, String providerNo, String providerName, String preventionType, String refused, String nextDate, String neverWarn, ArrayList<Map<String, String>> list, String snomedId, String din) {
        return preventionTransaction().execute(status -> {
            Prevention prevention = new Prevention();
            prevention.setCreatorProviderNo(creator);
            prevention.setDemographicId(Integer.valueOf(demoNo));
            PartialDate pd = setPreventionDate(prevention, date);
            prevention.setProviderNo(providerNo);
            prevention.setPreventionType(preventionType);
            prevention.setNextDate(stringToDate(nextDate));
            prevention.setNever(neverWarn.trim().equals("1"));
            if (refused.trim().equals("1")) prevention.setRefused(true);
            else if (refused.trim().equals("2")) prevention.setIneligible(true);
            else if (refused.trim().equals("3")) prevention.setCompletedExternally(true);
            prevention.setSnomedId(snomedId);
            preventionDao.persist(prevention);
            if (pd != null) {
                pd.setTableId(prevention.getId());
                partialDateDao.persist(pd);
            }
            if (prevention.getId() == null) throw new IllegalStateException("Prevention was not persisted");

            Integer insertId = prevention.getId();
            for (int i = 0; i < list.size(); i++) {
                Map<String, String> h = list.get(i);
                for (Map.Entry<String, String> entry : h.entrySet()) {
                    if (entry.getKey() != null && entry.getValue() != null) {
                        addPreventionKeyValue("" + insertId, entry.getKey(), entry.getValue());
                    }
                }
            }
            return insertId;
        });
    }

    private static org.springframework.transaction.support.TransactionTemplate preventionTransaction() {
        return new org.springframework.transaction.support.TransactionTemplate(
                SpringUtils.getBean(org.springframework.transaction.PlatformTransactionManager.class));
    }

    public static void addPreventionKeyValue(String preventionId, String keyval, String val) {
        PreventionExt preventionExt = new PreventionExt();
        preventionExt.setPreventionId(Integer.valueOf(preventionId));
        preventionExt.setKeyval(keyval);
        preventionExt.setVal(val);
        preventionExtDao.persist(preventionExt);
    }

    /**
     * The stored extension values of a prevention, by key. A vaccine without a {@code name} of its
     * own answers the name a CDS import stored under {@code cdsName}. The import keeps the two keys
     * apart because the CDS export refuses a row that stores both, so the name is filled in here,
     * for the screens and the printout, and is not written back.
     */
    public static Map<String, String> getPreventionKeyValues(String preventionId) {
        if (preventionId == null || preventionId.isEmpty()) {
            return new HashMap<>();
        }
        return extensionValues(preventionExtDao.findByPreventionId(Integer.valueOf(preventionId)));
    }

    static Map<String, String> extensionValues(List<PreventionExt> preventionExts) {
        Map<String, String> h = new HashMap<>();
        if (preventionExts != null) {
            for (PreventionExt preventionExt : preventionExts) {
                h.put(preventionExt.getkeyval(), preventionExt.getVal());
            }
        }
        if (StringUtils.isBlank(h.get("name")) && StringUtils.isNotBlank(h.get("cdsName"))) {
            h.put("name", h.get("cdsName"));
        }
        return h;
    }

    public static void deletePreventionData(String id) {
        preventionTransaction().executeWithoutResult(status -> {
            Prevention prevention = preventionDao.find(Integer.valueOf(id));
            if (prevention == null || prevention.isDeleted()) {
                throw new IllegalArgumentException("Prevention record not found");
            }
            prevention.setDeleted(true);
            preventionDao.merge(prevention);
        });
    }

    public static void deletePreventionData(String id, String demographicNo) {
        preventionTransaction().executeWithoutResult(status -> {
            requirePreventionInChart(Integer.parseInt(id), Integer.parseInt(demographicNo));
            deletePreventionData(id);
        });
    }

    public static void setNextPreventionDate(String date, String id) {
        try {
            Prevention prevention = preventionDao.find(Integer.valueOf(id));
            prevention.setNextDate(UtilDateUtilities.StringToDate(date, "yyyy-MM-dd"));

            preventionDao.merge(prevention);
        } catch (Exception e) {
            log.error(e.getMessage(), e);
        }
    }

    public static String getProviderName(Map<String, Object> hash) {
        String name = "";
        if (hash != null) {
            String proNum = (String) hash.get("provider_no");
            if (proNum == null || proNum.equals("-1")) {
                name = (String) hash.get("provider_name");
            } else {
                name = ProviderData.getProviderName(proNum);
            }
        }
        return name;
    }

    public static Integer updatetPreventionData(String id, String creator, String demoNo, String date, String providerNo, String providerName, String preventionType, String refused, String nextDate, String neverWarn, ArrayList<Map<String, String>> list, String snomedId) {
        return preventionTransaction().execute(status -> {
            requirePreventionInChart(Integer.parseInt(id), Integer.parseInt(demoNo));
            deletePreventionData(id);
            return insertPreventionData(creator, demoNo, date, providerNo, providerName,
                    preventionType, refused, nextDate, neverWarn, list, snomedId, null);
        });
    }

    /** Reject unrelated or deleted records while preserving access from a merged parent chart. */
    public static void requirePreventionInChart(int id, int demographicNo) {
        Prevention prevention = preventionDao.find(id);
        if (prevention == null || prevention.isDeleted()
                || (!Objects.equals(prevention.getDemographicId(), demographicNo)
                    && !SpringUtils.getBean(io.github.carlos_emr.carlos.commn.dao.DemographicDao.class)
                        .getMergedDemographics(demographicNo).contains(prevention.getDemographicId()))) {
            throw new IllegalArgumentException("Prevention record not found in this patient chart");
        }
    }

    /** The type that active prevention {@code id} is recorded as, or null when missing or deleted. */
    public static String storedPreventionType(int id) {
        Prevention prevention = preventionDao.find(id);
        return prevention == null || prevention.isDeleted() ? null : prevention.getPreventionType();
    }

    /** An edit with no selected status must not silently turn an imported unknown into a dose. */
    public static boolean hasUnknownStatus(int id) {
        Prevention prevention = preventionDao.find(id);
        return prevention != null && prevention.getRefusedRawValue() < 0;
    }

    /** Whether an authorized edit retains the recorded vaccine, lot and date at its original precision. */
    public static boolean matchesRecordedLot(String id, String generic, String brand, String lot, String day) {
        Prevention prevention = preventionDao.find(Integer.parseInt(id));
        if (prevention == null || prevention.isDeleted() || !Objects.equals(generic, prevention.getSnomedId())
                || !day.equals(dateOf(prevention).getOriginalValue())) return false;
        Map<String, String> stored = getPreventionKeyValues(id);
        return Objects.equals(brand, stored.get("brandSnomedId")) && lot.equals(stored.get("lot"));
    }

    /** The owning patient demographic id of active prevention {@code id}, or null when missing or deleted. */
    public static Integer storedPreventionDemographicId(int id) {
        Prevention prevention = preventionDao.find(id);
        return prevention == null || prevention.isDeleted() ? null : prevention.getDemographicId();
    }

    /**
     * Throws unless prevention {@code id} is active and recorded as {@code preventionType}. prevention/AddPrevention
     * accepts the RH form's type though no Preventions-page item lists it (issue #4992); an RH edit or
     * delete must reach only an RH record, never another type's record in the same chart.
     *
     * @param id             int: the prevention record id
     * @param preventionType String: the type the request was posted as
     * @throws IllegalArgumentException when the record is missing, deleted, or of another type
     */
    public static void requirePreventionType(int id, String preventionType) {
        Prevention prevention = preventionDao.find(id);
        if (prevention == null || prevention.isDeleted() || !Objects.equals(prevention.getPreventionType(), preventionType)) {
            throw new IllegalArgumentException("Prevention record is not of the posted type");
        }
    }

    public static ArrayList<Map<String, Object>> getPreventionDataFromExt(String extKey, String extVal) {
        ArrayList<Map<String, Object>> list = new ArrayList<Map<String, Object>>();

        try {
            List<PreventionExt> preventionExts = preventionExtDao.findByKeyAndValue(extKey, extVal);
            for (PreventionExt preventionExt : preventionExts) {
                // Pass the identifier, never the entity's reflection-based toString(): parsing that
                // clinical content as an id both hid the RH injections and wrote it into an error log
                // (issue #4992).
                Integer preventionId = preventionExt.getPreventionId();
                if (preventionId == null) continue;
                Map<String, Object> hash = getPreventionById(preventionId.toString());
                // An old extension can outlive its prevention. It must not hide later live records.
                if (hash != null && "0".equals(hash.get("deleted"))) {
                    list.add(hash);
                }
            }
        } catch (PreventionDatePrecisionException unsafeDate) {
            // A date that needs review is a refusal of its own, as in getPreventionById: it must
            // reach callers that handle it, not be reported as an unavailable source.
            throw unsafeDate;
        } catch (Exception e) {
            throw sourceUnavailable(e);
        }
        return list;
    }

    /*
     * Fetch one extended prevention key
     * Requires prevention id and keyval to return
     */
    public static String getExtValue(String id, String keyval) {
        try {
            List<PreventionExt> preventionExts = preventionExtDao.findByPreventionIdAndKey(Integer.valueOf(id), keyval);
            for (PreventionExt preventionExt : preventionExts) {
                return preventionExt.getVal();
            }
        } catch (Exception e) {
            log.error(e.getMessage(), e);
        }
        return "";
    }

    // //////

    /**
     * Method to get a list of (demographic #, prevention dates, and key values) of a certain type <injectionTppe> from a start Date to an end Date with a Ext key value EG get all
     * Rh injection's product #, from 2006-12-12 to 2006-12-18
     */
    public static ArrayList<Map<String, Object>> getExtValues(String injectionType, Date startDate, Date endDate, String keyVal) {
        ArrayList<Map<String, Object>> list = new ArrayList<Map<String, Object>>();

        List<Prevention> preventions = preventionDao.findByTypeAndDate(injectionType, startDate, endDate);
        for (Prevention prevention : preventions) {

            if (prevention.isCdsImported()) dateOf(prevention).requireExact();

            List<PreventionExt> preventionExts = preventionExtDao.findByPreventionIdAndKey(prevention.getId(), keyVal);
            try {
                for (PreventionExt preventionExt : preventionExts) {
                    Map<String, Object> h = new HashMap<String, Object>();
                    h.put("preventions_id", prevention.getId().toString());
                    h.put("demographic_no", prevention.getDemographicId().toString());
                    h.put("val", preventionExt.getVal());
                    h.put("prevention_date", prevention.getPreventionDate());
                    list.add(h);
                    break;
                }
            } catch (Exception e) {
                log.error(e.getMessage(), e);
            }
        }
        return list;
    }

    public static Date getDemographicDateOfBirth(LoggedInInfo loggedInInfo, Integer demoNo) {
        DemographicManager demographicManager = SpringUtils.getBean(DemographicManager.class);
        Demographic dd = demographicManager.getDemographic(loggedInInfo, demoNo);
        if (dd == null) return (null);
        Calendar bday = dd.getBirthDay();
        if (bday == null) return (null);
        return (bday.getTime());
    }

    public static ArrayList<Map<String, Object>> getPreventionData(LoggedInInfo loggedInInfo, Integer demoNo) {
        return getPreventionData(loggedInInfo, null, demoNo);
    }

    public static List<Prevention> getPrevention(LoggedInInfo loggedInInfo, String preventionType, Integer demographicId) {
        return findHistory(preventionType, demographicId, true);
    }

    /** Oldest first, as {@code PreventionDao.findByTypeAndDemoNo} orders one type's rows. */
    static final Comparator<Prevention> OLDEST_FIRST = Comparator
            .comparing(Prevention::getPreventionDate, Comparator.nullsFirst(Comparator.naturalOrder()))
            .thenComparing(Prevention::getId, Comparator.nullsFirst(Comparator.naturalOrder()));

    /**
     * Reads the patient's preventions of one type under every code the type has been stored under
     * (issue #6987): a flowsheet or report that names {@code Flu} finds the rows recorded as
     * {@code Inf}, and the reverse.
     *
     * <p>Match stored names exactly because MariaDB can equate {@code dTap} with {@code DTaP},
     * a different vaccine. Clinical lookups can also recognize historical generic labels when
     * both the saved name and the saved code identify this configured vaccine. Chart and print
     * lists already look up each of those labels separately.</p>
     *
     * @param preventionType a prevention type code, current or retired
     * @param demographicId the patient's demographic number
     * @param clinical whether to include confirmed catalogue history
     * @return the rows, oldest first
     */
    private static List<Prevention> findHistory(String preventionType, Integer demographicId, boolean clinical) {
        String current = PreventionTypeAliases.current(preventionType);
        if (clinical && current != null) {
            var config = PreventionDisplayConfig.getInstance();
            if (config.hasConfirmedHistory(current)) {
                // One patient read even if the same vaccine has several historical labels.
                var rows = new ArrayList<>(preventionDao.findNotDeletedByDemographicId(demographicId));
                rows.removeIf(row -> !current.equals(PreventionTypeAliases.current(row.getPreventionType()))
                        && !current.equals(config.confirmedType(row.getPreventionType(), row.getSnomedId())));
                rows.sort(OLDEST_FIRST);
                return rows;
            }
        }
        List<String> names = PreventionTypeAliases.storedNames(preventionType);
        List<Prevention> rows = new ArrayList<>();
        for (String name : names) {
            for (Prevention row : preventionDao.findByTypeAndDemoNo(name, demographicId)) {
                if (name.equals(row.getPreventionType())) {
                    rows.add(row);
                }
            }
        }
        // The DAO already orders a single name, including records with uncertain timing.
        if (names.size() > 1) rows.sort(OLDEST_FIRST);
        return rows;
    }

    /** Legacy clinical calculations require exact imported timing and preserve native Date semantics. */
    public static List<Prevention> getExactPrevention(LoggedInInfo loggedInInfo, String preventionType, Integer demographicId) {
        List<Prevention> records = getPrevention(loggedInInfo, preventionType, demographicId);
        List<Prevention> imported = new ArrayList<>();
        for (Prevention record : records) {
            if (record.isCdsImported()) {
                imported.add(record);
            }
        }
        if (!imported.isEmpty()) {
            Map<Integer, String> formats = formatsOf(imported);
            for (Prevention record : imported) {
                dateOf(record, formats).requireExact();
            }
        }
        return records;
    }

    /** The report read succeeded, but it cannot infer an outcome or recommend follow-up. */
    public static final class UnknownStatusException extends IllegalStateException {
        private static final long serialVersionUID = 1L;
    }

    /**
     * Returns report rows only when every imported date is exact and every outcome is known.
     *
     * @param loggedInInfo LoggedInInfo the user requesting the report
     * @param preventionType String the prevention type, or {@code null} for all types
     * @param demographicId Integer the patient's demographic number
     * @return ArrayList&lt;Map&lt;String, Object&gt;&gt; report rows, oldest first
     * @throws UnknownStatusException if a row has a missing, blank or unsupported status
     * @throws PreventionDatePrecisionException if an imported date needs review
     * @throws PreventionSourceUnavailableException if the patient or prevention data cannot be read
     */
    public static ArrayList<Map<String, Object>> getExactPreventionData(LoggedInInfo loggedInInfo,
            String preventionType, Integer demographicId) {
        ArrayList<Map<String, Object>> rows = getPreventionData(loggedInInfo, preventionType, demographicId, true);
        requireExactDateMaps(rows);
        // Reports that assume a known status must not count an unclassified import as a dose.
        if (rows.stream().anyMatch(row -> "-1".equals(row.get("refused")))) {
            throw new UnknownStatusException();
        }
        return rows;
    }

    /**
     * Lists the patient's preventions of one type, or of every type when {@code preventionType}
     * is {@code null}, for a caller who may read the chart.
     *
     * <p>The patient is looked up first, for the date of birth and, through
     * {@link DemographicManager}, for the caller's right to read the chart. That lookup can end
     * in two ways that must not be confused:
     * <ul>
     * <li><b>The caller may not read the chart</b> (a {@link SecurityException} for a missing
     * {@code _demographic} privilege, or a
     * {@link io.github.carlos_emr.carlos.commn.exception.PatientDirectiveException}): the result
     * is an empty list, as it has always been. A denial is not an error page and is never
     * answered with data. It is logged as a warning with the chart number only, without a stack
     * trace: it is an expected outcome, not a fault.</li>
     * <li><b>The lookup itself failed</b> (the database, for example): the read is refused with
     * {@link PreventionSourceUnavailableException}, like a failed read of the preventions. This
     * used to return an empty list too, which reads as "this patient has no preventions".</li>
     * </ul>
     *
     * @param loggedInInfo the logged-in user
     * @param preventionType the prevention type's name, or {@code null} for every type
     * @param demographicId the patient's demographic number
     * @return the preventions, oldest first; empty when there are none or the caller may not
     *         read the chart; never {@code null}
     * @throws PreventionSourceUnavailableException if the patient or the preventions could not
     *         be read; the caller must show that preventions could not be read
     * @throws PreventionDatePrecisionException if a record's date needs review
     */
    @Nonnull
    public static ArrayList<Map<String, Object>> getPreventionData(LoggedInInfo loggedInInfo, String preventionType, Integer demographicId) {
        return getPreventionData(loggedInInfo, preventionType, demographicId, false);
    }

    private static ArrayList<Map<String, Object>> getPreventionData(LoggedInInfo loggedInInfo, String preventionType,
                                                                    Integer demographicId, boolean clinical) {
        Date dob;
        try {
            dob = getDemographicDateOfBirth(loggedInInfo, demographicId);
        } catch (SecurityException | io.github.carlos_emr.carlos.commn.exception.PatientDirectiveException denied) {
            log.warn("Prevention read refused for demographicNo={}: the caller may not read the chart ({})",
                    io.github.carlos_emr.carlos.utility.LogSafe.sanitizeObject(demographicId), denied.getClass().getSimpleName());
            return new ArrayList<Map<String, Object>>();
        } catch (Exception e) {
            throw sourceUnavailable(e);
        }
        return listForCheckedPatient(preventionType, demographicId, dob, clinical);
    }

    /**
     * Lists the patient's preventions of one type, or of every type when
     * {@code preventionType} is {@code null}, as
     * {@link #getPreventionData(LoggedInInfo, String, Integer)} does, for a date of birth the
     * caller has already looked up. It makes no privilege check of its own, so it stays
     * package-private, and its name says so: call it only for a patient the caller has already
     * looked up through a privilege-checked call.
     */
    @Nonnull
    static ArrayList<Map<String, Object>> listForCheckedPatient(String preventionType, Integer demographicId, Date dob) {
        return listForCheckedPatient(preventionType, demographicId, dob, false);
    }

    private static ArrayList<Map<String, Object>> listForCheckedPatient(String preventionType, Integer demographicId,
                                                                         Date dob, boolean clinical) {
        try {
            List<Prevention> preventions = preventionType == null
                    ? preventionDao.findNotDeletedByDemographicId(demographicId)
                    : findHistory(preventionType, demographicId, clinical);
            return displayRows(preventions, dob, formatsOf(preventions), ProviderData::getProviderName,
                    clinical && "PAP".equals(preventionType));
        } catch (PreventionDatePrecisionException unsafeDate) {
            throw unsafeDate;
        } catch (Exception e) {
            throw sourceUnavailable(e);
        }
    }

    /** Both the standalone reader and the page render the same fields and date precision. */
    static ArrayList<Map<String, Object>> displayRows(List<Prevention> preventions, Date dob,
            Map<Integer, String> partialDateFormats, Function<String, String> providerName) {
        return displayRows(preventions, dob, partialDateFormats, providerName, false);
    }

    private static ArrayList<Map<String, Object>> displayRows(List<Prevention> preventions, Date dob,
            Map<Integer, String> partialDateFormats, Function<String, String> providerName, boolean includePapResult) {
        ArrayList<Map<String, Object>> list = new ArrayList<>(preventions.size());
        for (Prevention prevention : preventions) {
            Map<String, Object> h = new HashMap<String, Object>();
            h.put("id", prevention.getId().toString());
            h.put("refused", String.valueOf(prevention.getRefusedRawValue()));
            h.put("type", prevention.getPreventionType());
            h.put("provider_no", prevention.getProviderNo());
            if (!StringUtils.isEmpty(prevention.getProviderNo())) {
                if ("-1".equals(prevention.getProviderNo())) {
                    prevention.setPreventionExtendedProperties();
                    h.put("provider_name", prevention.getPreventionExtendedProperties().get("providerName"));
                } else {
                    h.put("provider_name", providerName.apply(prevention.getProviderNo()));
                }
            }

            PreventionDateDTO date = dateOf(prevention, partialDateFormats);
            Date pDate = !prevention.isCdsImported() || date.isExact() ? prevention.getPreventionDate() : null;
            String d1 = date.isExact() ? UtilDateUtilities.DateToString(pDate, "yyyy-MM-dd HH:mm")
                    : date.getOriginalValue() == null ? "Unknown" : date.getOriginalValue();
            String d2 = date.getOriginalValue() == null ? "Unknown" : date.getOriginalValue();

            h.put("prevention_date", blankIfNull(d1));
            h.put("prevention_date_asDate", pDate);
            h.put("prevention_date_no_time", blankIfNull(d2));
            h.put("prevention_date_info", date);
            h.put("cds_imported", prevention.isCdsImported());
            // A dose given or a test done, not a refusal, an ineligible patient or "never remind".
            boolean complete = prevention.isComplete();
            h.put("complete", complete);
            if (includePapResult && complete) {
                // History already fetches the extensions. Carry only the flag needed by the report.
                String result = extensionValues(prevention.getPreventionExts()).get("result");
                h.put("papResultPending", "pending".equalsIgnoreCase(StringUtils.trim(result)));
            }

            h.put("comments", "");
            String age = date.isExact() ? "N/A" : "Unknown";
            if (pDate != null) {
                age = UtilDateUtilities.calcAgeAtDate(dob, pDate);
            }
            h.put("age", age);
            list.add(h);
        }
        return list;
    }

    public static String getPreventionComment(String id) {
        log.debug("Calling getPreventionComment " + id);
        String comment = null;

        try {
            List<PreventionExt> preventionExts = preventionExtDao.findByPreventionIdAndKey(Integer.valueOf(id), "comments");
            for (PreventionExt preventionExt : preventionExts) {
                comment = preventionExt.getVal();
                if (comment != null && comment.trim().equals("")) comment = null;
                break;
            }
        } catch (Exception e) {
            log.error(e.getMessage(), e);
        }
        return comment;
    }

    public static io.github.carlos_emr.carlos.prevention.Prevention getPrevention(LoggedInInfo loggedInInfo, Integer demoNo) {
        DemographicManager demographicManager = SpringUtils.getBean(DemographicManager.class);
        return getPreventionOf(demographicManager.getDemographic(loggedInInfo, demoNo), demoNo);
    }

    /**
     * The prevention history of a patient the caller has already loaded and checked access to. It
     * makes no access check of its own.
     *
     * @param dd     the patient, or {@code null} for one with no record
     * @param demoNo the patient number
     * @return the patient's preventions, with the sex and birth date the rules read
     */
    public static io.github.carlos_emr.carlos.prevention.Prevention getPreventionOf(Demographic dd, Integer demoNo) {
        PreventionDao dao = SpringUtils.getBean(PreventionDao.class);
        var records = new ArrayList<>(dao.findActiveByDemoId(demoNo));
        return ruleHistory(dd, records, formatsOf(records));
    }

    /**
     * One authorized batch. Read the date metadata together, but build each patient's
     * rule input separately so a malformed record only affects its own chart.
     */
    public static final class RuleHistories {
        private final Map<Integer, List<Prevention>> byPatient = new HashMap<>();
        private final Map<Integer, String> formats;

        /** @param patientIds authorized patient numbers, including those with no records
         *  @param records active histories keyed by requested chart, including its merged records */
        public RuleHistories(List<Integer> patientIds, Map<Integer, List<Prevention>> records) {
            List<Prevention> all = new ArrayList<>();
            for (Integer id : patientIds) {
                var history = Objects.requireNonNull(records.get(id), "Incomplete prevention history batch");
                byPatient.put(id, new ArrayList<>(history));
                all.addAll(history);
            }
            formats = formatsOf(all);
        }

        /** Returns a fresh rule input, including sex and birth date even for an empty history. */
        public io.github.carlos_emr.carlos.prevention.Prevention getPreventionOf(Demographic patient) {
            return ruleHistory(patient, byPatient.get(patient.getDemographicNo()), formats);
        }
    }

    private static io.github.carlos_emr.carlos.prevention.Prevention ruleHistory(
            Demographic dd, List<Prevention> records, Map<Integer, String> partialDateFormats) {
        java.util.Date dob = null;
        String sex = null;
        if (dd != null) {
            Calendar temp = dd.getBirthDay();
            if (temp != null) dob = temp.getTime();
            sex = dd.getSex();
        }

        io.github.carlos_emr.carlos.prevention.Prevention p = new io.github.carlos_emr.carlos.prevention.Prevention(sex, dob);

        var config = PreventionDisplayConfig.getInstance();
        // Once labels share a rule key, the last item
        // must still be the newest dose for next-date and never-again checks.
        records.sort(OLDEST_FIRST);
        for (Prevention pp : records) {
            PreventionItem pi = new PreventionItem(pp, dateOf(pp, partialDateFormats));
            String confirmed = config.confirmedType(pp.getPreventionType(), pp.getSnomedId());
            // Index one transient item without changing the saved type or counting a dose twice.
            if (confirmed != null) pi.name = confirmed;
            p.addPreventionItem(pi);
        }
        return p;
    }

    public static class PreventionsComparator implements Comparator<Map<String, Object>> {
        public int compare(Map<String, Object> o1, Map<String, Object> o2) {
            requireExactDateMaps(List.of(o1, o2));
            Comparable date1 = (Comparable) o1.get("prevention_date_asDate");
            Comparable date2 = (Comparable) o2.get("prevention_date_asDate");

            if (date1 != null && date2 != null) {
                if (date1 instanceof Calendar) {
                    date1 = ((Calendar) date1).getTime();
                }

                if (date2 instanceof Calendar) {
                    date2 = ((Calendar) date2).getTime();
                }

                return (date1.compareTo(date2));
            } else {
                return (0);
            }
        }
    }

    public static class PreventionComparator implements Comparator<Prevention> {
        public int compare(Prevention o1, Prevention o2) {
            dateOf(o1).requireExact();
            dateOf(o2).requireExact();
            Date date1 = o1.getPreventionDate();
            Date date2 = o2.getPreventionDate();

            if (date1 != null && date2 != null) {

                return (date1.compareTo(date2));
            } else {
                return (0);
            }
        }
    }

    public static Map<String, Object> getPreventionById(String id) {
        Map<String, Object> h = null;

        Integer preventionId;
        try {
            preventionId = Integer.valueOf(id == null ? "" : id.trim());
        } catch (NumberFormatException e) {
            // The value is not echoed: a caller that passed an entity's toString() here wrote the
            // patient's prevention, lot and reason into the error log (issue #4992).
            log.warn("Refused a prevention lookup by a value that is not a numeric id");
            return null;
        }

        try {
            Prevention prevention = preventionDao.find(preventionId);
            if (prevention != null) {
                Map<String, String> ext = getPreventionKeyValues(prevention.getId().toString());
                // Use the complete projection already loaded, without touching a detached lazy collection.
                boolean imported = ext.containsKey("cdsDatePrecision");

                h = new HashMap<String, Object>();
                String providerName = null;
                if (!"-1".equals(prevention.getProviderNo())) {
                    providerName = ProviderData.getProviderName(prevention.getProviderNo());
                } else {
                    providerName = ext.get("providerName") != null ? ext.get("providerName") : "";
                }

                PreventionDateDTO date = dateOf(prevention);
                String preventionDate = date.isExact()
                        ? UtilDateUtilities.DateToString(prevention.getPreventionDate(), "yyyy-MM-dd HH:mm")
                        : date.getOriginalValue() == null ? "Unknown" : date.getOriginalValue();
                String lastUpdateDate = UtilDateUtilities.DateToString(prevention.getLastUpdateDate(), "yyyy-MM-dd");
                @SuppressWarnings("deprecation")
                String creatorName = ProviderData.getProviderName(prevention.getCreatorProviderNo());

                addToHashIfNotNull(h, "id", prevention.getId().toString());
                addToHashIfNotNull(h, "demographicNo", prevention.getDemographicId() == null ? null : prevention.getDemographicId().toString());
                addToHashIfNotNull(h, "provider_no", prevention.getProviderNo());
                addToHashIfNotNull(h, "providerName", providerName);
                addToHashIfNotNull(h, "creationDate", UtilDateUtilities.DateToString(prevention.getCreationDate(), "yyyy-MM-dd"));
                addToHashIfNotNull(h, "preventionDate", preventionDate);
                addToHashIfNotNull(h, "prevention_date_asDate", !imported || date.isExact() ? prevention.getPreventionDate() : null);
                h.put("prevention_date_info", date);
                h.put("cds_imported", imported);
                addToHashIfNotNull(h, "preventionType", prevention.getPreventionType());
                addToHashIfNotNull(h, "deleted", prevention.isDeleted() ? "1" : "0");
                addToHashIfNotNull(h, "refused", String.valueOf(prevention.getRefusedRawValue()));
                addToHashIfNotNull(h, "next_date", UtilDateUtilities.DateToString(prevention.getNextDate(), "yyyy-MM-dd"));
                addToHashIfNotNull(h, "never", prevention.isNever() ? "1" : "0");
                addToHashIfNotNull(h, "creator", prevention.getCreatorProviderNo());
                addToHashIfNotNull(h, "snomedId", prevention.getSnomedId());
                String summary = "Prevention " + prevention.getPreventionType() + " provided by " + providerName + " on " + preventionDate;
                summary = summary + " entered by " + creatorName + " on " + lastUpdateDate;

                addToHashIfNotNull(h, "brandSnomedId", ext.get("brandSnomedId"));

                // preventionsExt.val is nullable (OSCAR 19 migrations store NULL name, lot or
                // reason): every filled-value test is null-safe so a NULL never fails the read.
                if (ext.containsKey("result")) { //This is a preventive Test
                    addToHashIfNotNull(h, "result", ext.get("result"));
                    summary += "\nResult: " + StringUtils.defaultString(ext.get("result"));
                    if (StringUtils.isNotEmpty(ext.get("reason"))) {
                        addToHashIfNotNull(h, "reason", ext.get("reason"));
                        summary += "\nReason: " + ext.get("reason");
                    }
                } else { //This is an immunization
                    if (StringUtils.isNotEmpty(ext.get("name"))) {
                        addToHashIfNotNull(h, "name", ext.get("name"));
                        summary += "\nName: " + ext.get("name");
                    }
                    if (StringUtils.isNotEmpty(ext.get("location"))) {
                        addToHashIfNotNull(h, "location", ext.get("location"));
                        summary += "\nLocation: " + ext.get("location");
                    }
                    if (StringUtils.isNotEmpty(ext.get("expiryDate"))) {
                        addToHashIfNotNull(h, "expiryDate", ext.get("expiryDate"));
                        summary += "\nExpiryDate: " + ext.get("expiryDate");
                    }
                    if (StringUtils.isNotEmpty(ext.get("route"))) {
                        addToHashIfNotNull(h, "route", ext.get("route"));
                        summary += "\nRoute: " + ext.get("route");
                    }
                    if (StringUtils.isNotEmpty(ext.get("dose"))) {
                        addToHashIfNotNull(h, "dose", ext.get("dose"));
                        summary += "\nDose: " + ext.get("dose");
                    }
                    if (StringUtils.isNotEmpty(ext.get("lot"))) {
                        addToHashIfNotNull(h, "lot", ext.get("lot"));
                        summary += "\nLot: " + ext.get("lot");
                    }
                    if (StringUtils.isNotEmpty(ext.get("manufacture"))) {
                        addToHashIfNotNull(h, "manufacture", ext.get("manufacture"));
                        summary += "\nManufacturer: " + ext.get("manufacture");
                    }
                    if (StringUtils.isNotEmpty(ext.get("din"))) {
                        addToHashIfNotNull(h, "din", ext.get("din"));
                        summary += "\nDIN: " + ext.get("din");
                    }
                }
                if (StringUtils.isNotEmpty(ext.get("comments"))) {
                    addToHashIfNotNull(h, "comments", ext.get("comments"));
                    summary += "\nComments: " + ext.get("comments");
                }

                DHIRSubmissionManager dhirSubmissionManager = SpringUtils.getBean(DHIRSubmissionManager.class);
                List<DHIRSubmissionLog> dhirLogs = dhirSubmissionManager.findByPreventionId(prevention.getId());
                if (!dhirLogs.isEmpty()) {
                    summary += "\n\nDHIR Submission Transaction ID: " + dhirLogs.get(0).getTransactionId();
                    summary += "\nDHIR Submission Location ID: " + dhirLogs.get(0).getBundleId();
                }
                addToHashIfNotNull(h, "summary", summary);
                log.debug("1" + h.get("preventionType") + " " + h.size());
                log.debug("id" + h.get("id"));

            }
        } catch (PreventionDatePrecisionException unsafeDate) {
            throw unsafeDate;
        } catch (Exception e) {
            throw sourceUnavailable(e);
        }
        return h;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private static void addToHashIfNotNull(Map<String, Object> h, String key, String val) {
        if (val != null && !val.equalsIgnoreCase("null")) {
            h.put(key, val);
        }
    }

    private static void addToHashIfNotNull(Map<String, Object> h, String key, Date val) {
        if (val != null) {
            h.put(key, val);
        }
    }

    private static String blankIfNull(String s) {
        if (s == null) return "";
        return s;
    }
}
