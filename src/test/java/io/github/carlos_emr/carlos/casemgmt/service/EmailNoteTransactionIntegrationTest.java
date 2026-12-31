/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.casemgmt.service;

import java.util.Date;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.AfterEach;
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

import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteLinkDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

/** Without its link, the note of an email could neither open the email nor be told from an ordinary note. */
@Tag("integration")
@Tag("casemgmt")
@Tag("email")
@DisplayName("Storing the chart note of an email")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class EmailNoteTransactionIntegrationTest extends CarlosTestBase {

    private static final String PATIENT = "894101";
    private static final long EMAIL = 894102;

    @Autowired
    private PlatformTransactionManager transactions;
    @Autowired
    @Qualifier("caseManagementNoteDAO")
    private CaseManagementNoteDAO notes;
    @Autowired
    private CaseManagementNoteLinkDAO links;
    @PersistenceContext
    private EntityManager entityManager;

    @AfterEach
    void removeRows() {
        new TransactionTemplate(transactions).executeWithoutResult(_ -> {
            entityManager.createQuery("delete from CaseManagementNoteLink where tableId = :email")
                    .setParameter("email", EMAIL).executeUpdate();
            entityManager.createQuery("delete from CaseManagementNote where demographic_no = :patient")
                    .setParameter("patient", PATIENT).executeUpdate();
        });
    }

    private CaseManagementManager managerWith(CaseManagementNoteLinkDAO linkDao) {
        CaseManagementManagerImpl manager = new CaseManagementManagerImpl();
        manager.setCaseManagementNoteDAO(notes);
        manager.setCaseManagementNoteLinkDAO(linkDao);
        ProxyFactory proxy = new ProxyFactory(manager);
        proxy.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        return (CaseManagementManager) proxy.getProxy();
    }

    private static CaseManagementNote note() {
        CaseManagementNote note = new CaseManagementNote();
        note.setDemographic_no(PATIENT);
        note.setProviderNo("999998");
        note.setNote("FAKE email note");
        note.setHistory("FAKE email note");
        note.setSigned(true);
        note.setSigning_provider_no("999998");
        note.setProgram_no("0");
        note.setReporter_caisi_role("0");
        note.setReporter_program_team("0");
        note.setObservation_date(new Date());
        return note;
    }

    private long count(String entity, String field, Object value) {
        return new TransactionTemplate(transactions).execute(_ -> entityManager
                .createQuery("select count(e) from " + entity + " e where e." + field + " = :value", Long.class)
                .setParameter("value", value).getSingleResult());
    }

    @Test
    void shouldStoreTheNote_withItsLinkToTheEmail() {
        CaseManagementNote note = note();

        managerWith(links).saveEmailNote(note, EMAIL);

        CaseManagementNoteLink link = links.getLastLinkByTableId(CaseManagementNoteLink.EMAIL, EMAIL);
        assertThat(link.getNoteId()).isEqualTo(note.getId());
        assertThat(count("CaseManagementNote", "demographic_no", PATIENT)).isEqualTo(1);
    }

    @Test
    void shouldStoreNoNote_whenItsLinkCannotBeStored() {
        CaseManagementNoteLinkDAO failing = mock(CaseManagementNoteLinkDAO.class);
        doAnswer(call -> {
            links.save(call.getArgument(0));
            throw new IllegalStateException("FAKE database failure");
        }).when(failing).save(any());
        CaseManagementManager manager = managerWith(failing);
        CaseManagementNote note = note();

        assertThatThrownBy(() -> manager.saveEmailNote(note, EMAIL)).isInstanceOf(IllegalStateException.class);

        assertThat(count("CaseManagementNote", "demographic_no", PATIENT)).isZero();
        assertThat(count("CaseManagementNoteLink", "tableId", EMAIL)).isZero();
    }
}
