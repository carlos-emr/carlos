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
package io.github.carlos_emr.carlos.integration.dhdr.dto;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * One page of a DHDR audit list: how many pages there are, which page a request past the end
 * shows, and the numbers a page refuses.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
@DisplayName("DhdrAuditPage")
class DhdrAuditPageUnitTest {

    @ParameterizedTest(name = "{0} rows of {1} a page make {2} pages")
    @CsvSource({"0, 50, 1", "1, 50, 1", "50, 50, 1", "51, 50, 2", "120, 50, 3", "150, 50, 3", "151, 50, 4",
            "7, 1, 7"})
    @DisplayName("should count the pages, at least one")
    void shouldCountPages_forTotalAndSize(long total, int pageSize, int expected) {
        assertThat(new DhdrAuditPage<>(List.of(), total, 0, pageSize).pageCount()).isEqualTo(expected);
    }

    @ParameterizedTest(name = "page {1} of {0} rows of {2} shows page {3}")
    @CsvSource({"0, 0, 50, 0", "0, 5, 50, 0", "120, 0, 50, 0", "120, 1, 50, 1", "120, 2, 50, 2", "120, 3, 50, 2",
            "120, 1000000, 50, 2", "120, -3, 50, 0", "100, 2, 50, 1", "101, 2, 50, 2"})
    @DisplayName("should show the page asked for, or the last page when it is past the end")
    void shouldClampPage_toLastPage(long total, int wanted, int pageSize, int expected) {
        assertThat(DhdrAuditPage.clamp(total, wanted, pageSize)).isEqualTo(expected);
    }

    @Test
    @DisplayName("should give an empty first page of the size asked for")
    void shouldGiveEmptyFirstPage_forEmpty() {
        DhdrAuditPage<String> empty = DhdrAuditPage.empty(50);

        assertThat(empty.rows()).isEmpty();
        assertThat(empty.total()).isZero();
        assertThat(empty.page()).isZero();
        assertThat(empty.pageSize()).isEqualTo(50);
        assertThat(empty.pageCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("should keep its own unmodifiable copy of the rows")
    void shouldCopyRows_onConstruction() {
        List<String> rows = new ArrayList<>(List.of("FAKE-1", "FAKE-2"));
        DhdrAuditPage<String> page = new DhdrAuditPage<>(rows, 2, 0, 50);

        rows.add("FAKE-3");

        assertThat(page.rows()).containsExactly("FAKE-1", "FAKE-2");
        assertThatThrownBy(() -> page.rows().add("FAKE-4")).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    @DisplayName("should refuse a negative total, a negative page or a size below one")
    void shouldRefuse_forImpossibleNumbers() {
        assertThatThrownBy(() -> new DhdrAuditPage<>(List.of(), -1, 0, 50))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new DhdrAuditPage<>(List.of(), 0, -1, 50))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new DhdrAuditPage<>(List.of(), 0, 0, 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> DhdrAuditPage.empty(0)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("should refuse missing rows")
    void shouldRefuse_whenRowsMissing() {
        assertThatThrownBy(() -> new DhdrAuditPage<String>(null, 0, 0, 50)).isInstanceOf(NullPointerException.class);
    }
}
