/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDaoBaseIntegrationTest;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.GroupNoteDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.GroupNoteLink;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

/**
 * Replacing the version of a group note that other charts show, against real note and link rows.
 *
 * @since 2026-12-24
 */
@Tag("integration")
@Tag("casemgmt")
class GroupNoteCopiesIntegrationTest extends CaseManagementNoteDaoBaseIntegrationTest {

    private static final String PROVIDER = "999998";
    private static final String PROGRAM = "7";

    private final GroupNoteDaoImpl links = spy(new GroupNoteDaoImpl());
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final CaseManagementManager manager = mock(CaseManagementManager.class);
    private final SystemPreferencesDao preferences = mock(SystemPreferencesDao.class);
    private final LoggedInInfo login = mock(LoggedInInfo.class);
    private final GroupNoteCopies copies = new GroupNoteCopies(links, security, manager, preferences);
    private CaseManagementNote first;
    private CaseManagementNote second;
    private CaseManagementNote saved;
    private CaseManagementNote unrelated;

    @BeforeEach
    void saveTheNoteThreeTimes() {
        ReflectionTestUtils.setField(links, "entityManager", entityManager);
        first = createNote("1", "FAKE group visit, first version");
        second = revisionOf(first, "FAKE group visit, second version");
        saved = revisionOf(second, "FAKE group visit, signed version");
        unrelated = createNote("1", "FAKE other note of the same patient");
        when(login.getLoggedInProviderNo()).thenReturn(PROVIDER);
        when(security.hasPrivilege(eq(login), anyString(), anyString(), anyString())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(eq(login), anyInt())).thenReturn(true);
        when(manager.isClientInProgramDomain(eq(PROVIDER), anyString())).thenReturn(true);
        when(preferences.isReadBooleanPreference(SystemPreferences.CLINIC_SETTINGS_KEYS.enable_group_notes)).thenReturn(true);
    }

    @Test
    void shouldLeaveOneLinkPerChartOnTheSavedVersion_whenEarlierVersionsWereShared() {
        link(first, 202, false);
        link(second, 202, true);
        link(first, 203, false);
        link(unrelated, 203, false);

        copies.replaceWith(login, second.getId(), saved.getId(), PROGRAM);

        assertThat(activeLinks(first)).isEmpty();
        assertThat(activeLinks(second)).isEmpty();
        assertThat(activeLinks(saved)).containsExactlyInAnyOrder("202 anonymous", "203");
        assertThat(activeLinks(unrelated)).containsExactly("203");
    }

    @ParameterizedTest
    @ValueSource(strings = {"_demographic r", "_eChart w", "_casemgmt.notes w", "record access", "note-read-only", "program domain"})
    void shouldKeepTheVersionOfAChart_whenTheUserLacksOneOfItsPermissions(String missing) {
        link(first, 202, false);
        link(first, 203, false);
        switch (missing) {
            case "record access" -> when(security.isAllowedAccessToPatientRecord(login, 203)).thenReturn(false);
            case "note-read-only" -> when(manager.hasAccessRight("note-read-only", "access", PROVIDER, "203", PROGRAM)).thenReturn(true);
            case "program domain" -> when(manager.isClientInProgramDomain(PROVIDER, "203")).thenReturn(false);
            default -> when(security.hasPrivilege(login, missing.split(" ")[0], missing.split(" ")[1], "203")).thenReturn(false);
        }

        assertThat(copies.replaceableCharts(login, first.getId(), PROGRAM)).isEqualTo(1);
        copies.replaceWith(login, first.getId(), saved.getId(), PROGRAM);

        assertThat(activeLinks(first)).containsExactly("203");
        assertThat(activeLinks(saved)).containsExactly("202");
    }

    @Test
    void shouldKeepALinkWithdrawn_whenAnotherWindowWithdrewItDuringTheSave() {
        link(first, 202, false);
        doAnswer(call -> {
            Object found = call.callRealMethod();
            entityManager.createQuery("update GroupNoteLink l set l.active = false where l.demographicNo = 202").executeUpdate();
            return found;
        }).when(links).findLinksOfEveryRevision(any());

        copies.replaceWith(login, first.getId(), saved.getId(), PROGRAM);

        assertThat(activeLinks(first)).isEmpty();
        assertThat(activeLinks(saved)).isEmpty();
    }

    @Test
    void shouldLeaveTheLinksAlone_whenTheClinicSwitchedGroupNotesOff() {
        link(first, 202, false);
        when(preferences.isReadBooleanPreference(SystemPreferences.CLINIC_SETTINGS_KEYS.enable_group_notes)).thenReturn(false);

        copies.replaceWith(login, first.getId(), saved.getId(), PROGRAM);

        assertThat(activeLinks(first)).containsExactly("202");
        assertThat(activeLinks(saved)).isEmpty();
    }

    @Test
    void shouldNameTheRevisionsWithALaterOne_forTheChartsThatShowThem() {
        CaseManagementNote legacy = createNote("1", "FAKE note from before notes had an identity");
        CaseManagementNote legacyLater = createNote("1", "FAKE another such note");
        for (CaseManagementNote note : List.of(legacy, legacyLater)) note.setUuid("");
        entityManager.flush();

        assertThat(caseManagementNoteDAO.getSupersededNoteIds(List.of(first.getId(), second.getId(), saved.getId(),
                unrelated.getId(), legacy.getId(), legacyLater.getId()))).isEqualTo(Set.of(first.getId(), second.getId()));
        assertThat(caseManagementNoteDAO.getSupersededNoteIds(List.of())).isEmpty();
    }

    private CaseManagementNote revisionOf(CaseManagementNote note, String text) {
        CaseManagementNote revision = note.copyForRevision();
        revision.setNote(text);
        caseManagementNoteDAO.saveNote(revision);
        assertThat(revision.getId()).isGreaterThan(note.getId());
        return revision;
    }

    private void link(CaseManagementNote note, int patient, boolean anonymous) {
        GroupNoteLink link = new GroupNoteLink();
        link.setNoteId(note.getId().intValue());
        link.setDemographicNo(patient);
        link.setAnonymous(anonymous);
        link.setActive(true);
        links.persist(link);
        entityManager.flush();
    }

    private List<String> activeLinks(CaseManagementNote note) {
        entityManager.flush();
        entityManager.clear();
        return links.findLinksByNoteId(note.getId().intValue()).stream()
                .map(link -> link.getDemographicNo() + (link.isAnonymous() ? " anonymous" : "")).toList();
    }
}
