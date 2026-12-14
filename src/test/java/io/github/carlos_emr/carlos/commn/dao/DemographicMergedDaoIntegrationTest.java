/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.commn.dao.utils.EntityDataGenerator;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicMerged;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.assertj.core.api.Assertions.*;

/**
 * Integration tests for {@link DemographicMergedDao} covering persist,
 * findCurrentByMergedTo, findCurrentByDemographicNo, and findByDemographicNo.
 *
 * <p>Migrated from legacy {@code DemographicMergedDaoTest} (JUnit 4 / DaoTestFixtures).</p>
 *
 * @since 2026-03-07
 * @see DemographicMergedDao
 */
@DisplayName("DemographicMergedDao Integration Tests")
@Tag("integration")
@Tag("dao")
@Tag("demographic")
@Transactional
public class DemographicMergedDaoIntegrationTest extends CarlosTestBase {

    @Autowired
    private DemographicMergedDao dao;

    @Autowired
    private DemographicDao demographicDao;

    private int demoId1;
    private int demoId2;

    /**
     * Creates parent Demographic records to satisfy foreign key constraints
     * on the demographic_merged table.
     */
    private Demographic createMinimalDemographic() {
        Demographic demo = new Demographic();
        demo.setDemographicNo(null);
        demo.setFirstName("Test");
        demo.setPrefName("");
        demo.setLastName("Patient");
        demo.setSex("M");
        demo.setMonthOfBirth("01");
        demo.setDateOfBirth("15");
        demo.setYearOfBirth("1990");
        demo.setHin("");
        demo.setVer("");
        demo.setProviderNo("999001");
        return demo;
    }

    @BeforeEach
    void setUp() {
        Demographic demo1 = createMinimalDemographic();
        demographicDao.save(demo1);

        Demographic demo2 = createMinimalDemographic();
        demographicDao.save(demo2);

        hibernateTemplate.flush();

        demoId1 = demo1.getDemographicNo();
        demoId2 = demo2.getDemographicNo();
    }

    private DemographicMerged createMerged(int demoNo, int mergedTo, int deleted) throws Exception {
        DemographicMerged entity = new DemographicMerged();
        EntityDataGenerator.generateTestDataForModelClass(entity);
        entity.setDemographicNo(demoNo);
        entity.setMergedTo(mergedTo);
        entity.setDeleted(deleted);
        dao.persist(entity);
        hibernateTemplate.flush();
        return entity;
    }

    @Test
    @DisplayName("bulk and legacy merge reads agree on active children and propagate lookup failures")
    void shouldMatchSingleChartLookups_forCurrentMergedIds() throws Exception {
        createMerged(demoId2, demoId1, 0);
        createMerged(demoId1, demoId2, 1);
        var ids = java.util.Set.of(demoId1, demoId2);
        var legacy = org.mockito.Mockito.mock(DemographicMergedDao.class, org.mockito.Mockito.CALLS_REAL_METHODS);
        org.mockito.Mockito.when(legacy.findCurrentByDemographicNo(demoId1))
                .thenReturn(dao.findCurrentByDemographicNo(demoId1));
        org.mockito.Mockito.when(legacy.findCurrentByDemographicNo(demoId2))
                .thenReturn(dao.findCurrentByDemographicNo(demoId2));

        assertThat(legacy.findCurrentMergedIds(ids)).containsExactly(demoId2);
        assertThat(dao.findCurrentMergedIds(ids)).isEqualTo(legacy.findCurrentMergedIds(ids));
        org.mockito.Mockito.when(legacy.findCurrentByDemographicNo(demoId1))
                .thenThrow(new IllegalStateException("merge lookup unavailable"));
        assertThatThrownBy(() -> legacy.findCurrentMergedIds(ids)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @Tag("create")
    @DisplayName("should persist merged record with generated ID")
    void shouldPersistMergedRecord_whenValidDataProvided() throws Exception {
        DemographicMerged entity = new DemographicMerged();
        EntityDataGenerator.generateTestDataForModelClass(entity);
        entity.setMergedTo(demoId1);
        dao.persist(entity);
        hibernateTemplate.flush();

        assertThat(entity.getId()).isNotNull();
    }

    @Test
    void shouldFindOnlyActivePairLinks_withStableOrderAndRetainedHistory() throws Exception {
        var old = createMerged(demoId2, demoId1, 1);
        var active = createMerged(demoId2, demoId1, 0);
        createMerged(demoId1, demoId2, 0);
        assertThat(dao.findActiveByParentAndChildIds(demoId1, demoId2))
                .extracting(DemographicMerged::getId).containsExactly(active.getId());
        assertThat(dao.findByParentAndChildIds(demoId1, demoId2))
                .extracting(DemographicMerged::getId).containsExactlyInAnyOrder(old.getId(), active.getId());
        active.setDeleted(1);
        dao.merge(active);
        hibernateTemplate.flush();
        assertThat(dao.findActiveByParentAndChildIds(demoId1, demoId2)).isEmpty();
    }

    @Nested
    @DisplayName("findCurrentByMergedTo")
    class FindCurrentByMergedTo {

        @Test
        @Tag("query")
        @DisplayName("should return non-deleted records matching mergedTo")
        void shouldReturnNonDeletedRecords_forMergedTo() throws Exception {
            DemographicMerged merged1 = createMerged(demoId1, demoId1, 0);
            createMerged(demoId2, demoId2, 0);
            DemographicMerged merged3 = createMerged(demoId1, demoId1, 0);
            // deleted record - should not be returned
            createMerged(demoId1, demoId1, 1);

            List<DemographicMerged> result = dao.findCurrentByMergedTo(demoId1);

            assertThat(result).hasSize(2);
            assertThat(result).extracting(DemographicMerged::getId)
                    .containsExactlyInAnyOrder(merged1.getId(), merged3.getId());
        }

        @Test
        @Tag("query")
        @DisplayName("should return empty list when all records are deleted")
        void shouldReturnEmptyList_whenAllRecordsAreDeleted() throws Exception {
            createMerged(demoId1, demoId1, 1);

            List<DemographicMerged> result = dao.findCurrentByMergedTo(demoId1);

            assertThat(result).isEmpty();
        }
    }

    @Nested
    @DisplayName("findCurrentByDemographicNo")
    class FindCurrentByDemographicNo {

        @Test
        @Tag("query")
        @DisplayName("should return non-deleted records matching demographic number")
        void shouldReturnNonDeletedRecords_forDemographicNo() throws Exception {
            DemographicMerged merged1 = createMerged(demoId1, demoId1, 0);
            createMerged(demoId2, demoId2, 0);
            DemographicMerged merged3 = createMerged(demoId1, demoId1, 0);
            // deleted record - should not be returned
            createMerged(demoId1, demoId1, 1);

            List<DemographicMerged> result = dao.findCurrentByDemographicNo(demoId1);
            assertThat(dao.findCurrentMergedIds(java.util.Set.of(demoId1, demoId2)))
                    .containsExactlyInAnyOrder(demoId1, demoId2);
            assertThat(dao.findCurrentMergedIds(java.util.Set.of())).isEmpty();

            assertThat(result).hasSize(2);
            assertThat(result).extracting(DemographicMerged::getId)
                    .containsExactlyInAnyOrder(merged1.getId(), merged3.getId());
        }
    }

    @Nested
    @DisplayName("findByDemographicNo")
    class FindByDemographicNo {

        @Test
        @Tag("query")
        @DisplayName("should return all records matching demographic number regardless of deleted status")
        void shouldReturnAllRecords_forDemographicNo() throws Exception {
            DemographicMerged merged1 = createMerged(demoId1, demoId1, 0);
            createMerged(demoId2, demoId2, 0);
            createMerged(demoId2, demoId2, 0);

            List<DemographicMerged> result = dao.findByDemographicNo(demoId1);

            assertThat(result).hasSize(1);
            assertThat(result.get(0).getId()).isEqualTo(merged1.getId());
        }

        @Test
        @Tag("query")
        @DisplayName("should return empty list for non-existent demographic")
        void shouldReturnEmptyList_forNonExistentDemographic() throws Exception {
            List<DemographicMerged> result = dao.findByDemographicNo(99999);

            assertThat(result).isEmpty();
        }

        @Test
        @Tag("query")
        @DisplayName("should batch findCurrentMergedIds across chunks and ignore null entries")
        void shouldBatchMergedIdLookup_whenInputExceedsChunkSizeOrContainsNulls() throws Exception {
            createMerged(demoId1, demoId2, 0);
            assertThat(dao.findCurrentMergedIds(null)).isEmpty();
            assertThat(dao.findCurrentMergedIds(java.util.Set.of())).isEmpty();
            assertThat(dao.findCurrentMergedIds(java.util.Collections.singleton(null))).isEmpty();
            java.util.Set<Integer> batch = new java.util.LinkedHashSet<>();
            batch.add(null);
            for (int i = 0; i < 510; i++) {
                batch.add(demoId2 + 1000 + i);
            }
            batch.add(demoId1);
            assertThat(dao.findCurrentMergedIds(batch)).containsExactly(demoId1);
        }
    }
}
