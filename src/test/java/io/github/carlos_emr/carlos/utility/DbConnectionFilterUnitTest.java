/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2025. Magenta Health. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 */
package io.github.carlos_emr.carlos.utility;

import io.github.carlos_emr.carlos.config.CacheConfig;
import io.github.carlos_emr.carlos.config.DaoCacheSupport;
import io.github.carlos_emr.carlos.db.LegacyJdbcQuery;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import javax.sql.DataSource;
import org.apache.catalina.connector.ClientAbortException;
import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unit")
class DbConnectionFilterUnitTest extends CarlosUnitTestBase {

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("should close both abandoned cursors, statements and connections after rendering or failure")
    void shouldCloseBothSelectorQueries_whenRequestEnds(boolean failRendering) throws Exception {
        DataSource source = createAndRegisterMock(DataSource.class);
        var groups = new SelectorQuery("SELECT mygroup_no FROM mygroup");
        var providers = new SelectorQuery("SELECT provider_no FROM provider");
        when(source.getConnection()).thenReturn(groups.connection, providers.connection);

        var failure = new IllegalStateException("render failed");
        FilterChain chain = (request, response) -> {
            // Reproduce the old Reports JSP dropping both cursor references (#7643).
            groups.readWithoutClosing();
            providers.readWithoutClosing();
            groups.verifyOpen();
            providers.verifyOpen();
            if (failRendering) {
                throw failure;
            }
        };

        var filter = new DbConnectionFilter();
        var request = new MockHttpServletRequest();
        var response = new MockHttpServletResponse();
        try {
            if (failRendering) {
                assertThatThrownBy(() -> filter.doFilter(request, response, chain))
                        .isInstanceOf(ServletException.class).hasCause(failure);
            } else {
                filter.doFilter(request, response, chain);
            }
            groups.verifyReleased();
            providers.verifyReleased();
        } finally {
            LegacyJdbcQuery.releaseThreadResources();
        }
    }

    private static final class SelectorQuery {
        private final Connection connection = mock(Connection.class);
        private final PreparedStatement statement = mock(PreparedStatement.class);
        private final ResultSet rows = mock(ResultSet.class);
        private final LegacyJdbcQuery.TrustedSql query;

        private SelectorQuery(String sql) throws SQLException {
            query = LegacyJdbcQuery.trustedSelectSql(sql);
            when(connection.prepareStatement(sql, ResultSet.TYPE_SCROLL_SENSITIVE, ResultSet.CONCUR_READ_ONLY))
                    .thenReturn(statement);
            when(statement.executeQuery()).thenReturn(rows);
            when(rows.next()).thenReturn(true, false);
        }

        private void readWithoutClosing() throws ServletException {
            try {
                ResultSet cursor = LegacyJdbcQuery.getPreparedResultSet(query);
                assertThat(cursor.next()).isTrue();
                assertThat(cursor.next()).isFalse();
            } catch (SQLException e) {
                throw new ServletException(e);
            }
        }

        private void verifyOpen() throws SQLException {
            verify(rows, never()).close();
            verify(statement, never()).close();
            verify(connection, never()).close();
        }

        private void verifyReleased() throws SQLException {
            var order = inOrder(rows, statement, connection);
            order.verify(rows).close();
            order.verify(statement).close();
            order.verify(connection).close();
        }
    }

    @Test
    @DisplayName("should retire cached permissions when a request fails on a reused thread")
    void shouldRetirePermissionLookups_whenRequestFails() throws Exception {
        var filter = new DbConnectionFilter();
        var privileges = new CacheConfig(new MockEnvironment()).cacheManager().getCache(CacheConfig.SEC_OBJ_PRIVILEGES);
        assertThatThrownBy(() -> filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(),
                (request, response) -> {
                    assertThat(DaoCacheSupport.isRequestScopeActive()).isTrue();
                    privileges.put("role", "granted");
                    assertThat(privileges.get("role", String.class)).isEqualTo("granted");
                    throw new ClientAbortException("Broken pipe");
                })).isInstanceOf(ClientAbortException.class);
        assertThat(DaoCacheSupport.isRequestScopeActive()).isFalse();
        assertThat(privileges.get("role")).isNull();
        filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(),
                (request, response) -> assertThat(privileges.get("role")).isNull());
        assertThat(DaoCacheSupport.isRequestScopeActive()).isFalse();
    }

    @Test
    @Tag("delete")
    void shouldReleaseLegacyJdbcQueryResources_whenReleasingThreadResources() {
        try (MockedStatic<LegacyJdbcQuery> legacyJdbcQuery = mockStatic(LegacyJdbcQuery.class)) {
            DbConnectionFilter.releaseAllThreadDbResources();

            legacyJdbcQuery.verify(LegacyJdbcQuery::releaseThreadResources);
        }
    }

    @Test
    @Tag("delete")
    void shouldContinueThreadCleanup_whenLegacyJdbcQueryCleanupFails() {
        try (MockedStatic<LegacyJdbcQuery> legacyJdbcQuery = mockStatic(LegacyJdbcQuery.class);
             MockedStatic<CarlosDataSource> trackingDataSource =
                     mockStatic(CarlosDataSource.class)) {
            legacyJdbcQuery.when(LegacyJdbcQuery::releaseThreadResources)
                    .thenThrow(new IllegalStateException("cleanup failure"));

            DbConnectionFilter.releaseAllThreadDbResources();

            legacyJdbcQuery.verify(LegacyJdbcQuery::releaseThreadResources);
            trackingDataSource.verify(CarlosDataSource::releaseThreadConnections);
        }
    }

    @Test
    @DisplayName("should rethrow a client abort unwrapped and without an ERROR")
    void shouldRethrowUnwrapped_whenClientAborts() {
        // #4438: a closed browser tab is not a server error, and ResponseSanitizationFilter logs it once.
        ClientAbortException abort = new ClientAbortException("Broken pipe");
        FilterChain chain = (req, res) -> {
            throw abort;
        };

        try (MockedStatic<LegacyJdbcQuery> ignored = mockStatic(LegacyJdbcQuery.class);
             LogCapture capture = LogCapture.forLogger(DbConnectionFilter.class)) {
            assertThatThrownBy(() -> new DbConnectionFilter().doFilter(
                    new MockHttpServletRequest(), new MockHttpServletResponse(), chain))
                    .isSameAs(abort);
            assertThat(capture.events()).noneMatch(event -> event.getLevel() == Level.ERROR);
        }
    }

    @Test
    @DisplayName("should still log and wrap an unexpected failure")
    void shouldLogAndWrap_whenChainFailsUnexpectedly() {
        IllegalStateException failure = new IllegalStateException("boom");
        FilterChain chain = (req, res) -> {
            throw failure;
        };

        try (MockedStatic<LegacyJdbcQuery> ignored = mockStatic(LegacyJdbcQuery.class);
             LogCapture capture = LogCapture.forLogger(DbConnectionFilter.class)) {
            assertThatThrownBy(() -> new DbConnectionFilter().doFilter(
                    new MockHttpServletRequest(), new MockHttpServletResponse(), chain))
                    .isInstanceOf(ServletException.class)
                    .hasCause(failure);
            assertThat(capture.events()).anyMatch(event -> event.getLevel() == Level.ERROR);
        }
    }
}
