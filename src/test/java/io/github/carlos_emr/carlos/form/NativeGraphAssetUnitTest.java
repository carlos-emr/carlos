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
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.commn.dao.forms.RourkeGrowthDao;
import io.github.carlos_emr.carlos.form.engine.FormJpa;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceException;
import jakarta.persistence.Query;
import jakarta.persistence.Tuple;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.test.util.ReflectionTestUtils;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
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
            "BCAR2020_ref_pg1_top.png,1126,932", "redMark.gif,25,12", "blueMark.gif,25,12"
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
        try (var beans = mockStatic(SpringUtils.class);
             var db = DriverManager.getConnection("jdbc:h2:mem:;MODE=MySQL;DATABASE_TO_UPPER=FALSE");
             var jpa = FormJpa.h2(new SingleConnectionDataSource(db, true))) {
            var em = mock(EntityManager.class);
            var dao = new RourkeGrowthDao();
            ReflectionTestUtils.setField(dao, "em", em);
            beans.when(() -> SpringUtils.getBean(RourkeGrowthDao.class)).thenReturn(dao);
            var query = mock(Query.class, RETURNS_SELF);
            when(em.createNativeQuery(anyString(), eq(Tuple.class))).thenReturn(query);
            var form = new FrmRourke2006Record();
            var actor = mock(LoggedInInfo.class);
            assertThrows(IllegalArgumentException.class, () -> form.getGraph(null, 22, 7));
            assertThrows(IllegalArgumentException.class, () -> form.getGraph(actor, 0, 7));
            assertThrows(IllegalArgumentException.class, () -> form.getGraph(actor, 22, 0));
            assertTrue(form.getGraph(22, 0).isEmpty());
            verifyNoInteractions(query);
            var data = jpa.em.createNativeQuery("""
                    SELECT 'Sample' AS c_pName, DATE '2020-01-10' AS p1_date1w,
                           '34' AS p1_hc1w, '50' AS p1_ht1w, '3.6' AS p1_wt1w
                    """, Tuple.class).getSingleResult();
            when(query.getSingleResultOrNull()).thenReturn(data).thenReturn(null).thenThrow(new PersistenceException("Confidential driver detail"));
            var graph = form.getGraph(actor, 22, 7);
            verify(query).setParameter(1, 22);
            verify(query).setParameter(2, 7);
            assertEquals("10/01/2020", graph.getProperty("p1_date1w"));
            assertEquals("34", graph.getProperty("p1_hc1w"));
            assertEquals("50", graph.getProperty("p1_ht1w"));
            assertEquals("3.6", graph.getProperty("p1_wt1w"));
            assertThrows(IllegalStateException.class, () -> form.getGraph(actor, 23, 7));
            var failure = assertThrows(IllegalStateException.class, () -> form.getGraph(actor, 22, 8));
            assertFalse(failure.getMessage().contains("Private"));
        }
    }

    @Test
    void oneWeekDateBelongsToTheFirstVisitEvenWhenCommonFieldsPrecedeIt() throws Exception {
        try (var beans = mockStatic(SpringUtils.class);
             var db = DriverManager.getConnection("jdbc:h2:mem:;MODE=MySQL;DATABASE_TO_UPPER=FALSE");
             var jpa = FormJpa.h2(new SingleConnectionDataSource(db, true))) {
            var em = mock(EntityManager.class);
            var dao = new RourkeGrowthDao();
            ReflectionTestUtils.setField(dao, "em", em);
            beans.when(() -> SpringUtils.getBean(RourkeGrowthDao.class)).thenReturn(dao);
            var query = mock(Query.class, RETURNS_SELF);
            when(em.createNativeQuery(anyString(), eq(Tuple.class))).thenReturn(query);
            var data = jpa.em.createNativeQuery("""
                    SELECT 'DEMO' AS c_pName, DATE '2020-01-03' AS c_birthDate, '3.4' AS c_birthWeight,
                           '33' AS c_headCirc, '49' AS c_length, DATE '2020-01-10' AS p1_date1w,
                           '34' AS p1_hc1w, '51' AS p1_ht1w, '3.6' AS p1_wt1w,
                           DATE '2020-05-03' AS p2_date4m, DATE '2022-01-03' AS p3_date2y
                    """, Tuple.class).getSingleResult();
            when(query.getSingleResultOrNull()).thenReturn(data).thenReturn(null).thenThrow(new PersistenceException("Confidential driver detail"));
            var form = new FrmRourkeRecord();
            assertTrue(form.getGraph(22, 0).isEmpty());
            var values = form.getGraph(22, 7);
            verify(query).setParameter(1, 22);
            verify(query).setParameter(2, 7);
            assertEquals("2020/01/03", values.getProperty("birthDate"));
            assertEquals("2020/01/10", values.getProperty("date1w"));
            assertFalse(values.containsKey("_date1w"));
            assertEquals("34", values.getProperty("hc1w"));
            assertEquals("51", values.getProperty("ht1w"));
            assertEquals("3.6", values.getProperty("wt1w"));
            assertEquals("2020/05/03", values.getProperty("date4m"));
            assertEquals("2022/01/03", values.getProperty("date2y"));
            assertThrows(IllegalStateException.class, () -> form.getGraph(23, 7));
            var failure = assertThrows(IllegalStateException.class, () -> form.getGraph(22, 8));
            assertFalse(failure.getMessage().contains("Confidential"));
        }
    }
}
