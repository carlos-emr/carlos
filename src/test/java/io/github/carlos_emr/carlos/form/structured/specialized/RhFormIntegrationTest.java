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
package io.github.carlos_emr.carlos.form.structured.specialized;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.form.engine.operation.StoredPreventionDao;
import io.github.carlos_emr.carlos.form.structured.row.PregnancyRecord.Active;
import io.github.carlos_emr.carlos.form.structured.row.PreventionTables;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

@Tag("integration")
@Tag("form")
@EnabledIfSystemProperty(named = PreventionTables.PROPERTY, matches = "jdbc:mariadb:.+")
class RhFormIntegrationTest extends CarlosUnitTestBase {
    @Test
    void shouldNotSayGiven_whenNoStatusIsStored() throws Exception {
        try (var tables = new PreventionTables()) {
            registerMock(StoredPreventionDao.class, tables.dao());
            registerMock(PartialDateDao.class, mock(PartialDateDao.class));
            tables.add("RH", Map.of("workflowId", "987654091", "lot", "FAKE-lot"));

            var events = RhForm.events(PreventionTables.PATIENT, new Active("987654091", "1", "2026-10-08", "24"));

            assertThat(events).extracting(event -> event.get("status")).containsExactly("given", "unknown", "unknown", "external", "unknown", "given");
            assertThat(events).allSatisfy(event -> assertThat(event).containsEntry("date", "2026-01-15 09:30").containsEntry("lot", "FAKE-lot"));
        }
    }
}
