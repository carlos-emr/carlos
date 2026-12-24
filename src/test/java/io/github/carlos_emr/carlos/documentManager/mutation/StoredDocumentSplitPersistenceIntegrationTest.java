/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.documentManager.mutation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.CtlDocumentPK;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.ProviderInboxItem;
import io.github.carlos_emr.carlos.commn.model.QueueDocumentLink;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.StoredDocumentRevision;
import io.github.carlos_emr.carlos.documentManager.mutation.DocumentPageMutationCommand.Operation;
import io.github.carlos_emr.carlos.documentManager.mutation.DocumentPageMutationCommand.PageSelection;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Splits a document whose row comes out of the database, as in production. The date columns then
 * hold {@code java.sql.Date}, which a document built with {@code new Document()} does not show.
 */
@Tag("integration")
@Tag("document")
@Tag("create")
@DisplayName("Splitting a stored document that was loaded through Hibernate")
@Isolated("Commits its own rows and sets the document directory")
class StoredDocumentSplitPersistenceIntegrationTest extends CarlosTestBase {

    private static final String PROVIDER = "991821";
    private static final int UNFILED = -1;

    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private DocumentDao documents;
    @Autowired private CtlDocumentDao links;
    @Autowired private PatientLabRoutingDao patientRoutes;
    @Autowired private ProviderInboxRoutingDao inbox;
    @Autowired private ProviderLabRoutingDao providerRoutes;
    @Autowired private QueueDocumentLinkDao queues;

    @TempDir private Path documentDir;
    private String previousDocumentDir;
    private final AtomicReference<EDoc> created = new AtomicReference<>();
    private int sourceId;
    private int splitId;

    @BeforeEach
    void storeUploadedDocument() throws Exception {
        previousDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());
        try (PDDocument pdf = new PDDocument()) {
            for (int page = 0; page < 3; page++) pdf.addPage(new PDPage());
            pdf.save(documentDir.resolve("FAKE-scan.pdf").toFile());
        }
        sourceId = transaction().execute(status -> {
            Document source = storedPdf("FAKE-scan.pdf", 3);
            source.setObservationdate(java.sql.Date.valueOf("2020-05-04"));
            documents.persist(source);
            CtlDocument link = new CtlDocument();
            link.setId(new CtlDocumentPK("demographic", UNFILED, source.getId()));
            link.setStatus("A");
            links.persist(link);
            return source.getId();
        });
    }

    @AfterEach
    void removeCommittedRows() {
        transaction().executeWithoutResult(status -> {
            for (int id : new int[] {sourceId, splitId}) {
                if (id == 0) continue;
                for (ProviderInboxItem item : inbox.getProvidersWithRoutingForDocument("DOC", id)) inbox.remove(item.getId());
                for (QueueDocumentLink item : queues.getQueueFromDocument(id)) queues.remove(item.getId());
                for (CtlDocument link : links.findByDocumentNoAndModule(id, "demographic")) links.remove(link.getId());
                documents.remove(id);
            }
        });
        if (previousDocumentDir == null) CarlosProperties.getInstance().remove("DOCUMENT_DIR");
        else CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", previousDocumentDir);
    }

    @Test
    void shouldCreateDocumentDatedToday_whenSourceHasAnObservationDate() throws Exception {
        Path scan = documentDir.resolve("FAKE-scan.pdf");
        String revision = StoredDocumentRevision.sha256(scan);
        String before = LocalDate.now().toString();

        DocumentPageMutationResult result = service().execute(new DocumentPageMutationCommand(
                Operation.SPLIT, sourceId, revision, "1",
                List.of(new PageSelection(3, 0), new PageSelection(1, 0)), user()));

        assertThat(result.payload()).containsEntry("accepted", true);
        assertThat(result.httpStatus()).isEqualTo(200);
        assertThat(created.get().getObservationDate()).isIn(before, LocalDate.now().toString());
        assertThat(StoredDocumentRevision.sha256(scan)).isEqualTo(revision);
        try (PDDocument split = Loader.loadPDF(documentDir.resolve(created.get().getFileName()).toFile())) {
            assertThat(split.getNumberOfPages()).isEqualTo(2);
        }
        try (var files = Files.list(documentDir)) {
            assertThat(files).hasSize(2);
        }
        transaction().executeWithoutResult(status -> {
            assertThat(documents.find(splitId).getNumberofpages()).isEqualTo(2);
            assertThat(links.findByDocumentNoAndModule(splitId, "demographic")).singleElement()
                    .satisfies(link -> assertThat(link.getId().getModuleId()).isEqualTo(UNFILED));
            assertThat(inbox.getProvidersWithRoutingForDocument("DOC", splitId)).singleElement()
                    .satisfies(item -> assertThat(item.getProviderNo()).isEqualTo(PROVIDER));
            assertThat(documents.find(sourceId).getObservationdate()).hasToString("2020-05-04");
        });
    }

    private StoredDocumentPageMutationService service() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        var persistence = new StoredDocumentMutationPersistenceService(
                transactionManager, documents, links, patientRoutes, inbox, providerRoutes, queues,
                (documentNo, providerNo, labType) -> { }, this::persistSplitRow);
        return new StoredDocumentPageMutationService(security, documents, links, patientRoutes,
                new StoredDocumentPdfStagingService(), persistence, (document, page) -> { });
    }

    /** Inserts the row in the service's own transaction, without the DAO that EDocUtil caches statically. */
    private String persistSplitRow(EDoc split) {
        created.set(split);
        Document row = storedPdf(split.getFileName(), split.getNumberOfPages());
        documents.persist(row);
        splitId = row.getId();
        return String.valueOf(splitId);
    }

    private static Document storedPdf(String fileName, int pages) {
        Document document = new Document();
        document.setDocfilename(fileName);
        document.setDocdesc("FAKE scan");
        document.setDoctype("");
        document.setStatus('A');
        document.setDoccreator(PROVIDER);
        document.setResponsible(PROVIDER);
        document.setContenttype("application/pdf");
        document.setPublic1(0);
        document.setNumberofpages(pages);
        document.setRestrictToProgram(false);
        return document;
    }

    private static LoggedInInfo user() {
        LoggedInInfo user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn(PROVIDER);
        return user;
    }

    private TransactionTemplate transaction() {
        TransactionTemplate result = new TransactionTemplate(transactionManager);
        result.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        result.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        return result;
    }
}
