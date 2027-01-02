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
package io.github.carlos_emr.carlos.demographic.cdsimport.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.mock;

import io.github.carlos_emr.carlos.commn.dao.*;
import io.github.carlos_emr.carlos.commn.model.*;
import io.github.carlos_emr.carlos.demographic.cdsimport.command.CdsImportCommand;

import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;
import java.util.TimeZone;

/** Real native ORM storage and rollback proof against an explicitly selected synthetic schema. */
@Tag("integration")
class CdsClinicalStorageMariaDbIntegrationTest {
    private static SessionFactory factory;
    @TempDir Path directory;
    private final CdsFieldParser fields = new CdsFieldParser();
    private final CdsClinicalNormalizationService normalization =
            new CdsClinicalNormalizationService(fields);

    @BeforeAll
    static void openFactory() throws Exception {
        String selector = System.getProperty("cds.test.properties");
        Assumptions.assumeTrue(
                selector != null && !selector.isBlank(),
                "Explicit isolated MariaDB tier requires protected cds.test.properties");
        Properties properties = new Properties();
        try (var input = Files.newInputStream(Path.of(selector))) {
            properties.load(input);
        }
        String jdbcUrl = properties.getProperty("jdbcUrl");
        var dataSource =
                new DriverManagerDataSource(
                        jdbcUrl,
                        properties.getProperty("jdbcUser"),
                        properties.getProperty("jdbcPassword"));
        try (var connection = dataSource.getConnection();
                var query = connection.createStatement();
                var result = query.executeQuery("SELECT DATABASE()")) {
            assertThat(result.next()).isTrue();
            assertThat(result.getString(1)).matches("[A-Za-z0-9_]*(test|fixture)[A-Za-z0-9_]*");
        }
        Configuration configuration = new Configuration();
        for (Class<?> model :
                new Class<?>[] {
                    Drug.class,
                    Allergy.class,
                    Contact.class,
                    DemographicContact.class,
                    Measurement.class,
                    io.github.carlos_emr.carlos.commn.model.MeasurementsDeleted.class,
                    MeasurementsExt.class,
                    MeasurementType.class,
                    Validations.class,
                    Prevention.class,
                    PreventionExt.class,
                    PartialDate.class
                }) configuration.addAnnotatedClass(model);
        configuration.getProperties().put("hibernate.connection.datasource", dataSource);
        configuration.setProperty("hibernate.dialect", "org.hibernate.dialect.MariaDBDialect");
        configuration.setProperty("hibernate.hbm2ddl.auto", "none");
        configuration.setProperty("hibernate.boot.allow_jdbc_metadata_access", "false");
        configuration.setProperty("hibernate.jdbc.time_zone", "UTC");
        configuration.setProperty("hibernate.show_sql", "false");
        factory = configuration.buildSessionFactory();
    }

    @AfterAll
    static void closeFactory() {
        if (factory != null) factory.close();
    }

    @Test
    void shouldKeepTheTransferredAllergyArchiveState_inActualNativeStorage() throws Exception {
        for (boolean archived : new boolean[] {true, false}) {
            Map<String, String> source = new LinkedHashMap<>();
            source.put("OffendingAgentDescription", "Synthetic archive agent");
            source.put(
                    "ResidualInfo/DataElement/Name",
                    io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeExtensionContract
                            .ALLERGY_ARCHIVED);
            source.put("ResidualInfo/DataElement/DataType", "boolean");
            source.put("ResidualInfo/DataElement/Content", Boolean.toString(archived));
            source.put(
                    "ResidualInfo/DataElement[2]/Name",
                    io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeExtensionContract
                            .ALLERGY_AGE_OF_ONSET);
            source.put("ResidualInfo/DataElement[2]/DataType", "string");
            source.put("ResidualInfo/DataElement[2]/Content", "0012");
            source.put(
                    "ResidualInfo/DataElement[3]/Name",
                    io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeExtensionContract
                            .ALLERGY_ONSET_OF_REACTION);
            source.put("ResidualInfo/DataElement[3]/DataType", "string");
            source.put("ResidualInfo/DataElement[3]/Content", "Immediate");
            // Decision 9: the archive marker is restored only when the import opts in.
            var dto =
                    normalization
                            .allergy(
                                    CdsClinicalFixture.record(
                                            directory, "AllergiesAndAdverseReactions", source))
                            .withArchiveRestoration(true);
            var row =
                    new CdsAllergyPersister(
                                    mock(AllergyDao.class),
                                    mock(PartialDateDao.class),
                                    normalization)
                            .candidate(974233, dto);
            try (Session session = factory.openSession()) {
                var transaction = session.beginTransaction();
                try {
                    session.persist(row);
                    session.flush();
                    Integer id = row.getId();
                    session.clear();
                    assertThat(session.find(Allergy.class, id).getArchived()).isEqualTo(archived);
                    assertThat(session.find(Allergy.class, id).getAgeOfOnset()).isEqualTo("0012");
                    assertThat(session.find(Allergy.class, id).getOnsetOfReaction()).isEqualTo("1");
                    assertThat(
                                    session.createSelectionQuery(
                                                    "select count(a) from Allergy a where a.id=:id and a.archived=false",
                                                    Long.class)
                                            .setParameter("id", id)
                                            .getSingleResult())
                            .isEqualTo(archived ? 0L : 1L);
                } finally {
                    transaction.rollback();
                }
            }
        }
    }

    @Test
    void shouldKeepLongMeasurementValues_whenArchivedThroughTheNativeOrm() {
        String value = "x".repeat(300);
        try (Session session = factory.openSession()) {
            var transaction = session.beginTransaction();
            try {
                var source = new Measurement();
                source.setDemographicId(974233);
                source.setType("WT");
                source.setProviderNo("999998");
                source.setCreateDate(new java.util.Date());
                source.setDateObserved(new java.util.Date());
                source.setDataField(value);
                session.persist(source);
                session.flush();
                var archived =
                        new io.github.carlos_emr.carlos.commn.model.MeasurementsDeleted(source);
                session.persist(archived);
                session.flush();
                Integer id = archived.getId();
                session.clear();
                assertThat(
                                session.find(
                                                io.github.carlos_emr.carlos.commn.model
                                                        .MeasurementsDeleted.class,
                                                id)
                                        .getDataField())
                        .isEqualTo(value);
            } finally {
                transaction.rollback();
            }
        }
    }

    @Test
    void shouldStoreLargeNotesWhole_upToWhatThePreparedRecordColumnAdmits() {
        // casemgmt_note.note is LONGTEXT: a note over 2 MiB is stored whole. A note reaches it
        // through its prepared record, held in cds_import_preparation.payload, a MEDIUMTEXT of
        // 16,777,215 bytes. V1.0.59.14 also checked that column at 1,048,576 bytes; V1.0.59.50
        // removed the check, so a record of 2 MiB is stored and read back whole, even under the
        // packaged server's empty sql_mode. CdsNativePreparationService refuses a record larger
        // than the column before anything is written, and the record's seal refuses one that
        // was ever changed.
        String note = "Synthetic encounter detail \u00e9 \ud83d\ude00\n".repeat(64_000);
        assertThat(note.getBytes(java.nio.charset.StandardCharsets.UTF_8).length)
                .isGreaterThan(2 << 20);
        try (Session session = factory.openSession()) {
            var transaction = session.beginTransaction();
            try {
                session.doWork(
                        connection -> {
                            try (var mode = connection.createStatement()) {
                                mode.execute("SET SESSION sql_mode=''");
                            }
                            long id;
                            try (var insert =
                                    connection.prepareStatement(
                                            "INSERT INTO casemgmt_note (update_date,"
                                                    + "observation_date,demographic_no,note,"
                                                    + "history,uuid) VALUES (NOW(),NOW(),974238,"
                                                    + "?,'',?)",
                                            java.sql.Statement.RETURN_GENERATED_KEYS)) {
                                insert.setString(1, note);
                                insert.setString(2, java.util.UUID.randomUUID().toString());
                                assertThat(insert.executeUpdate()).isEqualTo(1);
                                try (var keys = insert.getGeneratedKeys()) {
                                    assertThat(keys.next()).isTrue();
                                    id = keys.getLong(1);
                                }
                            }
                            try (var read =
                                    connection.prepareStatement(
                                            "SELECT note FROM casemgmt_note WHERE note_id=?")) {
                                read.setLong(1, id);
                                try (var rows = read.executeQuery()) {
                                    assertThat(rows.next()).isTrue();
                                    assertThat(rows.getString(1)).isEqualTo(note);
                                }
                            }
                            // No check on the payload column remains.
                            try (var checks =
                                    connection.prepareStatement(
                                            "SELECT COUNT(*) FROM information_schema.check_constraints"
                                                    + " WHERE constraint_schema=DATABASE()"
                                                    + " AND table_name='cds_import_preparation'")) {
                                try (var rows = checks.executeQuery()) {
                                    assertThat(rows.next()).isTrue();
                                    assertThat(rows.getInt(1)).isZero();
                                }
                            }
                            String record = "{\"content\":\"" + note.replace("\n", "\\n") + "\"}";
                            assertThat(record.getBytes(java.nio.charset.StandardCharsets.UTF_8).length)
                                    .isGreaterThan(2 << 20)
                                    .isLessThanOrEqualTo(CdsNativePreparationService.MAXIMUM);
                            preparation(connection, "e".repeat(64), record);
                            try (var read =
                                    connection.prepareStatement(
                                            "SELECT payload FROM cds_import_preparation WHERE id=?")) {
                                read.setString(1, "e".repeat(64));
                                try (var rows = read.executeQuery()) {
                                    assertThat(rows.next()).isTrue();
                                    assertThat(rows.getString(1)).isEqualTo(record);
                                }
                            }
                        });
            } finally {
                transaction.rollback();
            }
        }
    }

    @Test
    void shouldImportATwoMebibyteNoteWhole_fromTheDocumentAnotherCarlosWrites() throws Exception {
        // CARLOS, then export, then import: the sender's encounter note of over 2 MiB is written
        // whole into MyClinicalNotesContent, its prepared record is stored in and read back from
        // the real cds_import_preparation column, and the receiving note holds the whole text.
        // Before V1.0.59.50 the record exceeded the column's 1 MiB check and the note became the
        // documented placeholder, its text only in the source fields.
        String body = "Synthetic encounter detail \u00e9 \ud83d\ude00\n".repeat(80_000);
        assertThat(body.getBytes(java.nio.charset.StandardCharsets.UTF_8).length)
                .isGreaterThan(2 << 20);
        byte[] document =
                io.github.carlos_emr.carlos.demographic.cdsexport.service
                        .CdsExportNativeHistoryFixture.document(
                        io.github.carlos_emr.carlos.demographic.cds.contract.CdsCategory
                                .CLINICAL_NOTES,
                        null,
                        body);
        var records = new java.util.ArrayList<io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsRecordDto>();
        Path root = Files.createTempDirectory(directory, "large-note-");
        new CdsXmlParser()
                .parse(
                        Files.write(root.resolve("patient.xml"), document),
                        root.resolve("parsed"),
                        io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsInputLimitsDto
                                .defaults(),
                        () -> false,
                        records::add);
        var record =
                records.stream()
                        .filter(found -> found.section().equals("ClinicalNotes"))
                        .findFirst()
                        .orElseThrow();
        String id = "f".repeat(64);
        var stored = new java.util.HashMap<String, CdsImportPreparation>();
        var dao = mock(CdsImportPreparationDao.class);
        org.mockito.Mockito.when(dao.get(org.mockito.ArgumentMatchers.anyString()))
                .thenAnswer(call -> stored.get(call.getArgument(0)));
        org.mockito.Mockito.doAnswer(
                        call -> {
                            CdsImportPreparation row = call.getArgument(0);
                            stored.put(row.getId(), row);
                            return null;
                        })
                .when(dao)
                .persist(org.mockito.ArgumentMatchers.any());
        var manager = mock(org.springframework.transaction.PlatformTransactionManager.class);
        org.mockito.Mockito.when(manager.getTransaction(org.mockito.ArgumentMatchers.any()))
                .thenReturn(new org.springframework.transaction.support.SimpleTransactionStatus(true));
        var settings = new Properties();
        settings.setProperty("cds.import.clinicalZone", "America/Toronto");
        var configuration = new CdsImportConfigurationService(settings);
        var preparation =
                new CdsNativePreparationService(
                        mock(CdsImportLedgerService.class), dao, manager, configuration);
        var providers = mock(CdsProviderResolver.class);
        org.mockito.Mockito.when(
                        providers.resolve(
                                org.mockito.ArgumentMatchers.any(),
                                org.mockito.ArgumentMatchers.any(),
                                org.mockito.ArgumentMatchers.any(),
                                org.mockito.ArgumentMatchers.any(),
                                org.mockito.ArgumentMatchers.anyBoolean()))
                .thenReturn(
                        new io.github.carlos_emr.carlos.demographic.cdsimport.dto
                                .CdsProviderMatchDto(
                                null,
                                io.github.carlos_emr.carlos.demographic.cdsimport.dto
                                        .CdsProviderMatchDto.Outcome.SOURCE_IDENTITY_ABSENT));
        var notes = mock(io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO.class);
        var saved =
                new java.util.concurrent.atomic.AtomicReference<
                        io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote>();
        org.mockito.Mockito.doAnswer(
                        call -> {
                            io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote note =
                                    call.getArgument(0);
                            note.setId(91L);
                            saved.set(note);
                            return null;
                        })
                .when(notes)
                .saveNote(org.mockito.ArgumentMatchers.any());
        var extensions =
                mock(io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteExtDAO.class);
        var extensionIds = new java.util.concurrent.atomic.AtomicLong(500);
        org.mockito.Mockito.doAnswer(
                        call -> {
                            io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteExt row =
                                    call.getArgument(0);
                            row.setId(extensionIds.incrementAndGet());
                            return null;
                        })
                .when(extensions)
                .save(org.mockito.ArgumentMatchers.any());
        var persister =
                new CdsHistoryPersister(
                        fields,
                        normalization,
                        configuration,
                        providers,
                        preparation,
                        notes,
                        mock(io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementIssueDAO.class),
                        mock(io.github.carlos_emr.carlos.casemgmt.dao.IssueDAO.class),
                        extensions);
        var command =
                new CdsImportCommand(
                        directory,
                        "owned-submission",
                        "999998",
                        null,
                        null,
                        "clinic",
                        "pcon-2024-02",
                        false,
                        false,
                        true,
                        0,
                        null,
                        false);
        String run = "11111111-1111-4111-8111-111111111111";
        persister.prepare(run, 1, id, record, command);
        var prepared = stored.values().iterator().next();
        assertThat(prepared.getPayload().getBytes(java.nio.charset.StandardCharsets.UTF_8).length)
                .isGreaterThan(2 << 20);
        try (Session session = factory.openSession()) {
            var transaction = session.beginTransaction();
            try {
                // The record as MariaDB stores it in the real column, read back for the write.
                session.doWork(
                        connection -> {
                            preparation(connection, prepared.getId(), prepared.getPayload());
                            try (var read =
                                    connection.prepareStatement(
                                            "SELECT payload FROM cds_import_preparation WHERE id=?")) {
                                read.setString(1, prepared.getId());
                                try (var rows = read.executeQuery()) {
                                    assertThat(rows.next()).isTrue();
                                    prepared.setPayload(rows.getString(1));
                                }
                            }
                        });
            } finally {
                transaction.rollback();
            }
        }
        var notices =
                new java.util.ArrayList<
                        io.github.carlos_emr.carlos.demographic.cdsimport.dto
                                .CdsClinicalDiagnosticDto>();
        try (var active = org.mockito.Mockito.mockStatic(CdsImportUnitService.class)) {
            persister.write(run, 1, id, 974238, record, command, notices::add);
        }
        String content = saved.get().getNote();
        assertThat(content)
                .startsWith(body)
                .doesNotContain("narrative exceeds the bounded native projection");
        assertThat(notices)
                .extracting(
                        io.github.carlos_emr.carlos.demographic.cdsimport.dto
                                        .CdsClinicalDiagnosticDto
                                ::code)
                .doesNotContain("CDS_NOTE_COMPLETE_TEXT_SOURCE_VIEW");
    }

    @Test
    void shouldReplayPreparationCapacityMigration_removingOnlyTheFormerCheck() throws Exception {
        String migration;
        try (var input =
                getClass()
                        .getResourceAsStream(
                                "/db/migration/common/V1.0.59.50__cds_preparation_payload_capacity.sql")) {
            assertThat(input).isNotNull();
            migration =
                    new String(input.readNBytes(65536), java.nio.charset.StandardCharsets.UTF_8);
            assertThat(input.read()).isEqualTo(-1);
        }
        String fixture = "cds_preparation_capacity_fixture";
        String replay = migration.replace("cds_import_preparation", fixture);
        try (Session session = factory.openSession()) {
            session.doWork(
                    connection -> {
                        try (var query = connection.createStatement()) {
                            // The V1.0.59.14 shape, with the column check it wrote.
                            query.execute(
                                    "CREATE TABLE `cds_preparation_capacity_fixture` ("
                                            + "id CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,"
                                            + "payload MEDIUMTEXT NOT NULL CHECK (OCTET_LENGTH(payload) <= 1048576))"
                                            + " ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci");
                            try {
                                query.execute(
                                        "INSERT INTO `cds_preparation_capacity_fixture` VALUES ('kept','retained record')");
                                assertThat(fixtureChecks(connection)).isEqualTo(1);
                                replayMigration(connection, replay);
                                assertThat(fixtureChecks(connection)).isZero();
                                String removed = fixtureDefinition(connection);
                                assertThat(removed)
                                        .contains("`payload` mediumtext", "NOT NULL", "utf8mb4_unicode_ci")
                                        .doesNotContain("CHECK");
                                replayMigration(connection, replay);
                                assertThat(fixtureDefinition(connection)).isEqualTo(removed);
                                try (var insert =
                                        connection.prepareStatement(
                                                "INSERT INTO `cds_preparation_capacity_fixture` VALUES ('large',?)")) {
                                    insert.setString(1, "x".repeat(2 << 20));
                                    assertThat(insert.executeUpdate()).isEqualTo(1);
                                }
                                try (var rows =
                                        query.executeQuery(
                                                "SELECT id, OCTET_LENGTH(payload) FROM `cds_preparation_capacity_fixture` ORDER BY id")) {
                                    assertThat(rows.next()).isTrue();
                                    assertThat(rows.getString(1)).isEqualTo("kept");
                                    assertThat(rows.getLong(2)).isEqualTo(15);
                                    assertThat(rows.next()).isTrue();
                                    assertThat(rows.getLong(2)).isEqualTo(2 << 20);
                                }
                                // Another check on the column is not this migration's to drop.
                                query.execute(
                                        "ALTER TABLE `cds_preparation_capacity_fixture` ADD CONSTRAINT"
                                                + " `local_payload` CHECK (OCTET_LENGTH(payload) <= 999999999)");
                                assertThatThrownBy(() -> replayMigration(connection, replay))
                                        .isInstanceOf(java.sql.SQLException.class)
                                        .hasMessageContaining("Review the checks");
                                assertThat(fixtureChecks(connection)).isEqualTo(1);
                            } finally {
                                query.execute("DROP TABLE `cds_preparation_capacity_fixture`");
                                query.execute(
                                        "DROP PROCEDURE IF EXISTS carlos_cds_preparation_capacity_1_0_59_50");
                            }
                        }
                    });
        }
    }

    /** Runs a migration's statements as Flyway does, honouring its DELIMITER blocks. */
    private static void replayMigration(java.sql.Connection connection, String sql)
            throws java.sql.SQLException {
        String delimiter = ";";
        var statement = new StringBuilder();
        for (String line : sql.split("\n", -1)) {
            String trimmed = line.strip();
            if (trimmed.startsWith("DELIMITER ")) {
                delimiter = trimmed.substring("DELIMITER ".length()).strip();
                continue;
            }
            statement.append(line).append('\n');
            String text = statement.toString().strip();
            if (text.endsWith(delimiter)) {
                String executable = text.substring(0, text.length() - delimiter.length()).strip();
                statement.setLength(0);
                if (executable.isEmpty()
                        || executable.lines().allMatch(part -> part.strip().startsWith("--")))
                    continue;
                try (var query = connection.createStatement()) {
                    query.execute(executable);
                }
            }
        }
    }

    private static int fixtureChecks(java.sql.Connection connection) throws java.sql.SQLException {
        try (var query = connection.createStatement();
                var rows =
                        query.executeQuery(
                                "SELECT COUNT(*) FROM information_schema.check_constraints"
                                        + " WHERE constraint_schema=DATABASE()"
                                        + " AND table_name='cds_preparation_capacity_fixture'")) {
            assertThat(rows.next()).isTrue();
            return rows.getInt(1);
        }
    }

    private static String fixtureDefinition(java.sql.Connection connection)
            throws java.sql.SQLException {
        try (var query = connection.createStatement();
                var rows =
                        query.executeQuery("SHOW CREATE TABLE `cds_preparation_capacity_fixture`")) {
            assertThat(rows.next()).isTrue();
            return rows.getString(2);
        }
    }

    private static void preparation(java.sql.Connection connection, String id, String payload)
            throws java.sql.SQLException {
        try (var insert =
                connection.prepareStatement(
                        "INSERT INTO cds_import_preparation (id,run_id,unit_key,source_digest,"
                                + "options_digest,ruleset_digest,payload_type,payload,digest)"
                                + " VALUES (?,?,?,?,?,?,?,?,?)")) {
            insert.setString(1, id);
            insert.setString(2, "11111111-1111-4111-8111-111111111111");
            insert.setString(3, id);
            insert.setString(4, "a".repeat(64));
            insert.setString(5, "b".repeat(64));
            insert.setString(6, "c".repeat(64));
            insert.setString(
                    7,
                    io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsHistoryNativeDto.class
                            .getName());
            insert.setString(8, payload);
            insert.setString(9, "f".repeat(64));
            insert.executeUpdate();
        }
    }

    @Test
    void shouldReplayArchiveCapacityMigration_withoutChangingRowsOrAdoptedMetadata()
            throws Exception {
        String migration;
        try (var input =
                getClass()
                        .getResourceAsStream(
                                "/db/migration/common/V1.0.59.26__cds_measurements_deleted_capacity.sql")) {
            assertThat(input).isNotNull();
            migration =
                    new String(input.readNBytes(16384), java.nio.charset.StandardCharsets.UTF_8);
            assertThat(input.read()).isEqualTo(-1);
        }
        String fixture = "cds_archive_capacity_fixture";
        String replay = migration.replace("measurementsDeleted", fixture);
        try (Session session = factory.openSession()) {
            session.doWork(
                    connection -> {
                        try (var query = connection.createStatement()) {
                            query.execute(
                                    "CREATE TABLE `cds_archive_capacity_fixture` LIKE `measurementsDeleted`");
                            try {
                                String attributes =
                                        " CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'kept' COMMENT 'archive fixture'";
                                query.execute(
                                        "ALTER TABLE `cds_archive_capacity_fixture` MODIFY `dataField` VARCHAR(255)"
                                                + attributes);
                                try (var insert =
                                        connection.prepareStatement(
                                                "INSERT INTO `cds_archive_capacity_fixture`"
                                                        + " (demographicNo,dataField,dateEntered,dateDeleted,originalId,type,measuringInstruction) VALUES (?,?,?,?,?,?,?)")) {
                                    insert.setInt(1, 974233);
                                    insert.setString(2, "retained fixture");
                                    insert.setTimestamp(3, java.sql.Timestamp.from(Instant.now()));
                                    insert.setTimestamp(4, java.sql.Timestamp.from(Instant.now()));
                                    insert.setInt(5, 1);
                                    insert.setString(6, "WT");
                                    insert.setString(7, "");
                                    assertThat(insert.executeUpdate()).isEqualTo(1);
                                }
                                replayArchiveMigration(connection, replay);
                                String widened = archiveTableDefinition(connection);
                                assertThat(widened)
                                        .contains(
                                                "mediumtext",
                                                "utf8mb4_unicode_ci",
                                                "DEFAULT 'kept'",
                                                "archive fixture");
                                replayArchiveMigration(connection, replay);
                                assertThat(archiveTableDefinition(connection)).isEqualTo(widened);
                                try (var rows =
                                        query.executeQuery(
                                                "SELECT dataField FROM `cds_archive_capacity_fixture` WHERE originalId=1")) {
                                    assertThat(rows.next()).isTrue();
                                    assertThat(rows.getString(1)).isEqualTo("retained fixture");
                                }
                                query.execute(
                                        "ALTER TABLE `cds_archive_capacity_fixture` MODIFY `dataField` LONGTEXT"
                                                + attributes);
                                String adopted = archiveTableDefinition(connection);
                                replayArchiveMigration(connection, replay);
                                assertThat(archiveTableDefinition(connection)).isEqualTo(adopted);
                            } finally {
                                query.execute("DROP TABLE `cds_archive_capacity_fixture`");
                            }
                        }
                    });
        }
    }

    private static void replayArchiveMigration(java.sql.Connection connection, String sql)
            throws java.sql.SQLException {
        for (String statement : sql.split(";")) {
            if (!statement.isBlank())
                try (var query = connection.createStatement()) {
                    query.execute(statement);
                }
        }
    }

    private static String archiveTableDefinition(java.sql.Connection connection)
            throws java.sql.SQLException {
        try (var query = connection.createStatement();
                var rows = query.executeQuery("SHOW CREATE TABLE `cds_archive_capacity_fixture`")) {
            assertThat(rows.next()).isTrue();
            return rows.getString(2);
        }
    }

    @Test
    void shouldRefuseProjection_whenRepresentationIsMissingAfterRecordedReleaseMigration() {
        try (Session session = factory.openSession()) {
            var transaction = session.beginTransaction();
            try {
                var dao = new io.github.carlos_emr.carlos.commn.dao.CdsLegacyProjectionDao();
                ReflectionTestUtils.setField(dao, "entityManager", session);
                // The test table does not exist; the two real shipped Flyway versions do.
                // No existing table is renamed or dropped to exercise this recovery contract.
                for (String version : java.util.List.of("1.0.59.8.1", "1.0.59.10")) {
                    assertThatThrownBy(
                                    () ->
                                            ReflectionTestUtils.invokeMethod(
                                                    dao,
                                                    "representationTableAvailable",
                                                    "cds_absent_projection_contract_test",
                                                    version))
                            .isInstanceOf(
                                    io.github.carlos_emr.carlos.commn.model
                                            .CdsLegacyProjectionException.class);
                }
            } finally {
                transaction.rollback();
            }
        }
    }

    @Test
    void shouldPersistSeparateArchiveDirectionsAndDispensing_withTheInstalledSchema() throws Exception {
        var regimen = new io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeExtensionContract.ArchiveRegimen(
                "Synthetic archive medication", "12345678", "1/2", "bottle", "Take as directed.\nHold if directed.",
                "Keep refrigerated.\nSupply in original packaging.");
        var source = Map.of("DrugName", regimen.name(), "DrugIdentificationNumber", regimen.din(),
                "Quantity", "1/2 bottle", "PrescriptionInstructions", regimen.patientDirections(),
                "ResidualInfo/DataElement/Name", io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeExtensionContract.MEDICATION_ARCHIVE_REGIMEN,
                "ResidualInfo/DataElement/DataType", "string", "ResidualInfo/DataElement/Content", regimen.encode());
        var normalized = normalization.medication(CdsClinicalFixture.record(directory, "MedicationsAndTreatments", source));
        var medication = new CdsMedicationPersister(mock(DrugDao.class), mock(PartialDateDao.class), normalization).candidate(42, normalized);
        try (Session session = factory.openSession()) {
            var transaction = session.beginTransaction();
            try {
                strict(session);
                session.persist(medication);
                session.flush();
                session.clear();
                var stored = session.find(Drug.class, medication.getId());
                assertThat(stored.getQuantity()).isEqualTo(regimen.quantity());
                assertThat(stored.getUnitName()).isEqualTo(regimen.dispenseUnit());
                assertThat(stored.getSpecial()).isEqualTo(regimen.patientDirections());
                assertThat(stored.getSpecialInstruction()).isEqualTo(regimen.pharmacyInstructions());
                assertThat(stored.getRepeat()).isNull();
            } finally {
                transaction.rollback();
            }
        }
    }

    @Test
    void shouldRoundTripCompleteMedicationStrengthAndSourceAuthor_withoutTruncationOrInventedDates()
            throws Exception {
        Map<String, String> source = new LinkedHashMap<>();
        source.put("DrugName", "Synthetic source formulation");
        source.put("Strength/Amount", "A".repeat(32768));
        source.put("Strength/UnitOfMeasure", "U".repeat(32768));
        source.put("PrescribedBy/Name/FirstName", "F".repeat(50));
        source.put("PrescribedBy/Name/LastName", "L".repeat(50));
        source.put("Notes", "😀".repeat(32768));
        source.put("Dosage", "1.25");
        source.put("DosageUnitOfMeasure", "tablet");
        source.put("Route", "oral");
        source.put("Frequency", "OD");
        source.put("Quantity", "30");
        source.put("NumberOfRefills", "0");
        source.put("PrescriptionStatus", "Active");
        source.put("SubstitutionNotAllowed", "N");
        source.put("NonAuthoritativeIndicator", "N");
        var dto =
                normalization.medication(
                        CdsClinicalFixture.record(directory, "MedicationsAndTreatments", source));
        Drug drug =
                new CdsMedicationPersister(
                                mock(DrugDao.class), mock(PartialDateDao.class), normalization)
                        .candidate(42, dto);
        try (Session session = factory.openSession()) {
            var transaction = session.beginTransaction();
            try {
                strict(session);
                session.persist(drug);
                session.flush();
                int id = drug.getId();
                session.clear();
                Drug read = session.find(Drug.class, id);
                assertThat(read.getDosage())
                        .isEqualTo(
                                source.get("Strength/Amount")
                                        + " "
                                        + source.get("Strength/UnitOfMeasure"));
                assertThat(read.getComment()).isEqualTo(source.get("Notes"));
                assertThat(read.getOutsideProviderName()).hasSize(101);
                assertThat(read.getProviderNo()).isEmpty();
                assertThat(read.getCdsProjectionIncomplete()).isFalse();
                assertThat(read.getCdsDoseText()).isEqualTo("1.25");
                assertThat(read.getRxDate()).isNull();
                assertThat(read.getWrittenDate()).isNull();
                assertThat(read.getEndDate()).isNull();
                read.setCdsProjectionIncomplete(true);
                session.flush();
                session.clear();
                assertThat(session.find(Drug.class, id).getCdsProjectionIncomplete()).isTrue();
            } finally {
                transaction.rollback();
            }
            session.clear();
            assertThat(session.find(Drug.class, drug.getId())).isNull();
        }
    }

    @Test
    void shouldPreserveContactNamePhonesAndUnknownConsent_throughNativeOrmRoundTrip()
            throws Exception {
        Map<String, String> source = new LinkedHashMap<>();
        source.put("Name/FirstName", "F".repeat(50));
        source.put("Name/MiddleName", "M".repeat(50));
        source.put("Name/LastName", "Synthetic family");
        source.put("PhoneNumber/@phoneNumberType", "R");
        source.put("PhoneNumber/phoneNumber", "4165551234");
        source.put("PhoneNumber/extension", "12345");
        var dto =
                new CdsContactNormalizationService(fields)
                        .normalize(CdsClinicalFixture.record(directory, "Contact", source));
        var persister =
                new CdsContactPersister(
                        mock(ContactDao.class),
                        mock(DemographicContactDao.class),
                        mock(CdsImportLedgerService.class));
        Contact contact = persister.candidate(dto);
        try (Session session = factory.openSession()) {
            var transaction = session.beginTransaction();
            try {
                strict(session);
                session.persist(contact);
                session.flush();
                DemographicContact association =
                        persister.association(
                                42, contact.getId(), dto.roles().getFirst(), command(), dto);
                session.persist(association);
                session.flush();
                int id = association.getId();
                session.clear();
                Contact read = session.find(Contact.class, contact.getId());
                assertThat(read.getFirstName()).hasSize(101);
                assertThat(read.getResidencePhone()).isEqualTo("416-555-1234 ext. 12345");
                assertThat(read.residencePhoneAsNumber().stored()).isEqualTo("+14165551234;ext=12345");
                assertThat(read.getUpdateDate()).isNotNull();
                DemographicContact link = session.find(DemographicContact.class, id);
                assertThat(link.getConsentToContact()).isNull();
                assertThat(link.isConsentToContact()).isFalse();
                assertThat(link.getUpdateDate()).isNotNull();
                assertThat(link.getCreator()).isEqualTo("999998");
            } finally {
                transaction.rollback();
            }
            session.clear();
            assertThat(session.find(Contact.class, contact.getId())).isNull();
        }
    }

    @Test
    void shouldPreserveCareTextBeyond255CharactersAndDatePrecision_throughNativeStorage()
            throws Exception {
        var dto =
                new CdsCareNormalizationService(fields, normalization)
                        .normalize(
                                CdsClinicalFixture.record(
                                        directory,
                                        "DiabetesSelfManagementCollaborative",
                                        Map.of(
                                                "Date",
                                                "2020-01-01",
                                                "CodeValue",
                                                "44943-9",
                                                "DocumentedGoals",
                                                "😀".repeat(2049))),
                                command());
        var persister =
                new CdsCarePersister(
                        mock(MeasurementDao.class),
                        mock(MeasurementsExtDao.class),
                        mock(MeasurementTypeDao.class),
                        mock(CdsImportLedgerService.class));
        ReflectionTestUtils.setField(persister, "clinicalZone", "America/Toronto");
        Measurement measurement = persister.candidate(42, dto);
        try (Session session = factory.openSession()) {
            var transaction = session.beginTransaction();
            try {
                strict(session);
                session.persist(measurement);
                session.flush();
                MeasurementsExt precision = new MeasurementsExt();
                precision.setMeasurementId(measurement.getId());
                precision.setKeyVal("date_precision");
                precision.setVal("FULL_DATE");
                session.persist(precision);
                session.flush();
                int id = measurement.getId();
                session.clear();
                Measurement read = session.find(Measurement.class, id);
                assertThat(read.getDataField()).isEqualTo("😀".repeat(2049));
                assertThat(read.getProviderNo()).isEmpty();
                assertThat(read.getDateObserved().toInstant())
                        .isEqualTo(Instant.parse("2020-01-01T05:00:00Z"));
                assertThat(session.find(MeasurementsExt.class, precision.getId()).getVal())
                        .isEqualTo("FULL_DATE");
            } finally {
                transaction.rollback();
            }
            session.clear();
            assertThat(session.find(Measurement.class, measurement.getId())).isNull();
        }
    }

    @Test
    void shouldRejectNumericValidationAndWrongUnitMeaning_inBoundedNativeTypeQuery() {
        try (Session session = factory.openSession()) {
            var transaction = session.beginTransaction();
            try {
                strict(session);
                session.createMutationQuery("delete MeasurementType where type='CDS_CARE_VALUE'")
                        .executeUpdate();
                Validations validation = new Validations();
                validation.setName("CDS source text (no numeric inference)");
                validation.setMaxLength(null);
                session.persist(validation);
                session.flush();
                MeasurementType type = new MeasurementType();
                type.setType("CDS_CARE_VALUE");
                type.setTypeDisplayName("Synthetic source text");
                type.setTypeDescription("Synthetic source text");
                type.setMeasuringInstruction("Uninterpreted source care value");
                type.setValidation(validation.getId().toString());
                session.persist(type);
                session.flush();
                MeasurementTypeDaoImpl dao =
                        new MeasurementTypeDaoImpl(
                                new ConcurrentMapCacheManager(
                                        io.github.carlos_emr.carlos.config.CacheConfig
                                                .MEASUREMENT_TYPES));
                ReflectionTestUtils.setField(dao, "entityManager", session);
                assertThat(
                                dao.hasCdsImportType(
                                        "CDS_CARE_VALUE", "Uninterpreted source care value"))
                        .isTrue();
                assertThat(dao.hasCdsImportType("CDS_CARE_VALUE", "Invented interpretation"))
                        .isFalse();
                validation.setNumeric(Boolean.TRUE);
                session.flush();
                assertThat(
                                dao.hasCdsImportType(
                                        "CDS_CARE_VALUE", "Uninterpreted source care value"))
                        .isFalse();
            } finally {
                transaction.rollback();
            }
        }
    }

    @Test
    void shouldPreserveExactUnicodeInActualProviderDao_againstLatin1Directory() throws Exception {
        try (Session session = factory.openSession()) {
            var transaction = session.beginTransaction();
            try {
                strict(session);
                // A connection-local table shadows the directory only for this test; no real
                // provider row or schema is changed.
                session.createNativeMutationQuery(
                                "CREATE TEMPORARY TABLE provider (provider_no VARCHAR(6) PRIMARY"
                                        + " KEY, first_name VARCHAR(30) CHARACTER SET latin1 COLLATE"
                                        + " latin1_swedish_ci NOT NULL, last_name VARCHAR(30) CHARACTER"
                                        + " SET latin1 COLLATE latin1_swedish_ci NOT NULL, INDEX"
                                        + " cds_provider_name(first_name,last_name,provider_no))"
                                        + " ENGINE=InnoDB")
                        .executeUpdate();
                session.createNativeMutationQuery(
                                "INSERT INTO provider(provider_no,first_name,last_name)"
                                        + " VALUES('T001',:first,:last)")
                        .setParameter("first", "Élodie")
                        .setParameter("last", "Müller")
                        .executeUpdate();
                var dao = new io.github.carlos_emr.carlos.PMmodule.dao.ProviderDaoImpl();
                ReflectionTestUtils.setField(dao, "entityManager", session);
                // information_schema describes the permanent table, so supply the actual temporary
                // table's known charset and collation cache.
                // The complete production DAO query and its bound values still execute against real
                // MariaDB unchanged.
                var cache =
                        Class.forName(
                                        "io.github.carlos_emr.carlos.PMmodule.dao.ProviderDaoImpl$CdsNameCharsets")
                                .getDeclaredConstructor(
                                        String.class, String.class, String.class, String.class);
                cache.setAccessible(true);
                @SuppressWarnings("unchecked")
                var reference =
                        (java.util.concurrent.atomic.AtomicReference<Object>)
                                ReflectionTestUtils.getField(dao, "cdsNameCharsets");
                assertThat(reference).isNotNull();
                reference.set(cache.newInstance(
                        "latin1", "latin1_swedish_ci", "latin1", "latin1_swedish_ci"));
                assertThat(dao.findCdsProviderNosByExactName("Élodie", "Müller"))
                        .containsExactly("T001");
                assertThat(dao.findCdsProviderNosByExactName("élodie", "Müller")).isEmpty();
                assertThat(dao.findCdsProviderNosByExactName("Elodie", "Müller")).isEmpty();
                assertThat(dao.findCdsProviderNosByExactName("Élodie ", "Müller")).isEmpty();
                assertThat(dao.findCdsProviderNosByExactName("中文", "Müller")).isEmpty();
                session.createNativeMutationQuery(
                                "UPDATE provider SET first_name=:first WHERE provider_no='T001'")
                        .setParameter("first", "Élodie ")
                        .executeUpdate();
                assertThat(dao.findCdsProviderNosByExactName("Élodie ", "Müller"))
                        .containsExactly("T001");
                assertThat(dao.findCdsProviderNosByExactName("Élodie", "Müller")).isEmpty();
            } finally {
                session.createNativeMutationQuery("DROP TEMPORARY TABLE IF EXISTS provider")
                        .executeUpdate();
                transaction.rollback();
            }
        }
    }

    @Test
    void shouldStoreValuesRestoredFromCarlosSourceCarriers_inTheirNativeColumns() throws Exception {
        // #6198: the native columns written from a CARLOS sender's carriers, read back as the
        // export capture reads them (text casts), which the retained reconcilers' baseline
        // witness compares with the sealed preparation.
        var json = new com.fasterxml.jackson.databind.ObjectMapper();
        var drugRow = new LinkedHashMap<String, String>();
        drugRow.put("quantity", "100");
        drugRow.put("unit", "");
        drugRow.put("unitName", "mL");
        drugRow.put("prn", "1");
        String ingredients = "[{\"name\":\"A\",\"strength\":\"1\",\"unit\":\"g/100 g\"}]";
        drugRow.put("BN", "Synthetic liquid");
        drugRow.put("medication_components", ingredients);
        Map<String, String> rx = new LinkedHashMap<>();
        carrier(
                rx,
                io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeExtensionContract
                        .MEDICATION_SOURCE_CONTEXT,
                json.writeValueAsString(Map.of("version", 1, "fields", drugRow)));
        rx.put("DrugName", "Synthetic liquid");
        rx.put("Quantity", "100 mL");
        rx.put("Frequency", "BID PRN");
        var medication =
                normalization.medication(
                        CdsClinicalFixture.record(directory, "MedicationsAndTreatments", rx));
        Drug drug =
                new CdsMedicationPersister(
                                mock(DrugDao.class), mock(PartialDateDao.class), normalization)
                        .candidate(42, medication);
        var prevention = new LinkedHashMap<String, String>();
        prevention.put("provider_no", "-1");
        prevention.put("next_date", "2025-02-28");
        prevention.put("refused", "0");
        var name = new LinkedHashMap<String, String>();
        name.put("keyval", "providerName");
        name.put("val", "FAKE-Other  clinician café");
        Map<String, String> vaccine = new LinkedHashMap<>();
        carrier(
                vaccine,
                io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeExtensionContract
                        .PREVENTION_SOURCE_CONTEXT,
                json.writeValueAsString(
                        Map.of(
                                "version",
                                1,
                                "prevention",
                                prevention,
                                "extensions",
                                java.util.List.of(name))));
        vaccine.put("ImmunizationName", "Synthetic vaccine");
        vaccine.put("RefusedFlag/ynIndicatorsimple", "N");
        var immunization =
                normalization.immunization(
                        CdsClinicalFixture.record(directory, "Immunizations", vaccine));
        try (Session session = factory.openSession()) {
            var transaction = session.beginTransaction();
            boolean previous =
                    org.springframework.transaction.support.TransactionSynchronizationManager
                            .isActualTransactionActive();
            try {
                strict(session);
                session.persist(drug);
                session.flush();
                Object[] stored =
                        session.createNativeQuery(
                                        "select quantity, unitName, CAST(prn AS CHAR), medication_components from drugs"
                                                + " where drugid = :id",
                                        Object[].class)
                                .setParameter("id", drug.getId())
                                .getSingleResult();
                assertThat(stored).containsExactly("100", "mL", "1", ingredients);
                var preventions = new PreventionMergedDemographicDaoImpl();
                var extensions = new PreventionExtDaoImpl();
                var dates = new PartialDateDaoImpl();
                for (Object dao : new Object[] {preventions, extensions, dates})
                    ReflectionTestUtils.setField(dao, "entityManager", session);
                org.springframework.transaction.support.TransactionSynchronizationManager
                        .setActualTransactionActive(true);
                var receipt =
                        new CdsImmunizationPersister(
                                        preventions,
                                        extensions,
                                        normalization,
                                        "America/Toronto")
                                .write(42, "T099", immunization);
                session.flush();
                int id = Integer.parseInt(receipt.get("preventions"));
                Object[] parent =
                        session.createNativeQuery(
                                        "select provider_no, CAST(next_date AS CHAR) from"
                                                + " preventions where id = :id",
                                        Object[].class)
                                .setParameter("id", id)
                                .getSingleResult();
                assertThat(parent).containsExactly("-1", "2025-02-28");
                assertThat(
                                session.createNativeQuery(
                                                "select val from preventionsExt where"
                                                        + " prevention_id = :id and keyval ="
                                                        + " 'providerName'",
                                                String.class)
                                        .setParameter("id", id)
                                        .getResultList())
                        .containsExactly("FAKE-Other  clinician café");
            } finally {
                org.springframework.transaction.support.TransactionSynchronizationManager
                        .setActualTransactionActive(previous);
                transaction.rollback();
            }
        }
    }

    /** One residual element as the CARLOS exporter writes it, every space escaped. */
    private static void carrier(Map<String, String> values, String name, String json) {
        values.put("ResidualInfo/DataElement[1]/Name", name);
        values.put("ResidualInfo/DataElement[1]/DataType", "string");
        values.put("ResidualInfo/DataElement[1]/Content", json.replace(" ", "\\u0020"));
    }

    @Test
    void shouldRetainUnknownAndYearPrecisionInImmunizationWriter_withAlphanumericAuditCreator()
            throws Exception {
        try (Session session = factory.openSession()) {
            var transaction = session.beginTransaction();
            boolean previous =
                    org.springframework.transaction.support.TransactionSynchronizationManager
                            .isActualTransactionActive();
            try {
                strict(session);
                var preventions = new PreventionMergedDemographicDaoImpl();
                var extensions = new PreventionExtDaoImpl();
                var dates = new PartialDateDaoImpl();
                for (Object dao : new Object[] {preventions, extensions, dates})
                    ReflectionTestUtils.setField(dao, "entityManager", session);
                var writer =
                        new CdsImmunizationPersister(
                                preventions, extensions, normalization, "America/Toronto");
                org.springframework.transaction.support.TransactionSynchronizationManager
                        .setActualTransactionActive(true);
                for (String precision : java.util.List.of("UNKNOWN", "YEAR", "FULL_DATE")) {
                    Map<String, String> source = new LinkedHashMap<>();
                    source.put("ImmunizationName", "Synthetic vaccine");
                    source.put(
                            "RefusedFlag/ynIndicatorsimple", precision.equals("YEAR") ? "Y" : "N");
                    if (precision.equals("YEAR")) source.put("Date/YearOnly", "2019");
                    if (precision.equals("FULL_DATE")) source.put("Date/FullDate", "2019-01-01");
                    var normalized =
                            normalization.immunization(
                                    CdsClinicalFixture.record(directory, "Immunizations", source));
                    var receipt = writer.write(42, "T099", normalized);
                    session.flush();
                    session.clear();
                    Prevention stored =
                            session.find(
                                    Prevention.class, Integer.valueOf(receipt.get("preventions")));
                    assertThat(stored.getCreatorProviderNo()).isEqualTo("T099");
                    assertThat(stored.getProviderNo())
                            .isEmpty(); // Audit actor never becomes the administering clinician.
                    assertThat(stored.isRefused()).isEqualTo(precision.equals("YEAR"));
                    assertThat(stored.isNever()).isFalse();
                    assertThat(stored.isDeleted()).isFalse();
                    assertThat(stored.isIneligible()).isFalse();
                    assertThat(stored.isCompletedExternally()).isFalse();
                    if (precision.equals("UNKNOWN"))
                        assertThat(stored.getPreventionDate()).isNull();
                    else assertThat(stored.getPreventionDate()).isNotNull();
                    var read =
                            new CdsTemporalReadService(dates)
                                    .date(
                                            stored.getPreventionDate(),
                                            PartialDate.PREVENTION,
                                            stored.getId(),
                                            PartialDate.PREVENTION_PREVENTIONDATE);
                    var extra = extensions.getPreventionExt(stored.getId());
                    assertThat(extra).containsEntry("cdsDatePrecision", precision);
                    if (precision.equals("UNKNOWN")) {
                        assertThat(read.getPrecision()).isEqualTo("UNKNOWN");
                    } else {
                        assertThat(read.getPrecision()).isEqualTo("FULL_DATE");
                        assertThat(read.getValue()).isEqualTo("2019-01-01");
                    }
                    if (precision.equals("YEAR"))
                        assertThat(extra).containsEntry("cdsDateOriginal", "2019")
                                .containsEntry("comments", "Imported date was year-only: 2019."
                                        + " January 1 is a placeholder; the exact date is unknown.");
                    else assertThat(extra).doesNotContainKey("comments");
                }
            } finally {
                org.springframework.transaction.support.TransactionSynchronizationManager
                        .setActualTransactionActive(previous);
                transaction.rollback();
            }
        }
    }

    @Test
    @ResourceLock("java.util.TimeZone")
    void shouldPreserveEarlyCivilDatesAndRecordedPrecision_throughNativeImmunizationWriter()
            throws Exception {
        withImmunizationTransaction(
                (session, writer, dates, extensions) -> {
                    for (String[] choice :
                            java.util.List.of(
                                    new String[] {"YearOnly", "0001", "YEAR"},
                                    new String[] {"YearMonth", "1500-02", "MONTH"},
                                    new String[] {"FullDate", "0001-01-01", "FULL_DATE"},
                                    new String[] {"FullDate", "0999-12-31", "FULL_DATE"},
                                    new String[] {"FullDate", "1000-01-01", "FULL_DATE"},
                                    new String[] {"FullDate", "1500-01-01", "FULL_DATE"},
                                    new String[] {"FullDate", "1582-10-15", "FULL_DATE"},
                                    new String[] {"FullDate", "9999-12-31", "FULL_DATE"})) {
                        var source = immunizationDate(choice[0], choice[1]);
                        writer.validate(source);
                        var receipt = writer.write(42, "T099", source);
                        session.flush();
                        session.clear();
                        int id = Integer.parseInt(receipt.get("preventions"));
                        Prevention stored = session.find(Prevention.class, id);
                        assertThat(stored.getCreatorProviderNo()).isEqualTo("T099");
                        assertThat(nativePreventionDate(session, id))
                                .as("stored civil date for %s", choice[1])
                                .isEqualTo(source.date().earliest().toString());
                        var read =
                                new CdsTemporalReadService(dates)
                                        .date(
                                                stored.getPreventionDate(),
                                                PartialDate.PREVENTION,
                                                id,
                                                PartialDate.PREVENTION_PREVENTIONDATE);
                        assertThat(read.getPrecision()).isEqualTo("FULL_DATE");
                        assertThat(read.getValue()).isEqualTo(source.date().earliest().toString());
                        var preventionRead =
                                io.github.carlos_emr.carlos.prevention.dto.PreventionDateDTO.from(
                                        stored.getPreventionDate(),
                                        dates.getFormat(
                                                PartialDate.PREVENTION,
                                                id,
                                                PartialDate.PREVENTION_PREVENTIONDATE));
                        assertThat(preventionRead.getOriginalValue()).isEqualTo(source.date().earliest().toString());
                        assertThat(extensions.getPreventionExt(id))
                                .containsEntry("cdsDateOriginal", choice[1])
                                .containsEntry("cdsDatePrecision", choice[2]);
                    }
                });
    }

    @Test
    @ResourceLock("java.util.TimeZone")
    void shouldRefuseUnrepresentableCalendarDaysAndTimestampFolds_beforeNativeWriting()
            throws Exception {
        withImmunizationTransaction(
                (session, writer, dates, extensions) -> {
                    Map<String, Long> before = nativeTemporalRowCounts(session);
                    for (String[] choice :
                            java.util.List.of(
                                    new String[] {
                                        "FullDate", "1582-10-10", "CDS_NATIVE_DATE_REQUIRES_REVIEW"
                                    },
                                    new String[] {
                                        "FullDateTime",
                                        "2020-11-01T01:30:00-04:00",
                                        "CDS_NATIVE_TIMESTAMP_REQUIRES_REVIEW"
                                    },
                                    new String[] {
                                        "FullDateTime",
                                        "2020-11-01T01:30:00",
                                        "CDS_LOCAL_TIME_REQUIRES_REVIEW"
                                    },
                                    new String[] {
                                        "FullDateTime",
                                        "2020-03-08T02:30:00",
                                        "CDS_LOCAL_TIME_REQUIRES_REVIEW"
                                    })) {
                        var source = immunizationDate(choice[0], choice[1]);
                        assertThatThrownBy(() -> writer.validate(source))
                                .isInstanceOf(
                                        io.github.carlos_emr.carlos.commn.model.CdsClinicalException
                                                .class)
                                .hasMessage(choice[2] + " (Date)");
                        assertThatThrownBy(() -> writer.write(42, "T099", source))
                                .isInstanceOf(
                                        io.github.carlos_emr.carlos.commn.model.CdsClinicalException
                                                .class)
                                .hasMessage(choice[2] + " (Date)");
                        assertThat(source.date().original()).isEqualTo(choice[1]);
                        session.flush();
                        assertThat(nativeTemporalRowCounts(session)).isEqualTo(before);
                    }
                });
    }

    @Test
    @ResourceLock("java.util.TimeZone")
    void shouldFloorTimestampPrecisionBeforeDatetimeZeroRounding_withLaterFoldKeepingItsInstant()
            throws Exception {
        withImmunizationTransaction(
                (session, writer, dates, extensions) -> {
                    for (String[] choice :
                            java.util.List.of(
                                    new String[] {
                                        "2020-12-31T23:59:59.999999-05:00",
                                        "2021-01-01T04:59:59Z",
                                        "2020-12-31"
                                    },
                                    new String[] {
                                        "2020-11-01T01:30:00-05:00",
                                        "2020-11-01T06:30:00Z",
                                        "2020-11-01"
                                    })) {
                        var source = immunizationDate("FullDateTime", choice[0]);
                        writer.validate(source);
                        var receipt = writer.write(42, "T099", source);
                        session.flush();
                        session.clear();
                        int id = Integer.parseInt(receipt.get("preventions"));
                        Prevention stored = session.find(Prevention.class, id);
                        assertThat(stored.getPreventionDate().toInstant())
                                .isEqualTo(Instant.parse(choice[1]));
                        assertThat(nativePreventionDate(session, id)).isEqualTo(choice[2]);
                        assertThat(
                                        io.github.carlos_emr.carlos.prevention.dto.PreventionDateDTO
                                                .from(stored.getPreventionDate(), null)
                                                .getOriginalValue())
                                .isEqualTo(choice[2]);
                        assertThat(extensions.getPreventionExt(id))
                                .containsEntry("cdsDateOriginal", choice[0])
                                .containsEntry("cdsDatePrecision", "OFFSET_DATE_TIME");
                    }
                });
    }

    private io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsImmunizationDto
            immunizationDate(String choice, String value) throws Exception {
        return normalization.immunization(
                CdsClinicalFixture.record(
                        directory,
                        "Immunizations",
                        Map.of(
                                "ImmunizationName",
                                "Synthetic calendar vaccine",
                                "RefusedFlag/ynIndicatorsimple",
                                "N",
                                "Date/" + choice,
                                value)));
    }

    private static String nativePreventionDate(Session session, int id) {
        return session.createNativeQuery(
                        "SELECT DATE_FORMAT(prevention_date,'%Y-%m-%d') FROM preventions WHERE id=:id",
                        String.class)
                .setParameter("id", id)
                .getSingleResult();
    }

    private static Map<String, Long> nativeTemporalRowCounts(Session session) {
        Map<String, Long> result = new LinkedHashMap<>();
        for (String model : java.util.List.of("Prevention", "PreventionExt", "PartialDate"))
            result.put(
                    model,
                    session.createQuery("select count(p) from " + model + " p", Long.class)
                            .getSingleResult());
        return result;
    }

    private void withImmunizationTransaction(ImmunizationStorageCheck check) throws Exception {
        TimeZone previousZone = TimeZone.getDefault();
        TimeZone clinicZone = TimeZone.getTimeZone("America/Toronto");
        try {
            TimeZone.setDefault(clinicZone);
            // The original fixture deliberately fixes JDBC to UTC. These cases exercise the
            // clinic Calendar used by the actual application and its unqualified DATETIME column.
            try (Session session = factory.withOptions().jdbcTimeZone(clinicZone).openSession()) {
                var transaction = session.beginTransaction();
                boolean previousActive =
                        org.springframework.transaction.support.TransactionSynchronizationManager
                                .isActualTransactionActive();
                Map<String, Long> before;
                try {
                    before = nativeTemporalRowCounts(session);
                    session.createNativeMutationQuery(
                                    "SET SESSION sql_mode='STRICT_ALL_TABLES,NO_ENGINE_SUBSTITUTION,TIME_ROUND_FRACTIONAL'")
                            .executeUpdate();
                    var preventions = new PreventionMergedDemographicDaoImpl();
                    var extensions = new PreventionExtDaoImpl();
                    var dates = new PartialDateDaoImpl();
                    for (Object dao : new Object[] {preventions, extensions, dates})
                        ReflectionTestUtils.setField(dao, "entityManager", session);
                    var writer =
                            new CdsImmunizationPersister(
                                    preventions,
                                    extensions,
                                    normalization,
                                    "America/Toronto");
                    org.springframework.transaction.support.TransactionSynchronizationManager
                            .setActualTransactionActive(true);
                    check.run(session, writer, dates, extensions);
                } finally {
                    org.springframework.transaction.support.TransactionSynchronizationManager
                            .setActualTransactionActive(previousActive);
                    transaction.rollback();
                }
                session.clear();
                assertThat(nativeTemporalRowCounts(session)).isEqualTo(before);
            }
        } finally {
            TimeZone.setDefault(previousZone);
        }
    }

    @FunctionalInterface
    private interface ImmunizationStorageCheck {
        void run(
                Session session,
                CdsImmunizationPersister writer,
                PartialDateDao dates,
                PreventionExtDao extensions)
                throws Exception;
    }

    private static void strict(Session session) {
        session.createNativeMutationQuery(
                        "SET SESSION sql_mode='STRICT_ALL_TABLES,NO_ENGINE_SUBSTITUTION'")
                .executeUpdate();
    }

    private CdsImportCommand command() {
        return new CdsImportCommand(
                directory,
                "clinical-storage",
                "999998",
                null,
                null,
                "synthetic-fixture",
                "cds-5.2",
                false,
                false,
                false,
                0,
                1,
                true);
    }
}
