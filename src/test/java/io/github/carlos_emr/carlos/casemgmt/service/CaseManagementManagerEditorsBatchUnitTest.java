/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.casemgmt.service;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.commn.model.Provider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for batched editor loading in {@link CaseManagementManagerImpl}.
 *
 * @since 2026-12-25
 */
@Tag("unit")
@Tag("casemgmt")
@DisplayName("CaseManagementManagerImpl batched editor loading unit tests")
class CaseManagementManagerEditorsBatchUnitTest {

    @Test
    void shouldPartitionPersistedAndTransientNotes_whenLoadingEditorsInBatch() {
        CaseManagementNoteDAO noteDao = mock(CaseManagementNoteDAO.class);
        CaseManagementManagerImpl manager = new CaseManagementManagerImpl();
        ReflectionTestUtils.setField(manager, "caseManagementNoteDAO", noteDao);

        CaseManagementNote persisted1 = new CaseManagementNote();
        persisted1.setId(10L);
        CaseManagementNote persisted2 = new CaseManagementNote();
        persisted2.setId(20L);
        CaseManagementNote transientNote = new CaseManagementNote();
        transientNote.setId(null);

        Provider p1 = new Provider();
        p1.setProviderNo("100");
        Provider p2 = new Provider();
        p2.setProviderNo("200");

        when(noteDao.getTimelineEditors(List.of(persisted1, persisted2)))
                .thenReturn(Map.of(10L, List.of(p1)));
        when(noteDao.getEditors(transientNote)).thenReturn(List.of(p2));

        manager.getEditors(List.of(persisted1, transientNote, persisted2));

        assertThat(persisted1.getEditors()).containsExactly(p1);
        assertThat(persisted2.getEditors()).isEmpty();
        assertThat(transientNote.getEditors()).containsExactly(p2);
        verify(noteDao).getTimelineEditors(List.of(persisted1, persisted2));
        verify(noteDao).getEditors(transientNote);
        verifyNoMoreInteractions(noteDao);
    }
}
