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

import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.commn.model.ScheduleDate;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplate;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplatePrimaryKey;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleWallClock;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.util.Calendar;
import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.*;

/**
 * Integration tests for {@link ScheduleDateDao} covering schedule date
 * CRUD, provider-based lookups, and date range queries.
 *
 * <p>Migrated from legacy {@code ScheduleDateDaoTest} (JUnit 4 / DaoTestFixtures).</p>
 *
 * @since 2026-03-07
 * @see ScheduleDateDao
 */
@DisplayName("ScheduleDateDao Integration Tests")
@Tag("integration")
@Tag("dao")
@Tag("schedule")
@Transactional
public class ScheduleDateDaoIntegrationTest extends CarlosTestBase {

    @Autowired
    private ScheduleDateDao scheduleDateDao;

    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;

    @Test
    void shouldProjectOnlyActiveTemplateMatchesInOneQuery_whenLoadingSeveralProvidersAndDays() {
        Date first = createDate(2026, Calendar.APRIL, 5);
        Date last = createDate(2026, Calendar.APRIL, 6);
        for (String owner : List.of("Public", "111111")) {
            ScheduleTemplate template = new ScheduleTemplate();
            template.setId(new ScheduleTemplatePrimaryKey(owner, "Q7545"));
            template.setTimecode(owner.equals("Public") ? "A" : "B");
            entityManager.persist(template);
        }
        createScheduleDate("111111", first, 'a', "Q7545");
        createScheduleDate("111111", last, 'b', "Q7545").setStatus('I');
        createScheduleDate("222222", last, 'c', "Q7545");
        createScheduleDate("333333", last, 'c', "Q7545");
        createScheduleDate("222222", createDate(2026, Calendar.APRIL, 7), 'c', "Q7545");
        entityManager.flush();
        entityManager.clear();

        var stats = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        boolean enabled = stats.isStatisticsEnabled();
        stats.setStatisticsEnabled(true);
        try {
            long before = stats.getPrepareStatementCount();
            long entities = stats.getEntityLoadCount();
            assertThat(scheduleDateDao.findTemplateTimecodes(first, last, List.of("111111", "222222")))
                    .extracting(ScheduleDateDao.TemplateTimecode::providerNo, row -> ScheduleWallClock.localDate(row.date()),
                            ScheduleDateDao.TemplateTimecode::timecode)
                    .containsExactlyInAnyOrder(
                            tuple("111111", ScheduleWallClock.localDate(first), "A"),
                            tuple("111111", ScheduleWallClock.localDate(first), "B"),
                            tuple("222222", ScheduleWallClock.localDate(last), "A"));
            assertThat(scheduleDateDao.findTemplateTimecodes(first, last, List.of())).isEmpty();
            assertThat(stats.getPrepareStatementCount() - before).isEqualTo(1);
            assertThat(stats.getEntityLoadCount()).isEqualTo(entities);
        } finally {
            stats.setStatisticsEnabled(enabled);
        }
    }

    @Test
    void shouldUseTheNewestHighestPriorityOverride_whenCheckingAvailability() {
        Date day = createDate(2026, Calendar.APRIL, 5);
        createScheduleDate("111111", day, 'a', "09:00");
        createScheduleDate("111111", day, 'c', "13:00").setAvailable('0');
        createScheduleDate("111111", day, 'b', "15:00");
        createScheduleDate("222222", day, 'b', "09:00").setAvailable('0');
        createScheduleDate("222222", day, 'b', "13:00");
        createScheduleDate("222222", day, 'c', "17:00").setStatus('I');
        createScheduleDate("333333", day, 'a', "09:00");
        entityManager.flush();
        entityManager.clear();

        assertThat(scheduleDateDao.findAvailableDays(day, day, List.of("111111", "222222")))
                .extracting(ScheduleDateDao.AvailableDay::providerNo).containsExactly("222222");
        assertThat(scheduleDateDao.findAvailableDays(day, day, List.of())).isEmpty();
    }

    private Date createDate(int year, int month, int day) {
        Calendar cal = Calendar.getInstance();
        cal.set(year, month, day, 0, 0, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTime();
    }

    private ScheduleDate createScheduleDate(String providerNo, Date date, char priority, String hour) {
        ScheduleDate sd = new ScheduleDate();
        sd.setProviderNo(providerNo);
        sd.setDate(date);
        sd.setPriority(priority);
        sd.setAvailable('1');
        sd.setHour(hour);
        sd.setStatus('A');
        sd.setReason("Test schedule");
        sd.setCreator("999998");
        scheduleDateDao.persist(sd);
        return sd;
    }

    @Nested
    @DisplayName("CRUD operations")
    class CrudOperations {

        @Test
        @Tag("create")
        @DisplayName("should persist schedule date with generated ID")
        void shouldPersistScheduleDate_whenValidDataProvided() {
            ScheduleDate sd = createScheduleDate("999998", createDate(2026, Calendar.MARCH, 15), 'a', "09:00-17:00");
            assertThat(sd.getId()).isPositive();
        }

        @Test
        @Tag("read")
        @DisplayName("should find schedule date by ID")
        void shouldFindScheduleDate_whenValidIdProvided() {
            ScheduleDate saved = createScheduleDate("999998", createDate(2026, Calendar.MARCH, 16), 'a', "08:00-16:00");
            ScheduleDate found = scheduleDateDao.find(saved.getId());
            assertThat(found).isNotNull();
            assertThat(found.getProviderNo()).isEqualTo("999998");
        }
    }

    @Nested
    @DisplayName("Provider and date queries")
    class ProviderDateQueries {

        private Date date1;
        private Date date2;
        private Date date3;

        @BeforeEach
        void setUp() {
            date1 = createDate(2026, Calendar.APRIL, 1);
            date2 = createDate(2026, Calendar.APRIL, 2);
            date3 = createDate(2026, Calendar.APRIL, 3);
            createScheduleDate("100001", date1, 'a', "09:00-17:00");
            createScheduleDate("100001", date2, 'b', "08:00-12:00");
            createScheduleDate("100001", date3, 'a', "13:00-17:00");
            createScheduleDate("100002", date1, 'a', "09:00-17:00");
        }

        @Test
        @Tag("query")
        @DisplayName("should find schedule date by provider and date")
        void shouldFindScheduleDate_byProviderNoAndDate() {
            ScheduleDate found = scheduleDateDao.findByProviderNoAndDate("100001", date1);
            assertThat(found).isNotNull();
            assertThat(found.getHour()).isEqualTo("09:00-17:00");
        }

        @Test
        @DisplayName("date popup lookup finds a generated template only for the requested provider")
        void shouldFindGeneratedDay_forRequestedProvider() {
            createScheduleDate("100002", date2, 'b', "Other provider template");
            ScheduleDate found = scheduleDateDao.findByProviderNoAndDate("100001", date2);
            assertThat(found.getPriority()).isEqualTo('b');
            assertThat(found.getHour()).isEqualTo("08:00-12:00");
        }

        @Test
        @DisplayName("date popup lookup reloads an active override instead of its superseded generated row")
        void shouldFindActiveOverride_whenGeneratedDayIsSuperseded() {
            ScheduleDate generated = scheduleDateDao.findByProviderNoAndDate("100001", date2);
            generated.setStatus('D');
            scheduleDateDao.merge(generated);
            ScheduleDate manual = createScheduleDate("100001", date2, 'c', "Manual template");
            manual.setAvailable('0');
            manual.setReason("Away");
            scheduleDateDao.merge(manual);
            ScheduleDate found = scheduleDateDao.findByProviderNoAndDate("100001", date2);
            assertThat(found.getId()).isEqualTo(manual.getId());
            assertThat(found.getHour()).isEqualTo("Manual template");
            assertThat(found.getAvailable()).isEqualTo('0');
            assertThat(found.getReason()).isEqualTo("Away");
        }

        @Test
        void shouldPreferManualOverride_whenAnotherGeneratedRowIsActive() {
            ScheduleDate manual = createScheduleDate("100001", date2, 'c', "Manual template");
            createScheduleDate("100001", date2, 'b', "Newer generated template");
            assertThat(scheduleDateDao.findByProviderNoAndDate("100001", date2).getId()).isEqualTo(manual.getId());
        }

        @Test
        void shouldPreferNewestOverride_whenMultipleManualRowsAreActive() {
            createScheduleDate("100001", date2, 'c', "Old manual template");
            ScheduleDate latest = createScheduleDate("100001", date2, 'c', "Latest manual template");
            assertThat(scheduleDateDao.findByProviderNoAndDate("100001", date2).getId()).isEqualTo(latest.getId());
        }

        @Test
        @DisplayName("date popup lookup ignores an inactive day and another provider's active day")
        void shouldReturnNull_whenOnlyThisProvidersDayIsInactive() {
            ScheduleDate inactive = scheduleDateDao.findByProviderNoAndDate("100001", date1);
            inactive.setStatus('D');
            scheduleDateDao.merge(inactive);
            assertThat(scheduleDateDao.findByProviderNoAndDate("100001", date1)).isNull();
        }

        @Test
        @Tag("query")
        @DisplayName("should find schedule dates by provider and date range")
        void shouldFindScheduleDates_byProviderAndDateRange() {
            List<ScheduleDate> results = scheduleDateDao.findByProviderAndDateRange("100001", date1, date3);
            assertThat(results).hasSizeGreaterThanOrEqualTo(2);
        }

        @Test
        @Tag("query")
        @DisplayName("should find schedule dates by provider priority and date range")
        void shouldFindScheduleDates_byProviderPriorityAndDateRange() {
            List<ScheduleDate> results = scheduleDateDao.findByProviderPriorityAndDateRange("100001", 'a', date1, date3);
            assertThat(results).hasSize(2);
        }

        @Test
        @Tag("query")
        @DisplayName("should return null for non-existent provider-date combination")
        void shouldReturnNull_whenProviderDateNotFound() {
            ScheduleDate found = scheduleDateDao.findByProviderNoAndDate("999999", date1);
            assertThat(found).isNull();
        }
    }
}
