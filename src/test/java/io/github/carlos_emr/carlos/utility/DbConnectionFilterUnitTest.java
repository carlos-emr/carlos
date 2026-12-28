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
import org.apache.catalina.connector.ClientAbortException;
import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mockStatic;

@Tag("unit")
class DbConnectionFilterUnitTest extends CarlosUnitTestBase {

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
