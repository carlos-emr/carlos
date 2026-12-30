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

import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteLinkDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.managers.EmailManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("casemgmt")
class ChartNoteLinkLoaderUnitTest {
    private final CaseManagementNoteLinkDAO links = mock(CaseManagementNoteLinkDAO.class);
    private final EmailManager emails = mock(EmailManager.class);
    private final DocumentDao documents = mock(DocumentDao.class);
    private final ChartNoteLinkLoader loader = new ChartNoteLinkLoader(links, emails, documents);
    private final LoggedInInfo login = new LoggedInInfo();

    @Test
    void shouldUseTheChartDocumentDao_whenBothProductionBeansArePresent() {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.registerBean(CaseManagementNoteLinkDAO.class, () -> links);
            context.getBeanFactory().registerSingleton("emailManager", emails);
            context.registerBean("documentDaoImpl", DocumentDao.class, () -> mock(DocumentDao.class));
            context.registerBean("documentDao", DocumentDao.class, () -> documents);
            context.register(ChartNoteLinkLoader.class);
            context.refresh();

            var note = local(1L);
            when(links.getLastLinksByNote(List.of(1L))).thenReturn(Map.of(
                    1L, new CaseManagementNoteLink(CaseManagementNoteLink.DOCUMENT, 5L, 1L)));
            when(documents.findExistingDocumentNos(Set.of(5))).thenReturn(Set.of(5));
            assertThat(context.getBean(ChartNoteLinkLoader.class).load(login, List.of(note))).containsEntry(note, 5);
        }
    }

    @Test
    void shouldIgnoreForeignIdsAndDrafts_untilASavedNoteAppears() {
        CaseManagementNote draft = new CaseManagementNote();
        var display = new NoteDisplayLocal(null, draft, List.of());
        NoteDisplay external = mock(NoteDisplay.class);
        when(external.getNoteId()).thenReturn(7);
        assertThat(loader.load(login, List.of(display, external))).isEmpty();
        assertThat(display.isTypedEncounterNote()).isTrue();
        assertThat(display.isRxAnnotation()).isFalse();
        verifyNoInteractions(links, emails, documents);

        draft.setId(7L);
        var email = new CaseManagementNoteLink(CaseManagementNoteLink.EMAIL, 13L, 7L);
        when(links.getLastLinksByNote(List.of(7L))).thenReturn(Map.of(7L, email)).thenReturn(Map.of());
        when(emails.findReadableEmailLogIds(login, Set.of(13))).thenReturn(Set.of(13));
        assertThat(loader.load(login, List.of(display, external))).containsOnlyKeys(display);
        assertThat(display.isEmailNote()).isTrue();
        assertThat(display.getNoteLink()).isSameAs(email);
        assertThat(loader.load(login, List.of(display))).isEmpty();
        assertThat(display.isTypedEncounterNote()).isTrue();
        assertThat(display.getNoteLink()).isNull();
        assertThat(display.getRxFromAnnotation(null)).isNull();
        verifyNoInteractions(documents);
    }

    @Test
    void shouldNeverTreatBadMailTargetsAsText_orWrapIdsToOtherRecords() {
        var invalid = List.of(local(1L), local(2L), local(3L));
        when(links.getLastLinksByNote(List.of(1L, 2L, 3L))).thenReturn(Map.of(
                1L, new CaseManagementNoteLink(CaseManagementNoteLink.EMAIL, null, 1L),
                2L, new CaseManagementNoteLink(CaseManagementNoteLink.EMAIL, 0L, 2L),
                3L, new CaseManagementNoteLink(CaseManagementNoteLink.EMAIL, 4294967297L, 3L)));
        assertThat(loader.load(login, List.copyOf(invalid))).isEmpty();
        assertThat(invalid).allMatch(NoteDisplay::isEmailNote).noneMatch(NoteDisplay::isTypedEncounterNote);
        verifyNoInteractions(emails, documents);
    }

    @Test
    void shouldReuseTheLatestPrescriptionLink_onlyOnThePreparedDisplay() {
        var note = mock(CaseManagementNote.class);
        when(note.getId()).thenReturn(9L);
        var prepared = new NoteDisplayLocal(null, note, List.of());
        var other = new NoteDisplayLocal(null, note, List.of());
        var drug = new CaseManagementNoteLink(CaseManagementNoteLink.DRUGS, 99L, 9L);
        when(links.getLastLinksByNote(List.of(9L))).thenReturn(Map.of(9L, drug));
        assertThat(loader.load(login, List.of(prepared))).isEmpty();
        assertThat(prepared.isRxAnnotation()).isTrue();
        prepared.getRxFromAnnotation(prepared.getNoteLink());
        verify(note).loadLinkedPrescription(drug);
        verifyNoInteractions(emails, documents);

        try (var beans = mockStatic(SpringUtils.class)) {
            beans.when(() -> SpringUtils.getBean(CaseManagementNoteLinkDAO.class)).thenReturn(links);
            when(links.getLastLinkByNote(9L)).thenReturn(drug);
            assertThat(other.getNoteLink()).isSameAs(drug);
            other.getRxFromAnnotation(drug);
            verify(note).getRxFromAnnotation(drug);
        }
        assertThat(new CaseManagementNote().getRxFromAnnotation(null)).isNull();
    }

    @Test
    void shouldRejectInvalidPrescriptionLinks_beforeReadingAnyDrug() {
        var note = new CaseManagementNote();
        var drug = new CaseManagementNoteLink(CaseManagementNoteLink.DRUGS, 12L, 7L);
        assertThat(note.loadLinkedPrescription(drug)).isNull();
        note.setId(8L);
        assertThat(note.loadLinkedPrescription(null)).isNull();
        assertThat(note.loadLinkedPrescription(drug)).isNull();
        assertThat(note.loadLinkedPrescription(new CaseManagementNoteLink(CaseManagementNoteLink.EMAIL, 12L, 8L))).isNull();
        assertThat(note.loadLinkedPrescription(new CaseManagementNoteLink(CaseManagementNoteLink.DRUGS, null, 8L))).isNull();
    }

    @Test
    void shouldKeepDocumentClassification_withoutLinkingToAnAbsentTarget() {
        var document = local(1L);
        var email = local(2L);
        when(links.getLastLinksByNote(List.of(1L, 2L))).thenReturn(Map.of(
                1L, new CaseManagementNoteLink(CaseManagementNoteLink.DOCUMENT, 5L, 1L),
                2L, new CaseManagementNoteLink(CaseManagementNoteLink.EMAIL, 5L, 2L)));
        when(documents.findExistingDocumentNos(Set.of(5))).thenReturn(Set.of());
        when(emails.findReadableEmailLogIds(login, Set.of(5))).thenReturn(Set.of(5));

        assertThat(loader.load(login, List.of(document, email))).containsOnlyKeys(email);
        assertThat(document.isDocument()).isTrue();
        assertThat(document.isTypedEncounterNote()).isFalse();
    }

    @Test
    void shouldPropagateReadFailure_insteadOfRenderingAnIncompletePage() {
        var note = local(1L);
        when(links.getLastLinksByNote(List.of(1L))).thenReturn(Map.of(
                1L, new CaseManagementNoteLink(CaseManagementNoteLink.DOCUMENT, 5L, 1L)));
        when(documents.findExistingDocumentNos(Set.of(5))).thenThrow(new IllegalStateException());
        assertThatThrownBy(() -> loader.load(login, List.of(note))).isInstanceOf(IllegalStateException.class);
        assertThat(note.isDocument()).isTrue();
        verifyNoInteractions(emails);
    }

    private static NoteDisplayLocal local(long id) {
        var note = new CaseManagementNote();
        note.setId(id);
        return new NoteDisplayLocal(null, note, List.of());
    }
}
