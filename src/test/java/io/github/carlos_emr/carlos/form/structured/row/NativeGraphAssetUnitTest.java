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

import io.github.carlos_emr.carlos.db.LegacyJdbcQuery;
import io.github.carlos_emr.carlos.form.FrmRourke2006Record;
import io.github.carlos_emr.carlos.form.FrmRourkeRecord;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import javax.imageio.ImageIO;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

/** A successful HTTP status for an image does not prove that an actual chart can be rendered. */
@Tag("form")
class NativeGraphAssetUnitTest {
    @ParameterizedTest
    @CsvSource({
            "boyLength36m.jpg,1275,1650", "girlLength36m.jpg,1275,1650",
            "boyHeadCirc36m.jpg,1275,1650", "girlHeadCirc36m.jpg,1275,1650",
            "redMark.gif,25,12", "blueMark.gif,25,12"
    })
    void backgroundsAndMarkersDecodeAtTheCalibratedDimensions(String file, int width, int height) throws Exception {
        var path = Path.of("src/main/webapp/form/graphics", file);
        try (var stream = Files.newInputStream(path)) {
            var image = ImageIO.read(stream);
            assertNotNull(image, file);
            assertEquals(width, image.getWidth(), file);
            assertEquals(height, image.getHeight(), file);
        }
    }

    @Test
    void fourGuideGraphRequiresTheSelectedRevisionAndKeepsTheOriginalVisitKeys() throws Exception {
        try (var _ = mockStatic(SpringUtils.class);
             var query = mockStatic(LegacyJdbcQuery.class);
             var db = DriverManager.getConnection("jdbc:h2:mem:;MODE=MySQL;DATABASE_TO_UPPER=FALSE");
             var statement = db.createStatement()) {
            var form = new FrmRourke2006Record();
            var actor = mock(LoggedInInfo.class);
            assertThrows(IllegalArgumentException.class, () -> form.getGraph(null, 22, 7));
            assertThrows(IllegalArgumentException.class, () -> form.getGraph(actor, 0, 7));
            assertThrows(IllegalArgumentException.class, () -> form.getGraph(actor, 22, 0));
            assertTrue(form.getGraph(22, 0).isEmpty());
            query.verifyNoInteractions();
            var data = statement.executeQuery("""
                    SELECT 'Sample' AS c_pName, DATE '2020-01-10' AS p1_date1w,
                           '34' AS p1_hc1w, '50' AS p1_ht1w, '3.6' AS p1_wt1w
                    """);
            query.when(() -> LegacyJdbcQuery.getPreparedResultSet(anyString(), eq(22), eq(7))).thenReturn(data);
            var graph = form.getGraph(actor, 22, 7);
            assertTrue(data.isClosed());
            assertEquals("10/01/2020", graph.getProperty("p1_date1w"));
            assertEquals("34", graph.getProperty("p1_hc1w"));
            assertEquals("50", graph.getProperty("p1_ht1w"));
            assertEquals("3.6", graph.getProperty("p1_wt1w"));
            query.when(() -> LegacyJdbcQuery.getPreparedResultSet(anyString(), eq(23), eq(7)))
                    .thenReturn(statement.executeQuery("SELECT 1 WHERE 1 = 0"));
            assertThrows(IllegalStateException.class, () -> form.getGraph(actor, 23, 7));
            query.when(() -> LegacyJdbcQuery.getPreparedResultSet(anyString(), eq(22), eq(8)))
                    .thenThrow(new SQLException("Private chart detail", "HY000"));
            var failure = assertThrows(IllegalStateException.class, () -> form.getGraph(actor, 22, 8));
            assertFalse(failure.getMessage().contains("Private"));
        }
    }

    @Test
    void oneWeekDateBelongsToTheFirstVisitEvenWhenCommonFieldsPrecedeIt() throws Exception {
        try (var _ = mockStatic(SpringUtils.class);
             var query = mockStatic(LegacyJdbcQuery.class);
             var db = DriverManager.getConnection("jdbc:h2:mem:;MODE=MySQL;DATABASE_TO_UPPER=FALSE");
             var statement = db.createStatement()) {
            var data = statement.executeQuery("""
                    SELECT 'DEMO' AS c_pName, DATE '2020-01-03' AS c_birthDate, '3.4' AS c_birthWeight,
                           '33' AS c_headCirc, '49' AS c_length, DATE '2020-01-10' AS p1_date1w,
                           '34' AS p1_hc1w, '51' AS p1_ht1w, '3.6' AS p1_wt1w,
                           DATE '2020-05-03' AS p2_date4m, DATE '2022-01-03' AS p3_date2y
                    """);
            query.when(() -> LegacyJdbcQuery.getPreparedResultSet(anyString(), eq(22), eq(7))).thenReturn(data);
            var form = new FrmRourkeRecord();
            assertTrue(form.getGraph(22, 0).isEmpty());
            var values = form.getGraph(22, 7);
            assertTrue(data.isClosed());
            assertEquals("2020/01/03", values.getProperty("birthDate"));
            assertEquals("2020/01/10", values.getProperty("date1w"));
            assertFalse(values.containsKey("_date1w"));
            assertEquals("34", values.getProperty("hc1w"));
            assertEquals("51", values.getProperty("ht1w"));
            assertEquals("3.6", values.getProperty("wt1w"));
            assertEquals("2020/05/03", values.getProperty("date4m"));
            assertEquals("2022/01/03", values.getProperty("date2y"));
            query.when(() -> LegacyJdbcQuery.getPreparedResultSet(anyString(), eq(23), eq(7)))
                    .thenReturn(statement.executeQuery("SELECT 1 AS c_weight WHERE 1 = 0"));
            assertThrows(IllegalStateException.class, () -> form.getGraph(23, 7));
            query.when(() -> LegacyJdbcQuery.getPreparedResultSet(anyString(), eq(22), eq(8)))
                    .thenThrow(new SQLException("Confidential driver detail", "HY000"));
            var failure = assertThrows(IllegalStateException.class, () -> form.getGraph(22, 8));
            assertFalse(failure.getMessage().contains("Confidential"));
        }
    }
}
