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
package io.github.carlos_emr.carlos.form.structured.persistence;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("unit")
@Tag("form")
class NativePartitionUnitTest {
    @Test
    void thePilotAlwaysChecksExactlyFiveTransactionalTables() {
        var partition = NativePartition.FOUR_VISITS;
        var targets = Set.copyOf(partition.tables());
        assertThat(NativePartition.writes(partition.projection(), targets))
                .hasSize(5).doesNotContain(partition.projection(), partition.archive());
        assertThatThrownBy(() -> NativePartition.writes(partition.projection(), Set.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> NativePartition.writes(partition.projection(), Set.of(partition.archive())))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void otherLedgerTablesStillRequireTheirLogicalTable() {
        assertThat(NativePartition.writes("formRourke2017", Set.of("form_boolean_value")))
                .containsExactlyInAnyOrder("formRourke2017", "form_boolean_value");
    }
}
