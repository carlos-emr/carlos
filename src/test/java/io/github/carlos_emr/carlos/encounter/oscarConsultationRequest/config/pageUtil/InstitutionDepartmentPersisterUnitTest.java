/*
 * Copyright (c) 2026 CARLOS Contributors
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import io.github.carlos_emr.carlos.commn.dao.InstitutionDao;
import io.github.carlos_emr.carlos.commn.dao.InstitutitionDepartmentDao;
import io.github.carlos_emr.carlos.commn.model.Institution;
import io.github.carlos_emr.carlos.commn.model.InstitutionDepartment;
import io.github.carlos_emr.carlos.commn.model.InstitutionDepartmentPK;

@Tag("unit")
@Tag("consultation")
class InstitutionDepartmentPersisterUnitTest {

    private final InstitutionDao institutions = mock(InstitutionDao.class);

    @BeforeEach
    void setUp() {
        when(institutions.findForUpdate(12)).thenReturn(new Institution());
    }

    @Test
    void shouldLockTheInstitution_beforeItReadsTheLinks() {
        InstitutitionDepartmentDao dao = mock(InstitutitionDepartmentDao.class);

        new InstitutionDepartmentPersister(institutions, dao).replace(12, List.of(5));

        InOrder order = inOrder(institutions, dao);
        order.verify(institutions).findForUpdate(12);
        order.verify(dao).findByInstitutionId(12);
    }

    @Test
    void shouldStoreNothing_forAnInstitutionThatDoesNotExist() {
        InstitutitionDepartmentDao dao = mock(InstitutitionDepartmentDao.class);

        assertThat(new InstitutionDepartmentPersister(institutions, dao).replace(13, List.of(5))).isFalse();

        verifyNoInteractions(dao);
    }

    @Test
    void shouldLeaveExactlyTheNewDepartments_toTheInstitution() {
        Set<InstitutionDepartmentPK> table = new HashSet<>(Set.of(link(3), link(5)));
        InstitutitionDepartmentDao dao = mock(InstitutitionDepartmentDao.class);
        when(dao.findByInstitutionId(12)).thenReturn(table.stream().map(InstitutionDepartmentPersisterUnitTest::row).toList());
        when(dao.remove(any(Object.class))).thenAnswer(call -> table.remove(call.<InstitutionDepartmentPK>getArgument(0)));
        doAnswer(call -> table.add(call.<InstitutionDepartment>getArgument(0).getId())).when(dao).persist(any());

        assertThat(new InstitutionDepartmentPersister(institutions, dao).replace(12, List.of(5, 8, 8))).isTrue();

        assertThat(table).containsExactlyInAnyOrder(link(5), link(8));
        verify(dao, never()).remove(link(5));
    }

    /** The table has no key, so two answers of a form that arrived together can have stored a link twice. */
    @Test
    void shouldKeepALink_thatIsStoredTwice() {
        InstitutitionDepartmentDao dao = mock(InstitutitionDepartmentDao.class);
        when(dao.findByInstitutionId(12)).thenReturn(List.of(row(link(5)), row(link(5))));

        new InstitutionDepartmentPersister(institutions, dao).replace(12, List.of(5));

        verify(dao, never()).remove(any(Object.class));
        verify(dao, never()).persist(any());
    }

    private static InstitutionDepartmentPK link(int department) {
        return new InstitutionDepartmentPK(12, department);
    }

    private static InstitutionDepartment row(InstitutionDepartmentPK id) {
        InstitutionDepartment row = new InstitutionDepartment();
        row.setId(id);
        return row;
    }
}
