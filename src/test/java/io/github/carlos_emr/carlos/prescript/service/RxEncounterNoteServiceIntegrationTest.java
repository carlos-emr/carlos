/*
 * Copyright (c) 2026 CARLOS EMR Contributors.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.prescript.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.StaleNoteRevisionException;
import io.github.carlos_emr.carlos.commn.dao.CaseManagementTmpSaveDao;
import io.github.carlos_emr.carlos.commn.model.CaseManagementTmpSave;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.Date;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

/** Outside the transaction of the test, so that the service commits or rolls back itself. */
@DisplayName("The text of a prescription in the encounter")
@Tag("integration")
@Tag("prescription")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class RxEncounterNoteServiceIntegrationTest extends CarlosTestBase {

    private static final String PATIENT = "990091";

    @Autowired
    @Qualifier("CaseManagementNoteDAO")
    private CaseManagementNoteDAO noteDao;
    @Autowired
    @Qualifier("caseManagementTmpSaveDao")
    private CaseManagementTmpSaveDao realDrafts;
    @Autowired
    private PlatformTransactionManager transactions;

    private final CaseManagementManager charts = mock(CaseManagementManager.class);
    private final CaseManagementTmpSaveDao drafts = mock(CaseManagementTmpSaveDao.class);
    private final CaseManagementTmpSave draft = mock(CaseManagementTmpSave.class);
    private final LoggedInInfo user = mock(LoggedInInfo.class);

    @BeforeEach
    void openTheChart() {
        when(draft.getId()).thenReturn(17);
        when(draft.getNote()).thenReturn("FAKE draft");
        when(drafts.removeCaptured(anyInt())).thenReturn(1);
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        doAnswer(call -> {
            noteDao.saveNote(call.getArgument(0));
            return null;
        }).when(charts).saveNoteSimple(any());
        when(charts.saveNoteRevisionSimple(any())).thenAnswer(call -> {
            CaseManagementNote submitted = call.getArgument(0);
            CaseManagementNote revision = submitted.copyForRevision();
            revision.setUuid(submitted.getUuid());
            noteDao.saveNote(revision);
            return revision;
        });
    }

    @AfterEach
    void removeNotes() {
        inTransaction("delete from casemgmt_note where demographic_no = :patient", PATIENT);
        inTransaction("delete from casemgmt_tmpsave where demographic_no = :patient", Integer.valueOf(PATIENT));
    }

    private void inTransaction(String sql, Object patient) {
        new TransactionTemplate(transactions).executeWithoutResult(status -> hibernateTemplate.execute(session ->
                session.createNativeMutationQuery(sql).setParameter("patient", patient).executeUpdate()));
    }

    private long storedNotes() {
        return new TransactionTemplate(transactions).execute(status -> hibernateTemplate.execute(session ->
                session.createNativeQuery("select count(*) from casemgmt_note where demographic_no = :patient", Long.class)
                        .setParameter("patient", PATIENT).getSingleResult()));
    }

    private long storedDrafts() {
        return new TransactionTemplate(transactions).execute(status -> hibernateTemplate.execute(session ->
                session.createNativeQuery("select count(*) from casemgmt_tmpsave where demographic_no = :patient", Long.class)
                        .setParameter("patient", Integer.valueOf(PATIENT)).getSingleResult()));
    }

    private CaseManagementTmpSave persistDraft(Integer noteId) {
        return new TransactionTemplate(transactions).execute(status -> {
            CaseManagementTmpSave stored = new CaseManagementTmpSave();
            stored.setDemographicNo(Integer.valueOf(PATIENT));
            stored.setProviderNo("999998");
            stored.setProgramId(0);
            stored.setNote("FAKE draft");
            stored.setUpdateDate(new Date());
            stored.setNoteId(noteId);
            realDrafts.persist(stored);
            return stored;
        });
    }

    private CaseManagementNote persistNote() {
        return new TransactionTemplate(transactions).execute(status -> {
            CaseManagementNote stored = new CaseManagementNote();
            Date now = new Date();
            stored.setObservation_date(now);
            stored.setCreate_date(now);
            stored.setUpdate_date(now);
            stored.setDemographic_no(PATIENT);
            stored.setProviderNo("999998");
            stored.setSigned(false);
            stored.setSigning_provider_no("");
            stored.setProgram_no("0");
            stored.setReporter_caisi_role("0");
            stored.setReporter_program_team("0");
            stored.setNote("FAKE original note");
            stored.setHistory("FAKE original note");
            stored.setIncludeissue(false);
            stored.setLocked(false);
            noteDao.saveNote(stored);
            return stored;
        });
    }

    private void append() {
        appendWith(drafts, new RxEncounterNoteResolver.Target(null, draft));
    }

    private void appendWith(CaseManagementTmpSaveDao draftDao, RxEncounterNoteResolver.Target target) {
        ProxyFactory factory = new ProxyFactory(
                new RxEncounterNoteService(charts, draftDao, mock(ProgramManager.class)));
        factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        ((RxEncounterNoteService) factory.getProxy()).append(target,
                new RxEncounterNoteService.Text(PATIENT, "0", "FAKE prescription", false), user);
    }

    @Test
    void shouldStoreTheNote_whenTheDraftIsRemoved() {
        append();

        assertThat(storedNotes()).isEqualTo(1);
    }

    /** The text would otherwise be there twice: in the note and in the draft that the chart offers again. */
    @Test
    void shouldStoreNoNote_whenTheDraftCannotBeRemoved() {
        when(drafts.removeCaptured(anyInt())).thenThrow(new IllegalStateException("synthetic"));

        assertThatThrownBy(this::append).isInstanceOf(IllegalStateException.class);

        assertThat(storedNotes()).isZero();
    }

    @Test
    void shouldStoreNewNoteAndRemoveDraft_whenDraftIsPersisted() {
        CaseManagementTmpSave savedDraft = persistDraft(0);

        appendWith(realDrafts, new RxEncounterNoteResolver.Target(null, savedDraft));

        assertThat(storedNotes()).isEqualTo(1);
        assertThat(storedDrafts()).isZero();
    }

    @Test
    void shouldRejectAndRollBack_whenSameDraftIsCapturedConcurrently() {
        CaseManagementTmpSave savedDraft = persistDraft(0);
        RxEncounterNoteResolver.Target target = new RxEncounterNoteResolver.Target(null, savedDraft);
        appendWith(realDrafts, target);
        assertThat(storedNotes()).isEqualTo(1);
        assertThat(storedDrafts()).isZero();

        assertThatThrownBy(() -> appendWith(realDrafts, target))
                .isInstanceOf(StaleNoteRevisionException.class);

        assertThat(storedNotes()).isEqualTo(1);
        assertThat(storedDrafts()).isZero();
    }

    @Test
    void shouldStoreRevisionAndRemoveDraft_whenRevisingStoredNote() {
        CaseManagementNote original = persistNote();
        CaseManagementTmpSave savedDraft = persistDraft(original.getId().intValue());

        appendWith(realDrafts, new RxEncounterNoteResolver.Target(original, savedDraft));

        assertThat(storedNotes()).isEqualTo(2);
        assertThat(storedDrafts()).isZero();
    }

    @Test
    void shouldRollBackRevision_whenDraftRemovalFails() {
        CaseManagementNote original = persistNote();
        when(drafts.removeCaptured(anyInt())).thenThrow(new IllegalStateException("synthetic"));

        assertThatThrownBy(() -> appendWith(drafts, new RxEncounterNoteResolver.Target(original, draft)))
                .isInstanceOf(IllegalStateException.class);

        assertThat(storedNotes()).isEqualTo(1);
    }
}
