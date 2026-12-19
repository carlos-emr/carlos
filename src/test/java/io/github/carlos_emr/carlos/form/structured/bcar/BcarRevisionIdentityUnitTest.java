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
package io.github.carlos_emr.carlos.form.structured.bcar;

import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020Dao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020DataDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020TextDao;
import io.github.carlos_emr.carlos.form.model.FormBCAR2020;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@Tag("form")
@Tag("unit")
class BcarRevisionIdentityUnitTest {
    @ParameterizedTest
    @CsvSource({"0, 6, 7", "42, 0, 7", "42, 6, 6", "42, 6, 5"})
    void undatedAnswersRequireAChartAndAForwardRevisionBeforeAnyQuery(int patient, int source, int destination) {
        var versions = new FormBCAR2020Dao();
        assertThatThrownBy(() -> versions.copyUndatedField(patient, source, destination, 2, "t_legacy", false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Invalid BC-AR copy identity");
    }

    @Test
    void aMissingGeneratedIdStopsTheSaveBeforeEitherChildBatch() {
        var versions = mock(FormBCAR2020Dao.class);
        var data = mock(FormBCAR2020DataDao.class);
        var text = mock(FormBCAR2020TextDao.class);
        var repository = new BcarRepository(versions, data, text, mock(SecurityInfoManager.class));

        assertThatThrownBy(() -> repository.append(42, "999998", Map.of()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("identifier");
        verify(versions).persist(any(FormBCAR2020.class));
        verifyNoInteractions(data, text);
    }
}
