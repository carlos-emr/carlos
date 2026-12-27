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
package io.github.carlos_emr.carlos.commn.dao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/** The key of a row as the export reads it. It is the cursor of the next page and the address of a long value. */
@Tag("unit")
class CdsExportDataSummaryReadDaoUnitTest {
    private static final CdsExportDataSummaryReadDao.Plan ANSWERS = CdsExportDataSummaryReadDao.plan("native_form_answer");

    @Test
    void shouldNameAnAnswer_byRevisionQuestionAndRow() {
        assertThat(ANSWERS.keys()).containsExactly("revision_id", "link_id", "row_key");
        assertThat(ANSWERS.integerKeys()).contains("revision_id").doesNotContain("link_id", "row_key");
    }

    /** Empty text is what an answer outside a repeated group has. A refusal here ended the export of the whole patient. */
    @ParameterizedTest
    @ValueSource(strings = {"", " ", "row-1"})
    void shouldKeepTheRowKey_asItIsStored(String row) {
        assertThat(CdsExportDataSummaryReadDao.key(ANSWERS, new Object[] {7, "remark", row}, 0)).containsExactly(7L, "remark", row);
        assertThat(CdsExportDataSummaryReadDao.key(ANSWERS, new Object[] {"before", 7, "remark", row}, 1)).containsExactly(7L, "remark", row);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = 5)
    void shouldRefuseARowKey_thatIsNoText(Object row) {
        assertThatThrownBy(() -> CdsExportDataSummaryReadDao.key(ANSWERS, new Object[] {7, "remark", row}, 0)).isInstanceOf(IllegalStateException.class).hasMessage("CDS_EXPORT_NATIVE_SOURCE_INVALID");
    }

    @Test
    void shouldRefuseText_thatIsLongerThanAKeyColumn() {
        assertThat(CdsExportDataSummaryReadDao.key(ANSWERS, new Object[] {7, "remark", "x".repeat(255)}, 0)).hasSize(3);
        assertThatThrownBy(() -> CdsExportDataSummaryReadDao.key(ANSWERS, new Object[] {7, "remark", "x".repeat(256)}, 0)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void shouldRefuseARevision_thatIsNoNumber() {
        assertThatThrownBy(() -> CdsExportDataSummaryReadDao.key(ANSWERS, new Object[] {"", "remark", ""}, 0)).isInstanceOf(IllegalStateException.class);
    }
}
