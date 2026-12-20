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

import io.github.carlos_emr.carlos.form.model.BooleanValueForm;
import io.github.carlos_emr.carlos.form.model.FormRourke2017;
import io.github.carlos_emr.carlos.form.model.FormRourke2020;
import io.github.carlos_emr.carlos.form.structured.service.RehabSubmission;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.sql.Connection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

@Tag("unit")
@Tag("form")
class LegacyRourkeRevisionUnitTest {

    @Test
    void shouldRequireAnUnsavedDraftAndPositiveChartBeforeAcquiringAnyLocks() {
        var transaction = mock(Connection.class);
        var missingChart = new FormRourke2020();
        var nonpositiveChart = new FormRourke2017();
        var existing = new FormRourke2017();
        existing.setDemographicNo(7);
        existing.setId(123);

        for (var invalid : new BooleanValueForm[]{missingChart, nonpositiveChart, existing}) {
            assertThatThrownBy(() -> LegacyRourkeRevision.requireCurrent(transaction, invalid, "123"))
                    .isInstanceOf(SecurityException.class);
        }
        verifyNoInteractions(transaction);
    }

    @Test
    void shouldRefuseAnotherBooleanFormBeforeConsultingTheChart() {
        var transaction = mock(Connection.class);
        var unrelated = mock(BooleanValueForm.class);
        assertThatThrownBy(() -> LegacyRourkeRevision.requireCurrent(transaction, unrelated, "0"))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(transaction, unrelated);
    }

    @ParameterizedTest
    @ValueSource(strings = {"1\u0662", "１", "-0", "+1", "1 ", "001", "2147483648", "10000000000"})
    void shouldRejectNonCanonicalOrOutOfRangeIdentifiers(String input) {
        assertThatThrownBy(() -> LegacyRourkeRevision.identifier(input)).isInstanceOf(RehabSubmission.Stale.class);
    }

    @Test
    void shouldPermitBothNewVisitSentinelsAndTheLargestStoredIdentifier() {
        assertThat(LegacyRourkeRevision.identifier("-1")).isZero();
        assertThat(LegacyRourkeRevision.identifier("0")).isZero();
        assertThat(LegacyRourkeRevision.identifier("2147483647")).isEqualTo(Integer.MAX_VALUE);
    }
}
