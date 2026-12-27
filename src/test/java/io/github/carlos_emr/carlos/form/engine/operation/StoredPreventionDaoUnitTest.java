/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.operation;

import static org.assertj.core.api.Assertions.assertThat;
import io.github.carlos_emr.carlos.form.engine.FormJpa;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;

@Tag("unit")
@DisplayName("StoredPreventionDao active and retired states")
class StoredPreventionDaoUnitTest {
    private static final int PATIENT = 12345;
    private static final Instant FIXED_NOW = Instant.parse("2026-06-15T14:30:00Z");

    private JdbcTemplate jdbc;
    private StoredPreventionDao dao;

    private FormJpa jpa;

    @AfterEach
    void close() {
        jpa.close();
    }

    @BeforeEach
    void setUp() {
        var source = new DriverManagerDataSource("jdbc:h2:mem:stored_prevention_" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1", "sa", "");
        jdbc = new JdbcTemplate(source);
        jdbc.execute("""
                CREATE TABLE preventions (
                    id INT PRIMARY KEY,
                    demographic_no INT NOT NULL,
                    prevention_type VARCHAR(60),
                    snomedId VARCHAR(60),
                    prevention_date TIMESTAMP,
                    next_date DATE,
                    provider_no VARCHAR(10),
                    deleted CHAR(1),
                    refused CHAR(1),
                    never CHAR(1),
                    lastUpdateDate TIMESTAMP
                )""");
        jdbc.execute("""
                CREATE TABLE preventionsExt (
                    id INT AUTO_INCREMENT PRIMARY KEY,
                    prevention_id INT NOT NULL,
                    keyval VARCHAR(60),
                    val VARCHAR(255)
                )""");
        jpa = FormJpa.h2(source);
        dao = new StoredPreventionDao(OperationFixture.queries(jpa.em), Clock.fixed(FIXED_NOW, ZoneOffset.UTC));
    }

    private void insert(int id, int patient, String deleted) {
        jdbc.update("""
                INSERT INTO preventions (id, demographic_no, prevention_type, prevention_date, provider_no, deleted, refused, never, lastUpdateDate)
                VALUES (?, ?, 'FAKE-Inf', TIMESTAMP '2026-01-02 08:00:00', '-1', ?, '0', '0', TIMESTAMP '2026-01-02 08:00:00')""",
                id, patient, deleted);
        jdbc.update("INSERT INTO preventionsExt (prevention_id, keyval, val) VALUES (?, 'lot', ?)", id, "FAKE-" + id);
    }

    @Test
    void shouldReadActivePreventions_whenDeletedIsZeroEmptyOrNull() {
        insert(1, PATIENT, "0");
        insert(2, PATIENT, "");
        insert(3, PATIENT, null);
        insert(4, PATIENT, "1");
        insert(5, PATIENT + 1, "0");

        jdbc.update("UPDATE preventions SET prevention_date = NULL, next_date = '2026-03-04' WHERE id = 2");
        var active = dao.ofPatient(PATIENT);
        assertThat(active.get(1).date()).isNull();
        assertThat(active.get(1).nextDate()).isEqualTo(java.sql.Date.valueOf("2026-03-04"));

        assertThat(active).extracting(StoredPreventionDao.Stored::id).containsExactly(1, 2, 3);
        assertThat(active).extracting(one -> one.extensions().get("lot")).containsExactly("FAKE-1", "FAKE-2", "FAKE-3");
    }

    @Test
    void shouldRetireActivePreventions_whenDeletedIsZeroEmptyOrNull() {
        insert(1, PATIENT, "0");
        insert(2, PATIENT, "");
        insert(3, PATIENT, null);
        insert(4, PATIENT, "1");
        insert(5, PATIENT + 1, "0");

        new TransactionTemplate(jpa.transactions).executeWithoutResult(status -> {
            assertThat(dao.retire(PATIENT, 1)).isTrue();
            assertThat(dao.retire(PATIENT, 2)).isTrue();
            assertThat(dao.retire(PATIENT, 3)).isTrue();
            assertThat(dao.retire(PATIENT, 3)).isFalse();
            assertThat(dao.retire(PATIENT, 4)).isFalse();
            assertThat(dao.retire(PATIENT, 5)).isFalse();
        });

        assertThat(dao.ofPatient(PATIENT)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT deleted FROM preventions WHERE id = 2", String.class)).isEqualTo("1");
        assertThat(jdbc.queryForObject("SELECT deleted FROM preventions WHERE id = 3", String.class)).isEqualTo("1");
        assertThat(jdbc.queryForObject("SELECT lastUpdateDate FROM preventions WHERE id = 3", Timestamp.class).toLocalDateTime())
                .isEqualTo(LocalDateTime.ofInstant(FIXED_NOW, ZoneOffset.UTC));
        assertThat(jdbc.queryForObject("SELECT deleted FROM preventions WHERE id = 5", String.class)).isEqualTo("0");
    }
}
