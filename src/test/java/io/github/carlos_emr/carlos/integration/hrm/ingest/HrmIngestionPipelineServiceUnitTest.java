/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.hrm.ingest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.IncomingLabRulesDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReport;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmFacilitySubClassRuleRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmReportSubClassAssignmentRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HrmFacilitySubClassRule;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmRoutingService;
import io.github.carlos_emr.carlos.integration.hrm.crypto.HrmPayloadDecryptor;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollItem.Outcome;
import io.github.carlos_emr.carlos.integration.hrm.sftp.HrmRemoteFile;
import io.github.carlos_emr.carlos.integration.hrm.sftp.HrmSftpClient;
import io.github.carlos_emr.carlos.integration.hrm.sftp.HrmSftpException;
import io.github.carlos_emr.carlos.integration.hrm.sftp.HrmSftpException.Category;
import java.io.File;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;
import jdk.jfr.Recording;
import jdk.jfr.consumer.RecordedEvent;
import jdk.jfr.consumer.RecordingFile;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

/**
 * Unit tests for {@link HrmIngestionPipelineService} verifying strict post-commit SFTP
 * remote deletion ordering, rollback file cleanup, OSCAR 19 MD5 deduplication, cross-recipient
 * routing, changed-demographic parent linking, and category resolution.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@Tag("hrm")
@DisplayName("HRM Atomic Ingestion Pipeline")
class HrmIngestionPipelineServiceUnitTest {

    private static final String FAKE_AES_HEX_KEY = "00112233445566778899aabbccddeeff";

    @TempDir
    Path tempDocDir;

    private HRMDocumentDao documentDao;
    private HRMDocumentToDemographicDao demoDao;
    private HRMDocumentToProviderDao providerDao;
    private HrmFacilitySubClassRuleRepository ruleRepo;
    private HRMCategoryDao categoryDao;
    private HrmRoutingService routingService;
    private PlatformTransactionManager txManager;
    private HrmSftpClient sftpClient;
    private HrmIngestionPipelineService pipeline;

    @BeforeEach
    void setUp() {
        documentDao = mock(HRMDocumentDao.class);
        demoDao = mock(HRMDocumentToDemographicDao.class);
        providerDao = mock(HRMDocumentToProviderDao.class);
        ruleRepo = mock(HrmFacilitySubClassRuleRepository.class);
        categoryDao = mock(HRMCategoryDao.class);
        routingService = mock(HrmRoutingService.class);
        txManager = mock(PlatformTransactionManager.class);
        sftpClient = mock(HrmSftpClient.class);

        when(txManager.getTransaction(any(TransactionDefinition.class))).thenAnswer(inv -> new SimpleTransactionStatus());
        when(documentDao.findByHash(anyString())).thenReturn(Collections.emptyList());
        when(documentDao.findByTransactionFreeHash(anyString())).thenReturn(Collections.emptyList());
        when(documentDao.findByNonDemographicHash(anyString())).thenReturn(Collections.emptyList());
        when(documentDao.findByFacilityReportKey(anyString(), anyString(), any())).thenReturn(Collections.emptyList());

        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-20T12:00:00Z"), ZoneOffset.UTC);
        HrmDocumentStorageHelper storageHelper = new HrmDocumentStorageHelper(() -> tempDocDir.toFile(), fixedClock);
        pipeline = pipelineWith(routingService, storageHelper, fixedClock);
    }

    @Test
    @DisplayName("the report and its directory entry are on disk before the database and the hospital's copy change")
    void shouldForceReportAndDirectoryToDisk_beforeReturningTheStoredFile() throws Exception {
        HrmDocumentStorageHelper storage = new HrmDocumentStorageHelper(tempDocDir::toFile, Clock.systemUTC());
        Path recorded = Files.createTempFile("hrm-forced", ".jfr");
        List<Path> forced = new ArrayList<>();
        try (Recording recording = new Recording()) {
            recording.enable("jdk.FileForce").withoutThreshold();
            recording.start();
            storage.writeValidatedXmlAtomically("<OmdCds>FAKE</OmdCds>".getBytes(StandardCharsets.UTF_8));
            recording.stop();
            recording.dump(recorded);
            RecordingFile.readAllEvents(recorded).stream()
                    .filter(event -> event.getEventType().getName().equals("jdk.FileForce"))
                    .filter(event -> event.getString("path").startsWith(tempDocDir.toString()))
                    .sorted(Comparator.comparing(RecordedEvent::getStartTime))
                    .forEach(event -> forced.add(Path.of(event.getString("path"))));
        } finally {
            Files.delete(recorded);
        }

        assertThat(forced).hasSize(2);
        assertThat(forced.get(0).getParent()).as("first the contents").isEqualTo(tempDocDir);
        assertThat(forced.get(1)).as("then the name").isEqualTo(tempDocDir);
    }

    @ParameterizedTest(name = "stored as {0}")
    @CsvSource(nullValues = "none", value = {
            "present.xml, none", "/former/server/present.xml, none", "gone.xml, gone.xml",
            "/former/server/gone.xml, gone.xml", "none, new", "../present.xml, new", "sub/present.xml, new",
            "empty.xml, empty.xml", ".hidden, new"})
    @DisplayName("a report's file is written again only when it is gone, and never over another report")
    void shouldRestoreOnlyAMissingFile_forEveryFormOfStoredName(String stored, String expected) throws Exception {
        Files.writeString(tempDocDir.resolve("present.xml"), "FAKE other report");
        Files.createFile(tempDocDir.resolve("empty.xml"));
        HrmDocumentStorageHelper storage = new HrmDocumentStorageHelper(tempDocDir::toFile, Clock.systemUTC());

        File restored = storage.restoreIfMissing(stored, "<OmdCds>FAKE</OmdCds>".getBytes(StandardCharsets.UTF_8));

        if (expected == null) {
            assertThat(restored).isNull();
        } else {
            assertThat(restored).hasParent(tempDocDir.toFile()).hasContent("<OmdCds>FAKE</OmdCds>");
            assertThat(restored.getName()).matches("new".equals(expected) ? "HRM_\\d+_\\w+\\.xml" : expected);
        }
        assertThat(tempDocDir.resolve("present.xml")).hasContent("FAKE other report");
    }

    private HrmIngestionPipelineService pipelineWith(
            HrmRoutingService routing, HrmDocumentStorageHelper storageHelper, Clock clock) {
        return new HrmIngestionPipelineService(
                new HrmPayloadDecryptor(),
                new HrmSchemaValidator(),
                documentDao,
                demoDao,
                providerDao,
                ruleRepo,
                categoryDao,
                routing,
                storageHelper,
                txManager,
                clock);
    }

    @Test
    void shouldDeleteRemoteFileStrictlyAfterDbCommit_whenNewReportIngested() throws Exception {
        byte[] xmlBytes = buildHrmXml("FAKE-Pat", "9999999999", "N12345678", "FAKE-RPT-1").getBytes(StandardCharsets.UTF_8);
        byte[] encrypted = encryptAesEcb(xmlBytes, FAKE_AES_HEX_KEY);
        when(sftpClient.downloadFile("Test", "FAKE-001.enc", 25 * 1024 * 1024)).thenReturn(encrypted);

        HRMCategory cat = new HRMCategory();
        cat.setId(42);
        HrmFacilitySubClassRule rule = new HrmFacilitySubClassRule();
        rule.setHrmCategory(cat);
        when(ruleRepo.findApplicable("Medical Records Report", "Discharge Summary", "FAKE", null)).thenReturn(rule);

        Demographic demo = new Demographic();
        demo.setDemographicNo(777);
        when(routingService.matchDemographic(any(HRMReport.class))).thenReturn(demo);
        when(routingService.deliverToProviders(eq(101), any(HRMReport.class))).thenReturn(true);

        HRMDocumentToProvider matchedRoute = new HRMDocumentToProvider();
        matchedRoute.setProviderNo("999998");
        when(providerDao.findByHrmDocumentId(101)).thenReturn(List.of(matchedRoute));

        doAnswer(inv -> {
            HRMDocument d = inv.getArgument(0);
            d.setId(101);
            return null;
        }).when(documentDao).persist(any(HRMDocument.class));

        HrmIngestionResult result = pipeline.ingestRemoteFile(
                sftpClient, "Test", new HrmRemoteFile("FAKE-001.enc", encrypted.length, 1700000000L),
                FAKE_AES_HEX_KEY, 25 * 1024 * 1024, true, 1L);

        assertThat(result.outcome()).isEqualTo(Outcome.INGESTED);
        assertThat(result.hrmDocumentId()).isEqualTo(101);
        assertThat(result.remoteDeleted()).isTrue();
        assertThat(result.payloadSha256()).hasSize(64);

        // Prove strict ordering: txManager.commit MUST precede sftpClient.deleteFile!
        InOrder order = inOrder(documentDao, txManager, sftpClient);
        order.verify(documentDao).persist(any(HRMDocument.class));
        order.verify(txManager).commit(any(TransactionStatus.class));
        order.verify(sftpClient).deleteFile("Test", "FAKE-001.enc");

        // Verify basename-only reportFile and file exists in DOCUMENT_DIR.
        ArgumentCaptor<HRMDocument> docCaptor = ArgumentCaptor.forClass(HRMDocument.class);
        verify(documentDao).persist(docCaptor.capture());
        HRMDocument persisted = docCaptor.getValue();
        assertThat(persisted.getReportFile()).doesNotContain("/").doesNotContain("\\").endsWith(".xml");
        assertThat(tempDocDir.resolve(persisted.getReportFile())).isRegularFile();
        assertThat(persisted.getHrmCategoryId()).isEqualTo(42);
        assertThat(persisted.getRecipientId()).isEqualTo("N12345678");
        verify(demoDao).persist(any(HRMDocumentToDemographic.class));
    }

    /** The sub-class of these reports is in the observation block; their SubClass element is optional. */
    @ParameterizedTest(name = "{0}, SubClass {1}, code {2}, mapped by {3}")
    @CsvSource(nullValues = "none", value = {
            "Diagnostic Imaging Report, none, OBR-1, OBS1",
            "Diagnostic Imaging Report, CT,   OBR-1, OBS1",
            "Diagnostic Imaging Report, none, none,  OBS1",
            "Diagnostic Imaging Report, CT,   OBR-1, CT",
            "Cardio Respiratory Report, none, OBR-1, OBS1"})
    @DisplayName("the clinic's category of the first observation is stored on arrival")
    void shouldStoreTheMappedCategory_forImagingAndCardioReports(
            String reportClass, String subClass, String mnemonic, String mappedSubClass) throws Exception {
        HRMCategory category = new HRMCategory();
        category.setId(42);
        HrmFacilitySubClassRule rule = new HrmFacilitySubClassRule();
        rule.setHrmCategory(category);
        when(ruleRepo.findApplicable(reportClass, mappedSubClass, "FAKE", "OBS1".equals(mappedSubClass) ? mnemonic : null))
                .thenReturn(rule);

        HRMDocument filed = ingestNewDocument(buildHrmXml("FAKE-Pat", "9999999999", "D12345", "FAKE-RPT-20")
                .replace("Medical Records Report", reportClass)
                .replace("      <SubClass>Discharge Summary</SubClass>\n",
                        subClass == null ? "" : "      <SubClass>" + subClass + "</SubClass>\n")
                .replace("      <ResultStatus>",
                        observation("OBS1", mnemonic) + observation("OBS2", "OBR-2") + "      <ResultStatus>"), 101);

        assertThat(filed.getHrmCategoryId()).isEqualTo(42);
    }

    private static String observation(String subClass, String mnemonic) {
        return "      <OBRContent><AccompanyingSubClass>" + subClass + "</AccompanyingSubClass>"
                + (mnemonic == null ? "" : "<AccompanyingMnemonic>" + mnemonic + "</AccompanyingMnemonic>")
                + "<AccompanyingDescription>FAKE-Observation</AccompanyingDescription></OBRContent>\n";
    }

    @ParameterizedTest(name = "declared {0}, sent as {1}")
    @CsvSource(nullValues = "none", value = {
            "ISO-8859-1,   windows-1252, windows-1252",
            "windows-1250, windows-1250, windows-1250",
            "ISO-8859-1,   UTF-8,        none"})
    @DisplayName("the patient is looked up by the name as sent, and a conversion is reported")
    void shouldMatchTheNameAsSent_whateverEncodingTheFileUses(String declared, String actual, String convertedFrom)
            throws Exception {
        String name = "FAKE-Séverin l’été".replace("’", "windows-1250".equals(actual) ? "Łż" : "’");
        byte[] xmlBytes = ("<?xml version=\"1.0\" encoding=\"" + declared + "\"?>"
                + buildHrmXml(name, "9999999999", "D77123", "FAKE-RPT-1").replaceFirst("^<\\?xml[^>]*\\?>", ""))
                .getBytes(Charset.forName(actual));
        byte[] encrypted = encryptAesEcb(xmlBytes, FAKE_AES_HEX_KEY);
        when(sftpClient.downloadFile("Test", "FAKE-001.enc", 25 * 1024 * 1024)).thenReturn(encrypted);
        doAnswer(inv -> {
            HRMDocument d = inv.getArgument(0);
            d.setId(101);
            return null;
        }).when(documentDao).persist(any(HRMDocument.class));

        HrmIngestionResult result = pipeline.ingestRemoteFile(
                sftpClient, "Test", new HrmRemoteFile("FAKE-001.enc", encrypted.length, 1700000000L),
                FAKE_AES_HEX_KEY, 25 * 1024 * 1024, true, 1L);

        assertThat(result.outcome()).isEqualTo(Outcome.INGESTED);
        ArgumentCaptor<HRMReport> report = ArgumentCaptor.forClass(HRMReport.class);
        verify(routingService).matchDemographic(report.capture());
        assertThat(report.getValue().getLegalFirstName()).isEqualTo(name);
        assertThat(result.convertedFrom()).isEqualTo(convertedFrom);
    }

    @Test
    void shouldFileReportAsUnclaimed_whenNoSingleProviderFitsTheAddress() throws Exception {
        byte[] xmlBytes = buildHrmXml("FAKE-Pat", "9999999999", "D77123", "FAKE-RPT-1").getBytes(StandardCharsets.UTF_8);
        byte[] encrypted = encryptAesEcb(xmlBytes, FAKE_AES_HEX_KEY);
        when(sftpClient.downloadFile("Test", "FAKE-001.enc", 25 * 1024 * 1024)).thenReturn(encrypted);
        doAnswer(inv -> {
            HRMDocument d = inv.getArgument(0);
            d.setId(101);
            return null;
        }).when(documentDao).persist(any(HRMDocument.class));
        when(routingService.deliverToProviders(eq(101), any(HRMReport.class))).thenReturn(false);

        pipeline.ingestRemoteFile(sftpClient, "Test", new HrmRemoteFile("FAKE-001.enc", encrypted.length, 1700000000L),
                FAKE_AES_HEX_KEY, 25 * 1024 * 1024, true, 1L);

        ArgumentCaptor<HRMDocument> document = ArgumentCaptor.forClass(HRMDocument.class);
        verify(documentDao).persist(document.capture());
        assertThat(document.getValue().getUnmatchedProviders()).startsWith("D77123");
        assertThat(document.getValue().getRecipientProviderNo()).isNull();
        ArgumentCaptor<HRMDocumentToProvider> route = ArgumentCaptor.forClass(HRMDocumentToProvider.class);
        verify(providerDao).persist(route.capture());
        assertThat(route.getValue().getProviderNo()).isEqualTo("-1");
    }

    @Test
    void shouldNeverDeleteRemoteFileAndCleanUpLocalFile_whenDbCommitThrows() throws Exception {
        byte[] xmlBytes = buildHrmXml("FAKE-Pat", "9999999999", "D12345", "FAKE-RPT-2").getBytes(StandardCharsets.UTF_8);
        byte[] encrypted = encryptAesEcb(xmlBytes, FAKE_AES_HEX_KEY);
        when(sftpClient.downloadFile("Test", "FAKE-002.enc", 25 * 1024 * 1024)).thenReturn(encrypted);

        doAnswer(inv -> {
            HRMDocument d = inv.getArgument(0);
            d.setId(102);
            return null;
        }).when(documentDao).persist(any(HRMDocument.class));
        doThrow(new RuntimeException("Simulated DB commit failure")).when(txManager).commit(any(TransactionStatus.class));

        HrmIngestionResult result = pipeline.ingestRemoteFile(
                sftpClient, "Test", new HrmRemoteFile("FAKE-002.enc", encrypted.length, 1700000000L),
                FAKE_AES_HEX_KEY, 25 * 1024 * 1024, true, 2L);

        assertThat(result.outcome()).isEqualTo(Outcome.PERSIST_FAILED);
        assertThat(result.remoteDeleted()).isFalse();
        verify(sftpClient, never()).deleteFile(anyString(), anyString());
        // No orphaned XML file left in DOCUMENT_DIR after rollback!
        try (var stream = Files.list(tempDocDir)) {
            assertThat(stream.count()).isZero();
        }
    }

    @Test
    void shouldNeverDeleteRemoteFileOrWriteDocumentDir_whenDecryptionOrSchemaFails() throws Exception {
        when(sftpClient.downloadFile("Test", "FAKE-bad-cipher.enc", 25 * 1024 * 1024))
                .thenReturn("not-16-byte-multiple".getBytes(StandardCharsets.UTF_8));

        HrmIngestionResult decryptFail = pipeline.ingestRemoteFile(
                sftpClient, "Test", new HrmRemoteFile("FAKE-bad-cipher.enc", 20, 1700000000L),
                FAKE_AES_HEX_KEY, 25 * 1024 * 1024, true, 3L);
        assertThat(decryptFail.outcome()).isEqualTo(Outcome.DECRYPT_FAILED);
        assertThat(decryptFail.remoteDeleted()).isFalse();

        byte[] badXmlCipher = encryptAesEcb("<OmdCds><Broken/></OmdCds>".getBytes(StandardCharsets.UTF_8), FAKE_AES_HEX_KEY);
        when(sftpClient.downloadFile("Test", "FAKE-bad-xsd.enc", 25 * 1024 * 1024)).thenReturn(badXmlCipher);

        HrmIngestionResult schemaFail = pipeline.ingestRemoteFile(
                sftpClient, "Test", new HrmRemoteFile("FAKE-bad-xsd.enc", badXmlCipher.length, 1700000000L),
                FAKE_AES_HEX_KEY, 25 * 1024 * 1024, true, 3L);
        assertThat(schemaFail.outcome()).isEqualTo(Outcome.SCHEMA_INVALID);
        assertThat(schemaFail.remoteDeleted()).isFalse();

        verify(sftpClient, never()).deleteFile(anyString(), anyString());
        try (var stream = Files.list(tempDocDir)) {
            assertThat(stream.count()).isZero();
        }
    }

    @Test
    void shouldHandleExactDuplicateCrossRecipientAndChangedDemographics_perOscar19Semantics() throws Exception {
        byte[] xmlBytes = buildHrmXml("FAKE-Pat", "9999999999", "D12345", "FAKE-RPT-3").getBytes(StandardCharsets.UTF_8);
        byte[] encrypted = encryptAesEcb(xmlBytes, FAKE_AES_HEX_KEY);
        HrmReportDigests digests = HrmDigestCalculator.compute(xmlBytes);

        // 1. Exact duplicate: increment numDuplicatesReceived, no new file, remote deleted post-commit.
        HRMDocument existing = new HRMDocument();
        existing.setId(55);
        existing.setNumDuplicatesReceived(2);
        when(sftpClient.downloadFile("Test", "FAKE-dup.enc", 25 * 1024 * 1024)).thenReturn(encrypted);
        when(documentDao.findByHash(digests.fullReportMd5())).thenReturn(List.of(55));
        when(documentDao.findForUpdate(55)).thenReturn(existing);

        HrmIngestionResult dupResult = pipeline.ingestRemoteFile(
                sftpClient, "Test", new HrmRemoteFile("FAKE-dup.enc", encrypted.length, 1700000000L),
                FAKE_AES_HEX_KEY, 25 * 1024 * 1024, true, 4L);

        assertThat(dupResult.outcome()).isEqualTo(Outcome.DUPLICATE_EXACT);
        assertThat(dupResult.hrmDocumentId()).isEqualTo(55);
        assertThat(dupResult.remoteDeleted()).isTrue();
        assertThat(existing.getNumDuplicatesReceived()).isEqualTo(3);
        verify(documentDao, never()).persist(any());

        // 2. Same clinical report for another recipient (tx-free hash match).
        when(documentDao.findByHash(digests.fullReportMd5())).thenReturn(Collections.emptyList());
        when(documentDao.findByTransactionFreeHash(digests.transactionFreeMd5())).thenReturn(List.of(existing));
        when(routingService.deliverToProviders(eq(55), any(HRMReport.class))).thenReturn(true);

        HrmIngestionResult routedResult = pipeline.ingestRemoteFile(
                sftpClient, "Test", new HrmRemoteFile("FAKE-dup.enc", encrypted.length, 1700000000L),
                FAKE_AES_HEX_KEY, 25 * 1024 * 1024, true, 4L);

        assertThat(routedResult.outcome()).isEqualTo(Outcome.ROUTED_EXISTING);
        assertThat(routedResult.hrmDocumentId()).isEqualTo(55);
        verify(routingService).deliverToProviders(eq(55), any(HRMReport.class));

        // 3. Same report with changed demographics (non-demographic hash match -> parentReport = 55).
        when(documentDao.findByTransactionFreeHash(digests.transactionFreeMd5())).thenReturn(Collections.emptyList());
        when(documentDao.findByNonDemographicHash(digests.demographicFreeMd5())).thenReturn(List.of(existing));
        when(documentDao.findRootReportsByNonDemographicHash(digests.demographicFreeMd5())).thenReturn(List.of(existing));
        doAnswer(inv -> {
            HRMDocument d = inv.getArgument(0);
            d.setId(56);
            return null;
        }).when(documentDao).persist(any(HRMDocument.class));

        when(sftpClient.downloadFile("Test", "FAKE-child.enc", 25 * 1024 * 1024)).thenReturn(encrypted);
        HrmIngestionResult linkedChild = pipeline.ingestRemoteFile(
                sftpClient, "Test", new HrmRemoteFile("FAKE-child.enc", encrypted.length, 1700000000L),
                FAKE_AES_HEX_KEY, 25 * 1024 * 1024, true, 4L);
        assertThat(linkedChild.outcome()).isEqualTo(Outcome.INGESTED);
        assertThat(linkedChild.hrmDocumentId()).isEqualTo(56);

        ArgumentCaptor<HRMDocument> persistedChild = ArgumentCaptor.forClass(HRMDocument.class);
        verify(documentDao).persist(persistedChild.capture());
        assertThat(persistedChild.getValue().getParentReport()).isEqualTo(55);
    }

    @Test
    void shouldLinkReportSentAgainForCorrectedPatient_withNewMessageNumber() throws Exception {
        String originalXml = buildHrmXml("FAKE-Wrong", "9999999999", "D12345", "FAKE-RPT-9");
        HRMDocument original = storedDocument(70, HrmDigestCalculator.compute(originalXml.getBytes(StandardCharsets.UTF_8)));

        String corrected = buildHrmXml("FAKE-Right", "8888888888", "D12345", "FAKE-RPT-9")
                .replace("FAKE-MSG-FAKE-RPT-9", "FAKE-MSG-SENT-AGAIN");
        HRMDocument filed = ingestNewDocument(corrected, 71);

        assertThat(filed.getParentReport()).isEqualTo(original.getId());
    }

    @Test
    void shouldFindReportsOfTheFormerImporter_byDigestsWithEmptiedElements() throws Exception {
        // Reports brought over from OSCAR 19 carry digests in which the changing elements were
        // emptied instead of taken out.
        String originalXml = buildHrmXml("FAKE-Wrong", "9999999999", "D12345", "FAKE-RPT-10");
        String emptiedId = emptied(originalXml, "MessageUniqueID");
        HRMDocument original = storedDocument(80, new HrmReportDigests(
                HrmDigestCalculator.md5Hex(emptiedId.getBytes(StandardCharsets.UTF_8)),
                HrmDigestCalculator.md5Hex(
                        emptied(originalXml, "TransactionInformation").getBytes(StandardCharsets.UTF_8)),
                HrmDigestCalculator.md5Hex(emptied(emptiedId, "Demographics").getBytes(StandardCharsets.UTF_8)),
                null));

        HrmIngestionResult sameAgain = ingest(originalXml.replace("FAKE-MSG-FAKE-RPT-10", "FAKE-MSG-AGAIN"));
        assertThat(sameAgain.outcome()).isEqualTo(Outcome.DUPLICATE_EXACT);
        assertThat(sameAgain.hrmDocumentId()).isEqualTo(80);

        HrmIngestionResult otherRecipient = ingest(
                buildHrmXml("FAKE-Wrong", "9999999999", "D54321", "FAKE-RPT-10"));
        assertThat(otherRecipient.outcome()).isEqualTo(Outcome.ROUTED_EXISTING);
        assertThat(otherRecipient.hrmDocumentId()).isEqualTo(80);

        String corrected = buildHrmXml("FAKE-Right", "8888888888", "D12345", "FAKE-RPT-10")
                .replace("FAKE-MSG-FAKE-RPT-10", "FAKE-MSG-CORRECTED");
        assertThat(ingestNewDocument(corrected, 81).getParentReport()).isEqualTo(original.getId());
    }

    /** Reports 60 and 65 share their number and patient, but a user marked 65 as a report of its own. 66 corrects 65. */
    @ParameterizedTest(name = "dated like {0}")
    @CsvSource({"60, 60, false", "65 66, 65, true", "60 65, , true", ", , true"})
    void shouldFollowTheReportOfTheSameDate_whenTheNumberNamesTwoReports(
            String sameDate, Integer original, boolean independent) throws Exception {
        Map<String, HRMDocument> stored = new HashMap<>();
        for (int id : new int[] {60, 65, 66}) {
            HRMDocument report = new HRMDocument();
            report.setId(id);
            report.setFormattedName("FAKE-Sample, FAKE-Right");
            report.setDob("1985-06-15");
            report.setParentReport(id == 66 ? 65 : null);
            report.setIndependent(id != 60);
            stored.put(String.valueOf(id), report);
            when(documentDao.find(id)).thenReturn(report);
        }
        when(documentDao.findByFacilityAndReportNo(any(), eq("FAKE-RPT-12"))).thenReturn(
                List.of(stored.get("60"), stored.get("65"), stored.get("66")));
        when(documentDao.findByFacilityReportKey(any(), eq("FAKE-RPT-12"), any())).thenReturn(
                sameDate == null ? List.of() : Stream.of(sameDate.split(" ")).map(stored::get).toList());

        HRMDocument filed = ingestNewDocument(buildHrmXml("FAKE-Right", "8888888888", "D12345", "FAKE-RPT-12"), 67);

        assertThat(filed.getParentReport()).isEqualTo(original);
        assertThat(filed.isIndependent()).isEqualTo(independent);
    }

    @Test
    void shouldKeepTheSignOffOfTheOriginal_whenANewVersionArrives() throws Exception {
        useRealRouting();
        Date firstReview = Date.from(Instant.parse("2026-12-05T15:00:00Z"));
        Date secondReview = Date.from(Instant.parse("2026-12-06T15:00:00Z"));
        HRMDocumentToProvider signedByFirst = route(90, "FAKE-P1", 1, firstReview);
        HRMDocumentToProvider signedBySecond = route(90, "FAKE-P2", 1, secondReview);
        HRMDocumentToProvider onlyViewed = route(90, "FAKE-P3", 0, null);
        onlyViewed.setMrpDemographicNo(777);

        HRMDocument filed = ingestCorrectionOf(90, 91);

        assertThat(filed.getParentReport()).isEqualTo(90);
        assertThat(signedByFirst.getSignedOff()).isEqualTo(1);
        assertThat(signedByFirst.getSignedOffTimestamp()).isEqualTo(firstReview);
        assertThat(signedByFirst.getViewed()).isEqualTo(1);
        assertThat(signedBySecond.getSignedOff()).isEqualTo(1);
        assertThat(signedBySecond.getSignedOffTimestamp()).isEqualTo(secondReview);
        assertThat(onlyViewed.getViewed()).isEqualTo(1);
        assertThat(routesOf(90)).hasSize(3);
        assertThat(routesOf(91))
                .extracting(HRMDocumentToProvider::getProviderNo, HRMDocumentToProvider::getSignedOff,
                        HRMDocumentToProvider::getViewed, HRMDocumentToProvider::getMrpDemographicNo)
                .containsExactlyInAnyOrder(
                        tuple("FAKE-P1", 0, 0, null), tuple("FAKE-P2", 0, 0, null), tuple("FAKE-P3", 0, 0, 777));
        assertThat(filed.getRecipientProviderNo()).isEqualTo("FAKE-P1");
    }

    @Test
    void shouldGiveANewVersionToHoldersOfAnyEarlierVersion_whenItsRecipientIsUnknown() throws Exception {
        useRealRouting();
        route(90, "-1", 0, null);
        HRMDocument laterVersion = new HRMDocument();
        laterVersion.setId(91);
        laterVersion.setParentReport(90);
        route(91, "FAKE-P2", 1, new Date(0));
        when(documentDao.findChildrenOfParent(90)).thenReturn(List.of(laterVersion));
        when(practitioners.getProvidersByPractitionerNo("12345")).thenReturn(List.of());

        ingestCorrectionOf(90, 92);

        assertThat(routesOf(92))
                .extracting(HRMDocumentToProvider::getProviderNo, HRMDocumentToProvider::getSignedOff)
                .as("the earlier holder gets it, and staff still have to find the recipient")
                .containsExactlyInAnyOrder(tuple("FAKE-P2", 0), tuple("-1", 0));
    }

    @Test
    void shouldLeaveANewVersionUnclaimed_whenOnlyAFormerProviderHeldTheOriginal() throws Exception {
        useRealRouting();
        route(90, "FAKE-P2", 1, new Date(0));
        practitioners.getProvider("FAKE-P2").setStatus("0");
        when(practitioners.getProvidersByPractitionerNo("12345")).thenReturn(List.of());

        ingestCorrectionOf(90, 91);

        assertThat(routesOf(91)).extracting(HRMDocumentToProvider::getProviderNo).contains("-1");
    }

    @Test
    void shouldLeaveTheOriginalAlone_whenANewVersionIsAlsoSentToAnotherRecipient() throws Exception {
        useRealRouting();
        Provider second = practitioners.getProvider("FAKE-P2");
        when(practitioners.getProvidersByPractitionerNo("54321")).thenReturn(List.of(second));
        HRMDocumentToProvider signed = route(90, "FAKE-P1", 1, new Date(0));
        HRMDocument correction = ingestCorrectionOf(90, 91);
        when(documentDao.findByTransactionFreeHash(correction.getReportLessTransactionInfoHash()))
                .thenReturn(List.of(correction));

        HrmIngestionResult copy = ingest(buildHrmXml("FAKE-Right", "8888888888", "D54321", "FAKE-RPT-11"));

        assertThat(copy.outcome()).isEqualTo(Outcome.ROUTED_EXISTING);
        assertThat(copy.hrmDocumentId()).isEqualTo(91);
        assertThat(routesOf(91))
                .extracting(HRMDocumentToProvider::getProviderNo, HRMDocumentToProvider::getSignedOff)
                .containsExactlyInAnyOrder(tuple("FAKE-P1", 0), tuple("FAKE-P2", 0));
        assertThat(routesOf(90)).as("the second recipient was never sent the original, here for another patient")
                .containsExactly(signed);
    }

    private final List<HRMDocumentToProvider> storedRoutes = new ArrayList<>();
    private ProviderDao practitioners;

    /** Runs the pipeline with the real routing service over routing rows kept in {@link #storedRoutes}. */
    private void useRealRouting() {
        practitioners = mock(ProviderDao.class);
        for (String number : List.of("FAKE-P1", "FAKE-P2", "FAKE-P3")) {
            Provider provider = new Provider();
            provider.setProviderNo(number);
            provider.setStatus("1");
            when(practitioners.getProvider(number)).thenReturn(provider);
        }
        Provider addressed = practitioners.getProvider("FAKE-P1");
        when(practitioners.getProvidersByPractitionerNo("12345")).thenReturn(List.of(addressed));
        when(providerDao.findByHrmDocumentId(any())).thenAnswer(inv -> routesOf(inv.getArgument(0)));
        when(providerDao.findByHrmDocumentIdAndProviderNoList(any(), any())).thenAnswer(inv ->
                routesOf(inv.getArgument(0)).stream()
                        .filter(route -> route.getProviderNo().equals(inv.getArgument(1))).toList());
        doAnswer(inv -> storedRoutes.add(inv.getArgument(0)))
                .when(providerDao).persist(any(HRMDocumentToProvider.class));
        Clock clock = Clock.fixed(Instant.parse("2026-12-20T12:00:00Z"), ZoneOffset.UTC);
        pipeline = pipelineWith(
                new HrmRoutingService(documentDao, providerDao, mock(HrmReportSubClassAssignmentRepository.class),
                        practitioners, mock(DemographicDao.class), mock(DemographicCustDao.class),
                        mock(IncomingLabRulesDao.class), txManager),
                new HrmDocumentStorageHelper(() -> tempDocDir.toFile(), clock), clock);
    }

    private HRMDocument ingestCorrectionOf(int originalId, int newId) throws Exception {
        storedDocument(originalId, HrmDigestCalculator.compute(
                buildHrmXml("FAKE-Wrong", "9999999999", "D12345", "FAKE-RPT-11").getBytes(StandardCharsets.UTF_8)));
        when(documentDao.findForUpdate(newId)).thenReturn(new HRMDocument());
        return ingestNewDocument(buildHrmXml("FAKE-Right", "8888888888", "D12345", "FAKE-RPT-11"), newId);
    }

    private HRMDocumentToProvider route(int documentId, String providerNo, int signedOff, Date signedOffAt) {
        HRMDocumentToProvider route = new HRMDocumentToProvider();
        route.setHrmDocumentId(documentId);
        route.setProviderNo(providerNo);
        route.setSignedOff(signedOff);
        route.setSignedOffTimestamp(signedOffAt);
        route.setViewed(1);
        storedRoutes.add(route);
        return route;
    }

    private List<HRMDocumentToProvider> routesOf(Integer documentId) {
        return storedRoutes.stream().filter(route -> documentId.equals(route.getHrmDocumentId())).toList();
    }

    /** Makes the mocked repository answer digest lookups for one stored report, as the table would. */
    private HRMDocument storedDocument(int id, HrmReportDigests stored) {
        HRMDocument document = new HRMDocument();
        document.setId(id);
        document.setNumDuplicatesReceived(0);
        when(documentDao.findByHash(stored.fullReportMd5())).thenReturn(List.of(id));
        when(documentDao.findForUpdate(id)).thenReturn(document);
        when(documentDao.findByTransactionFreeHash(stored.transactionFreeMd5())).thenReturn(List.of(document));
        when(documentDao.findByNonDemographicHash(stored.demographicFreeMd5())).thenReturn(List.of(document));
        when(documentDao.findRootReportsByNonDemographicHash(stored.demographicFreeMd5()))
                .thenReturn(List.of(document));
        return document;
    }

    private HrmIngestionResult ingest(String xml) throws Exception {
        byte[] encrypted = encryptAesEcb(xml.getBytes(StandardCharsets.UTF_8), FAKE_AES_HEX_KEY);
        when(sftpClient.downloadFile("Test", "FAKE-next.enc", 25 * 1024 * 1024)).thenReturn(encrypted);
        return pipeline.ingestRemoteFile(
                sftpClient, "Test", new HrmRemoteFile("FAKE-next.enc", encrypted.length, 1700000000L),
                FAKE_AES_HEX_KEY, 25 * 1024 * 1024, true, 6L);
    }

    private HRMDocument ingestNewDocument(String xml, int newId) throws Exception {
        doAnswer(inv -> {
            HRMDocument d = inv.getArgument(0);
            d.setId(newId);
            return null;
        }).when(documentDao).persist(any(HRMDocument.class));
        assertThat(ingest(xml).outcome()).isEqualTo(Outcome.INGESTED);
        ArgumentCaptor<HRMDocument> persisted = ArgumentCaptor.forClass(HRMDocument.class);
        verify(documentDao).persist(persisted.capture());
        return persisted.getValue();
    }

    private static String emptied(String xml, String element) {
        int start = xml.indexOf("<" + element + ">") + element.length() + 2;
        return xml.substring(0, start) + xml.substring(xml.indexOf("</" + element + ">"));
    }

    @Test
    void shouldMarkCommittedAckFailed_whenLocalCommitSucceedsButRemoteDeleteThrows() throws Exception {
        byte[] xmlBytes = buildHrmXml("FAKE-Pat", "9999999999", "D12345", "FAKE-RPT-4").getBytes(StandardCharsets.UTF_8);
        byte[] encrypted = encryptAesEcb(xmlBytes, FAKE_AES_HEX_KEY);
        when(sftpClient.downloadFile("Test", "FAKE-ackfail.enc", 25 * 1024 * 1024)).thenReturn(encrypted);
        doAnswer(inv -> {
            HRMDocument d = inv.getArgument(0);
            d.setId(200);
            return null;
        }).when(documentDao).persist(any(HRMDocument.class));
        doThrow(new HrmSftpException(Category.DELETE_FAILED, "Remote rm failed"))
                .when(sftpClient).deleteFile("Test", "FAKE-ackfail.enc");

        HrmIngestionResult result = pipeline.ingestRemoteFile(
                sftpClient, "Test", new HrmRemoteFile("FAKE-ackfail.enc", encrypted.length, 1700000000L),
                FAKE_AES_HEX_KEY, 25 * 1024 * 1024, true, 5L);

        assertThat(result.outcome()).isEqualTo(Outcome.COMMITTED_ACK_FAILED);
        assertThat(result.committedOutcome()).isEqualTo(Outcome.INGESTED);
        assertThat(result.hrmDocumentId()).isEqualTo(200);
        assertThat(result.remoteDeleted()).isFalse();
    }

    private static byte[] encryptAesEcb(byte[] plaintext, String hexKey) throws Exception {
        byte[] keyBytes = HexFormat.of().parseHex(hexKey);
        Cipher cipher = Cipher.getInstance("AES/ECB/PKCS5Padding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(keyBytes, "AES"));
        return cipher.doFinal(plaintext);
    }

    private static String buildHrmXml(String firstName, String hcn, String deliverToUserId, String reportNo) {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<OmdCds xmlns=\"cds\" xmlns:cdsd=\"cds_dt\">\n"
                + "  <PatientRecord>\n"
                + "    <Demographics>\n"
                + "      <Names>\n"
                + "        <cdsd:LegalName namePurpose=\"L\">\n"
                + "          <cdsd:FirstName><cdsd:Part>" + firstName + "</cdsd:Part><cdsd:PartType>GIV</cdsd:PartType></cdsd:FirstName>\n"
                + "          <cdsd:LastName><cdsd:Part>FAKE-Sample</cdsd:Part><cdsd:PartType>FAMC</cdsd:PartType></cdsd:LastName>\n"
                + "        </cdsd:LegalName>\n"
                + "      </Names>\n"
                + "      <DateOfBirth><cdsd:FullDate>1985-06-15</cdsd:FullDate></DateOfBirth>\n"
                + "      <HealthCard><cdsd:Number>" + hcn + "</cdsd:Number><cdsd:Version>AB</cdsd:Version><cdsd:ProvinceCode>CA-ON</cdsd:ProvinceCode></HealthCard>\n"
                + "      <Gender>F</Gender>\n"
                + "      <UniqueVendorIdSequence>1</UniqueVendorIdSequence>\n"
                + "      <PersonStatusCode>A</PersonStatusCode>\n"
                + "    </Demographics>\n"
                + "    <ReportsReceived>\n"
                + "      <Media>Download</Media>\n"
                + "      <Format>Text</Format>\n"
                + "      <FileExtensionAndVersion>.txt</FileExtensionAndVersion>\n"
                + "      <Content><cdsd:TextContent>FAKE-BODY-CONTENT</cdsd:TextContent></Content>\n"
                + "      <Class>Medical Records Report</Class>\n"
                + "      <SubClass>Discharge Summary</SubClass>\n"
                + "      <EventDateTime><cdsd:FullDate>2026-12-01</cdsd:FullDate></EventDateTime>\n"
                + "      <ReceivedDateTime><cdsd:FullDate>2026-12-02</cdsd:FullDate></ReceivedDateTime>\n"
                + "      <SendingFacility>FAKE</SendingFacility>\n"
                + "      <SendingFacilityReportNumber>" + reportNo + "</SendingFacilityReportNumber>\n"
                + "      <ResultStatus>S</ResultStatus>\n"
                + "    </ReportsReceived>\n"
                + "    <TransactionInformation>\n"
                + "      <MessageUniqueID>FAKE-MSG-" + reportNo + "</MessageUniqueID>\n"
                + "      <DeliverToUserID>" + deliverToUserId + "</DeliverToUserID>\n"
                + "      <Provider><cdsd:FirstName>FAKE-Clin</cdsd:FirstName><cdsd:LastName>FAKE-Doc</cdsd:LastName></Provider>\n"
                + "    </TransactionInformation>\n"
                + "  </PatientRecord>\n"
                + "</OmdCds>\n";
    }
}
