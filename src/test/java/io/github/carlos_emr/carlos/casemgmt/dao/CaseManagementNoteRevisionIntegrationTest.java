/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.casemgmt.dao;

import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteExt;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManagerImpl;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.StaleNoteRevisionException;
import jakarta.persistence.LockModeType;
import org.hibernate.exception.SnapshotIsolationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.test.context.transaction.TestTransaction;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.UnexpectedRollbackException;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

import java.sql.SQLException;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/**
 * Verifies that chart revisions insert new rows and retain historical associations.
 *
 * @since 2026-10-14
 */
class CaseManagementNoteRevisionIntegrationTest extends CaseManagementNoteDaoBaseIntegrationTest {
    @Autowired
    @Qualifier("CaseManagementNoteExtDAO")
    private CaseManagementNoteExtDAO extensions;
    @Autowired
    @Qualifier("CaseManagementNoteLinkDAO")
    private CaseManagementNoteLinkDAO links;
    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void shouldExcludeTheOldRevisionFromChartQueries_whenANoteMovesToAnotherPatient() {
        String previousPatient = "75411";
        String currentPatient = "75412";
        var issue = createIssue("MOVE7541", "Transferred note");
        var original = createNoteWithIssue(previousPatient, "Original entry", new Date(2000),
                createCaseManagementIssue(previousPatient, issue));
        original.setAppointmentNo(75411);
        entityManager.flush();
        var moved = original.copyForRevision();
        moved.setDemographic_no(currentPatient);
        moved.setAppointmentNo(75412);
        moved.setUpdate_date(new Date(3000));
        moved.getIssues().clear();
        caseManagementNoteDAO.saveNote(moved);
        entityManager.clear();

        String[] issueIds = {issue.getId().toString()};
        assertThat(caseManagementNoteDAO.getNotesByDemographic(previousPatient)).isEmpty();
        assertThat(caseManagementNoteDAO.getNotesByDemographic(previousPatient, 10)).isEmpty();
        assertThat(caseManagementNoteDAO.getNotesByDemographicSince(previousPatient, new Date(0))).isEmpty();
        assertThat(caseManagementNoteDAO.getUnsignedRawNoteInfoMapByDemographic(previousPatient)).isEmpty();
        assertThat(caseManagementNoteDAO.getNotesByDemographic(previousPatient, issueIds)).isEmpty();
        assertThat(caseManagementNoteDAO.getNotesByDemographic(previousPatient, issueIds, 10)).isEmpty();
        assertThat(caseManagementNoteDAO.getNotesByDemographic(currentPatient))
                .extracting(CaseManagementNote::getId).containsExactly(moved.getId());
        assertThat(caseManagementNoteDAO.getMostRecentNotes(Integer.valueOf(previousPatient))).isEmpty();
        assertThat(caseManagementNoteDAO.getMostRecentNotes(Integer.valueOf(currentPatient)))
                .extracting(CaseManagementNote::getId).containsExactly(moved.getId());
        assertThat(caseManagementNoteDAO.findNotesByDemographicAndIssueCode(
                Integer.valueOf(previousPatient), new String[]{issue.getCode()})).isEmpty();
        assertThat(caseManagementNoteDAO.getMostRecentNotesByAppointmentNo(75411)).isEmpty();
        assertThat(caseManagementNoteDAO.getMostRecentNotesByAppointmentNo(75412))
                .extracting(CaseManagementNote::getId).containsExactly(moved.getId());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void shouldKeepUnrelatedLegacyNotesOnTheirOwnCharts_whenUuidsAreMissing(String uuid) {
        var issue = createIssue("LOCAL7541", "Legacy notes");
        var original = createNoteWithIssue("75415", "Original entry", new Date(2000),
                createCaseManagementIssue("75415", issue));
        original.setAppointmentNo(75415);
        var unrelated = createNote("75416", "Different patient");
        unrelated.setAppointmentNo(75416);
        entityManager.flush();
        entityManager.createNativeQuery("UPDATE casemgmt_note SET uuid=?1 WHERE note_id IN (?2,?3)")
                .setParameter(1, uuid).setParameter(2, original.getId()).setParameter(3, unrelated.getId())
                .executeUpdate();
        entityManager.clear();

        assertThat(caseManagementNoteDAO.findNotesByDemographicAndIssueCode(75415, new String[]{issue.getCode()}))
                .extracting(CaseManagementNote::getId).containsExactly(original.getId());
        assertThat(caseManagementNoteDAO.getMostRecentNotes(75415))
                .extracting(CaseManagementNote::getId).containsExactly(original.getId());
        assertThat(caseManagementNoteDAO.getMostRecentNotesByAppointmentNo(75415))
                .extracting(CaseManagementNote::getId).containsExactly(original.getId());
    }

    @Test
    void shouldPrintUndatedNotesLast_whenObservationDatesAreMissingOrTied() {
        var undated = createNote("75417", "Unknown date");
        undated.setObservation_date(null);
        var later = createNote("75417", "Later", new Date(3000));
        var first = createNote("75417", "First", new Date(1000));
        var tied = createNote("75417", "Same date", new Date(1000));
        entityManager.flush();
        entityManager.clear();

        assertThat(caseManagementNoteDAO.getMostRecentNotes(75417)).extracting(CaseManagementNote::getId)
                .containsExactly(first.getId(), tied.getId(), later.getId(), undated.getId());
    }

    @Test
    void shouldFollowRevisionsAcrossAppointments_whenPatientStaysTheSame() {
        var original = createNote("75413", "Original appointment");
        original.setAppointmentNo(75413);
        entityManager.flush();
        var revised = original.copyForRevision();
        revised.setAppointmentNo(75414);
        caseManagementNoteDAO.saveNote(revised);
        entityManager.clear();

        assertThat(caseManagementNoteDAO.getMostRecentNotesByAppointmentNo(75413))
                .extracting(CaseManagementNote::getId).containsExactly(revised.getId());
    }

    @Test
    void shouldCountRevisions_withinEachIndependentUuidChain() {
        CaseManagementNote first = createNote("1", "Independent chain A original", new Date(2000));
        CaseManagementNote second = first.copyForRevision();
        second.setNote("Independent chain A revision");
        second.setUpdate_date(new Date(3000));
        caseManagementNoteDAO.saveNote(second);
        CaseManagementNote unrelated = createNote("1", "Independent chain B original", new Date(1000));
        Long firstId = first.getId();
        Long secondId = second.getId();
        Long unrelatedId = unrelated.getId();
        assertThat(second.getUuid()).isEqualTo(first.getUuid());
        assertThat(unrelated.getUuid()).isNotEqualTo(first.getUuid());
        entityManager.flush();
        entityManager.clear();

        // Read through the real DAO after clearing the first-level cache, so each
        // value comes from Hibernate's SQL formula rather than a submitted counter.
        assertThat(caseManagementNoteDAO.getNote(firstId).getRevision()).isEqualTo("2");
        assertThat(caseManagementNoteDAO.getNote(secondId).getRevision()).isEqualTo("2");
        assertThat(caseManagementNoteDAO.getNote(unrelatedId).getRevision()).isEqualTo("1");
    }

    @Test
    void shouldCountZeroRevisions_forLegacyNullUuidDespiteUnrelatedChains() {
        CaseManagementNote legacy = createNote("1", "Legacy note with no revision UUID");
        Long legacyId = legacy.getId();
        // The save DAO generates UUIDs for new notes; reproduce a pre-existing legacy
        // row directly, without changing any unrelated record or bypassing the read path.
        entityManager.createNativeQuery("UPDATE casemgmt_note SET uuid=NULL WHERE note_id=:id")
                .setParameter("id", legacyId).executeUpdate();
        createNote("1", "Unrelated non-null UUID note A");
        createNote("1", "Unrelated non-null UUID note B");
        entityManager.flush();
        entityManager.clear();

        CaseManagementNote reloaded = caseManagementNoteDAO.getNote(legacyId);
        assertThat(reloaded.getUuid()).isNull();
        assertThat(reloaded.getRevision()).isEqualTo("0");
    }

    @Test
    void shouldDeriveCreationDate_fromTheNotesOwnUuidChain() {
        CaseManagementNote first = createNote("1", "Creation date chain A original", new Date(2000));
        CaseManagementNote second = first.copyForRevision();
        second.setNote("Creation date chain A revision");
        second.setUpdate_date(new Date(3000));
        caseManagementNoteDAO.saveNote(second);
        CaseManagementNote unrelated = createNote("1", "Older independent chain B", new Date(1000));
        Long firstId = first.getId();
        Long secondId = second.getId();
        Long unrelatedId = unrelated.getId();
        assertThat(second.getUuid()).isEqualTo(first.getUuid());
        assertThat(unrelated.getUuid()).isNotEqualTo(first.getUuid());
        entityManager.flush();
        entityManager.clear();

        assertThat(caseManagementNoteDAO.getNote(firstId).getCreate_date().getTime()).isEqualTo(2000L);
        assertThat(caseManagementNoteDAO.getNote(secondId).getCreate_date().getTime()).isEqualTo(2000L);
        assertThat(caseManagementNoteDAO.getNote(unrelatedId).getCreate_date().getTime()).isEqualTo(1000L);
    }

    @Test
    void shouldLockCurrentMetadataRows_inTheExistingPrecedenceOrder() {
        CaseManagementNote note = createNote("1", "Metadata locking");
        CaseManagementNoteExt older = new CaseManagementNoteExt();
        older.setNoteId(note.getId());
        older.setKeyVal("startDate");
        older.setValue("2020");
        extensions.save(older);
        CaseManagementNoteExt newer = new CaseManagementNoteExt();
        newer.setNoteId(note.getId());
        newer.setKeyVal("startDate");
        newer.setValue("2021");
        extensions.save(newer);
        CaseManagementNoteLink first = new CaseManagementNoteLink(CaseManagementNoteLink.DOCUMENT, 77L, note.getId());
        CaseManagementNoteLink second = new CaseManagementNoteLink(CaseManagementNoteLink.DOCUMENT, 78L, note.getId());
        links.save(first);
        links.save(second);
        entityManager.flush();
        entityManager.clear();

        var currentExtensions = extensions.getExtByNoteForUpdate(note.getId());
        assertThat(currentExtensions).extracting(CaseManagementNoteExt::getId)
                .containsExactly(newer.getId(), older.getId());
        currentExtensions.forEach(row -> assertThat(entityManager.getLockMode(row)).isEqualTo(LockModeType.PESSIMISTIC_WRITE));
        var currentLinks = links.getLinkByNoteForUpdate(note.getId());
        assertThat(currentLinks).extracting(CaseManagementNoteLink::getId)
                .containsExactly(first.getId(), second.getId());
        currentLinks.forEach(row -> assertThat(entityManager.getLockMode(row)).isEqualTo(LockModeType.PESSIMISTIC_WRITE));
    }

    @Test
    void shouldRollBackInsertedRevisionAndMetadata_whenALaterLockingReadFails() {
        CaseManagementNote original = createNote("1", "Original assessment");
        String uuid = original.getUuid();
        CaseManagementNoteExt extension = new CaseManagementNoteExt();
        extension.setNoteId(original.getId());
        extension.setKeyVal("startDate");
        extension.setValue("2020");
        extensions.save(extension);
        entityManager.flush();
        entityManager.clear();
        CaseManagementNote submitted = caseManagementNoteDAO.getNote(original.getId());
        entityManager.detach(submitted);
        submitted.setNote("Unsaved draft");

        CaseManagementNoteLinkDAO failingLinks = mock(CaseManagementNoteLinkDAO.class);
        when(failingLinks.getLinkByNoteForUpdate(original.getId())).thenThrow(
                new SnapshotIsolationException("snapshot conflict",
                        new SQLException("record changed", "HY000", 1020), "select 1"));
        CaseManagementManagerImpl target = new CaseManagementManagerImpl();
        target.setCaseManagementNoteDAO(caseManagementNoteDAO);
        target.setCaseManagementNoteExtDAO(extensions);
        target.setCaseManagementNoteLinkDAO(failingLinks);
        ProxyFactory factory = new ProxyFactory(target);
        factory.addAdvice(new TransactionInterceptor(transactionManager, new AnnotationTransactionAttributeSource()));
        CaseManagementManager service = (CaseManagementManager) factory.getProxy();

        assertThatThrownBy(() -> service.saveNoteRevisionSimple(submitted))
                .isInstanceOf(SnapshotIsolationException.class);
        Long attemptedId = caseManagementNoteDAO.getMostRecentNote(uuid).getId();
        assertThat(attemptedId).isNotEqualTo(original.getId());
        assertThat(extensions.getExtByNote(attemptedId)).hasSize(1);
        assertThat(submitted.getId()).isEqualTo(original.getId());
        assertThat(submitted.getNote()).isEqualTo("Unsaved draft");

        // Even a caller attempting to commit must lose every write in the failed transaction.
        TestTransaction.flagForCommit();
        assertThatThrownBy(TestTransaction::end).isInstanceOf(UnexpectedRollbackException.class);
        TestTransaction.start();
        assertThat(caseManagementNoteDAO.getMostRecentNote(uuid)).isNull();
        assertThat(extensions.getExtByNote(attemptedId)).isEmpty();
        assertThat(links.getLinkByNote(attemptedId)).isEmpty();
    }

    @Test
    void shouldRetainOriginalAndRelatedRows_whenDetachedEditIsSavedAsRevision() {
        CaseManagementNote original = createNote("1", "Original assessment", new Date(1000));
        original.setSigning_provider_no("999998");
        original.setSigned(true);
        original.setHistory("Original assessment");
        var issue = createCaseManagementIssue("1", createIssue("REVISION", "Revision association"));
        original.getIssues().add(issue);
        caseManagementNoteDAO.saveNote(original);
        Long originalId = original.getId();
        String uuid = original.getUuid();
        CaseManagementNoteExt extension = new CaseManagementNoteExt();
        extension.setNoteId(originalId);
        extension.setKeyVal("startDate");
        extension.setValue("2020");
        extensions.save(extension);
        links.save(new CaseManagementNoteLink(CaseManagementNoteLink.DOCUMENT, 77L, originalId));
        entityManager.flush();
        entityManager.clear();

        CaseManagementNote submitted = caseManagementNoteDAO.getNote(originalId);
        entityManager.detach(submitted);
        submitted.setNote("Amended assessment");
        submitted.setUpdate_date(new Date(5000));
        submitted.setProviderNo("999999");
        submitted.setSigned(false);
        submitted.setSigning_provider_no("");
        CaseManagementManagerImpl service = new CaseManagementManagerImpl();
        service.setCaseManagementNoteDAO(caseManagementNoteDAO);
        service.setCaseManagementNoteExtDAO(extensions);
        service.setCaseManagementNoteLinkDAO(links);
        CaseManagementNote revision = service.saveNoteRevisionSimple(submitted);
        Long revisionId = revision.getId();
        entityManager.flush();
        entityManager.clear();

        CaseManagementNote storedOriginal = caseManagementNoteDAO.getNote(originalId);
        CaseManagementNote storedRevision = caseManagementNoteDAO.getNote(revisionId);
        assertThat(revisionId).isNotEqualTo(originalId);
        assertThat(storedOriginal.getNote()).isEqualTo("Original assessment");
        assertThat(storedOriginal.getProviderNo()).isEqualTo("999998");
        assertThat(storedOriginal.getSigning_provider_no()).isEqualTo("999998");
        assertThat(storedOriginal.isSigned()).isTrue();
        assertThat(storedOriginal.getUpdate_date().getTime()).isEqualTo(1000L);
        assertThat(storedRevision.getNote()).isEqualTo("Amended assessment");
        assertThat(storedRevision.getProviderNo()).isEqualTo("999999");
        assertThat(storedRevision.isSigned()).isFalse();
        assertThat(storedRevision.getUuid()).isEqualTo(uuid);
        assertThat(storedRevision.getRevision()).isEqualTo("2");
        assertThat(storedOriginal.getIssues()).extracting("id").containsExactly(issue.getId());
        assertThat(storedRevision.getIssues()).extracting("id").containsExactly(issue.getId());
        assertThat(caseManagementNoteDAO.getMostRecentNote(uuid).getId()).isEqualTo(revisionId);
        assertThat(extensions.getExtByNote(originalId)).hasSize(1);
        assertThat(extensions.getExtByNote(revisionId)).hasSize(1);
        assertThat(extensions.getExtByNote(revisionId).getFirst().getId())
                .isNotEqualTo(extensions.getExtByNote(originalId).getFirst().getId());
        assertThat(links.getLinkByNote(originalId)).hasSize(1);
        assertThat(links.getLinkByNote(revisionId)).hasSize(1);
    }

    @Test
    void shouldRejectEarlierDetachedEdit_whenAnotherRevisionHasBeenSaved() {
        CaseManagementNote original = createNote("1", "Original assessment");
        Long originalId = original.getId();
        entityManager.flush();
        entityManager.clear();
        CaseManagementNote submitted = caseManagementNoteDAO.getNote(originalId);
        entityManager.detach(submitted);
        CaseManagementManagerImpl service = new CaseManagementManagerImpl();
        service.setCaseManagementNoteDAO(caseManagementNoteDAO);
        service.setCaseManagementNoteExtDAO(extensions);
        service.setCaseManagementNoteLinkDAO(links);
        submitted.setNote("First editor's changes");
        CaseManagementNote latest = service.saveNoteRevisionSimple(submitted);
        entityManager.flush();
        entityManager.clear();
        submitted.setNote("Stale editor's changes");

        assertThatThrownBy(() -> service.saveNoteRevisionSimple(submitted))
                .isInstanceOf(StaleNoteRevisionException.class);
        assertThat(caseManagementNoteDAO.getMostRecentNote(submitted.getUuid()).getId()).isEqualTo(latest.getId());
        assertThat(caseManagementNoteDAO.getMostRecentNote(submitted.getUuid()).getNote()).isEqualTo("First editor's changes");
        assertThat(caseManagementNoteDAO.getNote(originalId).getNote()).isEqualTo("Original assessment");
    }
}
