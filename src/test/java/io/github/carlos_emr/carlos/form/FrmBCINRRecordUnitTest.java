/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form;

import java.sql.ResultSet;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Vector;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("unit")
class FrmBCINRRecordUnitTest {
    @Test
    void shouldKeepOnlyNewPairs_whenSeveralReadingsPrecedeTheCutoff() {
        var pairs = new Vector<>(List.of("28/02/2026", "2", "01/03/2026", "3", "02/03/2026", "1"));
        FrmBCINRRecord.removeHistoricalInrs(pairs, "01/03/2026");
        assertThat(pairs).containsExactly("02/03/2026", "1");
    }

    @Test
    void shouldReplaceTheCorrectedReading_whenAnotherDrawIsOnTheSameDay() throws Exception {
        ResultSet rows = mock(ResultSet.class);
        LocalDateTime draw = LocalDateTime.of(2026, 10, 31, 10, 15);
        when(rows.next()).thenReturn(true, true, true, true, false);
        when(rows.getString("observation_identifier")).thenReturn("code^INR^L");
        when(rows.getObject("observation_date_time", LocalDateTime.class))
                .thenReturn(null, draw, draw, draw.plusHours(1));
        when(rows.getString("observation_results")).thenReturn("4", "2", "3", "1");
        when(rows.getString("observation_result_status")).thenReturn("C");
        assertThat(FrmBCINRRecord.readInrResults(rows)).containsExactly("31/10/2026", "3", "31/10/2026", "1");
    }
}
