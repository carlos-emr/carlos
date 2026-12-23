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

import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.test.util.ReflectionTestUtils;

import io.github.carlos_emr.carlos.commn.model.ScheduleTemplateCode;
import io.github.carlos_emr.carlos.config.CacheConfig;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Case-sensitive template code lookups (#6920 {@code W3B-D08-01}, #7346).
 *
 * <p>The shipped column compares codes case-insensitively, so MariaDB answers {@code code = 'S'}
 * with the {@code s} row as well. H2 compares case-sensitively and cannot show that, so the query
 * here is stubbed to answer as MariaDB does: every row whose letter matches in either case, lowest
 * id first when the query asks for that order, else as the table holds them.
 *
 * @since 2026-12-19
 */
@DisplayName("ScheduleTemplateCodeDaoImpl case-sensitive lookup")
@Tag("unit")
@Tag("fast")
@Tag("dao")
class ScheduleTemplateCodeDaoImplCaseUnitTest {

    private final List<ScheduleTemplateCode> table = new ArrayList<>();
    private ScheduleTemplateCodeDaoImpl dao;

    @BeforeEach
    void setUp() {
        dao = new ScheduleTemplateCodeDaoImpl(new ConcurrentMapCacheManager(CacheConfig.SCHEDULE_TEMPLATE_CODES));
        dao.entityManager = mock(EntityManager.class);
        // Ontario and BC seed rows: id 20 is the 15-minute "s", id 21 the 30-minute "S".
        table.add(code(20, 's', "15"));
        table.add(code(21, 'S', "30"));
        when(dao.entityManager.createQuery(anyString())).thenAnswer(invocation -> caseInsensitiveQuery(invocation.getArgument(0)));
    }

    @Test
    void shouldReturnUppercaseRow_whenDatabaseAlsoMatchesLowercaseRowFirst() {
        ScheduleTemplateCode found = dao.getByCode('S');

        assertThat(found).isNotNull();
        assertThat(found.getId()).isEqualTo(21);
        assertThat(found.getDuration()).isEqualTo("30");
    }

    @Test
    void shouldReturnLowercaseRow_whenLowercaseCodeRequested() {
        ScheduleTemplateCode found = dao.getByCode('s');

        assertThat(found).isNotNull();
        assertThat(found.getId()).isEqualTo(20);
        assertThat(found.getDuration()).isEqualTo("15");
    }

    @Test
    void shouldKeepEachCaseSeparate_whenBothCasesAreCached() {
        dao.getByCode('s');
        dao.getByCode('S');

        assertThat(dao.getByCode('S').getId()).isEqualTo(21);
        assertThat(dao.getByCode('s').getId()).isEqualTo(20);
    }

    @Test
    void shouldReturnNull_whenOnlyTheOtherCaseExists() {
        table.removeIf(row -> row.getCode() == 'S');

        assertThat(dao.getByCode('S')).isNull();
        assertThat(dao.findByCode("S")).isNull();
    }

    @Test
    void shouldUseExactCase_whenLookingUpByString() {
        assertThat(dao.findByCode("S").getId()).isEqualTo(21);
        assertThat(dao.findByCode("s").getId()).isEqualTo(20);
    }

    @Test
    void shouldReturnLastId_whenTwoRowsShareTheSameCase() {
        // Out of id order, so that only a query that asks for that order finds the last id.
        table.add(code(31, 'C', "45"));
        table.add(code(30, 'C', "20"));

        assertThat(dao.getByCode('C').getId()).isEqualTo(31);
    }

    /** H2 and MariaDB both happen to read the table in id order, so the query itself is what is checked. */
    @Test
    void shouldAskForIdOrder_forFindAll() {
        Query all = mock(Query.class);
        when(all.getResultList()).thenReturn(table);
        when(dao.entityManager.createQuery("select s from ScheduleTemplateCode s order by s.id")).thenReturn(all);

        assertThat(dao.findAll()).containsExactlyElementsOf(table);
    }

    /** @param jpql the query's text: its rows come in id order only when it asks for that */
    private Query caseInsensitiveQuery(String jpql) {
        boolean ordered = jpql.contains("order by s.id");
        Query query = mock(Query.class);
        Character[] requested = new Character[1];
        when(query.setParameter(anyInt(), any())).thenAnswer(invocation -> {
            requested[0] = String.valueOf(invocation.<Object>getArgument(1)).charAt(0);
            return query;
        });
        when(query.getResultList()).thenAnswer(invocation -> table.stream()
                .filter(row -> Character.toLowerCase(row.getCode()) == Character.toLowerCase(requested[0]))
                .sorted((left, right) -> ordered ? Integer.compare(left.getId(), right.getId()) : 0)
                .toList());
        return query;
    }

    private static ScheduleTemplateCode code(int id, char letter, String duration) {
        ScheduleTemplateCode row = new ScheduleTemplateCode();
        // The entity has no id setter: ids come from the database.
        ReflectionTestUtils.setField(row, "id", id);
        row.setCode(letter);
        row.setDuration(duration);
        row.setDescription("FAKE " + letter);
        return row;
    }
}
