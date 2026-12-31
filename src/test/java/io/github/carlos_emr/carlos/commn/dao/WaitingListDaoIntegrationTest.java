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
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.dao.utils.EntityDataGenerator;
import io.github.carlos_emr.carlos.commn.model.WaitingList;
import io.github.carlos_emr.carlos.commn.model.WaitingListName;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.*;

/**
 * Integration tests for {@link WaitingListDao} covering
 * create, findByDemographic, findWaitingListsAndDemographics,
 * findByWaitingListIdAndDemographicId and findByWaitingListId.
 *
 * <p>Migrated from legacy {@code WaitingListDaoTest} (JUnit 4 / DaoTestFixtures).</p>
 *
 * @since 2026-03-07
 * @see WaitingListDao
 */
@DisplayName("WaitingListDao Integration Tests")
@Tag("integration")
@Tag("dao")
@Tag("admin")
@Transactional
public class WaitingListDaoIntegrationTest extends CarlosTestBase {

    @Autowired
    private WaitingListDao dao;

    @Nested
    @DisplayName("CRUD operations")
    class CrudOperations {

        @Test
        @Tag("create")
        @DisplayName("should persist waiting list entry with generated ID")
        void shouldPersistWaitingList_whenValidDataProvided() throws Exception {
            WaitingList entity = new WaitingList();
            EntityDataGenerator.generateTestDataForModelClass(entity);
            dao.persist(entity);

            assertThat(entity.getId()).isPositive();
        }
    }

    @Nested
    @DisplayName("Query operations")
    class QueryOperations {

        @Test
        @Tag("query")
        @DisplayName("should find waiting lists by demographic number")
        void shouldFindWaitingLists_byDemographic() throws Exception {
            WaitingListName wn = new WaitingListName();
            wn.setCreateDate(new Date());
            wn.setName("NAHBLIAYH");
            wn.setGroupNo("1");
            wn.setIsHistory("N");
            wn.setProviderNo("1");
            dao.persist(wn);

            WaitingList w = new WaitingList();
            w.setDemographicNo(10);
            w.setListId(wn.getId());
            w.setOnListSince(new Date());
            w.setPosition(1);
            w.setIsHistory("N");
            dao.persist(w);

            List<Object[]> lists = dao.findByDemographic(10);

            assertThat(lists).hasSize(1);
        }

        @Test
        @Tag("query")
        @DisplayName("should return empty list when no waiting lists match demographic")
        void shouldReturnEmptyList_whenNoDemographicMatch() throws Exception {
            List<Object[]> lists = dao.findByDemographic(999999);
            assertThat(lists).isEmpty();
        }

        @Test
        @Tag("query")
        @DisplayName("should return empty list for waiting lists and demographics with no matching data")
        void shouldReturnEmptyList_whenNoWaitingListsAndDemographicsMatch() throws Exception {
            List<Object[]> results = dao.findWaitingListsAndDemographics(999999);
            assertThat(results).isEmpty();
        }

        @Test
        @Tag("query")
        @DisplayName("should return empty list when no entries match waiting list ID and demographic ID")
        void shouldReturnEmptyList_whenNoMatchByWaitingListIdAndDemographicId() throws Exception {
            List<WaitingList> wls = dao.findByWaitingListIdAndDemographicId(999999, 999999);
            assertThat(wls).isEmpty();
        }

        @Test
        @Tag("query")
        @DisplayName("should find entries by waiting list ID and demographic ID")
        void shouldFindEntries_byWaitingListIdAndDemographicId() throws Exception {
            WaitingList w1 = new WaitingList();
            w1.setDemographicNo(100);
            w1.setListId(50);
            w1.setOnListSince(new Date());
            w1.setPosition(1);
            w1.setIsHistory("N");
            dao.persist(w1);

            WaitingList w2 = new WaitingList();
            w2.setDemographicNo(200);
            w2.setListId(50);
            w2.setOnListSince(new Date());
            w2.setPosition(2);
            w2.setIsHistory("N");
            dao.persist(w2);

            hibernateTemplate.flush();

            List<WaitingList> results = dao.findByWaitingListIdAndDemographicId(50, 100);
            assertThat(results).hasSize(1);
            assertThat(results.get(0).getDemographicNo()).isEqualTo(100);
            assertThat(results.get(0).getListId()).isEqualTo(50);
        }

        @Test
        @Tag("query")
        @DisplayName("should return a list's current entries by start date, and same-day entries by their place")
        void shouldOrderSameDayEntries_byTheirPlace() throws Exception {
            Date sameDay = new Date(1_589_241_600_000L);
            Date earlier = new Date(sameDay.getTime() - 86_400_000L);
            // Stored in an order that is neither by place nor by start date.
            dao.persist(currentEntry(88, 20, sameDay, 3));
            dao.persist(currentEntry(88, 10, sameDay, 2));
            dao.persist(currentEntry(88, 30, earlier, 9));
            hibernateTemplate.flush();

            assertThat(dao.findByWaitingListId(88)).extracting(WaitingList::getDemographicNo)
                    .as("the earlier start date first, then the same-day entries by place")
                    .containsExactly(30, 10, 20);
        }
    }

    private static WaitingList currentEntry(int listId, int demographicNo, Date onListSince, long position) {
        WaitingList entry = new WaitingList();
        entry.setListId(listId);
        entry.setDemographicNo(demographicNo);
        entry.setOnListSince(onListSince);
        entry.setPosition(position);
        entry.setIsHistory("N");
        return entry;
    }
}
