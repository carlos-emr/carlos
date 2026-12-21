/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.report.data;

import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Types;
import java.io.StringReader;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@Tag("unit")
class RptResultStructUnitTest {
    @Test
    void shouldStopReadingTheRowWhenTheBufferBudgetIsSpent() throws Exception {
        var rows = mock(ResultSet.class);
        var metadata = mock(ResultSetMetaData.class);
        when(rows.getMetaData()).thenReturn(metadata);
        when(metadata.getColumnCount()).thenReturn(3);
        when(metadata.getColumnLabel(1)).thenReturn("first");
        when(metadata.getColumnLabel(2)).thenReturn("second");
        when(metadata.getColumnLabel(3)).thenReturn("third");
        when(metadata.getColumnType(anyInt())).thenReturn(Types.CLOB);
        when(rows.next()).thenReturn(true, true, false);
        when(rows.getCharacterStream(1)).thenReturn(new StringReader("retained"), new StringReader("x".repeat(1_048_576)));
        when(rows.getCharacterStream(2)).thenReturn(new StringReader("one"));
        when(rows.getCharacterStream(3)).thenReturn(new StringReader("two"));

        var result = RptResultStruct.bufferRows(rows, 1024, 10);

        assertThat(result.rows()).containsExactly(List.of("retained", "one", "two"));
        assertThat(result.cellTruncated()).isTrue();
        verify(rows).getCharacterStream(2);
        verify(rows).getCharacterStream(3);
    }

    @Test
    void shouldPreserveRowLimitSignal_whenAllBufferedRowsAreFilteredOut() {
        var buffered = new RptResultStruct.BufferedResult(List.of("patient"),
                List.of(List.of("101"), List.of("102")), true, false);

        var result = RptResultStruct.renderBufferedRows(buffered, 1024, 2,
                new RptResultStruct.PatientRowFilter(1, id -> false, true));

        assertThat(result.rowCount()).isZero();
        assertThat(result.withheldRows()).isEqualTo(2);
        assertThat(result.rowLimitReached()).isTrue();
    }

    /** Rows as bufferRows leaves them: SQL NULL arrives as an empty string. */
    private static RptResultStruct.BufferedResult rowsNamingPatientsAndNone() {
        return new RptResultStruct.BufferedResult(List.of("patient", "label"), List.of(
                List.of("101", "allowed"),
                List.of("102", "locked"),
                List.of("", "null-or-blank"),
                List.of("   ", "spaces"),
                List.of("0", "no-patient"),
                List.of("-1", "negative"),
                List.of("unknown", "not-a-number"),
                List.of("99999999999", "too-large")), false, false);
    }

    @Test
    void shouldShowRowsThatNameNoPatient_whenTheCallerHasNoPatientLockouts() {
        var result = RptResultStruct.renderBufferedRows(rowsNamingPatientsAndNone(), 4096, 50,
                new RptResultStruct.PatientRowFilter(1, id -> id == 101, true));

        assertThat(result.rowCount()).isEqualTo(7);
        assertThat(result.withheldRows()).isEqualTo(1);
        assertThat(result.html()).contains("allowed", "null-or-blank", "spaces", "no-patient", "negative",
                "not-a-number", "too-large").doesNotContain("locked");
    }

    @Test
    void shouldWithholdRowsThatNameNoPatient_whenTheCallerHasPatientLockouts() {
        var result = RptResultStruct.renderBufferedRows(rowsNamingPatientsAndNone(), 4096, 50,
                new RptResultStruct.PatientRowFilter(1, id -> id == 101, false));

        assertThat(result.rowCount()).isEqualTo(1);
        assertThat(result.withheldRows()).isEqualTo(7);
        assertThat(result.html()).contains("allowed").doesNotContain("locked", "null-or-blank", "no-patient",
                "not-a-number");
    }

    @Test
    void shouldCountEveryWithheldRow_whenTheOutputBudgetStopsRenderingEarly() {
        var rows = new java.util.ArrayList<List<String>>();
        for (int i = 0; i < 40; i++) {
            rows.add(List.of(String.valueOf(100 + i), "x".repeat(40)));
        }
        var buffered = new RptResultStruct.BufferedResult(List.of("patient", "text"), rows, false, false);

        var result = RptResultStruct.renderBufferedRows(buffered, 256, 50,
                new RptResultStruct.PatientRowFilter(1, id -> id % 2 == 0, true));

        assertThat(result.truncated()).isTrue();
        assertThat(result.withheldRows()).isEqualTo(20);
    }

    @Test
    void shouldRefuseAFilter_withoutAPatientColumnOrPredicate() {
        assertThatThrownBy(() -> new RptResultStruct.PatientRowFilter(0, id -> true, true))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RptResultStruct.PatientRowFilter(1, null, true))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldWithholdARow_whenItEndsBeforeThePatientColumn() {
        // A short row cannot say which patient it is about, so it fails closed even for a caller
        // who would see rows that name no patient.
        var filter = new RptResultStruct.PatientRowFilter(3, id -> true, true);
        assertThat(filter.permits(List.of("101", "x"))).isFalse();
        assertThat(filter.permits(List.of("x", "y", "101"))).isTrue();
    }

    @Test
    void shouldReportTruncationAndTheWithheldCount_whenEvenTheHeadersDoNotFit() {
        var buffered = new RptResultStruct.BufferedResult(List.of("h".repeat(200)),
                List.of(List.of("101"), List.of("102")), false, false);

        var result = RptResultStruct.renderBufferedRows(buffered, 64, 50,
                new RptResultStruct.PatientRowFilter(1, id -> id == 101, true));

        assertThat(result.rowCount()).isZero();
        assertThat(result.truncated()).isTrue();
        assertThat(result.rowLimitReached()).isFalse();
        assertThat(result.withheldRows()).isEqualTo(1);
        assertThat(result.html()).endsWith("</table>").doesNotContain("101");
    }

    @Test
    void shouldReportTruncation_whenACellWasCutWhileTheRowsWereBuffered() {
        var buffered = new RptResultStruct.BufferedResult(List.of("patient", "text"),
                List.of(List.of("101", "cut short\u2026")), false, true);

        var result = RptResultStruct.renderBufferedRows(buffered, 4096, 50,
                new RptResultStruct.PatientRowFilter(1, id -> true, true));

        assertThat(result.rowCount()).isEqualTo(1);
        assertThat(result.truncated()).isTrue();
    }

    @Test
    void shouldReadNoPatientNumber_forNullBlankZeroNegativeOrNonNumericText() {
        assertThat(RptResultStruct.PatientRowFilter.patientNumber(null)).isNull();
        assertThat(RptResultStruct.PatientRowFilter.patientNumber(" ")).isNull();
        assertThat(RptResultStruct.PatientRowFilter.patientNumber("0")).isNull();
        assertThat(RptResultStruct.PatientRowFilter.patientNumber("-7")).isNull();
        assertThat(RptResultStruct.PatientRowFilter.patientNumber("12abc")).isNull();
        assertThat(RptResultStruct.PatientRowFilter.patientNumber(" 42 ")).isEqualTo(42);
    }

    @Test
    void shouldReadByPosition_whenColumnsShareAnAlias() throws Exception {
        var rows = mock(ResultSet.class);
        var metadata = mock(ResultSetMetaData.class);
        when(rows.getMetaData()).thenReturn(metadata);
        when(metadata.getColumnCount()).thenReturn(3);
        when(metadata.getColumnLabel(1)).thenReturn("name");
        when(metadata.getColumnLabel(2)).thenReturn("name");
        when(metadata.getColumnLabel(3)).thenReturn("empty");
        when(rows.next()).thenReturn(true, false);
        when(rows.getString(1)).thenReturn("First");
        when(rows.getString(2)).thenReturn("<Second>");
        assertThat(RptResultStruct.getStructure2(rows))
                .contains("<td>First</td><td>&lt;Second&gt;</td><td></td>")
                .contains("<th class=\"reportHeader\">name</th>");
        verify(rows, never()).getString(anyString());
    }
}
