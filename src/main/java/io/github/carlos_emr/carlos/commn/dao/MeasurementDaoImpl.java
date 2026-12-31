/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * <p>
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 * <p>
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.commn.dao;

import java.math.BigDecimal;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.zone.ZoneOffsetTransition;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import jakarta.persistence.LockModeType;
import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;

import io.github.carlos_emr.carlos.commn.NativeSql;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementOffsets;
import io.github.carlos_emr.carlos.commn.model.MeasurementsDeleted;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import org.springframework.stereotype.Repository;

@Repository
public class MeasurementDaoImpl extends AbstractDaoImpl<Measurement> implements MeasurementDao {
    private static final String PARAM_PATIENT = "patient";

    @Override
    public Measurement findForCorrection(int patient, int id) {
        return entityManager.createQuery("select m from Measurement m where m.id = :id and m.demographicId = :patient",
                        Measurement.class)
                .setParameter("id", id).setParameter(PARAM_PATIENT, patient)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE).getSingleResultOrNull();
    }

    @Override
    public boolean isArchived(int patient, int id) {
        // Use a current read even if a caller already opened a repeatable-read snapshot.
        return !entityManager.createQuery("select d from MeasurementsDeleted d "
                        + "where d.originalId = :id and d.demographicNo = :patient",
                        MeasurementsDeleted.class)
                .setParameter("id", id).setParameter(PARAM_PATIENT, patient)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE).setMaxResults(1).getResultList().isEmpty();
    }

    @Override
    public List<MeasurementsDeleted> findArchivedForRetry(Measurement reading) {
        return entityManager.createQuery("select d from MeasurementsDeleted d "
                        + "where d.demographicNo = :patient and d.dateObserved = :observed "
                        + "and d.type = :type and d.providerNo = :provider and d.dataField = :value",
                        MeasurementsDeleted.class)
                .setParameter(PARAM_PATIENT, reading.getDemographicId()).setParameter("observed", reading.getDateObserved())
                .setParameter("type", reading.getType()).setParameter("provider", reading.getProviderNo())
                .setParameter("value", reading.getDataField()).getResultList();
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeRowDigest.Column> readCdsExportReceiptColumns() {
        return CdsExportNativeMetadataReadSupport.read(entityManager, CdsExportNativeMetadataReadSupport.Table.MEASUREMENTS_CURRENT);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public io.github.carlos_emr.carlos.commn.dto.CdsExportTableSchemaDto readCdsExportSourceSchema() {
        return CdsExportPatientTableReadSupport.schema(entityManager, CdsExportPatientTableReadSupport.Plan.MEASUREMENTS_CURRENT);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public long countCdsExportRows(int patient) {
        CdsExportPatientTableReadSupport.requireLocalMeasurementAssociations(entityManager, patient);
        return CdsExportPatientTableReadSupport.count(entityManager, CdsExportPatientTableReadSupport.Plan.MEASUREMENTS_CURRENT, patient);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.commn.dto.CdsExportRawRowDto> findCdsExportRowsAfter(int patient, Long afterId, int limit) {
        CdsExportPatientTableReadSupport.requireLocalMeasurementAssociations(entityManager, patient);
        return CdsExportPatientTableReadSupport.page(entityManager, CdsExportPatientTableReadSupport.Plan.MEASUREMENTS_CURRENT, patient, afterId, limit);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public byte[] readCdsExportValueChunk(int patient, long rowId, String column, long offset, int length) {
        CdsExportPatientTableReadSupport.requireLocalMeasurementAssociations(entityManager, patient);
        return CdsExportPatientTableReadSupport.chunk(entityManager, CdsExportPatientTableReadSupport.Plan.MEASUREMENTS_CURRENT, patient, rowId, column, offset, length);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.commn.dto.CdsExportUnlinkedLaboratoryReadingDto>
            findCdsExportUnlinkedLaboratoryReadings(int patient) {
        return CdsExportPatientTableReadSupport.unlinkedLaboratoryReadings(entityManager, patient);
    }


    public MeasurementDaoImpl() {
        super(Measurement.class);
    }

    @Override
    public void reassignLabPatient(Measurement measurement, String labNo, int demographicNo) {
        if (demographicNo <= 0 || measurement == null || !entityManager.contains(measurement)) {
            throw new IllegalArgumentException("A managed lab measurement and valid patient are required");
        }
        // Measurement's lifecycle callback intentionally prohibits editing clinical values.
        // This constrained correction changes only ownership, never values or annotations.
        // Keep the source subquery uncorrelated: Hibernate 7.4 wraps it in a derived
        // table for MySQL, where MariaDB cannot resolve an outer UPDATE alias (#5399).
        int changed = entityManager.createQuery("update Measurement m set m.demographicId=:patient "
                + "where m.id=:id and m.demographicId=:previous and m.id in "
                + "(select e.measurementId from MeasurementsExt e "
                + "where e.keyVal='lab_no' and e.val=:lab)")
                .setParameter(PARAM_PATIENT, demographicNo).setParameter("id", measurement.getId())
                .setParameter("previous", measurement.getDemographicId()).setParameter("lab", labNo)
                .executeUpdate();
        if (changed != 1) throw new IllegalStateException("Lab measurement ownership changed during correction");
        entityManager.refresh(measurement);
    }

    @Override
    public List<Measurement> findByDemographicIdUpdatedAfterDate(Integer demographicId, Date updatedAfterThisDate) {

        // using create date since this object is not updateable
        String sqlCommand = "select x from Measurement x where x.demographicId=?1 and x.createDate>?2";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, demographicId);
        query.setParameter(2, updatedAfterThisDate);

        List<Measurement> results = query.getResultList();

        return (results);
    }

    /**
     * @return results ordered by createDate
     */
    @Override
    @org.springframework.transaction.annotation.Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public void awaitMeasurementEntries() {
        // REST writers take a shared lock on their configured type before sampling entry time.
        // This locking read precedes the first consistent read of the repeatable-read snapshot.
        entityManager.createQuery("select t.id from MeasurementType t order by t.id", Integer.class)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getResultList();
    }

    @Override
    public List<Measurement> findByCreateDateAndId(Date after, int afterId, int limit) {
        var query = entityManager.createQuery("""
                select x from Measurement x
                where x.createDate > :after
                  or (x.createDate = :after and x.id > :afterId)
                order by x.createDate, x.id
                """, Measurement.class);
        query.setParameter("after", after);
        query.setParameter("afterId", afterId);
        setLimit(query, limit);
        return query.getResultList();
    }

    @Override
    public List<Measurement> findByCreateDate(Date updatedAfterThisDateExclusive, int itemsToReturn) {
        // Entity name hardcoded to break CodeQL taint flow from modelClass.getSimpleName().
        // Update this literal if the Measurement entity is ever renamed.
        String sqlCommand = "select x from Measurement x where x.createDate>?1 order by x.createDate";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, updatedAfterThisDateExclusive);
        setLimit(query, itemsToReturn);

        @SuppressWarnings("unchecked")
        List<Measurement> results = query.getResultList();
        return (results);
    }

    // for integrator
    @Override
    public List<Integer> findDemographicIdsUpdatedAfterDate(Date updatedAfterThisDate) {

        String sqlCommand = "select x.demographicId from Measurement x where x.createDate>?1";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, updatedAfterThisDate);

        @SuppressWarnings("unchecked")
        List<Integer> results = query.getResultList();

        return (results);
    }

    @Override
    public List<Measurement> findMatching(Measurement measurement) {

        String sqlCommand = "select x from Measurement x where x.demographicId=?1 and x.dataField=?2 and x.measuringInstruction=?3 and x.comments=?4 and x.dateObserved=?5 and x.type=?6";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, measurement.getDemographicId());
        query.setParameter(2, measurement.getDataField());
        query.setParameter(3, measurement.getMeasuringInstruction());
        query.setParameter(4, measurement.getComments());
        query.setParameter(5, measurement.getDateObserved());
        query.setParameter(6, measurement.getType());

        List<Measurement> results = query.getResultList();

        return results;
    }

    @Override
    public List<Measurement> findByDemographicNo(Integer demographicNo) {
        String sqlCommand = "select x from Measurement x where x.demographicId = ?1";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, demographicNo);

        List<Measurement> results = query.getResultList();

        return results;
    }

    @Override
    public List<Measurement> findByDemographicNoAndType(Integer demographicNo, String type) {
        String sqlCommand = "select x from Measurement x where x.demographicId = ?1 and x.type=?2";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, demographicNo);
        query.setParameter(2, type);

        List<Measurement> results = query.getResultList();

        return results;
    }

    @Override
    public Measurement findLatestByDemographicNoAndType(int demographicNo, String type) {
        List<Measurement> ms = findByDemographicNoAndType(demographicNo, type);
        if (ms.size() == 0)
            return null;
        Collections.sort(ms, Measurement.DateObservedComparator);
        return ms.get(ms.size() - 1);

    }

    @Override
    public List<Measurement> findByAppointmentNo(Integer appointmentNo) {
        String sqlCommand = "select x from Measurement x where x.appointmentNo = ?1";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, appointmentNo);

        List<Measurement> results = query.getResultList();

        return results;
    }

    @Override
    public List<Measurement> findByAppointmentNoAndType(Integer appointmentNo, String type) {
        String sqlCommand = "select x from Measurement x where x.appointmentNo = ?1 and x.type = ?2";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, appointmentNo);
        query.setParameter(2, type);

        List<Measurement> results = query.getResultList();

        return results;
    }

    @Override
    public Measurement findLatestByAppointmentNoAndType(int appointmentNo, String type) {
        List<Measurement> ms = findByAppointmentNoAndType(appointmentNo, type);
        if (ms.size() == 0)
            return null;
        Collections.sort(ms, Measurement.DateObservedComparator);
        return ms.get(ms.size() - 1);

    }

    @Override
    public List<Measurement> findByDemographicIdObservedDate(Integer demographicId, Date startDate, Date endDate) {
        String sqlCommand = "select x from Measurement x where x.demographicId=?1 and x.type!='' and x.dateObserved >?2 and x.dateObserved <?3 order by x.dateObserved desc, x.createDate desc";
        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, demographicId);
        query.setParameter(2, startDate);
        query.setParameter(3, endDate);

        List<Measurement> results = query.getResultList();

        return (results);
    }

    @Override
    public List<Measurement> findByDemographicId(Integer demographicId) {
        String sqlCommand = "select x from Measurement x where x.demographicId=?1 and x.type!='' order by x.dateObserved desc";
        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, demographicId);

        List<Measurement> results = query.getResultList();

        return (results);
    }

    /**
     * Finds be
     *
     * @param criteria
     * @return list of measurements
     */

    @Override
    public List<Measurement> find(SearchCriteria criteria) {
        StringBuilder jpql = new StringBuilder("select m FROM Measurement m");
        boolean hasWhere = false;

        if (criteria.getDemographicNo() != null) {
            jpql.append(hasWhere ? " AND " : " WHERE ");
            jpql.append("m.demographicId = :demographicNo");
            hasWhere = true;
        }

        if (criteria.getType() != null) {
            jpql.append(hasWhere ? " AND " : " WHERE ");
            jpql.append("m.type = :type");
            hasWhere = true;
        }

        if (criteria.getDataField() != null) {
            jpql.append(hasWhere ? " AND " : " WHERE ");
            jpql.append("m.dataField = :dataField");
            hasWhere = true;
        }

        if (criteria.getMeasuringInstrc() != null) {
            jpql.append(hasWhere ? " AND " : " WHERE ");
            jpql.append("m.measuringInstruction = :measuringInstrc");
            hasWhere = true;
        }

        if (criteria.getComments() != null) {
            jpql.append(hasWhere ? " AND " : " WHERE ");
            jpql.append("m.comments = :comments");
            hasWhere = true;
        }

        if (criteria.getDateObserved() != null) {
            jpql.append(hasWhere ? " AND " : " WHERE ");
            jpql.append("m.dateObserved = :dateObserved");
            hasWhere = true;
        }

        Query query = entityManager.createQuery(jpql.toString());
        if (criteria.getDemographicNo() != null) {
            query.setParameter("demographicNo", criteria.getDemographicNo());
        }
        if (criteria.getType() != null) {
            query.setParameter("type", criteria.getType());
        }
        if (criteria.getDataField() != null) {
            query.setParameter("dataField", criteria.getDataField());
        }
        if (criteria.getMeasuringInstrc() != null) {
            query.setParameter("measuringInstrc", criteria.getMeasuringInstrc());
        }
        if (criteria.getComments() != null) {
            query.setParameter("comments", criteria.getComments());
        }
        if (criteria.getDateObserved() != null) {
            query.setParameter("dateObserved", criteria.getDateObserved());
        }

        return query.getResultList();
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public List<Measurement> findForDeduplication(Measurement candidate) {
        java.util.Objects.requireNonNull(candidate, "candidate must not be null");
        verifyActiveReadCommittedTransaction();
        jakarta.persistence.TypedQuery<Measurement> query = entityManager.createQuery(
                buildDeduplicationJpql(candidate), Measurement.class);
        bindDeduplicationParameters(query, candidate);
        // The patient lock serializes creates. A lab rematch updates the measurement itself.
        query.setLockMode(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        List<Measurement> rawResults = query.getResultList();
        List<Measurement> verified = new ArrayList<>(rawResults.size());
        for (Measurement existing : rawResults) {
            Measurement resolved = verifyCandidateDemographic(existing, candidate.getDemographicId());
            if (resolved != null) {
                verified.add(resolved);
            }
        }
        return verified;
    }

    private static final String SQL_AND = " AND ";

    private static String buildDeduplicationJpql(Measurement candidate) {
        StringBuilder jpql = new StringBuilder("SELECT m FROM Measurement m WHERE ");
        jpql.append(candidate.getDemographicId() == null
                ? "m.demographicId IS NULL" : "m.demographicId = :demographicNo");
        jpql.append(SQL_AND).append(candidate.getProviderNo() == null
                ? "m.providerNo IS NULL" : "m.providerNo = :providerNo");
        jpql.append(SQL_AND).append(candidate.getType() == null ? "m.type IS NULL" : "m.type = :type");
        jpql.append(SQL_AND).append(candidate.getDataField() == null
                ? "m.dataField IS NULL" : "m.dataField = :dataField");
        jpql.append(SQL_AND).append(candidate.getMeasuringInstruction() == null
                ? "m.measuringInstruction IS NULL" : "m.measuringInstruction = :measuringInstrc");
        jpql.append(SQL_AND).append(candidate.getComments() == null
                ? "m.comments IS NULL" : "m.comments = :comments");
        jpql.append(SQL_AND).append(candidate.getDateObserved() == null
                ? "m.dateObserved IS NULL" : "m.dateObserved = :dateObserved");
        jpql.append(" ORDER BY m.id ASC");
        return jpql.toString();
    }

    private static void bindDeduplicationParameters(
            jakarta.persistence.TypedQuery<Measurement> query, Measurement candidate) {
        if (candidate.getDemographicId() != null) {
            query.setParameter("demographicNo", candidate.getDemographicId());
        }
        if (candidate.getProviderNo() != null) {
            query.setParameter("providerNo", candidate.getProviderNo());
        }
        if (candidate.getType() != null) {
            query.setParameter("type", candidate.getType());
        }
        if (candidate.getDataField() != null) {
            query.setParameter("dataField", candidate.getDataField());
        }
        if (candidate.getMeasuringInstruction() != null) {
            query.setParameter("measuringInstrc", candidate.getMeasuringInstruction());
        }
        if (candidate.getComments() != null) {
            query.setParameter("comments", candidate.getComments());
        }
        if (candidate.getDateObserved() != null) {
            query.setParameter("dateObserved", candidate.getDateObserved());
        }
    }

    private Measurement verifyCandidateDemographic(Measurement existing, Integer expectedDemographicId) {
        if (existing == null) {
            return null;
        }
        if (java.util.Objects.equals(existing.getDemographicId(), expectedDemographicId)) {
            return existing;
        }
        // Evict stale 1st-level cache state (e.g. after bulk JPQL reassignLabPatient) and reload by PK.
        // Using detach + find instead of refresh avoids EntityNotFoundException / rollbackOnly if the
        // row was concurrently deleted, and drops the row if it was reassigned again to another patient.
        Integer existingId = existing.getId();
        entityManager.detach(existing);
        Measurement reloaded = existingId == null ? null : entityManager.find(Measurement.class, existingId);
        return (reloaded != null && java.util.Objects.equals(reloaded.getDemographicId(), expectedDemographicId))
                ? reloaded : null;
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.SUPPORTS)
    public java.util.TimeZone getDatabaseTimeZone() {
        return resolveDatabaseTimeZone();
    }

    private java.util.TimeZone resolveDatabaseTimeZone() {
        if (entityManager == null) {
            return java.util.TimeZone.getDefault();
        }
        jakarta.persistence.EntityManagerFactory factory = entityManager.getEntityManagerFactory();
        if (factory != null) {
            java.util.TimeZone configured = configuredHibernateTimeZone(factory.getProperties());
            if (configured != null) {
                return configured;
            }
        }
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()) {
            return entityManager.unwrap(org.hibernate.Session.class)
                    .doReturningWork(MeasurementDaoImpl::resolveJdbcTimeZone);
        }
        if (factory != null) {
            try (jakarta.persistence.EntityManager probe = factory.createEntityManager()) {
                return probe.unwrap(org.hibernate.Session.class)
                        .doReturningWork(MeasurementDaoImpl::resolveJdbcTimeZone);
            }
        }
        return java.util.TimeZone.getDefault();
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public void assertDeduplicationTransactionIsolation() {
        verifyActiveReadCommittedTransaction();
    }

    private void verifyActiveReadCommittedTransaction() {
        if (!org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new org.springframework.transaction.IllegalTransactionStateException(
                    "Measurement deduplication requires an active transaction");
        }
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
            throw new org.springframework.transaction.IllegalTransactionStateException(
                    "Measurement deduplication requires a read-write transaction");
        }
        Integer springIsolation = org.springframework.transaction.support.TransactionSynchronizationManager
                .getCurrentTransactionIsolationLevel();
        if (springIsolation != null
                && springIsolation != org.springframework.transaction.TransactionDefinition.ISOLATION_DEFAULT
                && springIsolation != org.springframework.transaction.TransactionDefinition.ISOLATION_READ_COMMITTED) {
            throw new org.springframework.transaction.IllegalTransactionStateException(
                    "Measurement deduplication requires READ_COMMITTED transaction isolation");
        }
        if (entityManager == null || !entityManager.isJoinedToTransaction()) {
            throw new org.springframework.transaction.IllegalTransactionStateException(
                    "Measurement deduplication requires a transaction-joined EntityManager");
        }
        entityManager.unwrap(org.hibernate.Session.class).doWork(connection -> {
            if (connection.getAutoCommit()) {
                throw new org.springframework.transaction.IllegalTransactionStateException(
                        "Measurement deduplication requires non-autocommit JDBC execution");
            }
            if (connection.isReadOnly()) {
                throw new org.springframework.transaction.IllegalTransactionStateException(
                        "Measurement deduplication requires a read-write JDBC connection");
            }
            int jdbcIsolation = connection.getTransactionIsolation();
            if (jdbcIsolation != java.sql.Connection.TRANSACTION_READ_COMMITTED) {
                throw new org.springframework.transaction.IllegalTransactionStateException(
                        "Measurement deduplication requires READ_COMMITTED JDBC isolation, got " + jdbcIsolation);
            }
        });
    }

    static java.util.TimeZone configuredHibernateTimeZone(java.util.Map<String, Object> properties) {
        if (properties == null) {
            return null;
        }
        Object raw = properties.get("hibernate.jdbc.time_zone");
        if (raw instanceof java.util.TimeZone tz) {
            return (java.util.TimeZone) tz.clone();
        }
        if (raw instanceof java.time.ZoneId zoneId) {
            return java.util.TimeZone.getTimeZone(zoneId);
        }
        if (raw instanceof String text && !text.isBlank()) {
            return java.util.TimeZone.getTimeZone(java.time.ZoneId.of(text.trim(), java.time.ZoneId.SHORT_IDS));
        }
        return null;
    }

    static java.util.TimeZone resolveJdbcTimeZone(java.sql.Connection connection) throws java.sql.SQLException {
        if (connection == null) {
            return java.util.TimeZone.getDefault();
        }
        if (connection.isWrapperFor(org.mariadb.jdbc.Connection.class)) {
            org.mariadb.jdbc.Connection maria = connection.unwrap(org.mariadb.jdbc.Connection.class);
            if (maria.getContext().getConf().preserveInstants()
                    && maria.getContext().getConnectionTimeZone() != null) {
                return (java.util.TimeZone) maria.getContext().getConnectionTimeZone().clone();
            }
            return java.util.TimeZone.getDefault();
        }
        // When CdsJdbcAdmissionGuard wraps the connection (cds.import.maintenanceGuardEnabled=true),
        // isWrapperFor(org.mariadb.jdbc.Connection.class) returns false by design, while
        // DatabaseMetaData.getURL() exposes Connector/J's Configuration.buildUrl(conf, true) string
        // (which omits boolean options matching Connector/J defaults such as preserveInstants=false
        // and emits IPv6 HostAddress values without RFC 2732 brackets). Re-parsing only the query/options
        // against a synthetic loopback host preserves exact Connector/J option semantics across IPv4/IPv6.
        java.sql.DatabaseMetaData metaData = connection.getMetaData();
        String url = metaData == null ? null : metaData.getURL();
        if (url != null && io.github.carlos_emr.carlos.utility.MariaDbJdbcCompatibility.isMariaDbUrl(url)) {
            return resolveMariaDbUrlTimeZone(connection, url);
        }
        return java.util.TimeZone.getDefault();
    }

    private static java.util.TimeZone resolveMariaDbUrlTimeZone(java.sql.Connection connection, String url)
            throws java.sql.SQLException {
        org.mariadb.jdbc.Configuration conf = parseMariaDbConfiguration(url);
        if (!conf.preserveInstants()) {
            return java.util.TimeZone.getDefault();
        }
        String tzSetting = conf.connectionTimeZone();
        if (tzSetting == null || tzSetting.isBlank() || equalsAsciiIgnoreCase("LOCAL", tzSetting.trim())) {
            return java.util.TimeZone.getDefault();
        }
        if (equalsAsciiIgnoreCase("SERVER", tzSetting.trim())) {
            return queryMariaDbSessionTimeZone(connection);
        }
        return parseTimeZoneId(tzSetting.trim());
    }

    private static org.mariadb.jdbc.Configuration parseMariaDbConfiguration(String url) throws java.sql.SQLException {
        if (url.startsWith("jdbc:mysql:")) {
            var settings = io.github.carlos_emr.carlos.utility.MariaDbJdbcCompatibility.settings(
                    url, new java.util.Properties());
            return org.mariadb.jdbc.Configuration.parse("jdbc:mariadb://127.0.0.1/", settings.properties());
        }
        int queryIndex = url.indexOf('?');
        String syntheticUrl = "jdbc:mariadb://127.0.0.1/" + (queryIndex >= 0 ? url.substring(queryIndex) : "");
        return org.mariadb.jdbc.Configuration.parse(syntheticUrl);
    }

    private static java.util.TimeZone queryMariaDbSessionTimeZone(java.sql.Connection connection)
            throws java.sql.SQLException {
        String candidate = null;
        try (java.sql.PreparedStatement ps = connection.prepareStatement(
                "SELECT @@session.time_zone, @@system_time_zone");
             java.sql.ResultSet rs = ps.executeQuery()) {
            if (rs.next()) {
                String sessionTz = rs.getString(1);
                String systemTz = rs.getString(2);
                candidate = (sessionTz == null || equalsAsciiIgnoreCase("SYSTEM", sessionTz.trim()))
                        ? systemTz : sessionTz;
            }
        }
        // Resolved after the statement is closed, so the resources have one exit path.
        return candidate == null || candidate.isBlank()
                ? java.util.TimeZone.getDefault() : parseTimeZoneId(candidate.trim());
    }

    /**
     * ASCII-only case-insensitive match against an upper-case ASCII keyword ({@code LOCAL}, {@code SERVER},
     * {@code SYSTEM}). Only {@code a}-{@code z} fold, so a non-ASCII letter that Unicode upper-cases to an ASCII
     * one (such as U+017F, long s) never matches a keyword. Callers pass a non-null, trimmed candidate.
     */
    private static boolean equalsAsciiIgnoreCase(String upperAsciiKeyword, String candidate) {
        if (upperAsciiKeyword.length() != candidate.length()) {
            return false;
        }
        for (int i = 0; i < upperAsciiKeyword.length(); i++) {
            char c = candidate.charAt(i);
            if (c >= 'a' && c <= 'z') {
                c = (char) (c - ('a' - 'A'));
            }
            if (upperAsciiKeyword.charAt(i) != c) {
                return false;
            }
        }
        return true;
    }

    private static java.util.TimeZone parseTimeZoneId(String rawId) {
        try {
            return java.util.TimeZone.getTimeZone(
                    java.time.ZoneId.of(rawId, java.time.ZoneId.SHORT_IDS).normalized());
        } catch (java.time.DateTimeException _) {
            return java.util.TimeZone.getDefault();
        }
    }

    /**
     * Criteria for measurement search.
     */

    public static class SearchCriteria {

        private Integer demographicNo;
        private String type;
        private String dataField;
        private String measuringInstrc;
        private String comments;
        private Date dateObserved;

        public SearchCriteria() {
        }

        public SearchCriteria(Integer demographicNo, String type, String dataField, String measuringInstrc,
                              String comments, Date dateObserved) {
            super();
            this.demographicNo = demographicNo;
            this.type = type;
            this.dataField = dataField;
            this.measuringInstrc = measuringInstrc;
            this.comments = comments;
            this.dateObserved = dateObserved;
        }

        public Integer getDemographicNo() {
            return demographicNo;
        }

        public void setDemographicNo(String demographicNo) {
            setDemographicNo(Integer.parseInt(demographicNo));
        }

        public void setDemographicNo(Integer demographicNo) {
            this.demographicNo = demographicNo;
        }

        public String getType() {
            return type;
        }

        public void setType(String type) {
            this.type = type;
        }

        public String getDataField() {
            return dataField;
        }

        public void setDataField(String dataField) {
            this.dataField = dataField;
        }

        public String getMeasuringInstrc() {
            return measuringInstrc;
        }

        public void setMeasuringInstrc(String measuringInstrc) {
            this.measuringInstrc = measuringInstrc;
        }

        public String getComments() {
            return comments;
        }

        public void setComments(String comments) {
            this.comments = comments;
        }

        public Date getDateObserved() {
            return dateObserved;
        }

        public void setDateObserved(Date dateObserved) {
            this.dateObserved = dateObserved;
        }
    }

    /**
     * Looks up measurement information based on the demographic id, type and
     * instructions.
     *
     * @param demographicId ID of the demographic record
     * @param type          Type of the measurement
     * @param instructions  Measurement instructions
     * @return Returns the measurements found
     */

    @Override
    public List<Measurement> findByIdTypeAndInstruction(Integer demographicId, String type, String instructions) {
        Query query = entityManager.createQuery(
                "FROM Measurement m WHERE m.demographicId = ?1 AND m.type = ?2 AND m.measuringInstruction = ?3 ORDER BY m.createDate DESC");
        query.setParameter(1, demographicId);
        query.setParameter(2, type);
        query.setParameter(3, instructions);
        query.setMaxResults(1);
        return query.getResultList();
    }

    @Override
    public HashMap<String, Measurement> getMeasurements(Integer demographicNo, String[] types) {
        HashMap<String, Measurement> map = new HashMap<String, Measurement>();
        String queryStr = "select m from Measurement m WHERE m.demographicId = ?1 AND m.type IN (?2) ORDER BY m.type,m.dateObserved";
        Query query = entityManager.createQuery(queryStr);
        query.setParameter(1, demographicNo);
        List<String> lst = new ArrayList<String>();
        for (int x = 0; x < types.length; x++) {
            lst.add(types[x]);
        }
        query.setParameter(2, lst);

        List<Measurement> results = query.getResultList();

        for (Measurement m : results) {
            map.put(m.getType(), m);
        }
        return map;
    }

    @Override
    public Set<Integer> getAppointmentNosByDemographicNoAndType(int demographicNo, String type, Date startDate,
                                                                Date endDate) {
        Map<Integer, Boolean> results = new HashMap<Integer, Boolean>();

        String queryStr = "select m from  Measurement m WHERE m.demographicId = ?1 and m.type=?2 and m.dateObserved>=?3 and m.dateObserved<=?4 ORDER BY m.dateObserved DESC";
        Query query = entityManager.createQuery(queryStr);
        query.setParameter(1, demographicNo);
        query.setParameter(2, type);
        query.setParameter(3, startDate);
        query.setParameter(4, endDate);

        List<Measurement> rs = query.getResultList();
        for (Measurement m : rs) {
            results.put(m.getAppointmentNo(), true);
        }

        return results.keySet();
    }

    @Override
    public HashMap<String, Measurement> getMeasurementsPriorToDate(Integer demographicNo, Date d) {
        String queryStr = "select m From Measurement m WHERE m.demographicId = ?1 AND m.dateObserved <= ?2";
        Query query = entityManager.createQuery(queryStr);
        query.setParameter(1, demographicNo);
        query.setParameter(2, d);

        List<Measurement> rs = query.getResultList();

        HashMap<String, Measurement> map = new HashMap<String, Measurement>();

        for (Measurement m : rs) {
            map.put(m.getType(), m);
        }

        return map;
    }

    @Override
    public List<Date> getDatesForMeasurements(Integer demographicNo, String[] types) {
        List<String> lst = new ArrayList<String>();

        for (String type : types) {
            lst.add(type);
        }

        String queryStr = "SELECT DISTINCT m.dateObserved FROM Measurement m WHERE m.demographicId = ?1 AND m.type IN (?2) ORDER BY m.dateObserved DESC";

        Query query = entityManager.createQuery(queryStr);
        query.setParameter(1, demographicNo);
        query.setParameter(2, lst);

        List<Date> results = query.getResultList();

        return results;
    }

    /**
     * Finds abnormal measurements for the specified patient
     *
     * @param demoNo    Patient ID
     * @param loincCode LOINC Code
     * @return Returns a list of tuples containing record data, observation date,
     * lab no, abnormal value.
     */

    @Override
    public List<Object[]> findMeasurementsByDemographicIdAndLocationCode(Integer demoNo, String loincCode) {
        String sql = "SELECT m.dataField, m.dateObserved, e1.val, e3.val "
                + "FROM Measurement m, MeasurementsExt e1, MeasurementsExt e2, MeasurementsExt e3, MeasurementMap mm "
                + "WHERE m.id = e1.measurementId " + "AND e1.keyVal = 'lab_no' " + "AND m.id = e2.measurementId "
                + "AND e2.keyVal = 'identifier' " + "AND m.id = e3.measurementId " + "AND e3.keyVal = 'abnormal' "
                + "AND e2.val = mm.identCode " + "AND mm.loincCode = ?1" + "AND m.demographicId = ?2"
                + "ORDER BY m.dateObserved DESC";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, loincCode);
        query.setParameter(2, demoNo);
        return query.getResultList();
    }

    @Override
    public List<Object[]> findMeasurementsWithIdentifiersByDemographicIdAndLocationCode(Integer demoNo,
                                                                                        String loincCode) {
        String sql = "SELECT m.dataField, m.dateObserved, e1.val, e3.val, e4.val "
                + "FROM Measurement m, MeasurementsExt e1, MeasurementsExt e2, MeasurementsExt e3, MeasurementsExt e4, MeasurementMap mm "
                + "WHERE m.id = e1.measurementId " + "AND e1.keyVal = 'lab_no' " + "AND m.id = e2.measurementId "
                + "AND e2.keyVal='identifier'" + "AND m.id = e4.measurementId " + "AND e4.keyVal='identifier' "
                + "AND m.id = e3.measurementId " + "AND e3.keyVal='abnormal' " + "AND e2.val = mm.identCode "
                + "AND mm.loincCode = ?1" + "AND m.demographicId = ?2" + "ORDER BY m.dateObserved DESC";

        Query query = entityManager.createQuery(sql);
        query.setParameter(1, loincCode);
        query.setParameter(2, demoNo);
        return query.getResultList();

    }

    @Override
    public List<Object> findLabNumbers(Integer demoNo, String identCode) {
        String sql = "SELECT DISTINCT e2.val FROM Measurement m, MeasurementsExt e1, MeasurementsExt e2 "
                + "WHERE m.id = e1.measurementId " + "AND e1.keyVal = 'identifier' " + "AND m.id = e2.measurementId "
                + "AND e2.keyVal = 'lab_no' " + "AND e1.val= ?1" + "AND m.demographicId = ?2";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, identCode);
        query.setParameter(2, demoNo);
        return query.getResultList();
    }

    @Override
    public Measurement findLastEntered(Integer demo, String type) {
        TypedQuery<Measurement> query = createQuery("ms", "ms.demographicId = ?1 AND ms.type = ?2 ORDER BY ms.createDate DESC");
        query.setParameter(1, demo);
        query.setParameter(2, type);
        return getSingleResultOrNull(query);
    }

    @Override
    public List<MeasurementType> findMeasurementsTypes(Integer demoNo) {
        String sql = "select mt.* from measurementType AS mt LEFT JOIN measurementType AS mt2 on (mt.type = mt2.type AND mt.id < mt2.id) LEFT JOIN measurements as m ON m.type = mt.type WHERE mt2.id is null and m.demographicNo = ?1 group by mt.type order by mt.id DESC";
        Query query = entityManager.createNativeQuery(sql, MeasurementType.class);
        query.setParameter(1, demoNo);
        return query.getResultList();
    }

    @Override
    public List<Object[]> findMeasurementsAndProviders(Integer measurementId) {
        String sql = "SELECT m, mt, p FROM Measurement m, MeasurementType mt, Provider p WHERE m.providerNo = p.providerNo AND m.id = ?1 AND m.type = mt.type";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, measurementId);
        return query.getResultList();
    }

    @Override
    public List<Object[]> findMeasurementsAndProvidersByType(String type, Integer demographicNo) {
        String sql = "SELECT m, p, mt FROM Measurement m, Provider p, MeasurementType mt WHERE m.providerNo = p.providerNo AND m.type = mt.type AND m.type = ?1 AND m.demographicId = ?2";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, type);
        query.setParameter(2, demographicNo);
        return query.getResultList();
    }

    @Override
    public Object[] findMeasurementsAndProvidersByDemoAndType(Integer demographicNo, String type) {
        String sql = "SELECT m, p, mt FROM Measurement m, Provider p, MeasurementType mt WHERE m.demographicId = ?1 AND m.type = ?2 AND (m.providerNo = p.providerNo OR m.providerNo = '0') AND m.type = mt.type GROUP BY m.id ORDER BY m.dateObserved DESC, m.createDate DESC";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, demographicNo);
        query.setParameter(2, type);
        query.setMaxResults(1);

        List<Object[]> result = query.getResultList();
        if (result.isEmpty()) {
            return null;
        }
        return result.get(0);
    }

    @Override
    public List<Measurement> findByValue(String key, String value) {
        Query q = entityManager.createQuery("SELECT m FROM Measurement m, MeasurementsExt e "
                + "WHERE m.id = e.measurementId " + "AND e.keyVal = ?1 " + "AND e.val = ?2");
        q.setParameter(1, key);
        q.setParameter(2, value);
        return q.getResultList();
    }

    @Override
    public List<Object> findObservationDatesByDemographicNoTypeAndMeasuringInstruction(Integer demo, String type,
                                                                                       String mInstrc) {
        String sql = "SELECT DISTINCT m.dateObserved FROM Measurement m " + "WHERE m.demographicId = ?1 "
                + "AND m.type = ?2 " + "AND m.measuringInstruction = ?3 " + "ORDER BY m.dateObserved";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, demo);
        query.setParameter(2, type);
        query.setParameter(3, mInstrc);
        return query.getResultList();
    }

    @Override
    public List<Date> findByDemographicNoTypeAndMeasuringInstruction(Integer demo, String type, String mInstrc) {
        String sql = "SELECT m.dateObserved FROM Measurement m " + "WHERE m.demographicId = ?1"
                + "AND m.type = ?2" + "AND m.measuringInstruction = ?3" + "ORDER BY m.dateObserved";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, demo);
        query.setParameter(2, type);
        query.setParameter(3, mInstrc);
        return query.getResultList();
    }

    @Override
    public Measurement findByDemographicNoTypeAndDate(Integer demo, String type, java.util.Date date) {
        String sql = "FROM Measurement m WHERE m.demographicId = ?1" + "AND m.type = ?2"
                + "AND m.dateObserved = ?3" + "ORDER BY m.createDate DESC";
        Query query = entityManager.createQuery(sql);
        query.setMaxResults(1);
        query.setParameter(1, demo);
        query.setParameter(2, type);
        query.setParameter(3, date);
        return getSingleResultOrNull(query);
    }

    @Override
    public List<Measurement> findByDemoNoTypeDateAndMeasuringInstruction(Integer demoNo, Date from, Date to,
                                                                         String type, String instruction) {
        TypedQuery<Measurement> query = createQuery("m", "m.dateObserved >= ?1 AND m.dateObserved <= ?2 AND m.type = ?3"
                + "AND m.measuringInstruction = ?4 AND m.demographicId = ?5");
        query.setParameter(1, from);
        query.setParameter(2, to);
        query.setParameter(3, type);
        query.setParameter(4, instruction);
        query.setParameter(5, demoNo);
        return query.getResultList();
    }

    @Override
    public List<Object[]> findLastEntered(Date from, Date to, String measurementType, String mInstrc) {
        TypedQuery<Object[]> query = createQuery("SELECT m.demographicId, max(m.createDate)", "m",
                "m.dateObserved >= ?1 AND m.dateObserved <= ?2 AND m.type = ?3 AND m.measuringInstruction = ?4 group by m.demographicId", Object[].class);
        query.setParameter(1, from);
        query.setParameter(2, to);
        query.setParameter(3, measurementType);
        query.setParameter(4, mInstrc);
        return query.getResultList();
    }

    @Override
    public List<Measurement> findByDemographicNoTypeAndDate(Integer demographicNo, Date createDate,
                                                            String measurementType, String mInstrc) {
        String sql = "FROM Measurement m " + "WHERE m.createDate = ?1"
                + "AND m.demographicId = ?2" + "AND m.type = ?3"
                + "AND m.measuringInstruction = ?4";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, createDate);
        query.setParameter(2, demographicNo);
        query.setParameter(3, measurementType);
        query.setParameter(4, mInstrc);
        return query.getResultList();
    }

    @NativeSql("measurements")
    @Override
    public List<Object[]> findByDemoNoDateTypeMeasuringInstrAndDataField(Integer demographicNo, Date dateEntered,
                                                                         String measurementType, String mInstrc, String upper, String lower) {
        String sql = "SELECT dataField FROM measurements " + "WHERE dateEntered = ?1"
                + " AND demographicNo = ?2" + " AND type = ?3"
                + " AND measuringInstruction = ?4" + " AND dataField < ?5" + " AND dataField > ?6";
        Query query = entityManager.createNativeQuery(sql);
        query.setParameter(1, dateEntered);
        query.setParameter(2, demographicNo);
        query.setParameter(3, measurementType);
        query.setParameter(4, mInstrc);
        query.setParameter(5, new BigDecimal(upper.trim()));
        query.setParameter(6, new BigDecimal(lower.trim()));
        return query.getResultList();
    }

    @Override
    public List<Object[]> findLastEntered(Date from, Date to, String measurementType) {
        TypedQuery<Object[]> query = createQuery("SELECT m.demographicId, MAX(m.createDate)", "m",
                "m.dateObserved >= ?1 AND m.dateObserved <= ?2 AND m.type = ?3 GROUP BY m.demographicId", Object[].class);
        query.setParameter(1, from);
        query.setParameter(2, to);
        query.setParameter(3, measurementType);
        return query.getResultList();
    }

    @Override
    public List<Measurement> findByDemoNoDateAndType(Integer demoNo, Date createDate, String type) {
        TypedQuery<Measurement> query = createQuery("m", "m.createDate = ?1 AND m.demographicId = ?2 AND m.type = ?3");
        query.setParameter(1, createDate);
        query.setParameter(2, demoNo);
        query.setParameter(3, type);
        return query.getResultList();
    }

    @NativeSql("measurements")
    @Override
    public List<Object[]> findByDemoNoDateTypeAndDataField(Integer demographicNo, Date dateEntered, String type,
                                                           String upper, String lower) {
        String sql = "SELECT dataField FROM measurements WHERE dateEntered = ?1"
                + " AND demographicNo = ?2" + " AND type = ?3" + " AND dataField < ?4"
                + " AND dataField > ?5";
        Query query = entityManager.createNativeQuery(sql);
        query.setParameter(1, dateEntered);
        query.setParameter(2, demographicNo);
        query.setParameter(3, type);
        query.setParameter(4, new BigDecimal(upper.trim()));
        query.setParameter(5, new BigDecimal(lower.trim()));
        return query.getResultList();
    }

    @Override
    public Map<String, List<String>> findDistinctMeasuringInstructionsByTypes(Collection<String> types) {
        Map<String, List<String>> byType = new HashMap<>();
        if (types == null || types.isEmpty()) {
            return byType;
        }
        TypedQuery<Object[]> query = createQuery("SELECT DISTINCT m.type, m.measuringInstruction", "m", "m.type IN (?1)", Object[].class);
        query.setParameter(1, types);
        for (Object[] row : query.getResultList()) {
            byType.computeIfAbsent((String) row[0], k -> new ArrayList<>()).add((String) row[1]);
        }
        return byType;
    }

    @Override
    public List<Integer> findByCreateDate(Date from, Date toExclusive) {
        // Half-open [from, toExclusive): createDate is a timestamp, so an inclusive "<= end-date midnight"
        // bound dropped every measurement entered during the report's end date (#4549).
        TypedQuery<Integer> query = createQuery("SELECT DISTINCT m.demographicId", "m",
                "m.createDate >= ?1 AND m.createDate < ?2", Integer.class);
        query.setParameter(1, from);
        query.setParameter(2, toExclusive);
        return query.getResultList();
    }

    @Override
    public List<Measurement> findHistoryPage(Integer demographicId, String type, int offset, int limit) {
        List<Measurement> page = entityManager.createQuery("select m from Measurement m where m.demographicId = :patient and m.type = :type "
                        + "order by m.dateObserved desc, m.createDate desc, m.id desc", Measurement.class)
                .setParameter(PARAM_PATIENT, demographicId).setParameter("type", type)
                .setFirstResult(offset).setMaxResults(limit).getResultList();
        var corrected = chartOrder(demographicId, page);
        page.replaceAll(row -> corrected.getOrDefault(row.getId(), row));
        return page;
    }

    @Override
    public Map<String, Measurement> findLatestByDemographicId(Integer demographicId) {
        if (demographicId == null) {
            return Collections.emptyMap();
        }
        // Rank only IDs for this patient. Join the winning rows to the same catalogue
        // revision as findMeasurementsTypes, so the map has the panel's exact keys.
        // Hibernate's MariaDB dialect otherwise infers Object for the window result.
        List<Object[]> rows = entityManager.createQuery("""
                select t.type, m
                  from Measurement m join MeasurementType t on t.type = m.type
                 where m.demographicId = :patient
                   and t.id = (select max(d.id) from MeasurementType d where d.type = m.type)
                   and m.id in (
                       select ranked.readingId from (
                           select r.id as readingId,
                                  cast(row_number() over (partition by r.type
                                      order by r.dateObserved desc, r.createDate desc, r.id desc) as Long) as rn
                             from Measurement r where r.demographicId = :patient
                       ) ranked where ranked.rn = 1
                   )
                """, Object[].class)
                .setParameter(PARAM_PATIENT, demographicId)
                .getResultList();
        Map<String, Measurement> latestByType = new HashMap<>();
        for (Object[] row : rows) {
            latestByType.put((String) row[0], (Measurement) row[1]);
        }
        var corrected = chartOrder(demographicId, latestByType.values());
        latestByType.replaceAll((type, row) -> corrected.getOrDefault(row.getId(), row));
        return latestByType;
    }

    private static final Comparator<Measurement> CHART_ORDER = Comparator
            .comparing(Measurement::getDateObserved, Comparator.reverseOrder())
            .thenComparing(Measurement::getCreateDate, Comparator.nullsLast(Comparator.reverseOrder()))
            .thenComparing(Measurement::getId, Comparator.reverseOrder());

    /**
     * Only readings in the same repeated interval can swap positions. The database page or
     * per-type winner identifies the wall-clock ranks we need. For each affected interval,
     * rank ALL its readings by instant before selecting those ranks, including peers outside
     * the page. Ordinary pages need no extra queries and no patient history is scanned in Java.
     */
    private Map<Integer, Measurement> chartOrder(Integer patient, Collection<Measurement> page) {
        ZoneId zone = resolveDatabaseTimeZone().toZoneId();
        var typesByInterval = page.stream()
                .filter(row -> MeasurementOffsets.isOverlap(row.getDateObserved(), zone))
                .collect(Collectors.groupingBy(
                        row -> zone.getRules().getTransition(row.getDateObserved().toInstant().atZone(zone).toLocalDateTime()),
                        Collectors.mapping(Measurement::getType, Collectors.toSet())));
        Map<Integer, Measurement> corrected = new HashMap<>();
        typesByInterval.forEach((interval, types) -> {
            for (var wallOrder : repeatedReadings(patient, types, interval, zone).values()) {
                var byInstant = wallOrder.stream().sorted(CHART_ORDER).toList();
                for (int i = 0; i < wallOrder.size(); ++i) {
                    corrected.put(wallOrder.get(i).getId(), byInstant.get(i));
                }
            }
        });
        return corrected;
    }

    private Map<Integer, List<Measurement>> repeatedReadings(
            Integer patient, Set<String> types, ZoneOffsetTransition interval, ZoneId zone) {
        // Group by the same catalogue ID as the panel so the database decides type equality.
        // History requests one type and also works with a missing catalogue ID. An old
        // duplicate extension must not add a rank.
        var rows = entityManager.createQuery("""
                select (select max(t.id) from MeasurementType t where t.type = m.type), m,
                       (select e.val from MeasurementsExt e
                        where e.measurementId = m.id and e.keyVal = :key order by e.id limit 1)
                  from Measurement m
                 where m.demographicId = :patient and m.type in :types
                   and m.dateObserved >= :start and m.dateObserved < :end
                 order by m.dateObserved desc, m.createDate desc, m.id desc
                """, Object[].class)
                .setParameter(PARAM_PATIENT, patient)
                .setParameter("types", types)
                .setParameter("key", MeasurementOffsets.OBSERVED_OFFSET)
                .setParameter("start", Date.from(interval.getDateTimeAfter().atZone(zone).toInstant()))
                .setParameter("end", Date.from(interval.getDateTimeBefore().atZone(zone).toInstant()))
                .getResultList();
        Map<Integer, List<Measurement>> groups = new HashMap<>();
        for (Object[] row : rows) {
            Measurement reading = (Measurement) row[1];
            if (row[2] != null) {
                Date observed = MeasurementOffsets.restoreOffset(
                        reading.getDateObserved(), ZoneOffset.of((String) row[2]), zone);
                reading = Measurement.withRestoredTimestamps(reading, observed, reading.getCreateDate());
            }
            groups.computeIfAbsent((Integer) row[0], ignored -> new ArrayList<>()).add(reading);
        }
        return groups;
    }

    @Override
    public List<Measurement> findByType(Integer demographicId, String type) {
        String sqlCommand = "select x from Measurement x where x.demographicId = ?1 and x.type = ?2 order by x.dateObserved desc";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, demographicId);
        query.setParameter(2, type);

        @SuppressWarnings("unchecked")
        List<Measurement> results = query.getResultList();

        return results;
    }

    @Override
    public List<Measurement> findByType(Integer demographicId, String type, Date after) {
        String sqlCommand = "select x from Measurement x where x.demographicId = ?1 and x.type = ?2 and x.dateObserved >= ?3 order by x.dateObserved desc";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, demographicId);
        query.setParameter(2, type);
        query.setParameter(3, after);

        @SuppressWarnings("unchecked")
        List<Measurement> results = query.getResultList();

        return results;
    }

    @Override
    public List<Measurement> findByType(Integer demographicId, List<String> types) {
        String sqlCommand = "select x from Measurement x where x.demographicId = ?1 and x.type IN (?2) order by x.dateObserved desc";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, demographicId);
        query.setParameter(2, types);

        @SuppressWarnings("unchecked")
        List<Measurement> results = query.getResultList();

        return results;
    }

    @Override
    public List<Measurement> findByType(Integer demographicId, List<String> types, Date after) {
        String sqlCommand = "select x from Measurement x where x.demographicId = ?1 and x.type IN (?2) and x.dateObserved >= ?3 order by x.dateObserved desc";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, demographicId);
        query.setParameter(2, types);
        query.setParameter(3, after);

        @SuppressWarnings("unchecked")
        List<Measurement> results = query.getResultList();

        return results;
    }

    @Override
    public List<Measurement> findByType(String type) {
        String sqlCommand = "select x from Measurement x where x.type = ?1 order by x.demographicId, x.dateObserved desc";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, type);

        @SuppressWarnings("unchecked")
        List<Measurement> results = query.getResultList();

        return results;
    }

    @Override
    public List<Measurement> findByType(List<String> types) {
        String sqlCommand = "select x from Measurement x where x.type in (?1) order by x.demographicId, x.dateObserved desc";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, types);

        @SuppressWarnings("unchecked")
        List<Measurement> results = query.getResultList();

        return results;
    }

    @Override
    public List<Integer> findDemographicIdsByType(List<String> types) {
        String sqlCommand = "select distinct x.demographicId from Measurement x where x.type in (?1)";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, types);

        @SuppressWarnings("unchecked")
        List<Integer> results = query.getResultList();

        return results;
    }

    @Override
    public List<Measurement> findByTypeBefore(Integer demographicId, String type, Date date) {
        String sqlCommand = "select x from Measurement x where x.demographicId = ?1 and x.type = ?2 and x.dateObserved <= ?3 order by x.dateObserved desc";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, demographicId);
        query.setParameter(2, type);
        query.setParameter(3, date);

        @SuppressWarnings("unchecked")
        List<Measurement> results = query.getResultList();

        return results;
    }

    @Override
    public List<Measurement> findByProviderDemographicLastUpdateDate(String providerNo, Integer demographicId,
                                                                     Date updatedAfterThisDateExclusive, int itemsToReturn) {
        String sql = "select x from Measurement x where x.providerNo=?1 and x.demographicId=?2 and x.createDate>?3 order by x.createDate";

        Query query = entityManager.createQuery(sql);
        query.setParameter(1, providerNo);
        query.setParameter(2, demographicId);
        query.setParameter(3, updatedAfterThisDateExclusive);

        setLimit(query, itemsToReturn);

        @SuppressWarnings("unchecked")
        List<Measurement> results = query.getResultList();
        return results;
    }

    @Override
    public List<Measurement> findByDemographicLastUpdateAfterDate(Integer demographicId,
                                                                  Date updatedAfterThisDateExclusive) {
        String sql = "select x from Measurement x where x.demographicId=?1 and x.createDate>?2 order by x.createDate";

        Query query = entityManager.createQuery(sql);
        query.setParameter(1, demographicId);
        query.setParameter(2, updatedAfterThisDateExclusive);

        @SuppressWarnings("unchecked")
        List<Measurement> results = query.getResultList();
        return results;
    }

    @Override
    public List<Measurement> findObservedSince(Integer demographicId, Date sinceInclusive) {
        return entityManager.createQuery("""
                select m from Measurement m
                where m.demographicId = :patient and m.dateObserved >= :since
                """, Measurement.class)
                .setParameter(PARAM_PATIENT, demographicId)
                .setParameter("since", sinceInclusive)
                .getResultList();
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<Measurement> findMeasurementByTypeAndDate(Integer demoNo, String type, Date start, Date end) {
        String sqlCommand = "select x from Measurement x where  x.demographicId = ?1 and  x.type = ?2 and x.dateObserved >= ?3 and x.dateObserved <= ?4 order by x.dateObserved DESC";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, demoNo);
        query.setParameter(2, type);
        query.setParameter(3, start);
        query.setParameter(4, end);
        return query.getResultList();
    }
}
