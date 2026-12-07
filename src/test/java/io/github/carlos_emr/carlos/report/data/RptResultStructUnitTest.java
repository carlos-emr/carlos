/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
package io.github.carlos_emr.carlos.report.data;

import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Types;
import java.io.StringReader;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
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
    void shouldPreserveRowLimitSignalWhenAllBufferedRowsAreFilteredOut() {
        var buffered = new RptResultStruct.BufferedResult(List.of("patient"),
                List.of(List.of("101"), List.of("102")), true, false);

        var result = RptResultStruct.renderBufferedRows(buffered, 1024, 2, 1, id -> false);

        assertThat(result.rowCount()).isZero();
        assertThat(result.rowLimitReached()).isTrue();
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
