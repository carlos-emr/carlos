/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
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
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.managers;

import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.UnaryOperator;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementGroupStyleDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementMapDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsDeletedDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.MeasurementsDeleted;
import io.github.carlos_emr.carlos.commn.model.MeasurementsExt;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementGroupStyle;
import io.github.carlos_emr.carlos.commn.model.MeasurementMap;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet;

@Service
public class MeasurementManagerImpl implements MeasurementManager {
    @Autowired
    private SecurityInfoManager securityInfoManager;

    @Autowired
    private MeasurementDao measurementDao;

    @Autowired
    private MeasurementsDeletedDao measurementsDeletedDao;

    @Autowired
    private MeasurementsExtDao measurementsExtDao;

    @Autowired
    private MeasurementMapDao measurementMapDao;

    private java.util.function.LongSupplier currentTimeMillis = System::currentTimeMillis;
    private TransactionOperations syncSnapshot;

    void setCurrentTimeMillis(java.util.function.LongSupplier currentTimeMillis) {
        this.currentTimeMillis = currentTimeMillis;
    }

    /** Keep the brief wait for prior entries outside the longer SOAP visibility scan. */
    @Autowired
    public void setTransactionManager(PlatformTransactionManager transactions) {
        var template = new TransactionTemplate(transactions);
        template.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        syncSnapshot = template;
    }

    static final String OBSERVED_OFFSET = "carlos.obsOffset";
    static final String ENTERED_OFFSET = "carlos.entryOffset";

    private DemographicDao demographicDao;

    /**
     * Injects the {@link DemographicDao} used to lock patient rows during deduplicated measurement writes
     * and atomic measurement corrections.
     *
     * @param demographicDao DemographicDao the patient DAO collaborator
     * @throws NullPointerException if {@code demographicDao} is {@code null}
     * @since 2026-11-28
     */
    @Autowired
    public void setDemographicDao(DemographicDao demographicDao) {
        this.demographicDao = Objects.requireNonNull(demographicDao);
    }

    @Override
    public List<Measurement> getCreatedAfterDateForSync(LoggedInInfo caller, Date after, int limit,
            java.util.function.Function<List<Measurement>, List<Measurement>> visible) {
        // An exclusive cursor can only advance over complete seconds. Take the upper bound
        // before waiting for in-flight REST entries, and before opening the read snapshot.
        Date until = truncateToDatabaseSecond(currentTimeMillis.getAsLong(), getDatabaseTimeZone());
        measurementDao.awaitMeasurementEntries();
        return syncSnapshot.execute(status -> {
            List<Measurement> results = AppointmentUpdatePages.soapFeed(after, false, limit,
                    (position, batch) -> measurementDao.findByCreateDateAndId(new Date(position.millis()), position.id(), batch)
                            .stream().takeWhile(row -> row.getCreateDate().before(until)).toList(),
                    visible, Measurement::getCreateDate, Measurement::getId);
            LogAction.addLogSynchronous(caller, "MeasurementManager.getCreatedAfterDate",
                    "updatedAfterThisDateExclusive=" + after);
            // Preserve the database entry time used by the exclusive SOAP cursor. Only the
            // observation instant is restored, after visibility and page boundaries are known.
            return restoreOverlapOffsets(results, getDatabaseTimeZone().toZoneId(), false);
        });
    }

    @Override
    public List<Measurement> getCreatedAfterDate(LoggedInInfo loggedInInfo, Date updatedAfterThisDateExclusive,
                                                 int itemsToReturn) {
        List<Measurement> results = measurementDao.findByCreateDate(updatedAfterThisDateExclusive, itemsToReturn);

        LogAction.addLogSynchronous(loggedInInfo, "MeasurementManager.getCreatedAfterDate",
                "updatedAfterThisDateExclusive=" + updatedAfterThisDateExclusive);

        return (results);
    }

    @Override
    public Measurement getMeasurement(LoggedInInfo loggedInInfo, Integer id) {
        Measurement result = measurementDao.find(id);

        // --- log action ---
        if (result != null) {
            result = restoreOverlapOffsets(List.of(result), getDatabaseTimeZone().toZoneId()).get(0);
            LogAction.addLogSynchronous(loggedInInfo, "MeasurementManager.getMeasurement", "id=" + id);
        }

        return (result);
    }

    @Override
    public List<Measurement> getMeasurementByType(LoggedInInfo loggedInInfo, Integer id, List<String> types) {
        PatientRecordAccess.require(securityInfoManager, loggedInInfo, String.valueOf(id), "_measurement", "r");
        List<Measurement> results = measurementDao.findByType(id, types);
        if (results.size() > 0) {
            List<Measurement> restored = restoreOverlapOffsets(results, getDatabaseTimeZone().toZoneId());
            if (restored != results) {
                // Only rows in the repeated hour can differ from the database's wall-clock ordering.
                restored.sort(java.util.Comparator.comparing(Measurement::getDateObserved,
                        java.util.Comparator.nullsLast(java.util.Comparator.reverseOrder())));
            }
            results = restored;
            LogAction.addLogSynchronous(loggedInInfo, "MeasurementManager.getMeasurementByType", "id=" + id);
        }
        return results;
    }

    @Override
    public List<Measurement> getMeasurementByDemographicIdAfter(LoggedInInfo loggedInInfo, Integer demographicId,
                                                                Date updateAfter) {
        PatientRecordAccess.require(securityInfoManager, loggedInInfo, String.valueOf(demographicId), "_measurement", "r");
        List<Measurement> results = measurementDao.findByDemographicLastUpdateAfterDate(demographicId, updateAfter);
        if (results.size() > 0) {
            LogAction.addLogSynchronous(loggedInInfo, "MeasurementManager.getMeasurementByDemographicIdAfter",
                    "demographicId=" + demographicId + " updateAfter=" + updateAfter);
        }
        return restoreOverlapOffsets(results, getDatabaseTimeZone().toZoneId(), false);
    }

    @Override
    public List<Measurement> getLatestMeasurementsByDemographicIdObservedAfter(LoggedInInfo loggedInInfo, Integer demographicId, Date observedDate) {
        PatientRecordAccess.require(securityInfoManager, loggedInInfo, String.valueOf(demographicId), "_measurement", "r");

        ZoneId zone = getDatabaseTimeZone().toZoneId();
        // An exclusive cutoff at 01:50 EDT must include 01:10 EST. Fetch the whole repeated
        // interval before filtering and selecting the latest instant for each type.
        var transition = zone.getRules().getTransition(observedDate.toInstant().atZone(zone).toLocalDateTime());
        Date since = transition == null ? observedDate
                : Date.from(transition.getDateTimeAfter().atZone(zone).toInstant());
        List<Measurement> candidates = measurementDao.findObservedSince(demographicId, since);
        var newestFirst = java.util.Comparator.comparing(Measurement::getDateObserved)
                .thenComparing(Measurement::getId).reversed();
        Map<String, Measurement> latest = new java.util.LinkedHashMap<>();
        restoreOverlapOffsets(candidates, zone).stream()
                .filter(row -> row.getDateObserved().after(observedDate))
                .sorted(newestFirst)
                .forEachOrdered(row -> latest.putIfAbsent(row.getType(), row));
        List<Measurement> results = List.copyOf(latest.values());
        if (!results.isEmpty()) {
            LogAction.addLogSynchronous(loggedInInfo, "MeasurementManager.getMeasurementByDemographicIdAfter", "demographicId=" + demographicId + " updateAfter=" + observedDate);
        }
        return results;
    }

    @Override
    public List<MeasurementMap> getMeasurementMaps() {
        // should be safe to get all as they're a defined set of loinic codes or human
        // entered entries
        List<MeasurementMap> results = measurementMapDao.getAllMaps();

        // not logging the read, this is not medicalData

        return (results);
    }

    /** Message used when the target patient row is absent during locked deduplication. */
    public static final String PATIENT_NOT_FOUND_MESSAGE = "The measurement's patient does not exist";
    private static final String ZONE_REQUIRED_MESSAGE = "zone must not be null";
    private static final int PROVIDER_NO_MAX_LENGTH = 6;
    private static final int TYPE_MAX_LENGTH = 50;
    /** Matches the REST API cap on MEDIUMTEXT measurement dataField values (#6337). */
    private static final int DATA_FIELD_MAX_CODE_POINTS = 4_000;
    private static final int INSTRUCTION_MAX_LENGTH = 255;
    private static final long MIN_DATETIME_EPOCH_SECONDS = -31_000_000_000L;
    private static final long MAX_DATETIME_EPOCH_SECONDS = 260_000_000_000L;

    @Override
    public java.util.TimeZone getDatabaseTimeZone() {
        java.util.TimeZone resolved = measurementDao == null ? null : measurementDao.getDatabaseTimeZone();
        return resolved == null ? java.util.TimeZone.getDefault() : resolved;
    }

    @Override
    @Transactional
    public Measurement addMeasurement(LoggedInInfo loggedInInfo, Measurement measurement) {
        Objects.requireNonNull(loggedInInfo, "loggedInInfo must not be null");
        Objects.requireNonNull(measurement, "measurement must not be null");
        String providerNo = validatedProviderNo(measurement);
        java.util.TimeZone zone = getDatabaseTimeZone();
        Date normalizedObserved = measurement.getDateObserved() == null
                ? null : truncateToDatabaseSecond(measurement.getDateObserved().getTime(), zone);
        Date normalizedCreated = measurement.getCreateDate() == null
                ? null : truncateToDatabaseSecond(measurement.getCreateDate().getTime(), zone);
        if (measurement.getProviderNo() == null) {
            measurement.setImportedSourceProviderNo(providerNo);
        }
        if (normalizedObserved != null) {
            measurement.setDateObserved(normalizedObserved);
        }
        if (normalizedCreated != null) {
            measurement.setCreateDate(normalizedCreated);
        }
        return persistAndAudit(loggedInInfo, measurement, zone.toZoneId());
    }

    @Override
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public Measurement addMeasurementUnlessStored(LoggedInInfo loggedInInfo, Measurement measurement) {
        Objects.requireNonNull(loggedInInfo, "loggedInInfo must not be null");
        Objects.requireNonNull(measurement, "measurement must not be null");
        Integer demographicId = validateTransientMeasurementFields(measurement);
        String instruction = measurement.getMeasuringInstruction() == null
                ? "" : measurement.getMeasuringInstruction();
        String providerNo = validatedProviderNo(measurement);
        validateMeasurementTimestamps(measurement);
        measurementDao.assertDeduplicationTransactionIsolation();
        java.util.TimeZone zone = getDatabaseTimeZone();
        Date normalizedObserved = measurement.getDateObserved() == null
                ? null : truncateToDatabaseSecond(measurement.getDateObserved().getTime(), zone);
        Date normalizedCreated = measurement.getCreateDate() == null
                ? truncateToDatabaseSecond(currentTimeMillis.getAsLong(), zone)
                : truncateToDatabaseSecond(measurement.getCreateDate().getTime(), zone);

        // Lock only the scalar demographic primary key so eager provider and demographic_merged
        // joins are not X-locked across unrelated patients sharing an MRP.
        if (!demographicDao.lockForMerge(demographicId)) {
            throw new IllegalArgumentException(PATIENT_NOT_FOUND_MESSAGE);
        }

        // Apply canonical defaults only after validation and patient-lock verification succeed so a
        // rejected call never dirties a caller-held Measurement instance.
        applyCanonicalDefaults(measurement, providerNo, instruction, normalizedObserved, normalizedCreated);

        Measurement existing = findExistingIdenticalMeasurement(loggedInInfo, measurement, zone);
        if (existing != null) {
            return existing;
        }
        // A correction locks the same patient and moves the original out of the active table.
        // Prefer an active match, but never recreate an archived reading on a delayed retry.
        ZoneId zoneId = zone.toZoneId();
        List<MeasurementsDeleted> archivedRows = measurementDao.findArchivedForRetry(measurement);
        if (archivedRows != null) {
            Map<Integer, ZoneOffset> archivedOffsets = overlapOffsets(
                    archivedRows, zoneId, OBSERVED_OFFSET,
                    MeasurementsDeleted::getOriginalId, MeasurementsDeleted::getDateObserved);
            for (MeasurementsDeleted archived : archivedRows) {
                if (matchesArchivedIdentity(archived, measurement, archivedOffsets, zoneId)) {
                    throw new ArchivedReadingConflict();
                }
            }
        }
        return persistAndAudit(loggedInInfo, measurement, zoneId);
    }

    @Override
    @Transactional
    public Measurement correctMeasurement(LoggedInInfo caller, int patient, int id,
                                           UnaryOperator<Measurement> prepare) {
        if (!demographicDao.lockForMerge(patient)) return null;
        Measurement original = measurementDao.findForCorrection(patient, id);
        if (measurementDao.isArchived(patient, id)) throw new CorrectionConflict();
        if (original == null) return null;
        // The native archive has no place for lab provenance or other external extension fields;
        // internal DST overlap-offset extensions stay keyed by originalId (matching EctDeleteData2Action
        // and CdsExportPatientTableReadSupport.Plan.MEASUREMENTS_EXT) so archived readings keep their
        // exact UTC instant and archived-retry detection can still tell repeated autumn hours apart.
        List<MeasurementsExt> extensions = measurementsExtDao == null
                ? List.of() : measurementsExtDao.getMeasurementsExtByMeasurementId(id);
        if (extensions != null && extensions.stream().anyMatch(ext -> !isInternalOffsetExtension(ext))) {
            throw new CorrectionConflict();
        }
        java.util.TimeZone zone = getDatabaseTimeZone();
        ZoneId zoneId = zone.toZoneId();
        Measurement restoredOriginal = restoreOverlapOffsets(List.of(original), zoneId).get(0);
        MeasurementsDeleted archive = new MeasurementsDeleted(restoredOriginal);
        Measurement replacement = prepare.apply(restoredOriginal);
        String callerProviderNo = caller.getLoggedInProviderNo() == null
                ? null : caller.getLoggedInProviderNo().trim();
        if (replacement.getId() != null || !Objects.equals(archive.getType(), replacement.getType())
                || !Objects.equals(patient, replacement.getDemographicId())
                || !Objects.equals(callerProviderNo, replacement.getProviderNo())) {
            throw new IllegalArgumentException("Invalid measurement replacement");
        }
        if (replacement.getDateObserved() != null) {
            replacement.setDateObserved(truncateToDatabaseSecond(replacement.getDateObserved().getTime(), zone));
        }
        if (replacement.getCreateDate() != null) {
            replacement.setCreateDate(truncateToDatabaseSecond(replacement.getCreateDate().getTime(), zone));
        }
        replacement.setAppointmentNo(original.getAppointmentNo());
        measurementsDeletedDao.persist(archive);
        measurementDao.remove(original);
        // A correction has its own identity, even when the same value occurs in another reading.
        measurementDao.persist(replacement);
        storeOverlapOffset(replacement, replacement.getDateObserved(), OBSERVED_OFFSET, zoneId);
        storeOverlapOffset(replacement, replacement.getCreateDate(), ENTERED_OFFSET, zoneId);
        LogAction.addLogStrict(caller, "MeasurementManager.correctMeasurement", LogConst.CON_MEASUREMENT,
                String.valueOf(replacement.getId()), String.valueOf(patient),
                "originalId=" + id + ", replacementId=" + replacement.getId());
        return replacement;
    }

    private static boolean isInternalOffsetExtension(MeasurementsExt ext) {
        return ext != null && (OBSERVED_OFFSET.equals(ext.getKeyVal()) || ENTERED_OFFSET.equals(ext.getKeyVal()));
    }

    private static Integer validateTransientMeasurementFields(Measurement measurement) {
        if (measurement.getId() != null) {
            throw new IllegalArgumentException("Measurement must be transient (id must be null)");
        }
        Integer demographicId = measurement.getDemographicId();
        if (demographicId == null || demographicId <= 0) {
            throw new IllegalArgumentException("A positive demographicId is required");
        }
        requireValidRequiredText(measurement.getType(), TYPE_MAX_LENGTH, false, "Invalid measurement type");
        requireValidRequiredText(
                measurement.getDataField(), DATA_FIELD_MAX_CODE_POINTS, true, "Invalid measurement dataField");
        String instruction = measurement.getMeasuringInstruction() == null
                ? "" : measurement.getMeasuringInstruction();
        if (instruction.codePointCount(0, instruction.length()) > INSTRUCTION_MAX_LENGTH
                || MeasurementManager.containsDisallowedTextCharacters(instruction, false)) {
            throw new IllegalArgumentException("Invalid measurement measuringInstruction");
        }
        String comments = measurement.getComments();
        if (comments != null && (comments.codePointCount(0, comments.length()) > Measurement.COMMENTS_MAX_LENGTH
                || MeasurementManager.containsDisallowedTextCharacters(comments, true))) {
            throw new IllegalArgumentException("Invalid measurement comments");
        }
        return demographicId;
    }

    private static void requireValidRequiredText(
            String value, int maxCodePoints, boolean allowLineWhitespace, String message) {
        if (value == null || value.isBlank() || value.trim().isEmpty()
                || value.codePointCount(0, value.length()) > maxCodePoints
                || MeasurementManager.containsDisallowedTextCharacters(value, allowLineWhitespace)) {
            throw new IllegalArgumentException(message);
        }
    }

    private static void validateMeasurementTimestamps(Measurement measurement) {
        if (measurement.getDateObserved() != null) {
            validateEpochEnvelope(measurement.getDateObserved().getTime());
        }
        if (measurement.getCreateDate() != null) {
            validateEpochEnvelope(measurement.getCreateDate().getTime());
        }
    }

    private static void applyCanonicalDefaults(
            Measurement measurement, String providerNo, String instruction,
            Date normalizedObserved, Date normalizedCreated) {
        if (measurement.getProviderNo() == null) {
            measurement.setImportedSourceProviderNo(providerNo);
        }
        if (measurement.getMeasuringInstruction() == null) {
            measurement.setMeasuringInstruction(instruction);
        }
        if (normalizedObserved != null) {
            measurement.setDateObserved(normalizedObserved);
        }
        measurement.setCreateDate(normalizedCreated);
    }

    private Measurement findExistingIdenticalMeasurement(
            LoggedInInfo loggedInInfo, Measurement measurement, java.util.TimeZone zone) {
        List<Measurement> stored = measurementDao.findForDeduplication(measurement);
        if (stored == null) {
            return null;
        }
        for (Measurement existing : restoreOverlapOffsets(stored, zone.toZoneId())) {
            if (matchesReadingIdentity(existing, measurement)) {
                LogAction.addLogStrict(
                        loggedInInfo,
                        "MeasurementManager.addMeasurementUnlessStored.existing",
                        LogConst.CON_MEASUREMENT,
                        String.valueOf(existing.getId()),
                        java.util.Objects.toString(existing.getDemographicId(), null),
                        "id=" + existing.getId());
                return existing;
            }
        }
        return null;
    }

    private Measurement persistAndAudit(LoggedInInfo loggedInInfo, Measurement measurement, ZoneId zone) {
        measurementDao.persist(measurement);
        storeOverlapOffset(measurement, measurement.getDateObserved(), OBSERVED_OFFSET, zone);
        storeOverlapOffset(measurement, measurement.getCreateDate(), ENTERED_OFFSET, zone);
        // Filed under the patient in the same transaction, so an audit failure rolls back the clinical write.
        LogAction.addLogStrict(loggedInInfo, "MeasurementManager.addMeasurement", LogConst.CON_MEASUREMENT,
                String.valueOf(measurement.getId()), java.util.Objects.toString(measurement.getDemographicId(), null),
                "id=" + measurement.getId());
        return measurement;
    }

    // DATETIME stores a wall clock. Only a repeated local time needs an offset to round-trip
    // the exact instant. Both values are written with the immutable reading in the same transaction.
    private static boolean isOverlap(Date date, ZoneId zone) {
        return date != null && zone.getRules().getValidOffsets(date.toInstant().atZone(zone).toLocalDateTime()).size() == 2;
    }

    private void storeOverlapOffset(Measurement reading, Date date, String key, ZoneId zone) {
        if (measurementsExtDao != null) {
            overlapOffset(reading, date, key, zone).ifPresent(measurementsExtDao::persist);
        }
    }

    /** The extension a batch writer must file with a reading when its database clock repeats an hour. */
    public static Optional<MeasurementsExt> observationOffset(Measurement reading, ZoneId databaseZone) {
        return overlapOffset(reading, reading.getDateObserved(), OBSERVED_OFFSET, databaseZone);
    }

    private static Optional<MeasurementsExt> overlapOffset(Measurement reading, Date date, String key, ZoneId zone) {
        if (reading.getId() == null || !isOverlap(date, zone)) {
            return Optional.empty();
        }
        MeasurementsExt extension = new MeasurementsExt(reading.getId());
        extension.setKeyVal(key);
        extension.setVal(date.toInstant().atZone(zone).getOffset().getId());
        return Optional.of(extension);
    }

    private <T> Map<Integer, ZoneOffset> overlapOffsets(
            List<T> rows, ZoneId zone, String key,
            java.util.function.Function<T, Integer> idExtractor,
            java.util.function.Function<T, Date> timestamp) {
        if (measurementsExtDao == null) {
            return Map.of();
        }
        List<Integer> ids = rows.stream().filter(Objects::nonNull)
                .filter(row -> idExtractor.apply(row) != null && isOverlap(timestamp.apply(row), zone))
                .map(idExtractor).toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        List<MeasurementsExt> extensions = measurementsExtDao.findByMeasurementIdsAndKey(ids, key);
        if (extensions == null || extensions.isEmpty()) {
            return Map.of();
        }
        return extensions.stream().collect(
                java.util.stream.Collectors.toMap(
                        MeasurementsExt::getMeasurementId,
                        e -> ZoneOffset.of(e.getVal()),
                        (first, second) -> first));
    }

    private static Date restoreOffset(Date date, ZoneOffset offset, ZoneId zone) {
        if (offset == null) {
            return date;
        }
        // An invalid extension must never silently shift a reading to a different wall clock.
        return Date.from(ZonedDateTime.ofStrict(date.toInstant().atZone(zone).toLocalDateTime(), offset, zone).toInstant());
    }

    private List<Measurement> restoreOverlapOffsets(List<Measurement> rows, ZoneId zone) {
        return restoreOverlapOffsets(rows, zone, true);
    }

    private List<Measurement> restoreOverlapOffsets(List<Measurement> rows, ZoneId zone, boolean restoreEntry) {
        Map<Integer, ZoneOffset> observed = overlapOffsets(
                rows, zone, OBSERVED_OFFSET, Measurement::getId, Measurement::getDateObserved);
        Map<Integer, ZoneOffset> entered = restoreEntry ? overlapOffsets(
                rows, zone, ENTERED_OFFSET, Measurement::getId, Measurement::getCreateDate) : Map.of();
        if (observed.isEmpty() && entered.isEmpty()) {
            return rows;
        }
        // Do not dirty a managed, immutable entity when correcting a JDBC overlap choice.
        List<Measurement> result = new java.util.ArrayList<>(rows.size());
        for (Measurement row : rows) {
            if (row == null) {
                result.add(null);
                continue;
            }
            Integer id = row.getId();
            if (!observed.containsKey(id) && !entered.containsKey(id)) {
                result.add(row);
                continue;
            }
            result.add(Measurement.withRestoredTimestamps(row,
                    restoreOffset(row.getDateObserved(), observed.get(id), zone),
                    restoreOffset(row.getCreateDate(), entered.get(id), zone)));
        }
        return result;
    }

    private static void validateEpochEnvelope(long epochMillis) {
        long wholeSeconds = Math.floorDiv(epochMillis, 1000L);
        if (wholeSeconds < MIN_DATETIME_EPOCH_SECONDS || wholeSeconds > MAX_DATETIME_EPOCH_SECONDS) {
            throw new IllegalArgumentException("Timestamp is outside the supported database DATETIME range");
        }
    }

    /**
     * Truncates epoch milliseconds to whole-second precision and validates that the wall-clock
     * date/time in {@code zone} is representable as a MariaDB {@code DATETIME} without altering
     * the instant during autumn DST fall-back overlaps.
     *
     * @param epochMillis long caller timestamp in milliseconds since the Unix epoch
     * @param zone java.util.TimeZone database/JVM wall-clock timezone
     * @return Date whole-second timestamp preserving the caller's instant
     * @throws NullPointerException if {@code zone} is {@code null}
     * @throws IllegalArgumentException if the wall-clock date/time cannot be represented in {@code DATETIME}
     * @since 2026-11-28
     */
    public static Date truncateToDatabaseSecond(long epochMillis, java.util.TimeZone zone) {
        Objects.requireNonNull(zone, ZONE_REQUIRED_MESSAGE);
        validateEpochEnvelope(epochMillis);
        long truncatedMillis = Math.floorDiv(epochMillis, 1000L) * 1000L;
        java.time.LocalDateTime validatedWallClock = validateDatabaseWallClock(truncatedMillis, zone);
        Objects.requireNonNull(validatedWallClock);
        return new Date(truncatedMillis);
    }

    /**
     * Converts epoch milliseconds to the canonical whole-second {@link Date} that MariaDB
     * {@code DATETIME} and {@code MariaDbCompatibilityDriver} store and hydrate in {@code zone}.
     *
     * <p>Truncates sub-second precision via {@link Math#floorDiv(long, long)}, verifies that the
     * wall-clock fields in {@code zone} fall within {@code 1000-01-01 00:00:00}..{@code 9999-12-31 23:59:59}
     * (rejecting year {@code <= 999} values produced by {@link java.util.GregorianCalendar}'s Julian
     * calendar cutover and Julian-only leap days such as {@code 1500-02-29} that proleptic ISO
     * readers reject), and reconstructs the timestamp through a non-lenient {@link Calendar} so
     * autumn DST fall-back overlap hours canonicalize to the exact instant JDBC hydrates.</p>
     *
     * @param epochMillis long caller timestamp in milliseconds since the Unix epoch
     * @param zone java.util.TimeZone database/JVM wall-clock timezone
     * @return Date canonical whole-second timestamp safe for {@code DATETIME} persistence and lookup
     * @throws NullPointerException if {@code zone} is {@code null}
     * @throws IllegalArgumentException if the wall-clock date/time cannot be represented in {@code DATETIME}
     * @since 2026-11-28
     */
    public static Date toDatabaseDateTime(long epochMillis, java.util.TimeZone zone) {
        Objects.requireNonNull(zone, ZONE_REQUIRED_MESSAGE);
        validateEpochEnvelope(epochMillis);
        long truncatedMillis = Math.floorDiv(epochMillis, 1000L) * 1000L;
        return hydrateDatabaseWallClock(validateDatabaseWallClock(truncatedMillis, zone), zone);
    }

    /**
     * The instant a {@code DATETIME} reader in {@code zone} hydrates from {@code wallClock}, read through a
     * non-lenient {@link Calendar}. Package-private so tests can reach the refusal: a wall clock taken from an
     * instant in {@code zone} always exists there, so only a wall clock inside a DST gap is refused.
     *
     * @throws IllegalArgumentException if {@code wallClock} does not exist in {@code zone}
     */
    static Date hydrateDatabaseWallClock(java.time.LocalDateTime wallClock, java.util.TimeZone zone) {
        try {
            Calendar reader = Calendar.getInstance(zone, java.util.Locale.US);
            reader.clear();
            reader.setLenient(false);
            reader.set(
                    wallClock.getYear(),
                    wallClock.getMonthValue() - 1,
                    wallClock.getDayOfMonth(),
                    wallClock.getHour(),
                    wallClock.getMinute(),
                    wallClock.getSecond());
            return new Date(reader.getTimeInMillis());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Timestamp cannot be represented as a database DATETIME", ex);
        }
    }

    /**
     * The wall clock of {@code truncatedMillis} in {@code zone}, refused outside years 1000-9999 AD.
     * Package-private so tests can reach the BC refusal, which the epoch envelope otherwise stops first.
     */
    static java.time.LocalDateTime validateDatabaseWallClock(
            long truncatedMillis, java.util.TimeZone zone) {
        Calendar writer = Calendar.getInstance(zone, java.util.Locale.US);
        writer.setTimeInMillis(truncatedMillis);
        int era = writer.get(Calendar.ERA);
        int year = writer.get(Calendar.YEAR);
        if (era != java.util.GregorianCalendar.AD || year < 1000 || year > 9999) {
            throw new IllegalArgumentException("Timestamp is outside the supported database DATETIME range");
        }
        try {
            return java.time.LocalDateTime.of(
                    year,
                    writer.get(Calendar.MONTH) + 1,
                    writer.get(Calendar.DAY_OF_MONTH),
                    writer.get(Calendar.HOUR_OF_DAY),
                    writer.get(Calendar.MINUTE),
                    writer.get(Calendar.SECOND));
        } catch (java.time.DateTimeException ex) {
            throw new IllegalArgumentException("Timestamp cannot be represented as a database DATETIME", ex);
        }
    }

    /**
     * Returns the lowest epoch-millisecond timestamp that formats to {@code 1000-01-01 00:00:00}
     * in {@code zone}.
     *
     * @param zone java.util.TimeZone wall-clock timezone
     * @return long minimum representable {@code DATETIME} epoch milliseconds in {@code zone}
     * @throws NullPointerException if {@code zone} is {@code null}
     * @since 2026-11-28
     */
    public static long minDatabaseDateTimeMillis(java.util.TimeZone zone) {
        Objects.requireNonNull(zone, ZONE_REQUIRED_MESSAGE);
        Calendar cal = Calendar.getInstance(zone, java.util.Locale.US);
        cal.clear();
        cal.setLenient(false);
        cal.set(1000, Calendar.JANUARY, 1, 0, 0, 0);
        return cal.getTimeInMillis();
    }

    /**
     * Widest lower {@code DATETIME} bound across all fixed-offset timezones ({@code 1000-01-01 00:00:00 +18:00}).
     *
     * @since 2026-11-28
     */
    public static final long GLOBAL_MIN_DATETIME_MILLIS =
            minDatabaseDateTimeMillis(java.util.TimeZone.getTimeZone("GMT+18:00"));

    /**
     * Canonicalizes {@code epochMillis} to the whole-second instant that MariaDB {@code DATETIME}
     * stores in the persistence timezone, retaining the offset for repeated local times.
     *
     * @param epochMillis long caller timestamp in milliseconds since the Unix epoch
     * @param manager MeasurementManager optional manager providing {@link MeasurementManager#getDatabaseTimeZone()}
     * @return long canonical whole-second epoch milliseconds in the persistence timezone
     * @throws IllegalArgumentException if {@code epochMillis} cannot be represented as a database {@code DATETIME}
     * @since 2026-11-28
     */
    public static long canonicalDatabaseEpochMillis(long epochMillis, MeasurementManager manager) {
        return truncateToDatabaseSecond(epochMillis, effectiveDatabaseTimeZone(manager)).getTime();
    }

    /**
     * Populates {@code createDate} and {@code dateObserved} on {@code target} for a REST measurement write.
     *
     * <p>{@code createDate} (and undated {@code dateObserved}) preserve the exact whole-second server
     * instant via {@link #truncateToDatabaseSecond(long, java.util.TimeZone)} so autumn DST fall-back
     * overlaps never shift default timestamps forward an hour, while dated requests store the
     * canonicalized {@code canonicalObservedMillis}.</p>
     *
     * @param target Measurement target entity to populate
     * @param canonicalObservedMillis Long canonical observed epoch milliseconds, or {@code null} when undated
     * @param nowMillis long current server epoch milliseconds
     * @param manager MeasurementManager optional manager providing {@link MeasurementManager#getDatabaseTimeZone()}
     * @throws NullPointerException if {@code target} is {@code null}
     * @throws IllegalArgumentException if {@code nowMillis} cannot be represented as a database {@code DATETIME}
     * @since 2026-11-28
     */
    public static void populateWriteTimestamps(
            Measurement target, Long canonicalObservedMillis, long nowMillis, MeasurementManager manager) {
        Objects.requireNonNull(target);
        Date enteredAt = truncateToDatabaseSecond(nowMillis, effectiveDatabaseTimeZone(manager));
        target.setCreateDate(enteredAt);
        target.setDateObserved(canonicalObservedMillis == null ? enteredAt : new Date(canonicalObservedMillis));
    }

    private static java.util.TimeZone effectiveDatabaseTimeZone(MeasurementManager manager) {
        java.util.TimeZone resolved = manager == null ? null : manager.getDatabaseTimeZone();
        return resolved == null ? java.util.TimeZone.getDefault() : resolved;
    }

    /**
     * Returns the highest whole-second epoch-millisecond timestamp that formats to
     * {@code 9999-12-31 23:59:59} in {@code zone}.
     *
     * @param zone java.util.TimeZone wall-clock timezone
     * @return long maximum representable whole-second {@code DATETIME} epoch milliseconds in {@code zone}
     * @throws NullPointerException if {@code zone} is {@code null}
     * @since 2026-11-28
     */
    public static long maxDatabaseDateTimeMillis(java.util.TimeZone zone) {
        Objects.requireNonNull(zone, ZONE_REQUIRED_MESSAGE);
        Calendar cal = Calendar.getInstance(zone, java.util.Locale.US);
        cal.clear();
        cal.setLenient(false);
        cal.set(9999, Calendar.DECEMBER, 31, 23, 59, 59);
        return cal.getTimeInMillis();
    }

    private static String validatedProviderNo(Measurement measurement) {
        String providerNo = measurement.getProviderNo();
        if (providerNo == null) {
            return "";
        }
        if (providerNo.codePointCount(0, providerNo.length()) > PROVIDER_NO_MAX_LENGTH
                || MeasurementManager.containsDisallowedTextCharacters(providerNo, false)) {
            throw new IllegalArgumentException("Invalid measurement providerNo");
        }
        return providerNo;
    }

    /**
     * Compares all deduplication identity fields (including {@code providerNo}) exactly in Java so
     * case-insensitive or pad-space database collations (e.g. {@code utf8mb4_general_ci}) never
     * collapse distinct readings whose text differs only by letter case or trailing spaces.
     */
    private static boolean matchesReadingIdentity(
            Measurement existing, Measurement candidate) {
        return existing != null
                && Objects.equals(existing.getDemographicId(), candidate.getDemographicId())
                && Objects.equals(existing.getProviderNo(), candidate.getProviderNo())
                && Objects.equals(existing.getType(), candidate.getType())
                && Objects.equals(existing.getDataField(), candidate.getDataField())
                && Objects.equals(existing.getMeasuringInstruction(), candidate.getMeasuringInstruction())
                && Objects.equals(existing.getComments(), candidate.getComments())
                && sameTimestamp(existing.getDateObserved(), candidate.getDateObserved());
    }

    private static boolean matchesArchivedIdentity(
            MeasurementsDeleted archived, Measurement candidate,
            Map<Integer, ZoneOffset> archivedOffsets, ZoneId zone) {
        if (archived == null) {
            return false;
        }
        ZoneOffset offset = archived.getOriginalId() == null ? null : archivedOffsets.get(archived.getOriginalId());
        Date archivedObserved = restoreOffset(archived.getDateObserved(), offset, zone);
        return Objects.equals(archived.getDemographicNo(), candidate.getDemographicId())
                && Objects.equals(archived.getProviderNo(), candidate.getProviderNo())
                && Objects.equals(archived.getType(), candidate.getType())
                && Objects.equals(archived.getDataField(), candidate.getDataField())
                && Objects.equals(archived.getMeasuringInstruction(), candidate.getMeasuringInstruction())
                && Objects.equals(archived.getComments(), candidate.getComments())
                && sameTimestamp(archivedObserved, candidate.getDateObserved());
    }

    private static boolean sameTimestamp(Date existing, Date candidate) {
        if (existing == null || candidate == null) {
            return existing == candidate;
        }
        return Math.floorDiv(existing.getTime(), 1000L) == Math.floorDiv(candidate.getTime(), 1000L);
    }

    /**
     * ProgramId is not available in oscar right now but the method signature is
     * correct for when it is available.
     */
    @Override
    public List<Measurement> getMeasurementsByProgramProviderDemographicDate(LoggedInInfo loggedInInfo,
                                                                             Integer programId, String providerNo, Integer demographicId, Calendar updatedAfterThisDateExclusive,
                                                                             int itemsToReturn) {
        List<Measurement> results = measurementDao.findByProviderDemographicLastUpdateDate(providerNo, demographicId,
                updatedAfterThisDateExclusive.getTime(), itemsToReturn);

        LogAction.addLogSynchronous(loggedInInfo, "MeasurementManager.getMeasurementsByProgramProviderDemographicDate",
                "programId=" + programId + ", providerNo=" + providerNo + ", demographicId=" + demographicId
                        + ", updatedAfterThisDateExclusive=" + updatedAfterThisDateExclusive.getTime());

        return restoreOverlapOffsets(results, getDatabaseTimeZone().toZoneId(), false);
    }

    @Override
    public String getDShtml(String groupName) {

        String groupId = null;
        String propKey = null;

        groupId = findGroupId(groupName);
        propKey = "mgroup.ds.html." + groupId;

        String dsHTML = null;

        PropertyDao propertyDao = (PropertyDao) SpringUtils.getBean(PropertyDao.class);
        Property p = propertyDao.checkByName(propKey);

        if (p != null) {
            dsHTML = p.getValue();
            return MeasurementFlowSheet.getDSHTMLStream(dsHTML);
        }

        return "";
    }

    @Override
    public boolean isProperty(String prop) {
        PropertyDao propertyDao = (PropertyDao) SpringUtils.getBean(PropertyDao.class);
        Property props = propertyDao.checkByName(prop);
        if (props != null) {
            return true;
        }
        return false;
    }

    @Override
    public String findGroupId(String groupName) {
        String id = null;
        MeasurementGroupStyleDao measurementGroupStyleDao = (MeasurementGroupStyleDao) SpringUtils
                .getBean(MeasurementGroupStyleDao.class);
        List<MeasurementGroupStyle> results = measurementGroupStyleDao.findByGroupName(groupName);

        if (results.size() > 0) {
            for (MeasurementGroupStyle result : results) {
                id = result.getId().toString();
            }
        }

        return id;
    }

    @Override
    public void addMeasurementGroupDS(String groupName, String dsHTML) {
        PropertyDao propertyDao = (PropertyDao) SpringUtils.getBean(PropertyDao.class);
        String id = findGroupId(groupName);
        boolean propertyExists = isProperty("mgroup.ds.html." + id);
        if (propertyExists) {
            Property p = propertyDao.checkByName("mgroup.ds.html." + id);
            p.setValue(dsHTML);
            propertyDao.merge(p);
        } else {
            Property x = new Property();
            x.setName("mgroup.ds.html." + id);
            x.setValue(dsHTML);
            propertyDao.persist(x);
        }
    }

    @Override
    public void removeMeasurementGroupDS(String propKey) {
        PropertyDao propertyDao = (PropertyDao) SpringUtils.getBean(PropertyDao.class);
        // Every row of the key goes: property.name is not unique, and two overlapping first saves of a group's
        // decision support can leave two rows. Removing only the row checkByName reads left the other behind, so
        // the group still showed decision support after Remove (#6738). A remove that overlaps another finds
        // nothing left to delete.
        propertyDao.removeByName(propKey);
    }

}
