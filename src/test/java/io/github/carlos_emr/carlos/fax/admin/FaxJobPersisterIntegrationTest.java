/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.fax.admin;

import java.util.Date;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.commn.dao.FaxJobDaoImpl;
import io.github.carlos_emr.carlos.commn.model.FaxJob;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;

import static org.assertj.core.api.Assertions.assertThat;

/** Only the status of a queued fax and the words about it are written, on the row as it is at that moment. */
@Tag("integration")
@Tag("fax")
@DisplayName("Changing the status of a queued fax")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class FaxJobPersisterIntegrationTest extends CarlosTestBase {

    private static final String RECIPIENT = "FAKE persister clinic";

    @Autowired
    private PlatformTransactionManager transactions;
    @PersistenceContext
    private EntityManager entityManager;

    private FaxJobPersister persister() {
        FaxJobDaoImpl dao = new FaxJobDaoImpl();
        ReflectionTestUtils.setField(dao, "entityManager", entityManager);
        ProxyFactory proxy = new ProxyFactory(new FaxJobPersister(dao));
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        return (FaxJobPersister) proxy.getProxy();
    }

    private int stored(FaxJob.STATUS status) {
        FaxJob fax = new FaxJob();
        fax.setRecipient(RECIPIENT);
        fax.setStatus(status);
        fax.setStatusString("FAKE words");
        fax.setStamp(new Date());
        fax.setNumPages(1);
        new TransactionTemplate(transactions).executeWithoutResult(_ -> entityManager.persist(fax));
        return fax.getId();
    }

    private FaxJob read(int id) {
        return new TransactionTemplate(transactions).execute(_ -> {
            FaxJob fax = entityManager.find(FaxJob.class, id);
            entityManager.refresh(fax);
            return fax;
        });
    }

    @AfterEach
    void removeRows() {
        new TransactionTemplate(transactions).executeWithoutResult(_ -> entityManager
                .createQuery("delete from FaxJob where recipient = :recipient").setParameter("recipient", RECIPIENT)
                .executeUpdate());
    }

    @Test
    void shouldKeepWhatTheSchedulerStored_whileTheProviderWasAsked() {
        int id = stored(FaxJob.STATUS.SENT);
        new TransactionTemplate(transactions).executeWithoutResult(_ -> entityManager
                .createQuery("update FaxJob set numPages = 4 where id = :id").setParameter("id", id).executeUpdate());

        assertThat(persister().storeAnswer(id, FaxJob.STATUS.CANCELLED, "FAKE answer")).isEqualTo("FAKE answer");

        assertThat(read(id)).extracting(FaxJob::getStatus, FaxJob::getStatusString, FaxJob::getNumPages)
                .containsExactly(FaxJob.STATUS.CANCELLED, "FAKE answer", 4);
        assertThat(persister().storeAnswer(id, FaxJob.STATUS.SENT, null)).isEqualTo("FAKE answer");
        assertThat(read(id).getStatus()).isEqualTo(FaxJob.STATUS.SENT);
    }

    @Test
    void shouldResolveOnlyFailedFax_andReportTheOthers() {
        int failed = stored(FaxJob.STATUS.ERROR);
        int sent = stored(FaxJob.STATUS.SENT);

        assertThat(persister().resolve(failed)).isEqualTo(FaxJobPersister.Resolution.RESOLVED);
        assertThat(persister().resolve(failed)).isEqualTo(FaxJobPersister.Resolution.NOT_FAILED);
        assertThat(persister().resolve(sent)).isEqualTo(FaxJobPersister.Resolution.NOT_FAILED);
        assertThat(persister().resolve(Integer.MAX_VALUE)).isEqualTo(FaxJobPersister.Resolution.UNKNOWN_FAX);

        assertThat(read(failed).getStatus()).isEqualTo(FaxJob.STATUS.RESOLVED);
        assertThat(read(sent).getStatus()).isEqualTo(FaxJob.STATUS.SENT);
    }
}
