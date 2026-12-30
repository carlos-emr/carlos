/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.casemgmt.service;

import java.util.List;

import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("fast")
class CaseManagementIssueNotesUnitTest {

    private static final String PATIENT = "123";
    private final String[] issues = {"42"};
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final CaseManagementNoteDAO notes = mock(CaseManagementNoteDAO.class);
    private final LoggedInInfo login = mock(LoggedInInfo.class);
    private final CaseManagementManagerImpl manager = new CaseManagementManagerImpl();

    @BeforeEach
    void setUp() {
        manager.injectSecurityInfoManager(security);
        manager.setCaseManagementNoteDAO(notes);
    }

    @Test
    void shouldRefuseIssueNotes_beforeReadingTheChart() {
        assertThatThrownBy(() -> manager.getNotes(login, PATIENT, issues))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");
        verifyNoInteractions(notes);
    }

    @Test
    void shouldRefuseActiveIssueNotes_beforeReadingTheChart() {
        assertThatThrownBy(() -> manager.getActiveNotes(login, PATIENT, issues))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");
        verifyNoInteractions(notes);
    }

    @Test
    void shouldKeepTheActiveSelectionAndAudit_eachTimeNotesAreRead() {
        when(security.hasPrivilege(login, "_demographic", SecurityInfoManager.READ, PATIENT)).thenReturn(true);
        CaseManagementNote active = new CaseManagementNote();
        CaseManagementNote archived = new CaseManagementNote();
        archived.setArchived(true);
        when(notes.getNotesByDemographic(PATIENT, issues)).thenReturn(List.of(active, archived));
        when(notes.getActiveNotesByDemographic(PATIENT, issues)).thenReturn(List.of(active));

        try (MockedStatic<LogAction> audit = mockStatic(LogAction.class)) {
            assertThat(manager.getNotes(login, PATIENT, issues)).containsExactly(active, archived);
            assertThat(manager.getActiveNotes(login, PATIENT, issues)).containsExactly(active);
            audit.verify(() -> LogAction.addLog(login, "CaseManagementManager.getNotes", "Issues", "[42]",
                    PATIENT, CaseManagementNote.class.toString()));
            audit.verify(() -> LogAction.addLog(login, "CaseManagementManager.getActiveNotes", "Issues", "[42]",
                    PATIENT, CaseManagementNote.class.toString()));
        }
    }

    @Test
    void shouldPropagateStorageFailure_afterAnAuthorizedRead() {
        when(security.hasPrivilege(login, "_demographic", SecurityInfoManager.READ, PATIENT)).thenReturn(true);
        IllegalStateException unavailable = new IllegalStateException("FAKE notes storage failure");
        when(notes.getActiveNotesByDemographic(PATIENT, issues)).thenThrow(unavailable);

        assertThatThrownBy(() -> manager.getActiveNotes(login, PATIENT, issues)).isSameAs(unavailable);
    }
}
