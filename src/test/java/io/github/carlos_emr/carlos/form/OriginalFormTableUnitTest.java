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
import io.github.carlos_emr.carlos.form.engine.availability.HandlerProblem;
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.store.HistorySource;
import io.github.carlos_emr.carlos.form.engine.store.RecordDirectory;
import io.github.carlos_emr.carlos.form.engine.store.RecordRef;
import io.github.carlos_emr.carlos.form.engine.store.RecordSummary;
import io.github.carlos_emr.carlos.form.engine.store.StorageMismatch;
import io.github.carlos_emr.carlos.form.structured.service.RehabSubmission;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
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
    private final RecordDirectory records = mock(RecordDirectory.class);
    private final FormCatalog catalog = mock(FormCatalog.class);
    private final OriginalFormTable originals = new OriginalFormTable(records, catalog);

    @BeforeEach
    void prepareDirectory() {
        registerMock(OriginalFormTable.class, originals);
    }

    /** What CARLOS knows about the table without any package. The name of the source can differ from the name of the table. */
    private void known(String source, String table) {
        var relation = new HistorySource.Relation(table, "ID", "demographic_no", null, null, null, null, Map.of());
        when(records.sources()).thenReturn(List.of(new HistorySource(source, "FAKE form", Set.of(), "legacy", Map.of("record", relation), true,
                new HistorySource.Access(List.of(), Set.of(), false), HistorySource.Listing.LISTED, HistorySource.Write.APPEND, 0)));
    }

    @Test
    void shouldRefuseTheOriginalWriter_whenTheEngineKeepsTheTable() {
        when(records.isWrittenByEngine("formFake")).thenReturn(true);

        assertThatThrownBy(() -> originals.requireWritable("formFake")).isInstanceOf(RehabSubmission.Stale.class);
        assertThatCode(() -> originals.requireWritable("formOther")).doesNotThrowAnyException();
    }

    @Test
    void shouldRefuseTheOriginalWriter_whenAPackageOpensTheRecordsButHasSavedNone() {
        known("source.fake", "formFake");
        when(catalog.reader("source.fake")).thenReturn(Optional.of(mock(FormPlan.class)));

        assertThatThrownBy(() -> originals.requireWritable("formfake")).isInstanceOf(RehabSubmission.Stale.class);
        assertThatCode(() -> originals.requireWritable("formOther")).doesNotThrowAnyException();
    }

    @Test
    void shouldRefuseTheOriginalWriter_whenThePackageOfTheRecordsHasAFault() {
        known("source.fake", "formFake");
        when(catalog.sourceProblem("source.fake")).thenReturn(Optional.of(mock(HandlerProblem.class)));

        assertThatThrownBy(() -> originals.requireWritable("formFake")).isInstanceOf(RehabSubmission.Stale.class);
    }

    @Test
    void shouldLetTheOriginalWriterSave_whenNoPackageIsInstalled() {
        known("source.fake", "formFake");

        assertThatCode(() -> originals.requireWritable("formFake")).doesNotThrowAnyException();
    }

    @Test
    void shouldNotAllowASave_whenNobodyCanTell() {
        when(records.isWrittenByEngine("formFake")).thenThrow(new IllegalStateException("The directory cannot be read"));

        assertThatThrownBy(() -> originals.requireWritable("formFake")).hasMessage("The directory cannot be read");
        assertThatThrownBy(() -> originals.requireWritable("")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> originals.requireWritable(null)).isInstanceOf(IllegalStateException.class);
    }

    private static HistorySource source(HistorySource.Write write, int firstNewId) {
        return new HistorySource("fake", "FAKE", Set.of(), "carlos", Map.of("record", new HistorySource.Relation("formfake", "ID", "demographic_no", null, null, null, null, Map.of())),
                false, new HistorySource.Access(List.of(), Set.of(), false), HistorySource.Listing.LISTED, write, firstNewId);
    }

    private static RecordSummary revision(int id) {
        return new RecordSummary(new RecordRef("fake", id), null, null, null, null, null, "unknown", null, false);
    }

    @Test
    void shouldTellTheReader_whenARevisionIsInTheTablesOfTheEngine() {
        var frozen = source(HistorySource.Write.FROZEN, 100);
        when(records.sources()).thenReturn(List.of(frozen));
        when(records.chartRecords(List.of(frozen), 1)).thenReturn(Map.of("fake", new RecordDirectory.SourceRecords(List.of(revision(99)), null)));
        when(records.chartRecords(List.of(frozen), 2)).thenReturn(Map.of("fake", new RecordDirectory.SourceRecords(List.of(revision(99), revision(100)), null)));

        assertThat(originals.hasEveryRevision("formFake", 1)).isTrue();
        assertThat(originals.hasEveryRevision("formFake", 2)).isFalse();
        assertThat(originals.hasEveryRevision("formOther", 2)).isTrue();
    }

    @Test
    void shouldNotCallATableComplete_whenItsRecordsCannotBeListed() {
        var frozen = source(HistorySource.Write.FROZEN, 100);
        when(records.sources()).thenReturn(List.of(frozen));
        when(records.chartRecords(List.of(frozen), 1)).thenReturn(Map.of("fake", new RecordDirectory.SourceRecords(List.of(), new StorageMismatch(StorageMismatch.Reason.UNAVAILABLE, "cannot be read"))));

        assertThat(originals.hasEveryRevision("formFake", 1)).isFalse();
        assertThat(originals.hasEveryRevision("formFake", 2)).as("no answer at all").isFalse();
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
        var service = new Growth0To36FormService(forms, demographics, security, originals);
        var user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("999998");

        assertThatThrownBy(() -> service.saveVersion(user, 7, 0, new Properties())).isInstanceOf(RehabSubmission.Stale.class);

        verify(records).isWrittenByEngine("formGrowth0_36");
        verify(forms, never()).persist(any());
        verifyNoInteractions(demographics);
    }
}
