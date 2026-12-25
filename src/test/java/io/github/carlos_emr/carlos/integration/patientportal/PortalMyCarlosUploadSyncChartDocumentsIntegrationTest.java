/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDao;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The upload-sync job's chart-document writes (issue #282, slice 1e) in a real Spring transaction against
 * H2: the document, its module link and its inbox row commit together, and a rollback of the filing
 * transaction leaves none of them, so a message is never half filed.
 */
@Tag("integration")
@Tag("patient-portal")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class PortalMyCarlosUploadSyncChartDocumentsIntegrationTest extends CarlosTestBase {
    private static final String PROVIDER = "999901";
    private static final String COUNT_DOCUMENT = "SELECT COUNT(*) FROM document WHERE document_no = :no";
    private static final String COUNT_LINK = "SELECT COUNT(*) FROM ctl_document WHERE document_no = :no";
    private static final String COUNT_INBOX = """
            SELECT COUNT(*) FROM providerLabRouting
            WHERE lab_no = :no AND lab_type = 'DOC' AND provider_no = :provider""";
    private static final String DELETE_INBOX = """
            DELETE FROM providerLabRouting WHERE lab_no IN (:ids) AND lab_type = 'DOC'""";
    private static final String DELETE_LINK = "DELETE FROM ctl_document WHERE document_no IN (:ids)";
    private static final String DELETE_DOCUMENT = "DELETE FROM document WHERE document_no IN (:ids)";

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;
    @Autowired
    private PlatformTransactionManager transactionManager;
    @Autowired
    private ProviderInboxRoutingDao routing;

    private TransactionTemplate tx;
    private final List<Integer> added = new ArrayList<>();

    @BeforeEach
    void transactions() {
        tx = new TransactionTemplate(transactionManager);
    }

    @AfterEach
    void removeOwnedRows() {
        if (added.isEmpty()) {
            return;
        }
        tx.executeWithoutResult(status -> {
            for (String delete : List.of(DELETE_INBOX, DELETE_LINK, DELETE_DOCUMENT)) {
                entityManager.createNativeQuery(delete).setParameter("ids", added).executeUpdate();
            }
        });
    }

    private static EDoc document() {
        EDoc document = new EDoc("FAKE lab result photo", "", "FAKE-upload-sync.pdf", "", PROVIDER, PROVIDER,
                "myCARLOS", 'A', "2026-12-16", "", "", "demographic", "7");
        document.setDocPublic("0");
        document.setContentType("application/pdf");
        document.setNumberOfPages(1);
        return document;
    }

    private int add() {
        try {
            int documentNo = PortalMyCarlosUploadSyncService.chartDocuments(routing).add(document(), PROVIDER);
            added.add(documentNo);
            return documentNo;
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private long[] rows(int documentNo) {
        return tx.execute(status -> new long[] {
            ((Number) entityManager.createNativeQuery(COUNT_DOCUMENT).setParameter("no", documentNo)
                    .getSingleResult()).longValue(),
            ((Number) entityManager.createNativeQuery(COUNT_LINK).setParameter("no", documentNo)
                    .getSingleResult()).longValue(),
            ((Number) entityManager.createNativeQuery(COUNT_INBOX).setParameter("no", documentNo)
                    .setParameter("provider", PROVIDER).getSingleResult()).longValue()});
    }

    @Test
    @DisplayName("should commit the document, its chart link and its inbox row together")
    void shouldCommitAllThreeRows_whenTheFilingTransactionCommits() {
        int documentNo = tx.execute(status -> add());

        assertThat(rows(documentNo)).containsExactly(1, 1, 1);
    }

    @Test
    @DisplayName("should leave no document, chart link or inbox row when the filing transaction rolls back")
    void shouldLeaveNothing_whenTheFilingTransactionRollsBack() {
        int documentNo = tx.execute(status -> {
            int no = add();
            status.setRollbackOnly();
            return no;
        });

        assertThat(rows(documentNo)).containsExactly(0, 0, 0);
    }
}
