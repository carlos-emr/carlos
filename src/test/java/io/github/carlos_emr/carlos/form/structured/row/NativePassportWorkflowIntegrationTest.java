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
package io.github.carlos_emr.carlos.form.structured.row;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.CVCImmunizationDao;
import io.github.carlos_emr.carlos.commn.dao.CVCMappingDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.form.engine.operation.StoredPreventionDao;
import io.github.carlos_emr.carlos.managers.CanadianVaccineCatalogueManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prevention.PreventionDisplayConfig;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

@Tag("integration")
@Tag("form")
@EnabledIfSystemProperty(named = PreventionTables.PROPERTY, matches = "jdbc:mariadb:.+")
class NativePassportWorkflowIntegrationTest extends CarlosUnitTestBase {
    @BeforeEach
    void provideTheCatalogue() {
        for (var needed : List.of(CVCImmunizationDao.class, CVCMappingDao.class, CanadianVaccineCatalogueManager.class)) createAndRegisterMock(needed);
        registerMock(PartialDateDao.class, mock(PartialDateDao.class));
    }

    @Test
    void shouldWriteNoVaccine_whenNoStatusIsStored() throws Exception {
        try (var tables = new PreventionTables(); var configuration = mockStatic(PreventionDisplayConfig.class)) {
            var catalogue = mock(PreventionDisplayConfig.class);
            configuration.when(PreventionDisplayConfig::getInstance).thenReturn(catalogue);
            when(catalogue.getPrevention("Td")).thenReturn(new HashMap<>(Map.of("healthCanadaType", "Td", "layout", "injection")));
            var security = mock(SecurityInfoManager.class);
            when(security.hasPrivilege(any(), eq("_prevention"), eq(SecurityInfoManager.READ), eq(Integer.toString(PreventionTables.PATIENT)))).thenReturn(true);
            registerMock(StoredPreventionDao.class, tables.dao());
            tables.add("Td", Map.of());
            var row = new HashMap<>(Map.of("demographic_no", Integer.toString(PreventionTables.PATIENT)));

            var notices = NativePassportWorkflow.populate(row, new LoggedInInfo(), security, PreventionTables.PATIENT);

            assertThat(notices).containsOnlyKeys("rx", "uncertain");
            assertThat(row).hasSize(4).containsEntry("pg1_tdDate1", "2026-01-15").containsEntry("pg1_tdDate2", "2026-01-15").containsEntry("pg1_tdDate3", "2026-01-15");
        }
    }
}
