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
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.commn.dao;

import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceException;
import jakarta.persistence.TypedQuery;

import io.github.carlos_emr.carlos.commn.model.ClinicNbr;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ClinicNbr} normalization and {@link JpaClinicNbrDao}.
 *
 * @since 2026-12-18
 */
@DisplayName("JpaClinicNbrDao Unit Tests")
@Tag("unit")
class JpaClinicNbrDaoUnitTest {

    private EntityManager entityManager;
    private JpaClinicNbrDao dao;

    @BeforeEach
    void setUp() {
        entityManager = mock(EntityManager.class);
        dao = new JpaClinicNbrDao();
        dao.entityManager = entityManager;
    }

    @Test
    void shouldTrimAndNullCoalesceFieldsAndDefaultStatusToActive_whenClinicNbrConstructed() {
        ClinicNbr nbr = new ClinicNbr("  1234  ", "   ");
        assertThat(nbr.getNbrValue()).isEqualTo("1234");
        assertThat(nbr.getNbrString()).isNull();
        assertThat(nbr.getNbrStatus()).isEqualTo(ClinicNbr.STATUS_ACTIVE);

        nbr.setNbrString("  Downtown Clinic  ");
        assertThat(nbr.getNbrString()).isEqualTo("Downtown Clinic");
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldQueryNonDeletedEntriesOrderedByValueAndId_whenFindAllCalled() {
        TypedQuery<ClinicNbr> query = mock(TypedQuery.class);
        ClinicNbr first = new ClinicNbr("1000", "Clinic A");
        ClinicNbr second = new ClinicNbr("2000", "Clinic B");
        when(entityManager.createQuery(contains("ORDER BY c.nbrValue ASC, c.id ASC"), eq(ClinicNbr.class)))
                .thenReturn(query);
        when(query.setParameter("deleted", ClinicNbr.STATUS_DELETED)).thenReturn(query);
        when(query.getResultList()).thenReturn(List.of(first, second));

        ArrayList<ClinicNbr> result = dao.findAll();

        assertThat(result).containsExactly(first, second);
    }

    @Test
    void shouldPersistAndReturnGeneratedId_whenAddEntrySucceeds() {
        doAnswer(invocation -> {
            ClinicNbr entity = invocation.getArgument(0);
            entity.setId(41);
            return null;
        }).when(entityManager).persist(any(ClinicNbr.class));

        int id = dao.addEntry(" 9001 ", " Main Site ");

        assertThat(id).isEqualTo(41);
        verify(entityManager).flush();
    }

    @Test
    void shouldReturnZero_whenAddEntryReceivesBlankValueOrPersistenceFails() {
        assertThat(dao.addEntry("   ", "desc")).isZero();

        doThrow(new PersistenceException("db error")).when(entityManager).persist(any(ClinicNbr.class));
        assertThat(dao.addEntry("9002", "desc")).isZero();
    }

    @Test
    void shouldMarkStatusDeletedAndReturnId_whenRemoveEntryFindsRecord() {
        ClinicNbr existing = new ClinicNbr("9003", "Site C");
        existing.setId(15);
        when(entityManager.find(ClinicNbr.class, 15)).thenReturn(existing);
        when(entityManager.merge(existing)).thenReturn(existing);

        Integer result = dao.removeEntry(15);

        assertThat(result).isEqualTo(15);
        assertThat(existing.getNbrStatus()).isEqualTo(ClinicNbr.STATUS_DELETED);
        verify(entityManager).merge(existing);
    }

    @Test
    void shouldReturnZero_whenRemoveEntryTargetMissingOrNull() {
        assertThat(dao.removeEntry(null)).isZero();
        when(entityManager.find(ClinicNbr.class, 999)).thenReturn(null);
        assertThat(dao.removeEntry(999)).isZero();
    }
}
