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
package io.github.carlos_emr.carlos.form.structured.rourke;

import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter.Opening;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.transaction.PlatformTransactionManager;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

@Tag("form")
@Tag("integration")
class RourkeChartRefreshIntegrationTest {
    private static final int PATIENT = 42;
    private static final int SOURCE = 11;
    private static final String BIRTH = "c_birthDate";
    private static final String NAME = "c_pName";
    private static final String POSTAL = "c_fsa";
    private static final String MISMATCH = "identityMismatch";
    private static final String WORKFLOW = """
            {"ageDisplay":{"monthsFrom":2,"yearsFromMonths":24}}
            """;
    private static final Map<String, String> CURRENT = Map.of(NAME, "Example, Sam (Alex)",
            BIRTH, "29/02/2000", POSTAL, "T1X");

    private static void populate(Connection connection, RourkeEdition edition) throws SQLException {
        try (var statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE demographic (demographic_no INT, first_name VARCHAR, last_name VARCHAR,
                        alias VARCHAR, year_of_birth VARCHAR, month_of_birth VARCHAR, date_of_birth VARCHAR,
                        postal VARCHAR)
                    """);
            statement.execute("""
                    INSERT INTO demographic VALUES (42,'Sam','Example','Alex','2000','02','29','T1X 1X1')
                    """);
            statement.execute("CREATE TABLE " + edition.table + " (ID INT PRIMARY KEY, demographic_no INT)");
            statement.execute("INSERT INTO " + edition.table + " VALUES (11,42), (9,42), (12,88)");
        }
    }

    private static Opening editor(Map<String, String> fields, boolean history) {
        var values = new LegacyFormValues(fields, Map.of(), Map.of());
        return new Opening("", "", "", values, Set.of(), Map.of(), Map.of(), history);
    }

    @ParameterizedTest
    @EnumSource(RourkeEdition.class)
    void onlyLatestWritableRevisionOffersAVerifiedChartRefresh(RourkeEdition edition) throws SQLException {
        try (var connection = DriverManager.getConnection("jdbc:h2:mem:;MODE=MariaDB;NON_KEYWORDS=ALIAS");
             var spring = mockStatic(SpringUtils.class)) {
            populate(connection, edition);
            var source = new SingleConnectionDataSource(connection, true);
            var manager = new DataSourceTransactionManager(source);
            var security = mock(SecurityInfoManager.class);
            var actor = mock(LoggedInInfo.class);
            spring.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(security);
            spring.when(() -> SpringUtils.getBean(PlatformTransactionManager.class)).thenReturn(manager);
            spring.when(() -> SpringUtils.getBean(DataSource.class)).thenReturn(source);
            when(security.hasPrivilege(actor, "_form", "r", "42")).thenReturn(true);
            when(security.hasPrivilege(actor, "_demographic", "r", "42")).thenReturn(true);
            when(security.isAllowedAccessToPatientRecord(actor, PATIENT)).thenReturn(true);

            var adapter = edition == RourkeEdition.GUIDE_2017 ? new RourkeAdapter() : RourkeAdapter.for2020();
            var definition = new Definition(adapter.family(), edition.view, edition.form, edition.table,
                    null, "", "", "", Map.of("assets/workflow.json", WORKFLOW), "", List.of(edition.view));
            var archived = Map.of(NAME, "Earlier", BIRTH, "28/02/2000", POSTAL, "A1A");
            var draft = editor(archived, false);
            assertThat(adapter.chartRefresh(actor, definition, PATIENT, 0, draft)).isEmpty();
            assertThat(adapter.chartRefresh(actor, definition, PATIENT, SOURCE, editor(archived, true))).isEmpty();
            assertThat(adapter.chartRefresh(actor, definition, PATIENT, 9, draft)).isEmpty();
            assertThat(adapter.chartRefresh(actor, definition, PATIENT, SOURCE, editor(CURRENT, false))).isEmpty();

            var proposal = adapter.chartRefresh(actor, definition, PATIENT, SOURCE, draft);
            assertThat(proposal).containsEntry("changes", CURRENT).containsEntry(MISMATCH, false)
                    .containsEntry("version", RourkeDemographics.version(PATIENT, SOURCE, CURRENT));
            var display = edition == RourkeEdition.GUIDE_2017 ? Map.of("birthDate", "2000-02-29")
                    : Map.of("birthDate", "2000-02-29", "initialAgeUnit", "year");
            assertThat(proposal).containsEntry("display", display);
            assertThat(draft.values().columns()).isEqualTo(archived);

            try (var statement = connection.createStatement()) {
                statement.execute("UPDATE demographic SET alias=REPEAT('a',65) WHERE demographic_no=42");
            }
            var incomplete = adapter.chartRefresh(actor, definition, PATIENT, SOURCE, draft);
            assertThat(incomplete).containsEntry(MISMATCH, true)
                    .containsEntry("changes", Map.of(BIRTH, CURRENT.get(BIRTH), POSTAL, CURRENT.get(POSTAL)));
            assertThat(adapter.chartRefresh(actor, definition, PATIENT, SOURCE, editor(CURRENT, false)))
                    .containsOnlyKeys(MISMATCH).containsEntry(MISMATCH, true);
            when(security.isAllowedAccessToPatientRecord(actor, PATIENT)).thenReturn(false);
            assertThatThrownBy(() -> adapter.chartRefresh(actor, definition, PATIENT, SOURCE, draft))
                    .isInstanceOf(SecurityException.class);
        }
    }

    @ParameterizedTest
    @EnumSource(RourkeEdition.class)
    void confirmationReadsCurrentChartUnderLockAndRejectsMissingOrAmbiguousRows(RourkeEdition edition)
            throws SQLException {
        try (var connection = DriverManager.getConnection("jdbc:h2:mem:;MODE=MariaDB;NON_KEYWORDS=ALIAS");
             var sql = connection.createStatement()) {
            populate(connection, edition);
            var store = new RourkeStore(connection, edition);
            assertThat(store.edition()).isEqualTo(edition);
            assertThatThrownBy(() -> store.latest(PATIENT, true)).isInstanceOf(IllegalStateException.class);
            connection.setAutoCommit(false);
            assertThat(store.latest(PATIENT, true)).isEqualTo(SOURCE);
            var version = RourkeDemographics.version(PATIENT, SOURCE, CURRENT);
            var chart = store.chartIdentity(PATIENT, true);
            assertThat(RourkeDemographics.verified(PATIENT, SOURCE, SOURCE, key -> "", chart, version))
                    .isEqualTo(CURRENT);
            assertThatThrownBy(() -> store.chartIdentity(43, false)).isInstanceOf(SecurityException.class);
            assertThatThrownBy(() -> store.latest(43, true)).isInstanceOf(SecurityException.class);
            sql.execute("INSERT INTO demographic SELECT * FROM demographic WHERE demographic_no=42");
            assertThatThrownBy(() -> store.chartIdentity(PATIENT, true)).isInstanceOf(IllegalStateException.class);
            connection.rollback();
        }
    }
}
