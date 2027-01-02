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
package io.github.carlos_emr.carlos.casemgmt.dao;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.service.AdmissionManager;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAO;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramAccess;
import io.github.carlos_emr.carlos.PMmodule.utility.ProgramAccessCache;
import io.github.carlos_emr.carlos.PMmodule.utility.RoleCache;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManagerImpl;
import io.github.carlos_emr.carlos.casemgmt.service.StaleNoteRevisionException;
import io.github.carlos_emr.carlos.commn.dao.CaseManagementTmpSaveDao;
import io.github.carlos_emr.carlos.commn.dao.CasemgmtNoteLockDao;
import io.github.carlos_emr.carlos.commn.dao.EChartDao;
import io.github.carlos_emr.carlos.commn.dao.HashAuditDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.CaseManagementTmpSave;
import io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock;
import io.github.carlos_emr.carlos.commn.model.Admission;
import io.github.carlos_emr.carlos.model.security.Secrole;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedStatic;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.Mockito.*;

/**
 * Exercises real revision insertion and real draft deletion in the manager's own transaction.
 * No surrounding test transaction can hide an accidental second-program deletion or rollback.
 *
 * @since 2026-10-24
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class CaseManagementNoteDraftCleanupIntegrationTest extends CaseManagementNoteDaoBaseIntegrationTest {
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired @Qualifier("CaseManagementNoteExtDAO") private CaseManagementNoteExtDAO extensions;
    @Autowired @Qualifier("CaseManagementNoteLinkDAO") private CaseManagementNoteLinkDAO links;
    @Autowired @Qualifier("CaseManagementTmpSaveDao") private CaseManagementTmpSaveDao drafts;
    @Autowired private HashAuditDao hashes;

    private final List<Integer> ownedDraftIds = new ArrayList<>();
    private String uuid;
    private Long sourceNoteId;
    private CaseManagementNote submitted;
    private CaseManagementManagerImpl target;
    private CaseManagementManager service;
    private MockedStatic<SpringUtils> beans;
    private MockedStatic<CarlosProperties> configuration;
    private CarlosProperties properties;
    private ProgramManager programs;
    private AdmissionManager admissions;

    @BeforeEach
    void prepareIndependentWindows() {
        uuid = UUID.randomUUID().toString();
        submitted = tx().execute(status -> {
            CaseManagementNote original = new CaseManagementNote();
            original.setUuid(uuid);
            original.setDemographic_no("1");
            original.setProviderNo("999998");
            original.setProgram_no("8");
            original.setReporter_caisi_role("801");
            original.setReporter_program_team("83");
            original.setNote("Original shared assessment");
            original.setHistory("Original shared assessment");
            original.setUpdate_date(new Date(1_700_000_000_000L));
            original.setObservation_date(new Date(1_700_000_000_000L));
            caseManagementNoteDAO.saveNote(original);
            sourceNoteId = original.getId();
            entityManager.flush();
            seed("999998", 1, 7, original.getId(), "Originating chart draft");
            seed("999998", 1, 7, original.getId(), "Earlier originating draft");
            seed("999998", 1, 8, original.getId(), "Other program's independent text");
            seed("999998", 1, 0, original.getId(), "Independent global chart draft");
            seed("999997", 1, 7, original.getId(), "Another provider in origin program");
            seed("999997", 1, 8, original.getId(), "Another provider in note program");
            seed("999998", 2, 7, original.getId(), "Another patient's text");
            CaseManagementNote edit = original.copyForRevision();
            edit.setId(original.getId());
            edit.setRevision("1");
            edit.setNote("Revised shared assessment");
            return edit;
        });

        target = spy(new CaseManagementManagerImpl());
        target.setCaseManagementNoteDAO(caseManagementNoteDAO);
        target.setCaseManagementNoteExtDAO(extensions);
        target.setCaseManagementNoteLinkDAO(links);
        target.setCaseManagementIssueDAO(caseManagementIssueDAO);
        target.setCaseManagementTmpSaveDao(drafts);
        ReflectionTestUtils.setField(target, "hashAuditDao", hashes);
        ReflectionTestUtils.setField(target, "eChartDao", mock(EChartDao.class));
        doReturn("doctor").when(target).getRoleName(any(), any());
        doReturn("Test signed marker").when(target).getSignature(any(), any(), any(), any(), anyInt());
        ProxyFactory proxy = new ProxyFactory(target);
        proxy.addAdvice(new TransactionInterceptor(transactionManager, new AnnotationTransactionAttributeSource()));
        service = (CaseManagementManager) proxy.getProxy();

        programs = mock(ProgramManager.class);
        admissions = mock(AdmissionManager.class);
        when(programs.getProgramProvider("999998", "8")).thenReturn(membership(801L, "Stored doctor"));
        // Leave other Spring lookups real so cache class initialization keeps the
        // real DAO references when a readback test installs scoped cache mocks.
        properties = spy(CarlosProperties.getInstance());
        doReturn(true).when(properties).isProgramsEnabled();
        configuration = mockStatic(CarlosProperties.class, CALLS_REAL_METHODS);
        configuration.when(CarlosProperties::getInstance).thenReturn(properties);
        beans = mockStatic(SpringUtils.class, CALLS_REAL_METHODS);
        beans.when(() -> SpringUtils.getBean(ProgramManager.class)).thenReturn(programs);
        beans.when(() -> SpringUtils.getBean(AdmissionManager.class)).thenReturn(admissions);
        beans.when(() -> SpringUtils.getBean(OscarAppointmentDao.class)).thenReturn(mock(OscarAppointmentDao.class));
    }

    @AfterEach
    void removeOnlyOwnedRows() {
        if (configuration != null) configuration.close();
        if (beans != null) beans.close();
        tx().executeWithoutResult(status -> {
            if (!ownedDraftIds.isEmpty()) {
                entityManager.createQuery("delete CaseManagementTmpSave d where d.id in :ids")
                        .setParameter("ids", ownedDraftIds).executeUpdate();
            }
            if (sourceNoteId != null) {
                CaseManagementNote source = entityManager.find(CaseManagementNote.class, sourceNoteId);
                String initializedUuid = source == null ? null : source.getUuid();
                List<Long> ids = entityManager.createQuery("select n.id from CaseManagementNote n where n.id=:source or n.uuid=:original or n.uuid=:initialized", Long.class)
                        .setParameter("source", sourceNoteId).setParameter("original", uuid)
                        .setParameter("initialized", initializedUuid).getResultList();
                if (!ids.isEmpty()) {
                    entityManager.createQuery("delete HashAudit h where h.type='enc' and h.id2 in :ids")
                            .setParameter("ids", ids.stream().map(String::valueOf).toList()).executeUpdate();
                    entityManager.createQuery("delete CaseManagementNote n where n.id in :ids")
                            .setParameter("ids", ids).executeUpdate();
                }
            }
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "7", "8"})
    void shouldCommitRevisionAndClearOnlyTheSubmittingWindow_whenTheNoteProgramMayDiffer(String origin) throws Exception {
        List<Draft> before = snapshot();

        CaseManagementNote saved = save(origin);

        assertThat(saved.getId()).isNotEqualTo(submitted.getId());
        assertThat(saved.getProgram_no()).isEqualTo("8");
        assertThat(snapshot()).containsExactlyElementsOf(before.stream().filter(d -> !ownedBy(d, origin)).toList());
        assertThat(noteTexts()).containsExactly("Original shared assessment", "Revised shared assessment");
    }

    @Test
    void shouldKeepHistoricalNoteProgramCleanup_forTheExistingRestAndIntegrationSignature() throws Exception {
        when(programs.getProgramProvider("999998", "8")).thenReturn(null);
        List<Draft> before = snapshot();

        CaseManagementNote saved = service.saveCaseManagementNote(mock(LoggedInInfo.class), submitted, List.of(), null, null,
                false, Locale.ENGLISH, new Date(), "Doctor", "999998", "192.0.2.1", "");

        assertThat(saved.getReporter_caisi_role()).isEqualTo("0");
        assertThat(snapshot()).containsExactlyElementsOf(before.stream().filter(d -> !ownedBy(d, "8")).toList());
        assertThat(noteTexts()).hasSize(2);
    }

    @Test
    void shouldPreserveEveryDraft_whenNoOriginatingDraftProgramWasSupplied() throws Exception {
        List<Draft> before = snapshot();

        save(null);

        assertThat(snapshot()).containsExactlyElementsOf(before);
        assertThat(noteTexts()).hasSize(2);
    }

    @Test
    void shouldKeepEveryDraft_whenAStaleEditorCannotSaveItsRevision() {
        tx().executeWithoutResult(status -> {
            CaseManagementNote newer = submitted.copyForRevision();
            newer.setNote("Concurrent revision");
            caseManagementNoteDAO.saveNote(newer);
        });
        List<Draft> before = snapshot();

        assertThatThrownBy(() -> save("7")).isInstanceOf(StaleNoteRevisionException.class);

        assertThat(snapshot()).containsExactlyElementsOf(before);
        assertThat(noteTexts()).containsExactly("Original shared assessment", "Concurrent revision");
    }

    @Test
    void shouldNameTheNewestRevision_whenADraftsNoteWasRevisedSince() throws Exception {
        CaseManagementTmpSave draft = drafts.find(ownedDraftIds.getFirst());
        assertThat(service.getNewerRevision(draft)).as("the draft's note is still the newest").isNull();

        CaseManagementNote saved = save(null);
        assertThat(service.getNewerRevision(draft).getId()).isEqualTo(saved.getId());

        submitted.setId(saved.getId());
        submitted.setNote("Second revision");
        CaseManagementNote again = save(null);
        assertThat(service.getNewerRevision(draft).getId()).isEqualTo(again.getId());
        draft.setNoteId(Math.toIntExact(again.getId()));
        assertThat(service.getNewerRevision(draft)).as("typed on the newest revision").isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"no draft", "new note", "no note reference", "note removed", "note of another patient",
            "note without a uuid"})
    void shouldNameNoNewerRevision_whenTheDraftHasNoRevisedNoteOfItsPatient(String state) throws Exception {
        save(null);
        CaseManagementTmpSave draft = drafts.find(ownedDraftIds.getFirst());
        switch (state) {
            case "no draft" -> draft = null;
            case "new note" -> draft.setNoteId(0);
            case "no note reference" -> draft.setNoteId(null);
            case "note removed" -> draft.setNoteId(Integer.MAX_VALUE);
            case "note of another patient" -> draft.setDemographicNo(2);
            default -> tx().executeWithoutResult(status -> entityManager.createQuery(
                    "update CaseManagementNote n set n.uuid = null where n.id = :id")
                    .setParameter("id", sourceNoteId).executeUpdate());
        }

        assertThat(service.getNewerRevision(draft)).isNull();
    }

    /** Where the clinic works with programs or facility filtering, each program keeps its own drafts. */
    @ParameterizedTest
    @CsvSource({"7,false,false", "7,true,false", "7,false,true", "7,true,true", "0,false,false", "0,true,true"})
    void shouldKeepTheTextTypedForAnOlderVersion_whenAnotherNoteIsAutosaved(String program, boolean newNote,
            boolean olderClient) {
        CaseManagementNote newest = colleagueRevisesTheNote(program);
        String reference = newNote ? "0" : newest.getId().toString();
        List<Draft> before = snapshot();

        Integer first = autosave(program, reference, "FAKE first sentence of today", olderClient ? null : 0);

        assertThat(snapshot()).startsWith(before.toArray(Draft[]::new)).hasSize(before.size() + 1);

        Integer second = autosave(program, reference, "FAKE two sentences of today", olderClient ? null : first);

        assertThat(snapshot()).startsWith(before.toArray(Draft[]::new)).hasSize(before.size() + 1).last()
                .satisfies(draft -> {
                    assertThat(draft.id()).isEqualTo(second);
                    assertThat(draft.noteId()).isEqualTo(Integer.parseInt(reference));
                    assertThat(draft.note()).isEqualTo("FAKE two sentences of today");
                });
    }

    @ParameterizedTest
    @CsvSource({"7,false", "7,true", "0,false", "0,true"})
    void shouldOfferTheTextTypedForAnOlderVersionAgain_whenTheOpenNoteIsSaved(String program, boolean compact) throws Exception {
        CaseManagementNote newest = colleagueRevisesTheNote(program);
        List<Draft> before = snapshot();
        Integer own = autosave(program, newest.getId().toString(), "FAKE sentence of today", 0);
        assertThat(service.getTmpSave("999998", "1", program).getId()).isEqualTo(own);
        submitted.setId(newest.getId());
        submitted.setNote("FAKE sentence of today");

        if (compact) {
            LoggedInInfo login = mock(LoggedInInfo.class);
            when(login.getLoggedInProviderNo()).thenReturn("999998");
            service.saveCompactNoteRevision(login, submitted, List.of(), program, own);
        } else {
            service.saveCaseManagementNote(mock(LoggedInInfo.class), submitted, List.of(), null, null, false,
                    Locale.ENGLISH, new Date(), "Doctor", "999998", "192.0.2.1", "", program, null, own);
        }

        assertThat(noteTexts()).hasSize(3).last().isEqualTo("FAKE sentence of today");
        assertThat(snapshot()).containsExactlyElementsOf(before);
        CaseManagementTmpSave outdated = service.getTmpSave("999998", "1", program);
        assertThat(outdated.getNoteId()).isEqualTo(Math.toIntExact(sourceNoteId));
        assertThat(service.getNewerRevision(outdated)).isNotNull();

        service.discardTmpSave("999998", "1", program, outdated.getId());

        assertThat(snapshot()).containsExactlyElementsOf(before.stream().filter(d -> d.id() != outdated.getId()).toList());
    }

    @Test
    void shouldRemoveEveryDraftOfTheSavedNote_whenTheEditorNamesOnlyItsOwn() throws Exception {
        List<Draft> before = snapshot();

        service.saveCaseManagementNote(mock(LoggedInInfo.class), submitted, List.of(), null, null, false,
                Locale.ENGLISH, new Date(), "Doctor", "999998", "192.0.2.1", "", "7", null, before.getFirst().id());

        assertThat(snapshot()).containsExactlyElementsOf(before.stream().filter(d -> !ownedBy(d, "7")).toList());
    }

    @Test
    void shouldRemoveOnlyTheCurrentDraft_whenANewNoteIsStarted() {
        CaseManagementNote newest = colleagueRevisesTheNote("7");
        List<Draft> before = snapshot();
        autosave("7", newest.getId().toString(), "FAKE sentence of today", 0);

        service.deleteTmpSave("999998", "1", "7");

        assertThat(snapshot()).containsExactlyElementsOf(before);
    }

    /** An editor can stand on the older version itself, for example one opened from an old link. */
    @Test
    void shouldReplaceOnlyItsOwnDraft_whenTheEditorStandsOnTheOlderVersion() {
        colleagueRevisesTheNote("7");
        List<Draft> before = snapshot();

        Integer first = autosave("7", sourceNoteId.toString(), "FAKE first sentence", 0);
        Integer second = autosave("7", sourceNoteId.toString(), "FAKE two sentences", first);

        assertThat(snapshot()).startsWith(before.toArray(Draft[]::new)).hasSize(before.size() + 1).last()
                .satisfies(draft -> assertThat(draft.id()).isEqualTo(second));
    }

    @Test
    void shouldKeepOneDraftOfTheNote_whenAnOlderClientGoesOnTypingInTheOlderVersion() {
        colleagueRevisesTheNote("7");
        List<Draft> otherEditors = snapshot().stream().filter(d -> !ownedBy(d, "7")).toList();

        autosave("7", sourceNoteId.toString(), "FAKE first sentence", null);
        Integer second = autosave("7", sourceNoteId.toString(), "FAKE two sentences", null);

        assertThat(snapshot()).startsWith(otherEditors.toArray(Draft[]::new)).hasSize(otherEditors.size() + 1).last()
                .satisfies(draft -> assertThat(draft.id()).isEqualTo(second));
    }

    /** A chart that finds its note locked carries the draft into a new note; that editor's draft goes with it. */
    @Test
    void shouldReplaceTheCarriedDraft_whenItsNoteWasRevisedMeanwhile() {
        colleagueRevisesTheNote("7");
        List<Draft> before = snapshot();
        int carried = service.getTmpSave("999998", "1", "7").getId();

        Integer replacement = autosave("7", "0", "FAKE carried text and more", carried);

        assertThat(snapshot()).startsWith(before.stream().filter(d -> d.id() != carried).toArray(Draft[]::new))
                .hasSize(before.size()).last().satisfies(draft -> assertThat(draft.id()).isEqualTo(replacement));
    }

    /** From here on this provider's drafts of the note belong to an older version of it. */
    private CaseManagementNote colleagueRevisesTheNote(String program) {
        if ("0".equals(program)) {
            doReturn(false).when(properties).isProgramsEnabled();
            doReturn(true).when(properties).isFacilityFilteringEnabled();
        }
        doReturn(false).when(properties).isPropertyActive("maxTmpSave");
        CasemgmtNoteLockDao locks = mock(CasemgmtNoteLockDao.class);
        when(locks.lockOwnedNote(any(), any(), any(), any(), any())).thenReturn(true);
        ReflectionTestUtils.setField(target, "casemgmtNoteLockDao", locks);
        return tx().execute(status -> {
            CaseManagementNote newer = submitted.copyForRevision();
            newer.setProviderNo("999997");
            newer.setNote("FAKE colleague's version");
            caseManagementNoteDAO.saveNote(newer);
            return newer;
        });
    }

    private Integer autosave(String program, String reference, String text, Integer openedDraftId) {
        CasemgmtNoteLock lock = new CasemgmtNoteLock();
        lock.setProviderNo("999998");
        lock.setDemographicNo(1);
        Integer stored = service.replaceTmpSaveWithOwnedLock(lock, program, reference, text, openedDraftId);
        ownedDraftIds.add(stored);
        return stored;
    }

    @Test
    void shouldStoreOnlyOneNewNote_whenTwoRequestsCapturedTheSameDraft() throws Exception {
        tx().executeWithoutResult(status -> seed("999998", 1, 8, 0, "New encounter"));
        int draftId = ownedDraftIds.getLast();
        var ready = new CyclicBarrier(2);
        Callable<Boolean> append = () -> {
            CaseManagementNote note = submitted.copyForRevision();
            note.setNote("New encounter with prescription");
            ready.await(10, TimeUnit.SECONDS);
            try {
                service.saveNewNoteFromDraft(note, draftId);
                return true;
            } catch (StaleNoteRevisionException conflict) {
                return false;
            }
        };

        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(append);
            var second = pool.submit(append);
            assertThat(List.of(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
        }

        assertThat(snapshot()).extracting(Draft::id).doesNotContain(draftId);
        assertThat(noteTexts()).containsExactly("Original shared assessment", "New encounter with prescription");
    }

    @Test
    void shouldRefuseBeforeDeletingTheDraft_whenStorageCannotRollBack() {
        tx().executeWithoutResult(status -> seed("999998", 1, 8, 0, "New encounter"));
        int draftId = ownedDraftIds.getLast();
        var legacy = mock(CaseManagementTmpSaveDao.class, delegatesTo(drafts));
        doReturn(false).when(legacy).supportsTransactionalNoteSave();
        target.setCaseManagementTmpSaveDao(legacy);

        assertThatThrownBy(() -> service.saveNewNoteFromDraft(submitted.copyForRevision(), draftId))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("InnoDB");

        verify(legacy, never()).removeCaptured(anyInt());
        assertThat(snapshot()).extracting(Draft::id).contains(draftId);
        assertThat(noteTexts()).containsExactly("Original shared assessment");
    }

    @Test
    void shouldRestoreCapturedDraft_whenNewNoteStorageFails() {
        tx().executeWithoutResult(status -> seed("999998", 1, 8, 0, "New encounter"));
        int draftId = ownedDraftIds.getLast();
        List<Draft> before = snapshot();
        CaseManagementNoteDAO failingNotes = mock(CaseManagementNoteDAO.class, delegatesTo(caseManagementNoteDAO));
        doAnswer(call -> {
            caseManagementNoteDAO.saveNote(call.getArgument(0));
            throw new IllegalStateException("New note storage failed");
        }).when(failingNotes).saveNote(any());
        target.setCaseManagementNoteDAO(failingNotes);

        assertThatThrownBy(() -> service.saveNewNoteFromDraft(submitted.copyForRevision(), draftId))
                .isInstanceOf(IllegalStateException.class).hasMessage("New note storage failed");

        assertThat(snapshot()).containsExactlyElementsOf(before);
        assertThat(noteTexts()).containsExactly("Original shared assessment");
    }

    @Test
    void shouldRollBackInsertedRevisionAndPreserveEveryDraft_whenRevisionStorageFails() {
        CaseManagementNoteDAO failingNotes = mock(CaseManagementNoteDAO.class, delegatesTo(caseManagementNoteDAO));
        doAnswer(call -> {
            caseManagementNoteDAO.saveNote(call.getArgument(0));
            entityManager.flush();
            throw new IllegalStateException("Revision storage failed");
        }).when(failingNotes).saveNote(any());
        target.setCaseManagementNoteDAO(failingNotes);
        List<Draft> before = snapshot();

        assertThatThrownBy(() -> save("7")).isInstanceOf(IllegalStateException.class)
                .hasMessage("Revision storage failed");

        assertThat(snapshot()).containsExactlyElementsOf(before);
        assertThat(noteTexts()).containsExactly("Original shared assessment");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRollBackRevisionAndDeletedDraftsAndPermitRetry_whenDraftCleanupFailsAfterItsDatabaseWrite(boolean signed) throws Exception {
        submitted.setSigned(signed);
        if (signed) submitted.setSigning_provider_no("999998");
        CaseManagementTmpSaveDao failingDrafts = mock(CaseManagementTmpSaveDao.class, delegatesTo(drafts));
        doAnswer(call -> {
            int removed = drafts.removeCaptured(call.getArgument(0));
            if (snapshotInTransaction().stream().anyMatch(d -> ownedBy(d, "7"))) return removed;
            assertThat(entityManager.createQuery("select count(n) from CaseManagementNote n where n.uuid = :uuid", Long.class)
                    .setParameter("uuid", uuid).getSingleResult()).isEqualTo(2L);
            throw new IllegalStateException("Draft cleanup failed");
        }).when(failingDrafts).removeCaptured(anyInt());
        target.setCaseManagementTmpSaveDao(failingDrafts);
        List<Draft> before = snapshot();

        assertThatThrownBy(() -> save("7")).isInstanceOf(IllegalStateException.class)
                .hasMessage("Draft cleanup failed");

        assertThat(snapshot()).containsExactlyElementsOf(before);
        assertThat(noteTexts()).containsExactly("Original shared assessment");
        assertThat(submitted.getRevision()).isEqualTo("1");
        assertThat(submitted.getNote()).isEqualTo("Revised shared assessment");

        target.setCaseManagementTmpSaveDao(drafts);
        CaseManagementNote saved = save("7");

        assertThat(saved.getRevision()).isEqualTo("2");
        assertThat(saved.getNote()).isEqualTo(signed
                ? "Revised shared assessment\nTest signed marker" : "Revised shared assessment");
        assertThat(snapshot()).containsExactlyElementsOf(before.stream().filter(d -> !ownedBy(d, "7")).toList());
        assertThat(noteTexts()).containsExactly("Original shared assessment", saved.getNote());
    }

    @ParameterizedTest
    @CsvSource({"false,save", "false,sign", "false,verify", "true,save", "true,sign", "true,verify"})
    void shouldKeepSharedRevisionReadableWithTheWritersRole_whenMembershipIsOnlyInTheOriginOrInBothPrograms(
            boolean belongsToStoredProgram, String operation) throws Exception {
        ProgramProvider originMembership = membership(701L, "Origin nurse");
        ProgramProvider storedMembership = membership(801L, "Stored doctor");
        when(programs.getProgramProvider("999998", "8")).thenReturn(belongsToStoredProgram ? storedMembership : null);
        when(programs.getProgramProvider("999998", "7")).thenReturn(originMembership);
        Admission storedAdmission = new Admission();
        storedAdmission.setTeamId(83);
        when(admissions.getAdmission("8", 1)).thenReturn(storedAdmission);
        target.setProgramManager(programs);
        LoggedInInfo viewer = mock(LoggedInInfo.class);
        when(viewer.getLoggedInProviderNo()).thenReturn("999998");
        ProgramProviderDAO memberships = mock(ProgramProviderDAO.class);
        when(memberships.getProgramProviderByProviderProgramId("999998", 7L)).thenReturn(List.of(originMembership));
        target.setProgramProviderDao(memberships);
        target.setRoleProgramAccessDAO(mock(RoleProgramAccessDAO.class));
        submitted.setSigned("sign".equals(operation));
        if (submitted.isSigned()) submitted.setSigning_provider_no("999998");
        doAnswer(call -> (call.<Integer>getArgument(4) == target.SIGNATURE_VERIFY ? "Verified as " : "Signed as ")
                + call.<String>getArgument(2)).when(target).getSignature(any(), any(), any(), any(), anyInt());
        String expectedRole = belongsToStoredProgram ? "801" : "701";
        String expectedRoleName = belongsToStoredProgram ? "Stored doctor" : "Origin nurse";
        List<Draft> before = snapshot();

        try (MockedStatic<RoleCache> roles = mockStatic(RoleCache.class);
             MockedStatic<ProgramAccessCache> access = mockStatic(ProgramAccessCache.class)) {
            roles.when(() -> RoleCache.getRole(801L)).thenReturn(storedMembership.getRole());
            roles.when(() -> RoleCache.getRole(701L)).thenReturn(originMembership.getRole());
            ProgramAccess sharedRead = new ProgramAccess();
            sharedRead.setAllRoles(true);
            access.when(() -> ProgramAccessCache.getAccessMap(7L)).thenReturn(Map.of("read stored doctor notes", sharedRead));
            // The Y-only provider can already read this explicitly selected X note.
            CaseManagementNote original = tx().execute(status -> caseManagementNoteDAO.getNote(submitted.getId()));
            assertThat(service.filterNotes(viewer, "999998", List.of(original), "7")).containsExactly(original);

            CaseManagementNote saved = save("7", "verify".equals(operation));

            CaseManagementNote readback = tx().execute(status -> caseManagementNoteDAO.getNote(saved.getId()));
            assertThat(readback.getProgram_no()).isEqualTo("8");
            assertThat(readback.getReporter_program_team()).isEqualTo("83");
            assertThat(readback.getReporter_caisi_role()).isEqualTo(expectedRole);
            assertThat(service.filterNotes(viewer, "999998", List.of(readback), "7")).containsExactly(readback);
            assertThat(readback.getNote()).isEqualTo("save".equals(operation) ? "Revised shared assessment"
                    : "Revised shared assessment\n" + ("verify".equals(operation) ? "Verified as " : "Signed as ") + expectedRoleName);
            if (!"save".equals(operation)) verify(target).getSignature(eq("999998"), eq("Doctor"), eq(expectedRoleName),
                    eq(Locale.ENGLISH), eq("verify".equals(operation) ? target.SIGNATURE_VERIFY : target.SIGNATURE_SIGNED));
        }
        assertThat(snapshot()).containsExactlyElementsOf(before.stream().filter(d -> !ownedBy(d, "7")).toList());
        assertThat(noteTexts()).hasSize(2);
        verify(admissions, never()).getAdmission("7", 1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"absent", "missing-role", "missing-id", "blank-name"})
    void shouldRefuseBeforeClinicalWrites_whenNeitherProgramHasAValidWriterRole(String defect) {
        ProgramProvider invalid = switch (defect) {
            case "absent" -> null;
            case "missing-role" -> new ProgramProvider();
            case "missing-id" -> membership(null, "Invalid role");
            default -> membership(801L, " ");
        };
        when(programs.getProgramProvider("999998", "8")).thenReturn(invalid);
        when(programs.getProgramProvider("999998", "7")).thenReturn(null);
        submitted.setSigned(true);
        List<Draft> before = snapshot();

        assertThatThrownBy(() -> save("7")).isInstanceOf(SecurityException.class);

        assertThat(snapshot()).containsExactlyElementsOf(before);
        assertThat(noteTexts()).containsExactly("Original shared assessment");
        assertThat(submitted.getReporter_caisi_role()).isEqualTo("801");
        assertThat(submitted.getRevision()).isEqualTo("1");
        assertThat(submitted.getNote()).isEqualTo("Revised shared assessment");
        verifyNoInteractions(admissions);
        verify(target, never()).saveAndUpdateCaseIssues(anyList());
        verify(target, never()).saveNoteRevision(any(), any(), any(), any(), any(), any());
        verify(target, never()).getSignature(any(), any(), any(), any(), anyInt());
    }

    @Test
    void shouldRecoverAndConsumeOnlyTheSelectedLegacyDraft_whenProgramsAreDisabled() throws Exception {
        doReturn(false).when(properties).isProgramsEnabled();
        tx().executeWithoutResult(status -> drafts.findInProgram("999998", 1, 0)
                .forEach(draft -> drafts.removeCaptured(draft.getId())));
        List<Draft> before = snapshot();

        CaseManagementTmpSave restored = service.restoreTmpSave("999998", "1", "0");

        assertThat(restored.getProgramId()).isEqualTo(8);
        assertThat(restored.getNote()).isEqualTo("Other program's independent text");
        assertThat(service.restoreTmpSave("999998", "1", "0", new Date(System.currentTimeMillis() + 60_000)))
                .isNull();
        assertThat(snapshot()).containsExactlyElementsOf(before);

        CaseManagementNote saved = save("0");

        assertThat(saved.getProgram_no()).isEqualTo("8");
        assertThat(saved.getReporter_caisi_role()).isEqualTo("801");
        var remaining = before.stream().filter(draft -> !ownedBy(draft, "8")).toList();
        service.deleteTmpSave("999998", "1", "0"); // A follow-up legacy cancel has no opened draft ID.
        assertThat(snapshot()).containsExactlyElementsOf(remaining);
        var opened = service.restoreTmpSave("999998", "1", "0");
        service.discardTmpSave("999998", "1", "0", opened.getId());
        assertThat(snapshot()).containsExactlyElementsOf(remaining.stream()
                .filter(draft -> draft.id() != opened.getId()).toList());
        verifyNoInteractions(admissions, programs);
    }

    @ParameterizedTest
    @ValueSource(strings = {"legacy", "sign", "compact"})
    void shouldKeepTheIndependentGlobalDraft_whenTheEditorRestoredAMoreRecentLegacyDraft(String operation) throws Exception {
        doReturn(false).when(properties).isProgramsEnabled();
        doReturn(false).when(properties).isFacilityFilteringEnabled();
        doReturn(true).when(properties).isPropertyActive("maxTmpSave");
        int legacyId = snapshot().stream().filter(d -> ownedBy(d, "8")).findFirst().orElseThrow().id();
        tx().executeWithoutResult(status -> entityManager.find(CaseManagementTmpSave.class, legacyId).setUpdateDate(new Date()));
        var before = snapshot();
        var opened = service.getTmpSave("999998", "1", "0");
        assertThat(opened.getId()).isEqualTo(legacyId);
        submitted.setNote(opened.getNote());

        // Even if the cutoff changes during editing, the opened row remains the one to consume.
        if (!"legacy".equals(operation)) doReturn(false).when(properties).isPropertyActive("maxTmpSave");
        LoggedInInfo login = mock(LoggedInInfo.class);
        when(login.getLoggedInProviderNo()).thenReturn("999998");
        CaseManagementNote saved;
        if ("compact".equals(operation)) {
            saved = service.saveCompactNoteRevision(login, submitted, List.of(), "0", opened.getId()).note();
        } else {
            submitted.setSigned(true);
            submitted.setSigning_provider_no("999998");
            saved = "legacy".equals(operation) ? save("0") : service.saveCaseManagementNote(login, submitted,
                    List.of(), null, null, false, Locale.ENGLISH, new Date(), "Doctor", "999998",
                    "192.0.2.1", "", "0", null, opened.getId());
        }

        assertThat(saved.getNote()).startsWith(opened.getNote());
        assertThat(snapshot()).containsExactlyElementsOf(before.stream().filter(d -> d.id() != legacyId).toList());
    }

    @ParameterizedTest
    @ValueSource(strings = {"new", "replaced", "other-provider", "other-patient"})
    void shouldNotConsumeAnotherDraft_whenTheEditorHasNoMatchingRow(String selection) throws Exception {
        doReturn(false).when(properties).isProgramsEnabled();
        doReturn(false).when(properties).isFacilityFilteringEnabled();
        int id = switch (selection) {
            case "new" -> 0;
            case "other-provider" -> snapshot().stream().filter(d -> d.provider().equals("999997")).findFirst().orElseThrow().id();
            case "other-patient" -> snapshot().stream().filter(d -> d.patient() == 2).findFirst().orElseThrow().id();
            default -> {
                int replaced = service.getTmpSave("999998", "1", "0").getId();
                service.discardTmpSave("999998", "1", "0", replaced);
                yield replaced;
            }
        };
        var before = snapshot();
        var saved = service.saveCaseManagementNote(mock(LoggedInInfo.class), submitted, List.of(), null, null,
                false, Locale.ENGLISH, new Date(), "Doctor", "999998", "192.0.2.1", "", "0", null, id);

        assertThat(saved.getNote()).isEqualTo(submitted.getNote());
        assertThat(snapshot()).containsExactlyElementsOf(before);
    }

    @ParameterizedTest
    @ValueSource(strings = {"absent", "missing-id", "zero-id", "other-patient"})
    void shouldKeepTheRevisionAndDraft_whenAnIssueDeletionIsInvalid(String error) {
        var before = snapshot();
        var issue = new CaseManagementIssue();
        if (!"missing-id".equals(error)) issue.setId("zero-id".equals(error) ? 0L : 123L);
        issue.setDemographic_no("other-patient".equals(error) ? 2 : 1);

        assertThatThrownBy(() -> {
            if ("absent".equals(error)) {
                service.saveCaseManagementNote(mock(LoggedInInfo.class), submitted, List.of(), null, null,
                        false, Locale.ENGLISH, new Date(), "Doctor", "999998", "192.0.2.1", "", "0", null);
            } else {
                service.saveCaseManagementNote(mock(LoggedInInfo.class), submitted, List.of(), null, null,
                        false, Locale.ENGLISH, new Date(), "Doctor", "999998", "192.0.2.1", "", "0", issue,
                        before.getFirst().id());
            }
        }).isInstanceOf(SecurityException.class);

        assertThat(noteTexts()).containsExactly("Original shared assessment");
        assertThat(snapshot()).containsExactlyElementsOf(before);
    }

    @Test
    void shouldKeepIndependentBlankAndNullUuids_whenSelectingTheProvidersLatestUnsignedEncounter() {
        doReturn(false).when(properties).isProgramsEnabled();
        List<Long> encounterIds = tx().execute(status -> List.of(
                seedUnsigned("999998", "", 1_710_000_000_000L, "Earlier unsigned encounter"),
                seedUnsigned("999997", "", 1_720_000_000_000L, "Another provider's unsigned encounter"),
                seedUnsigned("999998", null, 1_730_000_000_000L, "Current unsigned encounter")));
        try {
            var note = service.getLastSaved("0", "1", "999998");
            assertThat(note.getId()).isEqualTo(encounterIds.getLast());
            assertThat(service.getLastSaved("0", "1", "999997").getId()).isEqualTo(encounterIds.get(1));
            note.setNote(note.getNote() + "\nSynthetic prescription");
            tx().executeWithoutResult(status -> caseManagementNoteDAO.saveNote(note));
            tx().executeWithoutResult(status -> {
                assertThat(caseManagementNoteDAO.getNote(encounterIds.getFirst()).getNote()).isEqualTo("Earlier unsigned encounter");
                assertThat(caseManagementNoteDAO.getNote(encounterIds.getLast()).getNote()).endsWith("Synthetic prescription");
            });
        } finally {
            tx().executeWithoutResult(status -> entityManager.createQuery("delete CaseManagementNote n where n.id in :ids")
                    .setParameter("ids", encounterIds).executeUpdate());
        }
    }

    private Long seedUnsigned(String provider, String uuid, long timestamp, String text) {
        var note = new CaseManagementNote();
        note.setProviderNo(provider);
        note.setDemographic_no("1");
        note.setProgram_no("8");
        note.setUuid(uuid);
        note.setSigned(false);
        note.setUpdate_date(new Date(timestamp));
        note.setObservation_date(new Date(timestamp));
        note.setNote(text);
        note.setHistory(text);
        entityManager.persist(note);
        entityManager.flush();
        // The persist hook initializes new notes with a UUID. Simulate legacy storage directly.
        entityManager.createNativeQuery("UPDATE casemgmt_note SET uuid=:uuid WHERE note_id=:id")
                .setParameter("uuid", uuid).setParameter("id", note.getId()).executeUpdate();
        return note.getId();
    }

    @Test
    void shouldRetainHistoricalRoleFallback_forTheGlobalChartProgram() throws Exception {
        when(programs.getProgramProvider("999998", "8")).thenReturn(null);
        List<Draft> before = snapshot();

        CaseManagementNote saved = save("0");

        assertThat(saved.getReporter_caisi_role()).isEqualTo("0");
        assertThat(saved.getProgram_no()).isEqualTo("8");
        assertThat(snapshot()).containsExactlyElementsOf(before.stream().filter(d -> !ownedBy(d, "0")).toList());
        assertThat(noteTexts()).hasSize(2);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRollBackCheckedPostDeleteFailuresAndRetryTheSameDraft_throughBothPublicFullSaveBoundaries(boolean explicitOrigin) throws Exception {
        submitted.setSigned(true);
        submitted.setSigning_provider_no("999998");
        String origin = explicitOrigin ? "7" : "8";
        List<Draft> before = snapshot();
        AtomicReference<Long> attemptedId = new AtomicReference<>();
        IOException failure = new IOException("Checked failure after draft deletion");
        doAnswer(call -> {
            entityManager.flush();
            assertThat(snapshotInTransaction()).noneMatch(d -> ownedBy(d, origin));
            assertThat(entityManager.createQuery("select count(n) from CaseManagementNote n where n.uuid=:uuid", Long.class)
                    .setParameter("uuid", uuid).getSingleResult()).isEqualTo(2L);
            attemptedId.set(entityManager.createQuery("select max(n.id) from CaseManagementNote n where n.uuid=:uuid", Long.class)
                    .setParameter("uuid", uuid).getSingleResult());
            throw failure;
        }).when(target).getLinkByTableIdDesc(eq(CaseManagementNoteLink.CASEMGMTNOTE), eq(submitted.getId()));
        Callable<CaseManagementNote> saveAttempt = () -> explicitOrigin ? save(origin)
                : service.saveCaseManagementNote(mock(LoggedInInfo.class), submitted, List.of(), null, null,
                        false, Locale.ENGLISH, new Date(), "Doctor", "999998", "192.0.2.1", "");

        assertThatThrownBy(saveAttempt::call).isSameAs(failure);

        assertThat(attemptedId.get()).isNotNull();
        assertThat(snapshot()).containsExactlyElementsOf(before);
        assertThat(noteTexts()).containsExactly("Original shared assessment");
        assertThat(submitted.getRevision()).isEqualTo("1");
        assertThat(submitted.getNote()).isEqualTo("Revised shared assessment");
        Long attemptedHashes = tx().execute(status -> entityManager.createQuery(
                        "select count(h) from HashAudit h where h.type='enc' and h.id2=:id", Long.class)
                .setParameter("id", attemptedId.get().toString()).getSingleResult());
        assertThat(attemptedHashes).isZero();
        doCallRealMethod().when(target).getLinkByTableIdDesc(eq(CaseManagementNoteLink.CASEMGMTNOTE), eq(submitted.getId()));

        CaseManagementNote saved = saveAttempt.call();

        assertThat(saved.getRevision()).isEqualTo("2");
        assertThat(saved.getNote()).isEqualTo("Revised shared assessment\nTest signed marker");
        assertThat(snapshot()).containsExactlyElementsOf(before.stream().filter(d -> !ownedBy(d, origin)).toList());
        assertThat(noteTexts()).containsExactly("Original shared assessment", saved.getNote());
    }

    private static ProgramProvider membership(Long roleId, String roleName) {
        Secrole role = new Secrole();
        role.setId(roleId);
        role.setName(roleName);
        ProgramProvider membership = new ProgramProvider();
        membership.setRole(role);
        return membership;
    }

    @ParameterizedTest
    @CsvSource({"save,false", "sign,false", "verify,false", "save,true", "sign,true", "verify,true"})
    void shouldPublishRevisionTwoForTheFirstLegacyEdit_andKeepItsCounterRetryable(String operation, boolean failedAttempt) throws Exception {
        tx().executeWithoutResult(status -> entityManager.createQuery("update CaseManagementNote n set n.uuid=null where n.id=:id")
                .setParameter("id", submitted.getId()).executeUpdate());
        CaseManagementNote legacy = tx().execute(status -> caseManagementNoteDAO.getNote(submitted.getId()));
        assertThat(legacy.getRevision()).isEqualTo("0");
        submitted.setUuid(null);
        submitted.setRevision(legacy.getRevision());
        submitted.setSigned("sign".equals(operation));
        if (submitted.isSigned()) submitted.setSigning_provider_no("999998");
        List<Draft> before = snapshot();
        if (failedAttempt) {
            CaseManagementTmpSaveDao failing = mock(CaseManagementTmpSaveDao.class, delegatesTo(drafts));
            doAnswer(call -> {
                drafts.removeCaptured(call.getArgument(0));
                throw new IllegalStateException("Legacy cleanup failed");
            }).when(failing).removeCaptured(anyInt());
            target.setCaseManagementTmpSaveDao(failing);

            assertThatThrownBy(() -> save("7", "verify".equals(operation))).isInstanceOf(IllegalStateException.class)
                    .hasMessage("Legacy cleanup failed");

            assertThat(snapshot()).containsExactlyElementsOf(before);
            assertThat(noteTexts()).containsExactly("Original shared assessment");
            assertThat(submitted.getRevision()).isEqualTo("0");
            assertThat(submitted.getUuid()).isNull();
            assertThat(submitted.getNote()).isEqualTo("Revised shared assessment");
            String rolledBackUuid = tx().execute(status -> caseManagementNoteDAO.getNote(submitted.getId()).getUuid());
            assertThat(rolledBackUuid).isNull();
            target.setCaseManagementTmpSaveDao(drafts);
        }

        CaseManagementNote saved = save("7", "verify".equals(operation));

        assertThat(saved.getRevision()).isEqualTo("2");
        assertThat(saved.getUuid()).isNotBlank();
        assertThat(saved.getNote()).isEqualTo("save".equals(operation) ? "Revised shared assessment"
                : "Revised shared assessment\nTest signed marker");
        assertThat(submitted.getRevision()).isEqualTo("0");
        assertThat(submitted.getNote()).isEqualTo("Revised shared assessment");
        tx().executeWithoutResult(status -> {
            CaseManagementNote reloaded = caseManagementNoteDAO.getNote(saved.getId());
            assertThat(reloaded.getRevision()).isEqualTo(saved.getRevision());
            assertThat(caseManagementNoteDAO.getNote(submitted.getId()).getUuid()).isEqualTo(reloaded.getUuid());
        });
        assertThat(snapshot()).containsExactlyElementsOf(before.stream().filter(d -> !ownedBy(d, "7")).toList());
        assertThat(noteTexts()).hasSize(2);
    }

    private CaseManagementNote save(String origin) throws Exception {
        return save(origin, false);
    }

    private CaseManagementNote save(String origin, boolean verify) throws Exception {
        return service.saveCaseManagementNote(mock(LoggedInInfo.class), submitted, List.of(), null, null,
                verify, Locale.ENGLISH, new Date(), "Doctor", "999998", "192.0.2.1", "", origin);
    }

    private void seed(String provider, int patient, int program, long noteId, String text) {
        CaseManagementTmpSave draft = new CaseManagementTmpSave();
        draft.setProviderNo(provider);
        draft.setDemographicNo(patient);
        draft.setProgramId(program);
        draft.setNoteId(Math.toIntExact(noteId));
        draft.setNote(text);
        draft.setUpdateDate(new Date(1_700_000_000_000L));
        entityManager.persist(draft);
        entityManager.flush();
        ownedDraftIds.add(draft.getId());
    }

    private TransactionTemplate tx() {
        return new TransactionTemplate(transactionManager);
    }

    private List<Draft> snapshot() {
        return tx().execute(status -> snapshotInTransaction());
    }

    private List<Draft> snapshotInTransaction() {
        return entityManager.createQuery("from CaseManagementTmpSave d where d.id in :ids order by d.id", CaseManagementTmpSave.class)
                .setParameter("ids", ownedDraftIds).getResultList().stream()
                .map(d -> new Draft(d.getId(), d.getProviderNo(), d.getDemographicNo(), d.getProgramId(),
                        d.getNoteId(), d.getNote(), d.getUpdateDate().getTime())).toList();
    }

    private List<String> noteTexts() {
        return tx().execute(status -> {
            CaseManagementNote source = entityManager.find(CaseManagementNote.class, sourceNoteId);
            String currentUuid = source == null ? null : source.getUuid();
            return entityManager.createQuery("select n.note from CaseManagementNote n where n.id=:source or n.uuid=:uuid order by n.id", String.class)
                    .setParameter("source", sourceNoteId).setParameter("uuid", currentUuid).getResultList();
        });
    }

    private boolean ownedBy(Draft draft, String program) {
        return draft.provider().equals("999998") && draft.patient() == 1 && draft.program() == Integer.parseInt(program);
    }

    private record Draft(int id, String provider, int patient, int program, int noteId, String note, long updated) { }
}
