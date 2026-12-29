/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.review;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalRow;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalWriter;
import io.github.carlos_emr.carlos.phone.review.PhoneReviewViewModel.ListName;
import io.github.carlos_emr.carlos.phone.review.PhoneReviewViewModel.Query;
import io.github.carlos_emr.carlos.phone.review.PhoneReviewViewModel.Row;
import io.github.carlos_emr.carlos.test.base.MariaDbTestUrl;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

@Tag("integration")
@Tag("flyway-schema")
@Tag("mariadb-native")
@EnabledIfEnvironmentVariable(named = "CARLOS_TEST_MARIADB_DAO", matches = "true")
class PhoneReviewDaoMariaDbIntegrationTest {
    private final String schema = "carlos_test_phonereview_" + UUID.randomUUID().toString().replace("-", "");
    private Connection db;

    @BeforeEach void setup() throws SQLException {
        String url = MariaDbTestUrl.toNativeUrl(MariaDbTestUrl.requireServerUrl(System.getenv("CARLOS_TEST_MARIADB_URL")));
        db = DriverManager.getConnection(url, System.getenv().getOrDefault("CARLOS_TEST_MARIADB_USER", "root"),
                System.getenv().getOrDefault("CARLOS_TEST_MARIADB_PASSWORD", ""));
        execute("CREATE DATABASE `" + schema + "` CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci");
        db.setCatalog(schema);
        execute("SET SESSION sql_mode='NO_AUTO_VALUE_ON_ZERO'");
        execute("CREATE TABLE property(id INT PRIMARY KEY AUTO_INCREMENT,name VARCHAR(255),value TEXT,provider_no VARCHAR(6))");
        execute("CREATE TABLE demographic(demographic_no INT PRIMARY KEY,phone VARCHAR(60),phone2 VARCHAR(60))");
        execute("CREATE TABLE demographicExt(id INT PRIMARY KEY,demographic_no INT,key_val VARCHAR(64),value TEXT)");
        execute("CREATE TABLE pharmacyInfo(recordID INT PRIMARY KEY,phone1 VARCHAR(80),status CHAR(1))");
        execute("CREATE TABLE Contact(id INT PRIMARY KEY,cellPhone VARCHAR(80),deleted TINYINT)");
        execute("CREATE TABLE DemographicContact(id INT PRIMARY KEY,demographicNo INT,type INT,contactId VARCHAR(64))");
        execute("CREATE TABLE clinic(clinic_no INT PRIMARY KEY AUTO_INCREMENT,clinic_name VARCHAR(50),clinic_phone VARCHAR(60))");
        execute("CREATE TABLE billing_on_3rdPartyAddress(id INT PRIMARY KEY,company_name VARCHAR(64),telephone VARCHAR(60))");
        execute("""
                CREATE TABLE phone_number_original(id BIGINT AUTO_INCREMENT PRIMARY KEY,run_id BIGINT,route VARCHAR(40),
                    kind VARCHAR(32),table_name VARCHAR(64),field_name VARCHAR(64),row_key VARCHAR(64),value_before TEXT,
                    value_after TEXT,fix VARCHAR(24),detail TEXT,created_at DATETIME)
                """);
    }

    @AfterEach void close() throws SQLException {
        if (db == null) return;
        try (Connection connection = db) {
            if (!db.getAutoCommit()) db.rollback();
            execute("DROP DATABASE IF EXISTS `" + schema + "`");
        }
    }

    private void execute(String sql) throws SQLException {
        try (var statement = db.createStatement()) {
            statement.execute(sql);
        }
    }

    private PhoneReviewViewModel read(Query query) throws SQLException {
        return new PhoneReviewDao.Reader(db).page(query, true, true, id -> id.equals("1"), "9");
    }

    private PhoneReviewViewModel read(ListName list, boolean deleted, boolean history) throws SQLException {
        return read(new Query(list, 1, deleted, false, history, null, null));
    }

    @Test void shouldIgnoreViews_whenAnOtherwiseIdenticalBaseTableIsEligible() throws SQLException {
        execute("INSERT INTO demographic VALUES (1,'+2505551234',NULL)");
        assertThat(read(ListName.toReview, false, false).rows()).hasSize(1);
        var reader = new PhoneReviewDao.Reader(db);
        execute("RENAME TABLE demographic TO patient_source");
        execute("CREATE VIEW demographic AS SELECT demographic_no,phone,phone2 FROM patient_source");
        assertThat(read(ListName.toReview, false, false).rows()).isEmpty();
        assertThat(reader.page(new Query(ListName.toReview, 1, false, false, false, "demographic", null),
                true, true, id -> true, "9").rows()).isEmpty();
    }

    @Test void shouldReadLiveValuesWithExactKeysDeletedRowsAndChartRestrictions() throws SQLException {
        execute("INSERT INTO demographic VALUES (1,'+2505551234','+16045551234;ext=7785550000'),(2,'private',NULL)");
        execute("INSERT INTO demographicExt VALUES (1,2,'demo_cell','secret'),(2,1,'demo_cell ','wrong key')");
        execute("INSERT INTO pharmacyInfo VALUES (12,'deleted pharmacy','0')");
        execute("INSERT INTO Contact VALUES (1,'shared contact',0),(2,'deleted contact',1)");
        execute("INSERT INTO DemographicContact VALUES (1,1,2,'1'),(2,2,2,'1')");
        var page = read(ListName.toReview, false, false);
        assertThat(page.rows()).hasSize(5);
        assertThat(page.rows()).filteredOn(Row::hidden).hasSize(3).allSatisfy(row -> {
            assertThat(row.before()).isNull();
            assertThat(row.id()).isNull();
        });
        assertThat(page.rows()).extracting(Row::reason).contains("phone.review.range", "phone.review.extension");
        execute("UPDATE demographic SET phone='+16045550101' WHERE demographic_no=1");
        assertThat(read(ListName.toReview, false, false).rows()).hasSize(4);
        assertThat(read(ListName.toReview, true, false).rows()).extracting(Row::before).contains("deleted contact", "deleted pharmacy");
        assertThat(read(new Query(ListName.toReview, 1, false, false, false, "demographic", "2")).rows()).isEmpty();
    }

    @Test void shouldMatchTheSignedPhysicalClinicAndDuplicateCompanyNames() throws SQLException {
        execute("INSERT INTO clinic VALUES (-1,'First','a'),(0,'Second','b'),(9,'Managed','c'),(10,'Other','d')");
        execute("INSERT INTO billing_on_3rdPartyAddress VALUES (2,'Same','first'),(3,'Same','second')");
        for (String key : new String[]{"-1", "0", "9", "10"}) {
            var page = read(new Query(ListName.toReview, 1, false, false, false, "clinic", key));
            assertThat(page.rows()).extracting(Row::id).containsExactly(key);
            if ("9".equals(key)) assertThat(page.editor()).endsWith("expectedClinicId=9");
            else assertThat(page.editor()).isNull();
        }
        var address = read(new Query(ListName.toReview, 1, false, false, false, "billing_on_3rdPartyAddress", "3"));
        assertThat(address.rows()).extracting(Row::before).containsExactly("second");
    }

    @Test void shouldListCompletedValuesOnlyUntilEdited() throws SQLException {
        execute("INSERT INTO demographic VALUES (1,'+16045550100',NULL)");
        PhoneOriginalWriter.insert(db, new PhoneOriginalRow(1L, "migration", "completed", "demographic", "phone",
                "1", "5550100", "+16045550100", null, null));
        assertThat(read(ListName.areaCodeAdded, false, false).rows()).hasSize(1);
        execute("UPDATE demographic SET phone='+16045550101'");
        assertThat(read(ListName.areaCodeAdded, false, false).rows()).isEmpty();
    }

    @Test void shouldCheckTheCompletedFragmentEvenIfAnotherEntryChanged() throws SQLException {
        execute("ALTER TABLE clinic ADD COLUMN clinic_delim_phone TEXT");
        execute("INSERT INTO clinic VALUES (1,'Test',NULL,'edited|+16045550100')");
        PhoneOriginalWriter.insert(db, new PhoneOriginalRow(1L, "migration", "completed", "clinic", "clinic_delim_phone",
                "1", "old|5550100", "old|+16045550100", null,
                "{\"entries\":[{\"entry\":2,\"kind\":\"completed\",\"completed\":true}]}"));
        assertThat(read(ListName.areaCodeAdded, false, false).rows()).extracting(Row::before).containsExactly("5550100");
        execute("UPDATE clinic SET clinic_delim_phone='edited|+16045550101'");
        assertThat(read(ListName.areaCodeAdded, false, false).rows()).isEmpty();
    }

    @Test void shouldFilterByFlagWithoutTreatingFalseAsAReviewItem() throws SQLException {
        for (boolean flag : new boolean[]{false, true}) {
            PhoneOriginalWriter.insert(db, new PhoneOriginalRow(1L, "migration", "noted", "demographic", "phone",
                    "1", "old", "new", null, "{\"extensionConflict\":" + flag + ",\"plainAmbiguous\":" + flag + "}"));
        }
        assertThat(read(ListName.extensionDiffers, false, false).rows()).hasSize(1);
        assertThat(read(ListName.plainAmbiguous, false, false).rows()).hasSize(1);
        assertThat(read(ListName.multipleMarked, false, false).rows()).isEmpty();
    }

    @Test void shouldAcknowledgeInIdOrderKeepingHistoryAndRecordsIntact() throws SQLException {
        for (int i = 1; i <= 53; i++) {
            PhoneOriginalWriter.insert(db, new PhoneOriginalRow(null, "machine", "text-moved", "demographic", "phone",
                    "1", "note " + i, "", null, null));
        }
        var page = read(ListName.notesMoved, false, false);
        assertThat(page.rows()).hasSize(50);
        assertThat(page.more()).isTrue();
        assertThat(page.through()).isEqualTo(50);
        db.setAutoCommit(false);
        PhoneReviewDao.markSeen(db, ListName.notesMoved, page.through());
        PhoneReviewDao.markSeen(db, ListName.notesMoved, 21);
        db.commit();
        assertThat(read(ListName.notesMoved, false, false).rows()).extracting(Row::detail)
                .containsExactly("note 51", "note 52", "note 53");
        assertThat(read(ListName.notesMoved, false, true).rows()).hasSize(50);
        try (var sql = db.createStatement();
             var rows = sql.executeQuery("SELECT name,value,(SELECT COUNT(*) FROM phone_number_original) FROM property")) {
            assertThat(rows.next()).isTrue();
            assertThat(rows.getString(1)).isEqualTo("phoneReview.seen.notesMoved");
            assertThat(rows.getLong(2)).isEqualTo(50);
            assertThat(rows.getLong(3)).isEqualTo(53);
            assertThat(rows.next()).isFalse();
        }
    }
}
