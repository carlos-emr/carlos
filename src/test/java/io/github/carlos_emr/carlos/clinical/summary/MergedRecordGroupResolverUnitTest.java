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
package io.github.carlos_emr.carlos.clinical.summary;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.commn.model.DemographicMerged;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The records one merged record is made of, read from the current merges; FAKE record numbers only. */
@Tag("unit")
class MergedRecordGroupResolverUnitTest {
    private final DemographicMergedDao dao = mock(DemographicMergedDao.class);
    private final List<DemographicMerged> current = new ArrayList<>();
    private final MergedRecordGroupResolver resolver = new MergedRecordGroupResolver(dao);

    @BeforeEach
    void setUp() {
        // The DAO's "current" finders: merges not undone, by either end.
        when(dao.findCurrentByDemographicNo(anyInt())).thenAnswer(call -> current.stream()
                .filter(m -> m.getDemographicNo() == (int) call.getArgument(0)).toList());
        when(dao.findCurrentByMergedTo(anyInt())).thenAnswer(call -> current.stream()
                .filter(m -> m.getMergedTo() == (int) call.getArgument(0)).toList());
    }

    private void merged(int record, int into) {
        var merge = new DemographicMerged();
        merge.setDemographicNo(record);
        merge.setMergedTo(into);
        current.add(merge);
    }

    @Test
    void shouldBeTheRecordAlone_whenItIsNotMerged() {
        merged(9101, 9102);
        assertThat(resolver.group(9200)).containsExactly(9200);
    }

    @Test
    void shouldBeTheSameGroup_fromTheHeadAndFromEachRecordMergedIntoIt() {
        // 9101 and 9103 were merged into 9102, which was later merged into 9104.
        merged(9101, 9102);
        merged(9103, 9102);
        merged(9102, 9104);
        for (int from : new int[] {9101, 9102, 9103, 9104}) {
            assertThat(resolver.group(from)).as("from %d", from).containsExactly(9101, 9102, 9103, 9104);
        }
    }

    @Test
    void shouldEndOnACorruptLoop_andNameEachRecordOnce() {
        merged(9301, 9302);
        merged(9302, 9301);
        assertThat(resolver.group(9301)).containsExactly(9301, 9302);
    }
}
