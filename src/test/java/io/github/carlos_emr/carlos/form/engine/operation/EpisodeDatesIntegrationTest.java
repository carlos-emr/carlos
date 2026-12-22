/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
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

import io.github.carlos_emr.carlos.commn.dao.WorkFlowDaoImpl;
import io.github.carlos_emr.carlos.commn.model.WorkFlow;
import io.github.carlos_emr.carlos.utility.MariaDbCompatibilityDriver;
import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.test.util.ReflectionTestUtils;

/** Zero dates of old workflow rows, read and written with the driver and the options that CARLOS uses. Everything is rolled back. */
@Tag("integration")
@DisplayName("Dates of episodes on MariaDB")
@EnabledIfSystemProperty(named = ChartLoadersIntegrationTest.PROPERTY, matches = "jdbc:mariadb:.+")
class EpisodeDatesIntegrationTest {
    private static final String OPTIONS = "&zeroDateTimeBehavior=round&useOldAliasMetadataBehavior=true&jdbcCompliantTruncation=false";
    private static final String EPISODE = "987654401";

    private final OperationFixture fixture = new OperationFixture();
    private final WorkFlowDaoImpl episodes = new WorkFlowDaoImpl();
    private SingleConnectionDataSource source;
    private JdbcTemplate sql;
    private SessionFactory factory;
    private EntityManager entities;

    @BeforeEach
    void open() throws Exception {
        var connection = new MariaDbCompatibilityDriver().connect(System.getProperty(ChartLoadersIntegrationTest.PROPERTY) + OPTIONS, new Properties());
        connection.setAutoCommit(false);
        source = new SingleConnectionDataSource(connection, true);
        sql = new JdbcTemplate(source);
        var configuration = new Configuration().addAnnotatedClass(WorkFlow.class);
        configuration.getProperties().put("hibernate.connection.datasource", source);
        factory = configuration.buildSessionFactory();
        entities = factory.createEntityManager();
        entities.getTransaction().begin();
        ReflectionTestUtils.setField(episodes, "entityManager", entities);
        sql.execute("SET SESSION sql_mode = ''");
    }

    @AfterEach
    void rollBack() throws Exception {
        if (entities != null) entities.getTransaction().rollback();
        if (factory != null) factory.close();
        source.getConnection().rollback();
        source.destroy();
    }

    private void episode(String due) {
        sql.update("INSERT INTO workflow (ID, workflow_type, provider_no, demographic_no, completion_date, current_state, create_date_time) "
                + "VALUES (?, 'FAKE-rehab', '101', ?, ?, '1', '2026-01-02 08:00:00')", EPISODE, OperationFixture.PATIENT, due);
    }

    private String storedDueDate() {
        return sql.queryForObject("SELECT CAST(completion_date AS CHAR) FROM workflow WHERE ID = ?", String.class, EPISODE);
    }

    private void advance() throws Exception {
        fixture.write(new EpisodeAdvanceOperation(fixture.security, episodes), Map.of("type", "FAKE-rehab", "states", List.of("2"), "state", "2", "id", EPISODE));
        entities.flush();
        assertThat(sql.queryForObject("SELECT current_state FROM workflow WHERE ID = ?", String.class, EPISODE)).isEqualTo("2");
    }

    @Test
    void shouldNotTurnZeroDate_intoTheYearOne() throws Exception {
        episode("0000-00-00");
        assertThat(storedDueDate()).isEqualTo("0000-00-00");
        assertThat(Row.day(episodes.find(Integer.valueOf(EPISODE)).getCompletionDate())).isEqualTo(LocalDate.of(1, 1, 1));

        assertThat(new EpisodeCurrentOperation(fixture.security, episodes).execute(fixture.reading(), Map.of("type", "FAKE-rehab")).rows())
                .containsExactly(Map.of("id", EPISODE, "state", "1", "closed", false, "providerNumber", "101", "startDate", LocalDate.of(2026, 1, 2)));
        advance();
        assertThat(storedDueDate()).isNull();
    }

    @Test
    void shouldKeepOtherDates_asTheyAreStored() throws Exception {
        for (var due : List.of("0202-05-01", "2026-09-01")) {
            sql.update("DELETE FROM workflow WHERE ID = ?", EPISODE);
            entities.clear();
            episode(due);
            advance();
            assertThat(storedDueDate()).isEqualTo(due);
        }
    }
}
