/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.EFormGroupDao;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class EFormGroupMembershipUnitTest extends CarlosUnitTestBase {
    private EFormGroupDao groups;

    @BeforeEach
    void registerGroups() {
        groups = createAndRegisterMock(EFormGroupDao.class);
    }

    @Test
    void shouldPreserveGroupNamesUsedForSelectionAndDeletion_whenTwoLabelsDifferByLeadingSpace() {
        var listings = List.of(new EFormGroupDao.GroupCount(" FAKE group", 0),
                new EFormGroupDao.GroupCount("FAKE group", 1));
        when(groups.findActiveGroupCounts(null)).thenReturn(listings);
        when(groups.findActiveGroupCounts(42)).thenReturn(listings);

        assertThat(EFormUtil.getEFormGroups()).extracting(row -> row.get("groupName"))
                .containsExactly(" FAKE group", "FAKE group");
        assertThat(EFormUtil.getEFormGroups("42")).extracting(row -> row.get("groupName"))
                .containsExactly(" FAKE group", "FAKE group");
    }
}
