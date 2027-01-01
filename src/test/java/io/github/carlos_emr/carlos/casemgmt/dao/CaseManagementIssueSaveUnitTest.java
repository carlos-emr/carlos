/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.casemgmt.dao;

import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.service.PatientIssuesChangedException;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.TypedQuery;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Verifies that {@link CaseManagementIssueDAOImpl#saveAndUpdateCaseIssues(List)} refuses
 * concurrently deleted issues instead of falling through to {@code merge()}.
 *
 * @since 2026-12-31
 */
@Tag("unit")
@Tag("dao")
@Tag("casemgmt")
class CaseManagementIssueSaveUnitTest extends CarlosUnitTestBase {

    @Test
    @SuppressWarnings("unchecked")
    void shouldThrowPatientIssuesChangedWithoutMerge_whenExistingIssueWasDeleted() {
        EntityManager em = mock(EntityManager.class);
        TypedQuery<CaseManagementIssue> query = mock(TypedQuery.class);
        when(em.createQuery(eq("select i from CaseManagementIssue i where i.id = :id"), eq(CaseManagementIssue.class)))
                .thenReturn(query);
        when(query.setParameter("id", 10L)).thenReturn(query);
        when(query.setLockMode(LockModeType.PESSIMISTIC_WRITE)).thenReturn(query);
        when(query.getResultStream()).thenReturn(Stream.empty());

        CaseManagementIssueDAOImpl dao = new CaseManagementIssueDAOImpl() {
            @Override
            protected EntityManager entityManager() {
                return em;
            }
        };

        CaseManagementIssue deleted = new CaseManagementIssue();
        deleted.setId(10L);
        deleted.setDemographic_no(101);
        deleted.setIssue_id(501L);

        CaseManagementIssue sibling = new CaseManagementIssue();
        sibling.setId(20L);
        sibling.setDemographic_no(101);
        sibling.setIssue_id(502L);

        assertThatThrownBy(() -> dao.saveAndUpdateCaseIssues(List.of(deleted, sibling)))
                .isInstanceOf(PatientIssuesChangedException.class);

        verify(query).setLockMode(LockModeType.PESSIMISTIC_WRITE);
        verify(em, never()).merge(any());
        verify(em, never()).persist(any());
    }
}
