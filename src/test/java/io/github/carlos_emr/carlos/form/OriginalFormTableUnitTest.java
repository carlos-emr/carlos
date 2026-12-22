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
package io.github.carlos_emr.carlos.form;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.forms.FormGrowth0To36Dao;
import io.github.carlos_emr.carlos.form.engine.store.RecordDirectory;
import io.github.carlos_emr.carlos.form.structured.service.RehabSubmission;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.sql.SQLException;
import java.util.Properties;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

@Tag("unit")
@Tag("form")
@DisplayName("Writers of the original pages and the records of the engine")
class OriginalFormTableUnitTest extends CarlosUnitTestBase {
    private RecordDirectory records;

    @BeforeEach
    void prepareDirectory() {
        records = createAndRegisterMock(RecordDirectory.class);
    }

    @Test
    void shouldRefuseTheOriginalWriter_whenTheEngineKeepsTheTable() {
        when(records.isWrittenByEngine("formFake")).thenReturn(true);

        assertThatThrownBy(() -> OriginalFormTable.requireWritable("formFake")).isInstanceOf(RehabSubmission.Stale.class);
        assertThatCode(() -> OriginalFormTable.requireWritable("formOther")).doesNotThrowAnyException();
    }

    @Test
    void shouldNotAllowASave_whenNobodyCanTell() {
        when(records.isWrittenByEngine("formFake")).thenThrow(new IllegalStateException("The directory cannot be read"));

        assertThatThrownBy(() -> OriginalFormTable.requireWritable("formFake")).hasMessage("The directory cannot be read");
        assertThatThrownBy(() -> OriginalFormTable.requireWritable("")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> OriginalFormTable.requireWritable(null)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void shouldAddNoRow_whenTheEngineKeepsTheTable() throws SQLException {
        var source = new DriverManagerDataSource("jdbc:h2:mem:original_" + UUID.randomUUID() + ";MODE=MySQL;DATABASE_TO_UPPER=false", "sa", "");
        try (var keeper = source.getConnection()) {
            var jdbc = new JdbcTemplate(source);
            jdbc.execute("CREATE TABLE formFake (ID INT AUTO_INCREMENT PRIMARY KEY, demographic_no INT, comment VARCHAR(50))");
            registerMock(DataSource.class, source);
            var props = new Properties();
            props.setProperty("demographic_no", "7");
            props.setProperty("comment", "FAKE comment");
            String sql = "SELECT * FROM formFake WHERE demographic_no=? AND ID=0";

            new FrmRecordHelp().saveFormRecord(props, sql, 7);
            when(records.isWrittenByEngine("formFake")).thenReturn(true);
            assertThatThrownBy(() -> new FrmRecordHelp().saveFormRecord(props, sql, 7)).isInstanceOf(RehabSubmission.Stale.class);

            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM formFake", Integer.class)).isEqualTo(1);
        }
    }

    @Test
    void shouldStoreNoEntity_whenTheEngineKeepsTheTable() {
        when(records.isWrittenByEngine(anyString())).thenReturn(true);
        var forms = mock(FormGrowth0To36Dao.class);
        var security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);
        var demographics = mock(DemographicManager.class);
        var service = new Growth0To36FormService(forms, demographics, security, records);
        var user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("999998");

        assertThatThrownBy(() -> service.saveVersion(user, 7, 0, new Properties())).isInstanceOf(RehabSubmission.Stale.class);

        verify(records).isWrittenByEngine("formGrowth0_36");
        verify(forms, never()).persist(any());
        verifyNoInteractions(demographics);
    }
}
