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
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.CaseManagementTmpSaveDao;
import io.github.carlos_emr.carlos.commn.model.CaseManagementTmpSave;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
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
    private PlatformTransactionManager transactions;

    private final CaseManagementManager charts = mock(CaseManagementManager.class);
    private final CaseManagementTmpSaveDao drafts = mock(CaseManagementTmpSaveDao.class);
    private final CaseManagementTmpSave draft = mock(CaseManagementTmpSave.class);
    private final LoggedInInfo user = mock(LoggedInInfo.class);

    @BeforeEach
    void openTheChart() {
        when(draft.getId()).thenReturn(17);
        when(draft.getNote()).thenReturn("FAKE draft");
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        doAnswer(call -> {
            noteDao.saveNote(call.getArgument(0));
            return null;
        }).when(charts).saveNoteSimple(any());
    }

    @AfterEach
    void removeNotes() {
        inTransaction("delete from casemgmt_note where demographic_no = :patient");
    }

    private void inTransaction(String sql) {
        new TransactionTemplate(transactions).executeWithoutResult(status -> hibernateTemplate.execute(session ->
                session.createNativeMutationQuery(sql).setParameter("patient", PATIENT).executeUpdate()));
    }

    private long storedNotes() {
        return new TransactionTemplate(transactions).execute(status -> hibernateTemplate.execute(session ->
                session.createNativeQuery("select count(*) from casemgmt_note where demographic_no = :patient", Long.class)
                        .setParameter("patient", PATIENT).getSingleResult()));
    }

    private void append() {
        ProxyFactory factory = new ProxyFactory(
                new RxEncounterNoteService(charts, drafts, mock(ProgramManager.class)));
        factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        ((RxEncounterNoteService) factory.getProxy()).append(new RxEncounterNoteResolver.Target(null, draft),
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
}
