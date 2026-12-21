/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.documentManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteLinkDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@Tag("unit")
class DocumentAssignmentHistoryTest {
    @Test
    void correctionIsAttributableAndOnlyTheNewChartLinksToTheDocument() {
        var notes = mock(CaseManagementManager.class);
        var links = mock(CaseManagementNoteLinkDAO.class);
        var programs = mock(ProgramManager2.class);
        var info = mock(LoggedInInfo.class);
        when(info.getLoggedInProviderNo()).thenReturn("999998");
        var membership = mock(ProgramProvider.class);
        when(membership.getProgramId()).thenReturn(11L);
        when(membership.getRoleId()).thenReturn(4L);
        when(programs.getProgramDomain(info, "999998")).thenReturn(List.of(membership));
        var document = new Document(42);
        document.setRestrictToProgram(true);
        document.setProgramId(11);
        List<CaseManagementNote> chartNotes = new ArrayList<>();
        when(notes.saveNoteSimpleReturnID(any())).thenAnswer(call -> {
            chartNotes.add(call.getArgument(0));
            return (long) chartNotes.size();
        });

        new DocumentAssignmentHistory(notes, links, programs, mock(SecRoleDao.class))
                .record(info, document, Set.of(10), 20, true);
        verify(links).detachDocumentFromChart(42, "10");
        assertThat(chartNotes).extracting(CaseManagementNote::getDemographic_no).containsExactly("10", "20");
        assertThat(chartNotes).allSatisfy(note -> {
            assertThat(note.getSigning_provider_no()).isEqualTo("999998");
            assertThat(note.getProgram_no()).isEqualTo("11");
            assertThat(note.getReporter_caisi_role()).isEqualTo("4");
            assertThat(note.getHistory()).isEqualTo(note.getNote());
        });
        assertThat(chartNotes.getFirst().getNote()).contains("removed").doesNotContain("20");
        var link = ArgumentCaptor.forClass(CaseManagementNoteLink.class);
        verify(links).save(link.capture());
        assertThat(link.getValue().getNoteId()).isEqualTo(2L);
        assertThat(link.getValue().getTableId()).isEqualTo(42L);
        assertThat(link.getValue().getOtherId()).isEqualTo(CaseManagementNoteLink.DOCUMENT_ASSIGNMENT);
    }
}
