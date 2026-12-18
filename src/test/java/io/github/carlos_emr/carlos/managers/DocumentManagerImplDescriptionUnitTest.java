/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link DocumentManagerImpl#createDocument} files documents for the REST API
 * (document/saveDocumentToDemographic, document/uploadPendingDocuments and consultation
 * attachments), whose description the caller chooses. document.docdesc holds 255 characters (code
 * points) and the packaged database cut a longer description without a word. Unmodified API
 * clients keep working: the description is shortened to the column, never inside a surrogate pair,
 * and the response the endpoints return carries the description as stored.
 */
@Tag("unit")
@DisplayName("DocumentManagerImpl document description")
class DocumentManagerImplDescriptionUnitTest extends CarlosUnitTestBase {

    private static final int MAX = Document.DESCRIPTION_MAX_LENGTH;

    private SecurityInfoManager securityInfoManager;
    private DocumentDao documentDao;
    private LoggedInInfo loggedInInfo;

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        documentDao = mock(DocumentDao.class);
        loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_edoc"), eq("w"), eq(""))).thenReturn(true);
        doAnswer(invocation -> {
            invocation.<Document>getArgument(0).setDocumentNo(321);
            return null;
        }).when(documentDao).persist(any(Document.class));
    }

    private Document create(String description, String fileName) throws Exception {
        try (MockedStatic<CarlosProperties> propertiesMock = mockStatic(CarlosProperties.class)) {
            CarlosProperties properties = mock(CarlosProperties.class);
            propertiesMock.when(CarlosProperties::getInstance).thenReturn(properties);
            when(properties.getProperty("DOCUMENT_DIR")).thenReturn(tempDir.toString());
            DocumentManagerImpl manager = new DocumentManagerImpl();
            injectDependency(manager, "securityInfoManager", securityInfoManager);
            injectDependency(manager, "documentDao", documentDao);
            injectDependency(manager, "outboundEmailArchiveDao", mock(io.github.carlos_emr.carlos.commn.dao.OutboundEmailArchiveDao.class));
            injectDependency(manager, "ctlDocumentDao", mock(CtlDocumentDao.class));
            injectDependency(manager, "patientLabRoutingDao", mock(PatientLabRoutingDao.class));
            injectDependency(manager, "providerLabRoutingDao", mock(ProviderLabRoutingDao.class));
            Document document = new Document();
            document.setDocdesc(description);
            document.setDocfilename(fileName);
            return manager.createDocument(loggedInInfo, document, null, null, "body".getBytes(StandardCharsets.UTF_8));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"d", "😀"})
    void shouldStoreTheDescriptionShortenedToTheColumn_whenTheApiCallerSendsALongerOne(String character) throws Exception {
        Document created = create(character.repeat(MAX + 30), "scan.pdf");

        ArgumentCaptor<Document> persisted = ArgumentCaptor.forClass(Document.class);
        verify(documentDao).persist(persisted.capture());
        assertThat(persisted.getValue().getDocdesc()).isEqualTo(character.repeat(MAX));
        assertThat(created.getDocdesc()).isEqualTo(character.repeat(MAX));
    }

    @Test
    void shouldStoreTheDescriptionUnchanged_whenItFitsTheColumn() throws Exception {
        String description = "😀".repeat(MAX);

        assertThat(create(description, "scan.pdf").getDocdesc()).isEqualTo(description);
    }

    @Test
    void shouldDescribeTheDocumentByItsStoredFileName_whenTheApiCallerSendsNoDescription() throws Exception {
        Document created = create("", "scan.pdf");

        assertThat(created.getDocdesc()).isEqualTo(created.getDocfilename()).matches("\\d{14}_\\d{5}_scan\\.pdf");
    }

    @ParameterizedTest
    @ValueSource(ints = {TransactionSynchronization.STATUS_ROLLED_BACK, TransactionSynchronization.STATUS_COMMITTED,
            TransactionSynchronization.STATUS_UNKNOWN})
    void shouldRemoveOnlyTheNewFile_whenDocumentFilingRollsBack(int status) throws Exception {
        java.nio.file.Files.writeString(tempDir.resolve("photo.jpg"), "existing");
        TransactionSynchronizationManager.initSynchronization();
        try {
            Document created = create("Photo", "photo.jpg");
            Path filed = tempDir.resolve(created.getDocfilename());
            assertThat(filed).exists();
            TransactionSynchronizationManager.getSynchronizations().forEach(sync -> sync.afterCompletion(status));
            assertThat(java.nio.file.Files.exists(filed)).isEqualTo(status != TransactionSynchronization.STATUS_ROLLED_BACK);
            assertThat(tempDir.resolve("photo.jpg")).hasContent("existing");
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void shouldKeepBothImportsAndRejectEmptyContent_beforeCreatingFiles() throws Exception {
        try (MockedStatic<CarlosProperties> settings = mockStatic(CarlosProperties.class)) {
            CarlosProperties properties = mock(CarlosProperties.class);
            settings.when(CarlosProperties::getInstance).thenReturn(properties);
            when(properties.getProperty("DOCUMENT_DIR")).thenReturn(tempDir.toString());
            DocumentManagerImpl manager = new DocumentManagerImpl();
            injectDependency(manager, "securityInfoManager", securityInfoManager);
            injectDependency(manager, "documentDao", documentDao);
            injectDependency(manager, "outboundEmailArchiveDao", mock(io.github.carlos_emr.carlos.commn.dao.OutboundEmailArchiveDao.class));
            injectDependency(manager, "ctlDocumentDao", mock(CtlDocumentDao.class));
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_newCasemgmt.documents", "w", "101")).thenReturn(true);
            when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 101)).thenReturn(true);
            var paths = new java.util.ArrayList<Path>();
            for (String body : java.util.List.of("First", "Second", "")) {
                Document document = new Document();
                document.setDocfilename("consult.txt");
                document.setBase64Binary(body.getBytes(StandardCharsets.UTF_8));
                var link = new io.github.carlos_emr.carlos.commn.model.CtlDocument();
                link.setId(new io.github.carlos_emr.carlos.commn.model.CtlDocumentPK("demographic", 101, null));
                if (body.isBlank()) {
                    org.assertj.core.api.Assertions.assertThatThrownBy(() -> manager.addDocument(loggedInInfo, document, link))
                            .isInstanceOf(java.io.IOException.class);
                } else {
                    manager.addDocument(loggedInInfo, document, link);
                    paths.add(tempDir.resolve(document.getDocfilename()));
                }
            }
            assertThat(paths.get(0)).isNotEqualTo(paths.get(1));
            assertThat(java.nio.file.Files.readString(paths.get(0))).isEqualTo("First");
            assertThat(java.nio.file.Files.readString(paths.get(1))).isEqualTo("Second");
            try (var files = java.nio.file.Files.list(tempDir)) {
                assertThat(files.count()).isEqualTo(2);
            }
        }
    }

    @Test
    void shouldReuseCommittedImport_onlyForAnIdenticalSubmission() throws Exception {
        var manager = new DocumentManagerImpl();
        var charts = mock(io.github.carlos_emr.carlos.commn.dao.DemographicDao.class);
        injectDependency(manager, "securityInfoManager", securityInfoManager);
        injectDependency(manager, "documentDao", documentDao);
        injectDependency(manager, "demographicDao", charts);
        when(charts.lockForMerge(101)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_newCasemgmt.documents", "w", "101")).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 101)).thenReturn(true);
        var link = new io.github.carlos_emr.carlos.commn.model.CtlDocument();
        link.setId(new io.github.carlos_emr.carlos.commn.model.CtlDocumentPK("demographic", 101, null));
        var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.OtnEconsultConverter();
        var submission = new io.github.carlos_emr.carlos.webserv.rest.to.model.OtnEconsult();
        submission.setDemographicNo(101);
        submission.setConsultId(12);
        submission.setFileName("consult.pdf");
        submission.setContents(new byte[]{1});
        Document prior = converter.getAsDomainObject(loggedInInfo, submission);
        prior.setDocumentNo(321);
        when(documentDao.findByDemographicAndDoctype(101, DocumentDao.DocumentType.ECONSULT))
                .thenReturn(java.util.List.of(prior));
        Document retry = converter.getAsDomainObject(loggedInInfo, submission);
        assertThat(manager.addDocument(loggedInInfo, retry, link)).isSameAs(prior);
        var ordered = org.mockito.Mockito.inOrder(charts, documentDao);
        ordered.verify(charts).lockForMerge(101);
        ordered.verify(documentDao).findByDemographicAndDoctype(101, DocumentDao.DocumentType.ECONSULT);
        org.mockito.Mockito.verify(documentDao, org.mockito.Mockito.never()).persist(any(Document.class));
        submission.setContents(new byte[]{2});
        assertThat(converter.getAsDomainObject(loggedInInfo, submission).getDocxml()).isNotEqualTo(prior.getDocxml());
        submission.setContents(new byte[]{1});
        submission.setConsultId(13);
        assertThat(converter.getAsDomainObject(loggedInInfo, submission).getDocxml()).isNotEqualTo(prior.getDocxml());
    }
}
