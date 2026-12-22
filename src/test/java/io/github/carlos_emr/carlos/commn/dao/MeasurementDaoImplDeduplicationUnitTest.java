/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.commn.dao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.TypedQuery;

import org.hibernate.Session;
import org.hibernate.jdbc.ReturningWork;
import org.hibernate.jdbc.Work;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import io.github.carlos_emr.carlos.commn.model.Measurement;

/**
 * Unit tests for the parts of {@link MeasurementDaoImpl} that a database run cannot reach: the deduplication
 * query for absent fields, the transaction guards ahead of the patient lock, and how the {@code DATETIME} time
 * zone is resolved from Hibernate settings or the JDBC connection. The behaviour against a real database is in
 * {@code MeasurementDeduplicationDaoIntegrationTest}.
 *
 * <p>Spring's transaction state is thread-local; each test sets what it needs and {@link #clearTransaction()}
 * removes it.</p>
 *
 * @since 2026-12-09
 */
@Tag("unit")
@Tag("dao")
@DisplayName("MeasurementDaoImpl deduplication and time zone")
class MeasurementDaoImplDeduplicationUnitTest {

    private static final int DEMOGRAPHIC = 4321;

    private EntityManager entityManager;
    private Session session;
    private Connection connection;
    private MeasurementDaoImpl dao;

    @BeforeEach
    void setUp() throws SQLException {
        entityManager = mock(EntityManager.class);
        session = mock(Session.class);
        connection = mock(Connection.class);
        when(entityManager.unwrap(Session.class)).thenReturn(session);
        when(entityManager.isJoinedToTransaction()).thenReturn(true);
        doAnswer(invocation -> {
            invocation.getArgument(0, Work.class).execute(connection);
            return null;
        }).when(session).doWork(any());
        when(session.doReturningWork(any())).thenAnswer(
                invocation -> invocation.getArgument(0, ReturningWork.class).execute(connection));
        when(connection.getAutoCommit()).thenReturn(false);
        when(connection.isReadOnly()).thenReturn(false);
        when(connection.getTransactionIsolation()).thenReturn(Connection.TRANSACTION_READ_COMMITTED);
        dao = new MeasurementDaoImpl();
        ReflectionTestUtils.setField(dao, "entityManager", entityManager);
    }

    @AfterEach
    void clearTransaction() {
        TransactionSynchronizationManager.clear();
    }

    private static void readWriteTransaction(Integer isolation) {
        TransactionSynchronizationManager.setActualTransactionActive(true);
        TransactionSynchronizationManager.setCurrentTransactionReadOnly(false);
        TransactionSynchronizationManager.setCurrentTransactionIsolationLevel(isolation);
    }

    @SuppressWarnings("unchecked")
    private TypedQuery<Measurement> queryReturning(List<Measurement> rows) {
        TypedQuery<Measurement> query = mock(TypedQuery.class);
        when(entityManager.createQuery(anyString(), eq(Measurement.class))).thenReturn(query);
        when(query.getResultList()).thenReturn(rows);
        return query;
    }

    private static Measurement stored(Integer id, Integer demographicId) {
        Measurement measurement = new Measurement();
        ReflectionTestUtils.setField(measurement, "id", id);
        measurement.setDemographicId(demographicId);
        return measurement;
    }

    @Nested
    @DisplayName("findForDeduplication")
    class FindForDeduplication {

        @Test
        @DisplayName("should match absent fields with IS NULL and bind no parameter for them")
        void shouldQueryIsNull_whenCandidateFieldsAbsent() {
            readWriteTransaction(null);
            TypedQuery<Measurement> query = queryReturning(List.of());

            // A new Measurement starts with empty text fields; a legacy row read back can carry nulls.
            Measurement candidate = new Measurement();
            ReflectionTestUtils.setField(candidate, "providerNo", null);
            ReflectionTestUtils.setField(candidate, "dataField", null);
            ReflectionTestUtils.setField(candidate, "measuringInstruction", null);
            ReflectionTestUtils.setField(candidate, "comments", null);

            assertThat(dao.findForDeduplication(candidate)).isEmpty();

            verify(entityManager).createQuery("SELECT m FROM Measurement m WHERE m.demographicId IS NULL"
                    + " AND m.providerNo IS NULL"
                    + " AND m.type IS NULL AND m.dataField IS NULL AND m.measuringInstruction IS NULL"
                    + " AND m.comments IS NULL AND m.dateObserved IS NULL ORDER BY m.id ASC", Measurement.class);
            verify(query).setLockMode(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
            verify(query, never()).setParameter(anyString(), any());
        }

        @Test
        @DisplayName("should bind every present field of the candidate")
        void shouldBindEveryField_whenCandidateComplete() {
            readWriteTransaction(TransactionDefinition.ISOLATION_READ_COMMITTED);
            TypedQuery<Measurement> query = queryReturning(List.of());
            Date observed = new Date(1_770_000_000_000L);
            Measurement candidate = new Measurement();
            candidate.setDemographicId(DEMOGRAPHIC);
            candidate.setProviderNo("999998");
            candidate.setType("BP");
            candidate.setDataField("120/80");
            candidate.setMeasuringInstruction("sitting");
            candidate.setComments("left arm");
            candidate.setDateObserved(observed);

            dao.findForDeduplication(candidate);

            verify(entityManager).createQuery("SELECT m FROM Measurement m WHERE m.demographicId = :demographicNo"
                    + " AND m.providerNo = :providerNo"
                    + " AND m.type = :type AND m.dataField = :dataField"
                    + " AND m.measuringInstruction = :measuringInstrc AND m.comments = :comments"
                    + " AND m.dateObserved = :dateObserved ORDER BY m.id ASC", Measurement.class);
            verify(query).setParameter("demographicNo", DEMOGRAPHIC);
            verify(query).setParameter("providerNo", "999998");
            verify(query).setParameter("type", "BP");
            verify(query).setParameter("dataField", "120/80");
            verify(query).setParameter("measuringInstrc", "sitting");
            verify(query).setParameter("comments", "left arm");
            verify(query).setParameter("dateObserved", observed);
        }

        @Test
        @DisplayName("should drop null rows and rows reassigned to another patient, reloading moved rows by id")
        void shouldKeepOnlyCandidatePatientRows_whenResultsIncludeStaleOrNullRows() {
            readWriteTransaction(TransactionDefinition.ISOLATION_DEFAULT);
            Measurement current = stored(1, DEMOGRAPHIC);
            Measurement staleButBack = stored(2, 9999);
            Measurement reloadedBack = stored(2, DEMOGRAPHIC);
            Measurement staleAndMoved = stored(3, 9999);
            Measurement staleAndDeleted = stored(4, 9999);
            Measurement staleWithoutId = stored(null, 9999);
            when(entityManager.find(Measurement.class, 2)).thenReturn(reloadedBack);
            when(entityManager.find(Measurement.class, 3)).thenReturn(stored(3, 9999));
            when(entityManager.find(Measurement.class, 4)).thenReturn(null);
            queryReturning(Arrays.asList(null, current, staleButBack, staleAndMoved, staleAndDeleted, staleWithoutId));
            Measurement candidate = new Measurement();
            candidate.setDemographicId(DEMOGRAPHIC);

            assertThat(dao.findForDeduplication(candidate)).containsExactly(current, reloadedBack);

            verify(entityManager).detach(staleButBack);
            verify(entityManager).detach(staleWithoutId);
            verify(entityManager, never()).find(Measurement.class, null);
        }
    }

    @Nested
    @DisplayName("assertDeduplicationTransactionIsolation")
    class TransactionGuards {

        @Test
        @DisplayName("should pass inside a joined read-write READ_COMMITTED transaction")
        void shouldPass_whenTransactionIsReadWriteReadCommitted() {
            readWriteTransaction(TransactionDefinition.ISOLATION_READ_COMMITTED);

            assertThatCode(() -> dao.assertDeduplicationTransactionIsolation()).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("should refuse outside a transaction")
        void shouldRefuse_whenNoTransactionActive() {
            assertThatThrownBy(() -> dao.assertDeduplicationTransactionIsolation())
                    .isInstanceOf(IllegalTransactionStateException.class)
                    .hasMessage("Measurement deduplication requires an active transaction");
        }

        @Test
        @DisplayName("should refuse a read-only transaction")
        void shouldRefuse_whenTransactionReadOnly() {
            readWriteTransaction(null);
            TransactionSynchronizationManager.setCurrentTransactionReadOnly(true);

            assertThatThrownBy(() -> dao.assertDeduplicationTransactionIsolation())
                    .isInstanceOf(IllegalTransactionStateException.class)
                    .hasMessage("Measurement deduplication requires a read-write transaction");
        }

        @Test
        @DisplayName("should refuse a transaction declared at another isolation level")
        void shouldRefuse_whenSpringIsolationIsNotReadCommitted() {
            readWriteTransaction(TransactionDefinition.ISOLATION_REPEATABLE_READ);

            assertThatThrownBy(() -> dao.assertDeduplicationTransactionIsolation())
                    .isInstanceOf(IllegalTransactionStateException.class)
                    .hasMessage("Measurement deduplication requires READ_COMMITTED transaction isolation");
        }

        @Test
        @DisplayName("should refuse without an EntityManager or with one not joined to the transaction")
        void shouldRefuse_whenEntityManagerMissingOrNotJoined() {
            readWriteTransaction(null);
            when(entityManager.isJoinedToTransaction()).thenReturn(false);

            assertThatThrownBy(() -> dao.assertDeduplicationTransactionIsolation())
                    .isInstanceOf(IllegalTransactionStateException.class)
                    .hasMessage("Measurement deduplication requires a transaction-joined EntityManager");
            ReflectionTestUtils.setField(dao, "entityManager", null);
            assertThatThrownBy(() -> dao.assertDeduplicationTransactionIsolation())
                    .isInstanceOf(IllegalTransactionStateException.class)
                    .hasMessage("Measurement deduplication requires a transaction-joined EntityManager");
        }

        @Test
        @DisplayName("should refuse an autocommit, read-only or non-READ_COMMITTED JDBC connection")
        void shouldRefuse_whenJdbcConnectionStateDisagrees() throws SQLException {
            readWriteTransaction(null);

            when(connection.getAutoCommit()).thenReturn(true);
            assertThatThrownBy(() -> dao.assertDeduplicationTransactionIsolation())
                    .isInstanceOf(IllegalTransactionStateException.class)
                    .hasMessage("Measurement deduplication requires non-autocommit JDBC execution");

            when(connection.getAutoCommit()).thenReturn(false);
            when(connection.isReadOnly()).thenReturn(true);
            assertThatThrownBy(() -> dao.assertDeduplicationTransactionIsolation())
                    .isInstanceOf(IllegalTransactionStateException.class)
                    .hasMessage("Measurement deduplication requires a read-write JDBC connection");

            when(connection.isReadOnly()).thenReturn(false);
            when(connection.getTransactionIsolation()).thenReturn(Connection.TRANSACTION_REPEATABLE_READ);
            assertThatThrownBy(() -> dao.assertDeduplicationTransactionIsolation())
                    .isInstanceOf(IllegalTransactionStateException.class)
                    .hasMessage("Measurement deduplication requires READ_COMMITTED JDBC isolation, got "
                            + Connection.TRANSACTION_REPEATABLE_READ);
        }

        @Test
        @DisplayName("should leave both checks to implementations in the interface defaults")
        void shouldUseNoOpAndJvmZone_forInterfaceDefaults() {
            MeasurementDao defaults = mock(MeasurementDao.class, CALLS_REAL_METHODS);

            assertThatCode(defaults::assertDeduplicationTransactionIsolation).doesNotThrowAnyException();
            assertThat(defaults.getDatabaseTimeZone()).isEqualTo(TimeZone.getDefault());
        }
    }

    @Nested
    @DisplayName("getDatabaseTimeZone")
    class DatabaseTimeZone {

        @Test
        @DisplayName("should use the JVM zone when no EntityManager is wired")
        void shouldReturnJvmZone_whenEntityManagerMissing() {
            ReflectionTestUtils.setField(dao, "entityManager", null);

            assertThat(dao.getDatabaseTimeZone()).isEqualTo(TimeZone.getDefault());
        }

        @Test
        @DisplayName("should prefer the zone Hibernate is configured with")
        void shouldReturnConfiguredZone_whenHibernateTimeZoneSet() {
            EntityManagerFactory factory = mock(EntityManagerFactory.class);
            when(entityManager.getEntityManagerFactory()).thenReturn(factory);
            when(factory.getProperties()).thenReturn(Map.of("hibernate.jdbc.time_zone", "America/Toronto"));

            assertThat(dao.getDatabaseTimeZone().getID()).isEqualTo("America/Toronto");
            verify(session, never()).doReturningWork(any());
        }

        @Test
        @DisplayName("should ask the transaction's connection when Hibernate names no zone")
        void shouldAskTransactionConnection_whenNoZoneConfigured() throws SQLException {
            readWriteTransaction(null);
            EntityManagerFactory factory = mock(EntityManagerFactory.class);
            when(entityManager.getEntityManagerFactory()).thenReturn(factory);
            when(factory.getProperties()).thenReturn(Map.of());
            DatabaseMetaData metaData = mock(DatabaseMetaData.class);
            when(connection.getMetaData()).thenReturn(metaData);
            when(metaData.getURL()).thenReturn("jdbc:mariadb://db/carlos?preserveInstants=true&connectionTimeZone=UTC");

            assertThat(dao.getDatabaseTimeZone().getID()).isEqualTo("UTC");
            verify(factory, never()).createEntityManager();
        }

        @Test
        @DisplayName("should ask the transaction's connection when there is no factory")
        void shouldAskTransactionConnection_whenFactoryMissing() {
            readWriteTransaction(null);

            assertThat(dao.getDatabaseTimeZone()).isEqualTo(TimeZone.getDefault());
            verify(session).doReturningWork(any());
        }

        @Test
        @DisplayName("should open a short-lived probe EntityManager outside a transaction")
        void shouldProbeNewEntityManager_whenNoTransactionActive() throws SQLException {
            EntityManagerFactory factory = mock(EntityManagerFactory.class);
            EntityManager probe = mock(EntityManager.class);
            when(entityManager.getEntityManagerFactory()).thenReturn(factory);
            when(factory.getProperties()).thenReturn(Map.of());
            when(factory.createEntityManager()).thenReturn(probe);
            when(probe.unwrap(Session.class)).thenReturn(session);
            DatabaseMetaData metaData = mock(DatabaseMetaData.class);
            when(connection.getMetaData()).thenReturn(metaData);
            when(metaData.getURL()).thenReturn("jdbc:mariadb://db/carlos?preserveInstants=true&connectionTimeZone=-05:00");

            assertThat(dao.getDatabaseTimeZone().getRawOffset()).isEqualTo(-5 * 3_600_000);
            verify(probe).close();
            verify(entityManager, never()).unwrap(Session.class);
        }

        @Test
        @DisplayName("should use the JVM zone outside a transaction when there is no factory")
        void shouldReturnJvmZone_whenNoFactoryAndNoTransaction() {
            assertThat(dao.getDatabaseTimeZone()).isEqualTo(TimeZone.getDefault());
            verify(session, never()).doReturningWork(any());
        }
    }

    /**
     * The CDS export reads hand the DAO's EntityManager and the measurement plan to the shared read support;
     * the reads themselves are covered against MariaDB by the {@code CdsExport*MariaDbIntegrationTest} classes.
     */
    @Nested
    @DisplayName("CDS export reads")
    class CdsExportReads {

        @ParameterizedTest
        @CsvSource({"MEASUREMENTS_CURRENT,dataField", "MEASUREMENT_TYPES,typeDescription"})
        @DisplayName("should read measurements and their configured types through the corresponding CDS plan")
        void shouldDelegateToReadSupport_withMeasurementPlan(CdsExportPatientTableReadSupport.Plan plan, String field) {
            var types = new MeasurementTypeDaoImpl(mock(org.springframework.cache.CacheManager.class));
            ReflectionTestUtils.setField(types, "entityManager", entityManager);
            boolean readings = plan == CdsExportPatientTableReadSupport.Plan.MEASUREMENTS_CURRENT;
            CdsExportPatientTableReadDao source = readings ? dao : types;
            var table = readings ? CdsExportNativeMetadataReadSupport.Table.MEASUREMENTS_CURRENT
                    : CdsExportNativeMetadataReadSupport.Table.MEASUREMENT_TYPES;
            List<io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeRowDigest.Column> columns =
                    List.of(new io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeRowDigest.Column(
                            "id", "int", 10, 0));
            io.github.carlos_emr.carlos.commn.dto.CdsExportTableSchemaDto schema =
                    mock(io.github.carlos_emr.carlos.commn.dto.CdsExportTableSchemaDto.class);
            List<io.github.carlos_emr.carlos.commn.dto.CdsExportRawRowDto> rows = new java.util.ArrayList<>();
            byte[] chunk = {1, 2, 3};
            List<io.github.carlos_emr.carlos.commn.dto.CdsExportUnlinkedLaboratoryReadingDto> unlinked =
                    List.of(new io.github.carlos_emr.carlos.commn.dto.CdsExportUnlinkedLaboratoryReadingDto(
                            "FAKE-test", "2026-01-01", 2L));
            try (org.mockito.MockedStatic<CdsExportNativeMetadataReadSupport> metadata =
                         org.mockito.Mockito.mockStatic(CdsExportNativeMetadataReadSupport.class);
                 org.mockito.MockedStatic<CdsExportPatientTableReadSupport> support =
                         org.mockito.Mockito.mockStatic(CdsExportPatientTableReadSupport.class)) {
                metadata.when(() -> CdsExportNativeMetadataReadSupport.read(entityManager, table)).thenReturn(columns);
                support.when(() -> CdsExportPatientTableReadSupport.schema(entityManager, plan)).thenReturn(schema);
                support.when(() -> CdsExportPatientTableReadSupport.count(entityManager, plan, DEMOGRAPHIC))
                        .thenReturn(7L);
                support.when(() -> CdsExportPatientTableReadSupport.page(entityManager, plan, DEMOGRAPHIC, 4L, 50))
                        .thenReturn(rows);
                support.when(() -> CdsExportPatientTableReadSupport.chunk(
                        entityManager, plan, DEMOGRAPHIC, 5L, field, 0L, 3)).thenReturn(chunk);
                support.when(() -> CdsExportPatientTableReadSupport.unlinkedLaboratoryReadings(
                        entityManager, DEMOGRAPHIC)).thenReturn(unlinked);

                assertThat(source.readCdsExportReceiptColumns()).isSameAs(columns);
                assertThat(source.readCdsExportSourceSchema()).isSameAs(schema);
                assertThat(source.countCdsExportRows(DEMOGRAPHIC)).isEqualTo(7L);
                assertThat(source.findCdsExportRowsAfter(DEMOGRAPHIC, 4L, 50)).isSameAs(rows);
                assertThat(source.readCdsExportValueChunk(DEMOGRAPHIC, 5L, field, 0L, 3)).isSameAs(chunk);
                if (readings) {
                    assertThat(dao.findCdsExportUnlinkedLaboratoryReadings(DEMOGRAPHIC)).isSameAs(unlinked);
                }

                // Each patient-row read first refuses a patient whose readings link to another patient's labs.
                support.verify(() -> CdsExportPatientTableReadSupport.requireLocalMeasurementAssociations(
                        entityManager, DEMOGRAPHIC), org.mockito.Mockito.times(3));
            }
        }
    }

    @Nested
    @DisplayName("configuredHibernateTimeZone")
    class ConfiguredHibernateTimeZone {

        @Test
        @DisplayName("should read a TimeZone, ZoneId or zone name and ignore anything else")
        void shouldReadSupportedValues_forHibernateTimeZoneSetting() {
            Map<String, Object> properties = new HashMap<>();
            assertThat(MeasurementDaoImpl.configuredHibernateTimeZone(null)).isNull();
            assertThat(MeasurementDaoImpl.configuredHibernateTimeZone(properties)).isNull();

            TimeZone toronto = TimeZone.getTimeZone("America/Toronto");
            properties.put("hibernate.jdbc.time_zone", toronto);
            TimeZone copy = MeasurementDaoImpl.configuredHibernateTimeZone(properties);
            assertThat(copy).isEqualTo(toronto).isNotSameAs(toronto);

            properties.put("hibernate.jdbc.time_zone", ZoneId.of("Europe/Paris"));
            assertThat(MeasurementDaoImpl.configuredHibernateTimeZone(properties).getID()).isEqualTo("Europe/Paris");

            properties.put("hibernate.jdbc.time_zone", " EST ");
            assertThat(MeasurementDaoImpl.configuredHibernateTimeZone(properties).getRawOffset())
                    .isEqualTo(-5 * 3_600_000);

            properties.put("hibernate.jdbc.time_zone", "   ");
            assertThat(MeasurementDaoImpl.configuredHibernateTimeZone(properties)).isNull();

            properties.put("hibernate.jdbc.time_zone", 5);
            assertThat(MeasurementDaoImpl.configuredHibernateTimeZone(properties)).isNull();
        }
    }

    @Nested
    @DisplayName("resolveJdbcTimeZone")
    class ResolveJdbcTimeZone {

        @Test
        @DisplayName("should use the JVM zone without a connection, metadata, URL or MariaDB URL")
        void shouldReturnJvmZone_whenConnectionCannotNameZone() throws SQLException {
            assertThat(MeasurementDaoImpl.resolveJdbcTimeZone(null)).isEqualTo(TimeZone.getDefault());

            assertThat(MeasurementDaoImpl.resolveJdbcTimeZone(connection)).isEqualTo(TimeZone.getDefault());

            DatabaseMetaData metaData = mock(DatabaseMetaData.class);
            when(connection.getMetaData()).thenReturn(metaData);
            assertThat(MeasurementDaoImpl.resolveJdbcTimeZone(connection)).isEqualTo(TimeZone.getDefault());

            when(metaData.getURL()).thenReturn("jdbc:h2:mem:carlos;TIME ZONE=UTC");
            assertThat(MeasurementDaoImpl.resolveJdbcTimeZone(connection)).isEqualTo(TimeZone.getDefault());
        }

        @Test
        @DisplayName("should read the zone of an unwrapped MariaDB connection only when it preserves instants")
        void shouldReadDriverContextZone_whenConnectionIsMariaDb() throws SQLException {
            org.mariadb.jdbc.Connection maria = mock(org.mariadb.jdbc.Connection.class);
            org.mariadb.jdbc.client.Context context = mock(org.mariadb.jdbc.client.Context.class);
            when(connection.isWrapperFor(org.mariadb.jdbc.Connection.class)).thenReturn(true);
            when(connection.unwrap(org.mariadb.jdbc.Connection.class)).thenReturn(maria);
            when(maria.getContext()).thenReturn(context);
            TimeZone toronto = TimeZone.getTimeZone("America/Toronto");

            when(context.getConf()).thenReturn(org.mariadb.jdbc.Configuration.parse(
                    "jdbc:mariadb://127.0.0.1/?preserveInstants=true"));
            when(context.getConnectionTimeZone()).thenReturn(toronto);
            assertThat(MeasurementDaoImpl.resolveJdbcTimeZone(connection)).isEqualTo(toronto).isNotSameAs(toronto);

            when(context.getConnectionTimeZone()).thenReturn(null);
            assertThat(MeasurementDaoImpl.resolveJdbcTimeZone(connection)).isEqualTo(TimeZone.getDefault());

            when(context.getConf()).thenReturn(org.mariadb.jdbc.Configuration.parse("jdbc:mariadb://127.0.0.1/"));
            when(context.getConnectionTimeZone()).thenReturn(toronto);
            assertThat(MeasurementDaoImpl.resolveJdbcTimeZone(connection)).isEqualTo(TimeZone.getDefault());
            verify(connection, never()).getMetaData();
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource(value = {
                "jdbc:mariadb://db/carlos, JVM",
                "jdbc:mariadb://db/carlos?preserveInstants=false&connectionTimeZone=UTC, JVM",
                "jdbc:mariadb://db/carlos?preserveInstants=true, JVM",
                "'jdbc:mariadb://db/carlos?preserveInstants=true&connectionTimeZone= ', JVM",
                "jdbc:mariadb://db/carlos?preserveInstants=true&connectionTimeZone=LOCAL, JVM",
                "jdbc:mariadb://db/carlos?preserveInstants=true&connectionTimeZone=local, JVM",
                "jdbc:mariadb://db/carlos?preserveInstants=true&connectionTimeZone=~OCAL, JVM",
                "jdbc:mariadb://db/carlos?preserveInstants=true&connectionTimeZone=Europe/Paris, Europe/Paris",
                "jdbc:mysql://db/carlos?preserveInstants=true&connectionTimeZone=Europe/Paris, Europe/Paris"
        })
        @DisplayName("should read the connection time zone from a MariaDB URL that preserves instants")
        void shouldReadUrlZone_whenWrappedConnectionHasMariaDbUrl(String url, String expected) throws SQLException {
            DatabaseMetaData metaData = mock(DatabaseMetaData.class);
            when(connection.getMetaData()).thenReturn(metaData);
            when(metaData.getURL()).thenReturn(url);

            TimeZone resolved = MeasurementDaoImpl.resolveJdbcTimeZone(connection);

            assertThat(resolved).isEqualTo("JVM".equals(expected) ? TimeZone.getDefault() : TimeZone.getTimeZone(expected));
            verify(connection, never()).prepareStatement(anyString());
        }

        @ParameterizedTest(name = "session ''{0}'', system ''{1}''")
        @CsvSource(value = {
                "SYSTEM, UTC, UTC",
                "system, America/Toronto, America/Toronto",
                "NULL, America/Toronto, America/Toronto",
                "Europe/Paris, UTC, Europe/Paris",
                "SYSTEM, NULL, JVM",
                "SYSTEM, '  ', JVM",
                "Not/AZone, UTC, JVM"
        }, nullValues = "NULL")
        @DisplayName("should ask the server for its session zone, falling back to the system zone")
        void shouldQueryServerZone_whenUrlNamesServer(String sessionZone, String systemZone, String expected)
                throws SQLException {
            ResultSet rs = serverZoneQuery();
            when(rs.next()).thenReturn(true);
            when(rs.getString(1)).thenReturn(sessionZone);
            when(rs.getString(2)).thenReturn(systemZone);

            TimeZone resolved = MeasurementDaoImpl.resolveJdbcTimeZone(connection);

            assertThat(resolved).isEqualTo("JVM".equals(expected) ? TimeZone.getDefault() : TimeZone.getTimeZone(expected));
            verify(rs).close();
        }

        @Test
        @DisplayName("should use the JVM zone when the server returns no row")
        void shouldReturnJvmZone_whenServerZoneQueryReturnsNoRow() throws SQLException {
            ResultSet rs = serverZoneQuery();
            when(rs.next()).thenReturn(false);

            assertThat(MeasurementDaoImpl.resolveJdbcTimeZone(connection)).isEqualTo(TimeZone.getDefault());
        }

        /** A wrapped connection whose MariaDB URL asks for the server's zone; returns the query's result set. */
        private ResultSet serverZoneQuery() throws SQLException {
            DatabaseMetaData metaData = mock(DatabaseMetaData.class);
            when(connection.getMetaData()).thenReturn(metaData);
            when(metaData.getURL()).thenReturn("jdbc:mariadb://db/carlos?preserveInstants=true&connectionTimeZone=server");
            PreparedStatement ps = mock(PreparedStatement.class);
            ResultSet rs = mock(ResultSet.class);
            when(connection.prepareStatement("SELECT @@session.time_zone, @@system_time_zone")).thenReturn(ps);
            when(ps.executeQuery()).thenReturn(rs);
            return rs;
        }
    }
}
