/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.cms.service;

import io.github.carlos_emr.carlos.integration.cms.dao.CmsContextLogDao;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsLogPage;
import io.github.carlos_emr.carlos.integration.cms.model.CmsContextLog;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * One page of the Context Management log for the DHDR transaction log page (CM07.01, OAG04.01):
 * the rows are counted first, a page past the end shows the last page, and nothing is read when
 * nothing matches. Every value is synthetic.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
@Tag("cms")
@DisplayName("CmsContextLogLoader")
class CmsContextLogLoaderUnitTest {

    private static final String PROVIDER = "999998";
    private static final Integer DEMO = 90001;
    private static final String REFERENCE = "FAKE-REF-1";
    private static final Instant FROM = Instant.parse("2026-12-01T05:00:00Z");
    private static final Instant TO = Instant.parse("2026-12-09T05:00:00Z");

    private final CmsContextLogDao logDao = mock(CmsContextLogDao.class);
    private final CmsContextLogLoader loader = new CmsContextLogLoader(logDao);

    private static CmsContextLog row(long id) {
        CmsContextLog row = new CmsContextLog();
        row.setId(id);
        row.setProviderNo(PROVIDER);
        row.setAction("Patient-open");
        return row;
    }

    @Test
    @DisplayName("should read the page asked for with its offset and size, and the same filters")
    void shouldReadPage_withOffsetAndFilters() {
        List<CmsContextLog> rows = List.of(row(1), row(2));
        when(logDao.countFiltered(PROVIDER, DEMO, REFERENCE, FROM, TO)).thenReturn(120L);
        when(logDao.findFiltered(PROVIDER, DEMO, REFERENCE, FROM, TO, 50, 50)).thenReturn(rows);

        CmsLogPage page = loader.page(PROVIDER, DEMO, REFERENCE, FROM, TO, 1, 50);

        assertThat(page.rows()).containsExactlyElementsOf(rows);
        assertThat(page.total()).isEqualTo(120);
        assertThat(page.page()).isEqualTo(1);
    }

    @ParameterizedTest(name = "page {1} of {0} rows shows page {2} from row {3}")
    @CsvSource({"120, 0, 0, 0", "120, 2, 2, 100", "120, 9, 2, 100", "120, -4, 0, 0", "100, 2, 1, 50",
            "101, 2, 2, 100", "1, 1000000, 0, 0"})
    @DisplayName("should show the last page when the page asked for is past the end")
    void shouldClampPage_toLastPage(long total, int wanted, int shown, int offset) {
        when(logDao.countFiltered(any(), any(), any(), any(), any())).thenReturn(total);

        CmsLogPage page = loader.page(null, null, null, null, null, wanted, 50);

        assertThat(page.page()).isEqualTo(shown);
        verify(logDao).findFiltered(null, null, null, null, null, offset, 50);
    }

    @Test
    @DisplayName("should not read rows when none match, and show the first page")
    void shouldSkipFind_whenTotalZero() {
        when(logDao.countFiltered(any(), any(), any(), any(), any())).thenReturn(0L);

        CmsLogPage page = loader.page(PROVIDER, DEMO, REFERENCE, FROM, TO, 3, 50);

        verify(logDao, never()).findFiltered(any(), any(), any(), any(), any(), anyInt(), anyInt());
        assertThat(page.rows()).isEmpty();
        assertThat(page.total()).isZero();
        assertThat(page.page()).isZero();
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1})
    @DisplayName("should refuse a page size below one before reading anything")
    void shouldRefuse_whenPageSizeBelowOne(int pageSize) {
        assertThatThrownBy(() -> loader.page(null, null, null, null, null, 0, pageSize))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(logDao);
    }

    @Test
    @DisplayName("should refuse a missing log")
    void shouldRefuse_whenDaoMissing() {
        assertThatThrownBy(() -> new CmsContextLogLoader(null)).isInstanceOf(NullPointerException.class);
    }
}
