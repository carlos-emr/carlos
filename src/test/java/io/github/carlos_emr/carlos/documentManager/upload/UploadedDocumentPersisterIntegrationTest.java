/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.documentManager.upload;

import java.util.List;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.ProviderInboxItem;
import io.github.carlos_emr.carlos.commn.model.QueueDocumentLink;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

/** With real commits, because the point is what stays in the database after a failure. */
@Tag("integration")
@Tag("document")
@Isolated("Replaces the document DAO that EDocUtil keeps")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class UploadedDocumentPersisterIntegrationTest extends CarlosTestBase {
    private static final String PROVIDER = "880011";
    private static final int QUEUE = 880;

    @Autowired private DocumentDao documents;
    @Autowired private ProviderInboxRoutingDao inboxes;
    @Autowired private QueueDocumentLinkDao queues;
    @Autowired private PlatformTransactionManager transactionManager;
    @PersistenceContext(unitName = "entityManagerFactory") private EntityManager database;
    private Object usualDocuments;
    private int documentNo;

    @BeforeEach
    void storeDocument() {
        usualDocuments = ReflectionTestUtils.getField(EDocUtil.class, "documentDao");
        ReflectionTestUtils.setField(EDocUtil.class, "documentDao", documents);
        documentNo = persister(queues).store(document());
    }

    @AfterEach
    void removeEverything() {
        ReflectionTestUtils.setField(EDocUtil.class, "documentDao", usualDocuments);
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            routed().forEach(database::remove);
            linked().forEach(database::remove);
            database.createQuery("select c from CtlDocument c where c.id.documentNo = :no", CtlDocument.class)
                    .setParameter("no", documentNo).getResultList().forEach(database::remove);
            database.remove(database.find(Document.class, documentNo));
        });
    }

    private static EDoc document() {
        EDoc document = new EDoc("", "", "FAKE-scan.pdf", "", PROVIDER, PROVIDER, "", 'A', "2026-12-31", "", "",
                "demographic", "-1", 0);
        document.setDocPublic("0");
        return document;
    }

    private UploadedDocumentPersister persister(QueueDocumentLinkDao queueLinks) {
        ProxyFactory proxy = new ProxyFactory(new UploadedDocumentPersister(inboxes, queueLinks));
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(transactionManager, new AnnotationTransactionAttributeSource()));
        return (UploadedDocumentPersister) proxy.getProxy();
    }

    private List<ProviderInboxItem> routed() {
        return database.createQuery("select i from ProviderInboxItem i where i.labNo = :no and i.labType = 'DOC'",
                ProviderInboxItem.class).setParameter("no", documentNo).getResultList();
    }

    private List<QueueDocumentLink> linked() {
        return database.createQuery("select q from QueueDocumentLink q where q.docId = :no", QueueDocumentLink.class)
                .setParameter("no", documentNo).getResultList();
    }

    @Test
    void shouldReachInboxAndQueue_forAStoredDocument() {
        persister(queues).route(documentNo, PROVIDER, QUEUE);

        assertThat(routed()).extracting(ProviderInboxItem::getProviderNo).containsExactly(PROVIDER);
        assertThat(linked()).extracting(QueueDocumentLink::getQueueId).containsExactly(QUEUE);
    }

    @Test
    void shouldKeepTheDocumentAndNoInboxEntry_whenTheQueueFails() {
        QueueDocumentLinkDao failing = mock(QueueDocumentLinkDao.class);
        doThrow(new IllegalStateException("FAKE-failure")).when(failing).addActiveQueueDocumentLink(any(), any());
        UploadedDocumentPersister persister = persister(failing);

        assertThatThrownBy(() -> persister.route(documentNo, PROVIDER, QUEUE)).hasMessage("FAKE-failure");

        assertThat(routed()).isEmpty();
        assertThat(documents.find(documentNo)).isNotNull();
    }

    @Test
    void shouldStoreNoDocument_whenItsLinkFails() {
        int before = documents.getCountAll();
        UploadedDocumentPersister persister = persister(queues);
        EDoc withoutModule = document();
        withoutModule.setModule(null);

        assertThatThrownBy(() -> persister.store(withoutModule)).isInstanceOf(IllegalArgumentException.class);

        assertThat(documents.getCountAll()).isEqualTo(before);
    }
}
