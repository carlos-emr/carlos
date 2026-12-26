/*
 * Copyright (c) 2026. CARLOS EMR contributors and others.
 *
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 */
package io.github.carlos_emr.carlos.fax.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.FaxConfigDao;
import io.github.carlos_emr.carlos.commn.dao.FaxJobDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.commn.model.FaxJob;
import io.github.carlos_emr.carlos.fax.provider.FaxProviderClient;
import io.github.carlos_emr.carlos.fax.provider.FaxProviderClientFactory;
import io.github.carlos_emr.carlos.fax.provider.FaxProviderException;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link FaxImporter#poll()} orchestration logic.
 *
 * <p>These tests focus on the poll() method's control flow: skipping inactive/download-disabled
 * configs, continuing after provider errors, and handling empty config lists. The deeper
 * import pipeline (saveAndInsertIntoQueue, PDF validation, etc.) is tested separately in
 * {@link FaxImporterCriticalGapsTest}.</p>
 *
 * <p><strong>Note:</strong> FaxImporter has static fields (DOCUMENT_DIR, FAX_TEMP_DIR) that
 * are initialized at class load time via CarlosProperties. This class loads successfully in
 * the test environment because CarlosProperties is initialized from the test config.</p>
 *
 * @since 2026-02-13
 */
@Tag("unit")
@Tag("fax")
@DisplayName("FaxImporter poll() Orchestration Tests")
class FaxImporterPollTest extends CarlosUnitTestBase {

    private FaxConfigDao faxConfigDao;
    private FaxJobDao faxJobDao;
    private QueueDocumentLinkDao queueDocumentLinkDao;
    private ProviderLabRoutingDao providerLabRoutingDao;
    private FaxProviderClientFactory faxProviderClientFactory;
    private FaxProviderClient faxProviderClient;

    private FaxImporter faxImporter;
    private final java.util.concurrent.atomic.AtomicReference<java.time.Instant> now =
            new java.util.concurrent.atomic.AtomicReference<>(java.time.Instant.parse("2026-11-01T00:00:00Z"));

    @org.junit.jupiter.api.io.TempDir
    java.nio.file.Path faxIncomingDir;

    private String originalFaxIncomingDir;

    @BeforeEach
    void setUp() {
        faxConfigDao = mock(FaxConfigDao.class);
        faxJobDao = mock(FaxJobDao.class);
        queueDocumentLinkDao = mock(QueueDocumentLinkDao.class);
        providerLabRoutingDao = mock(ProviderLabRoutingDao.class);
        faxProviderClientFactory = mock(FaxProviderClientFactory.class);
        faxProviderClient = mock(FaxProviderClient.class);

        // poll() returns immediately unless initialize() has run, and initialize() is @PostConstruct
        // — Spring calls it in production, nothing called it here. Every test below therefore
        // exercised the early return rather than the orchestration it names: the four that expect a
        // config to be processed failed, and the three that assert "never" passed for the wrong
        // reason. Point the importer at a scratch directory and initialize it for real.
        CarlosProperties properties = CarlosProperties.getInstance();
        originalFaxIncomingDir = properties.getProperty("FAX_INCOMING_DIR");
        properties.setProperty("FAX_INCOMING_DIR", faxIncomingDir.toString());

        faxImporter = new FaxImporter(faxConfigDao, faxJobDao, queueDocumentLinkDao,
                providerLabRoutingDao, faxProviderClientFactory, faxIncomingDir.toString(), new java.time.Clock() {
                    public java.time.ZoneId getZone() { return java.time.ZoneOffset.UTC; }
                    public java.time.Clock withZone(java.time.ZoneId zone) { return this; }
                    public java.time.Instant instant() { return now.get(); }
                });
        faxImporter.initialize();
        assertThat(faxImporter.isInitialized())
                .describedAs("poll() is a no-op unless the importer initialized; without this every "
                        + "assertion below would hold vacuously")
                .isTrue();
    }

    @Test
    @DisplayName("should persist a fixed download failure without exposing provider text or acknowledging the fax")
    void shouldKeepDownloadFailurePrivate_whenProviderDownloadThrows() throws Exception {
        FaxConfig config = createFaxConfig(1, true, true);
        FaxJob received = new FaxJob();
        received.setJobId(123L);
        received.setStatus(FaxJob.STATUS.RECEIVED);
        when(faxConfigDao.findAll(null, null)).thenReturn(List.of(config));
        when(faxProviderClientFactory.getClient(config)).thenReturn(faxProviderClient);
        when(faxProviderClient.listInboundFaxes(config)).thenReturn(List.of(received));
        when(faxProviderClient.downloadFax(config, received)).thenThrow(
                new FaxProviderException("PRIVATE_DOWNLOAD_FILENAME.pdf",
                        new java.io.IOException("PRIVATE_DOWNLOAD_CAUSE"), 503));

        try (var logs = io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(FaxImporter.class)) {
            faxImporter.poll();
            var saved = org.mockito.ArgumentCaptor.forClass(FaxJob.class);
            verify(faxJobDao).persist(saved.capture());
            assertThat(saved.getValue().getStatus()).isEqualTo(FaxJob.STATUS.ERROR);
            assertThat(saved.getValue().getStatusString()).isEqualTo(
                    "Incoming fax download failed. Check the fax service configuration and retry."
                            + " Attempt 1; CARLOS tries again while the fax is unread at the fax service.");
            assertThat(logs.messages()).anyMatch(message -> message.contains("HTTP 503"));
            assertThat(logs.messages().toString()).doesNotContain("PRIVATE_DOWNLOAD");
            assertThat(logs.events()).allMatch(event -> event.getThrown() == null);
            verify(faxProviderClient, never()).markFaxAsRead(any(), any());
        }
    }

    /**
     * Backs the mocked DAO with a list, so a test sees the rows Manage Faxes would show.
     * Every read returns copies, as detached rows are: a change counts only once it is merged.
     */
    private List<FaxJob> storeFaxRows() {
        List<FaxJob> rows = new java.util.ArrayList<>();
        org.mockito.Mockito.doAnswer(call -> {
            FaxJob row = call.getArgument(0);
            row.setId(rows.size() + 1);
            rows.add(copyWithId(row));
            return null;
        }).when(faxJobDao).persist(any());
        org.mockito.Mockito.doAnswer(call -> {
            FaxJob row = call.getArgument(0);
            rows.set(row.getId() - 1, copyWithId(row));
            return row;
        }).when(faxJobDao).merge(any());
        when(faxJobDao.findByProviderJobId(any())).thenAnswer(call -> rows.stream()
                .filter(row -> call.getArgument(0).equals(row.getJobId()))
                .map(FaxImporterPollTest::copyWithId).toList());
        when(faxJobDao.findByFileName(any())).thenAnswer(call -> rows.stream()
                .filter(row -> call.getArgument(0).equals(row.getFile_name()))
                .map(FaxImporterPollTest::copyWithId).toList());
        return rows;
    }

    private static FaxJob copyWithId(FaxJob row) {
        FaxJob copy = new FaxJob(row);
        copy.setId(row.getId());
        return copy;
    }

    /** One unread fax, listed afresh by every poll as the provider does. */
    private FaxConfig accountWithUnreadFax(Long jobId, String fileName) throws FaxProviderException {
        FaxConfig config = createFaxConfig(1, true, true);
        config.setFaxNumber("4165550100");
        when(faxConfigDao.findAll(null, null)).thenReturn(List.of(config));
        when(faxProviderClientFactory.getClient(config)).thenReturn(faxProviderClient);
        when(faxProviderClient.listInboundFaxes(config)).thenAnswer(call -> {
            FaxJob fax = new FaxJob();
            fax.setJobId(jobId);
            fax.setFile_name(fileName);
            fax.setStatus(FaxJob.STATUS.RECEIVED);
            fax.setStatusString("Ready for SRFax download");
            fax.setStamp(java.util.Date.from(now.get()));
            return List.of(fax);
        });
        return config;
    }

    private void pollEveryMinute(int minutes) {
        for (int minute = 0; minute < minutes; minute++) {
            faxImporter.poll();
            now.set(now.get().plusSeconds(60));
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource(nullValues = "none",
            value = {"777, FAKE-1|777", "none, FAKE-unnumbered"})
    @DisplayName("should keep one error row with its attempt count and slow down while a fax cannot be downloaded")
    void shouldKeepOneErrorRow_whileTheSameFaxCannotBeDownloaded(Long jobId, String fileName) throws Exception {
        FaxConfig config = accountWithUnreadFax(jobId, fileName);
        List<FaxJob> rows = storeFaxRows();
        when(faxProviderClient.downloadFax(any(), any())).thenThrow(new FaxProviderException("FAKE refusal"));

        pollEveryMinute(60);

        // Attempts after 0, 1, 3, 7, 15 and 31 minutes; the seventh would follow at 63.
        assertThat(rows).singleElement().satisfies(row -> {
            assertThat(row.getStatus()).isEqualTo(FaxJob.STATUS.ERROR);
            assertThat(row.getStatusString()).startsWith("Incoming fax download failed.").contains("Attempt 6;");
            assertThat(row.getStamp()).isEqualTo(java.util.Date.from(java.time.Instant.parse("2026-11-01T00:00:00Z")));
        });
        verify(faxProviderClient, times(6)).downloadFax(any(), any());
        verify(faxProviderClient, times(60)).listInboundFaxes(config);
        verify(faxProviderClient, never()).markFaxAsRead(any(), any());

        // It never gives up: after a day the fax is still tried, once an hour.
        pollEveryMinute(24 * 60);
        assertThat(rows).hasSize(1);
        verify(faxProviderClient, times(30)).downloadFax(any(), any());
    }

    @Test
    @DisplayName("should keep one error row while the content of a fax is not a readable PDF")
    void shouldKeepOneErrorRow_whileTheContentIsNotAPdf() throws Exception {
        accountWithUnreadFax(777L, "FAKE-1|777");
        List<FaxJob> rows = storeFaxRows();
        when(faxProviderClient.downloadFax(any(), any())).thenAnswer(call -> {
            FaxJob damaged = new FaxJob();
            damaged.setDocument(java.util.Base64.getEncoder().encodeToString("FAKE, not a PDF".getBytes()));
            return damaged;
        });

        pollEveryMinute(60);

        assertThat(rows).singleElement().satisfies(row -> {
            assertThat(row.getStatus()).isEqualTo(FaxJob.STATUS.ERROR);
            assertThat(row.getStatusString()).startsWith("Incoming fax content validation failed").contains("Attempt 6;");
        });
    }

    @Test
    @DisplayName("should turn the error row into the received fax once the download works")
    void shouldReplaceTheErrorRow_onceTheFaxArrives() throws Exception {
        accountWithUnreadFax(777L, "FAKE-1|777");
        List<FaxJob> rows = storeFaxRows();
        when(faxProviderClient.downloadFax(any(), any())).thenThrow(new FaxProviderException("FAKE refusal"));
        faxImporter.poll();
        now.set(now.get().plusSeconds(60));
        org.mockito.Mockito.doAnswer(call -> {
            FaxJob downloaded = new FaxJob();
            downloaded.setDocument(java.util.Base64.getEncoder().encodeToString(onePagePdf()));
            return downloaded;
        }).when(faxProviderClient).downloadFax(any(), any());
        org.mockito.Mockito.doAnswer(call -> {
            org.springframework.test.util.ReflectionTestUtils.setField((Object) call.getArgument(0), "id", 9);
            return null;
        }).when(providerLabRoutingDao).persist(any());

        try (var documents = org.mockito.Mockito.mockStatic(
                io.github.carlos_emr.carlos.documentManager.EDocUtil.class)) {
            documents.when(() -> io.github.carlos_emr.carlos.documentManager.EDocUtil.addDocumentSQL(any()))
                    .thenReturn("4242");
            faxImporter.poll();
        }

        assertThat(rows).singleElement().satisfies(row -> {
            assertThat(row.getStatus()).isEqualTo(FaxJob.STATUS.RECEIVED);
            assertThat(row.getStatusString()).doesNotContain("Attempt");
            assertThat(row.getFile_name()).endsWith(".pdf");
        });
        verify(faxProviderClient).markFaxAsRead(any(), any());
    }

    @Test
    @DisplayName("should not touch a sent fax or another account's row that shares the provider number")
    void shouldLeaveOtherRowsAlone_whenTheyShareTheProviderNumber() throws Exception {
        accountWithUnreadFax(777L, "FAKE-1|777");
        List<FaxJob> rows = storeFaxRows();
        FaxJob sent = new FaxJob();
        sent.setJobId(777L);
        sent.setFax_line("4165550100");
        sent.setDirection(FaxJob.Direction.OUT);
        sent.setStatus(FaxJob.STATUS.ERROR);
        sent.setStatusString("FAKE busy line");
        faxJobDao.persist(sent);
        FaxJob otherAccount = new FaxJob(sent);
        otherAccount.setDirection(FaxJob.Direction.IN);
        otherAccount.setFax_line("4165550199");
        faxJobDao.persist(otherAccount);
        when(faxProviderClient.downloadFax(any(), any())).thenThrow(new FaxProviderException("FAKE refusal"));

        pollEveryMinute(3);

        assertThat(rows).extracting(FaxJob::getStatusString).hasSize(3)
                .startsWith("FAKE busy line", "FAKE busy line").last(org.assertj.core.api.InstanceOfAssertFactories.STRING)
                .contains("Attempt 2;");
    }

    @Test
    @DisplayName("should keep a row that staff resolved resolved, and add no new one")
    void shouldKeepTheRowResolved_whenStaffClearedIt() throws Exception {
        accountWithUnreadFax(777L, "FAKE-1|777");
        List<FaxJob> rows = storeFaxRows();
        when(faxProviderClient.downloadFax(any(), any())).thenThrow(new FaxProviderException("FAKE refusal"));
        faxImporter.poll();
        rows.getFirst().setStatus(FaxJob.STATUS.RESOLVED);

        now.set(now.get().plusSeconds(60));
        faxImporter.poll();

        assertThat(rows).singleElement().satisfies(row -> {
            assertThat(row.getStatus()).isEqualTo(FaxJob.STATUS.RESOLVED);
            assertThat(row.getStatusString()).contains("Attempt 2;");
        });
    }

    @Test
    @DisplayName("should try a held fax at the next poll after the account was saved, without losing the count")
    void shouldTryAgainAtOnce_afterTheAccountWasSaved() throws Exception {
        accountWithUnreadFax(777L, "FAKE-1|777");
        List<FaxJob> rows = storeFaxRows();
        when(faxProviderClient.downloadFax(any(), any())).thenThrow(new FaxProviderException("FAKE refusal"));
        pollEveryMinute(60);

        faxImporter.resetPollingBackoff(1);
        faxImporter.poll();

        assertThat(rows).singleElement().satisfies(row -> assertThat(row.getStatusString()).contains("Attempt 7;"));
        // The count lives in the row, so the long delay is back at once.
        now.set(now.get().plusSeconds(59 * 60));
        faxImporter.poll();
        verify(faxProviderClient, times(7)).downloadFax(any(), any());
    }

    private static byte[] onePagePdf() throws Exception {
        var output = new java.io.ByteArrayOutputStream();
        var pdf = new org.openpdf.text.Document();
        org.openpdf.text.pdf.PdfWriter.getInstance(pdf, output);
        pdf.open();
        pdf.add(new org.openpdf.text.Paragraph("FAKE fax"));
        pdf.close();
        return output.toByteArray();
    }

    @org.junit.jupiter.api.AfterEach
    void restoreProperties() {
        CarlosProperties properties = CarlosProperties.getInstance();
        if (originalFaxIncomingDir == null) {
            properties.setProperty("FAX_INCOMING_DIR", "");
        } else {
            properties.setProperty("FAX_INCOMING_DIR", originalFaxIncomingDir);
        }
    }

    @Test
    void shouldSkipBothLines_whenActiveDownloadersShareAnInbox() throws Exception {
        var first = createFaxConfig(1, true, true);
        var second = createFaxConfig(2, true, true);
        second.setFaxUser(first.getFaxUser());
        when(faxConfigDao.findAll(null, null)).thenReturn(List.of(first, second));

        faxImporter.poll();

        verify(faxProviderClientFactory, never()).getClient(any());
    }

    @Test
    @DisplayName("should skip inactive configs when polling")
    void shouldSkipInactiveConfigs_whenPolling() throws FaxProviderException {
        // Given: Two configs, both inactive (active=false)
        FaxConfig inactiveConfig1 = createFaxConfig(1, false, true);
        FaxConfig inactiveConfig2 = createFaxConfig(2, false, true);
        when(faxConfigDao.findAll(null, null)).thenReturn(Arrays.asList(inactiveConfig1, inactiveConfig2));

        // When
        faxImporter.poll();

        // Then: No provider client calls should be made
        verify(faxProviderClientFactory, never()).getClient(any());
        verify(faxProviderClient, never()).listInboundFaxes(any());
    }

    @Test
    @DisplayName("should skip configs with download disabled when polling")
    void shouldSkipConfigsWithDownloadDisabled_whenPolling() throws FaxProviderException {
        // Given: Two configs, both active but download=false
        FaxConfig noDownload1 = createFaxConfig(1, true, false);
        FaxConfig noDownload2 = createFaxConfig(2, true, false);
        when(faxConfigDao.findAll(null, null)).thenReturn(Arrays.asList(noDownload1, noDownload2));

        // When
        faxImporter.poll();

        // Then: No provider client calls should be made
        verify(faxProviderClientFactory, never()).getClient(any());
        verify(faxProviderClient, never()).listInboundFaxes(any());
    }

    @Test
    @DisplayName("should continue to next account when provider throws FaxProviderException")
    void shouldContinueNextAccount_whenProviderThrowsFaxProviderException() throws FaxProviderException {
        // Given: Two active configs with download enabled
        FaxConfig failingConfig = createFaxConfig(1, true, true);
        FaxConfig succeedingConfig = createFaxConfig(2, true, true);
        when(faxConfigDao.findAll(null, null)).thenReturn(Arrays.asList(failingConfig, succeedingConfig));

        // First config throws FaxProviderException during getClient
        FaxProviderClient failingClient = mock(FaxProviderClient.class);
        FaxProviderClient succeedingClient = mock(FaxProviderClient.class);
        when(faxProviderClientFactory.getClient(failingConfig)).thenReturn(failingClient);
        when(faxProviderClientFactory.getClient(succeedingConfig)).thenReturn(succeedingClient);

        when(failingClient.listInboundFaxes(failingConfig))
                .thenThrow(new FaxProviderException("SRFax API timeout"));
        when(succeedingClient.listInboundFaxes(succeedingConfig))
                .thenReturn(Collections.emptyList());

        // When
        faxImporter.poll();

        // Then: Second config should still be processed
        verify(faxProviderClientFactory).getClient(failingConfig);
        verify(faxProviderClientFactory).getClient(succeedingConfig);
        verify(succeedingClient).listInboundFaxes(succeedingConfig);
    }

    @Test
    @DisplayName("should continue to next account when RuntimeException occurs")
    void shouldContinueNextAccount_whenRuntimeExceptionOccurs() throws FaxProviderException {
        // Given: Two active configs with download enabled
        FaxConfig crashingConfig = createFaxConfig(1, true, true);
        FaxConfig normalConfig = createFaxConfig(2, true, true);
        when(faxConfigDao.findAll(null, null)).thenReturn(Arrays.asList(crashingConfig, normalConfig));

        // First config throws RuntimeException during getClient
        when(faxProviderClientFactory.getClient(crashingConfig))
                .thenThrow(new RuntimeException("NullPointerException deep in stack"));
        when(faxProviderClientFactory.getClient(normalConfig)).thenReturn(faxProviderClient);
        when(faxProviderClient.listInboundFaxes(normalConfig))
                .thenReturn(Collections.emptyList());

        // When
        faxImporter.poll();

        // Then: Second config should still be processed despite first crashing
        verify(faxProviderClientFactory).getClient(crashingConfig);
        verify(faxProviderClientFactory).getClient(normalConfig);
        verify(faxProviderClient).listInboundFaxes(normalConfig);
    }

    @Test
    @DisplayName("should handle empty config list gracefully")
    void shouldHandleEmptyConfigList_gracefully() throws FaxProviderException {
        // Given: No fax configs at all
        when(faxConfigDao.findAll(null, null)).thenReturn(Collections.emptyList());

        // When
        faxImporter.poll();

        // Then: No errors, no provider client calls
        verify(faxProviderClientFactory, never()).getClient(any());
        verify(faxProviderClient, never()).listInboundFaxes(any());
    }

    @Test
    @DisplayName("should only process active configs with download enabled in mixed list")
    void shouldOnlyProcessActiveDownloadEnabled_inMixedList() throws FaxProviderException {
        // Given: Mix of active/inactive and download-enabled/disabled configs
        FaxConfig inactive = createFaxConfig(1, false, true);
        FaxConfig noDownload = createFaxConfig(2, true, false);
        FaxConfig inactiveNoDownload = createFaxConfig(3, false, false);
        FaxConfig activeWithDownload = createFaxConfig(4, true, true);

        List<FaxConfig> mixedConfigs = Arrays.asList(inactive, noDownload, inactiveNoDownload, activeWithDownload);
        when(faxConfigDao.findAll(null, null)).thenReturn(mixedConfigs);

        when(faxProviderClientFactory.getClient(activeWithDownload)).thenReturn(faxProviderClient);
        when(faxProviderClient.listInboundFaxes(activeWithDownload)).thenReturn(Collections.emptyList());

        // When
        faxImporter.poll();

        // Then: Only the active+download config should be processed
        verify(faxProviderClientFactory, times(1)).getClient(any());
        verify(faxProviderClientFactory).getClient(activeWithDownload);
        verify(faxProviderClient).listInboundFaxes(activeWithDownload);
    }

    @Test
    @DisplayName("should skip account and continue when IllegalStateException occurs from credential decryption")
    void shouldSkipAccountAndContinue_whenIllegalStateExceptionOccurs() throws FaxProviderException {
        // Given: Two active configs with download enabled - first has bad credentials
        FaxConfig badCredConfig = createFaxConfig(1, true, true);
        FaxConfig goodConfig = createFaxConfig(2, true, true);
        when(faxConfigDao.findAll(null, null)).thenReturn(Arrays.asList(badCredConfig, goodConfig));

        // First config: credential decryption fails with IllegalStateException
        when(faxProviderClientFactory.getClient(badCredConfig))
                .thenThrow(new IllegalStateException("Failed to decrypt faxPasswd"));

        // Second config: normal processing
        when(faxProviderClientFactory.getClient(goodConfig)).thenReturn(faxProviderClient);
        when(faxProviderClient.listInboundFaxes(goodConfig)).thenReturn(Collections.emptyList());

        // When
        faxImporter.poll();

        // Then: Second config should still be processed despite first having bad credentials
        verify(faxProviderClientFactory).getClient(badCredConfig);
        verify(faxProviderClientFactory).getClient(goodConfig);
        verify(faxProviderClient).listInboundFaxes(goodConfig);
    }

    @Test
    void shouldBackOffOneAccountAndLogTransitions_whenProviderRemainsUnavailable() throws Exception {
        FaxConfig failing = createFaxConfig(1, true, true);
        FaxConfig healthy = createFaxConfig(2, true, true);
        when(faxConfigDao.findAll(null, null)).thenReturn(List.of(failing, healthy));
        when(faxProviderClientFactory.getClient(any())).thenReturn(faxProviderClient);
        when(faxProviderClient.listInboundFaxes(healthy)).thenReturn(List.of());
        when(faxProviderClient.listInboundFaxes(failing)).thenThrow(
                new FaxProviderException("PRIVATE_PROVIDER_RESPONSE", new java.io.IOException("PRIVATE_CAUSE"), 503));

        try (var logs = io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(FaxImporter.class)) {
            faxImporter.poll();
            var firstFailure = faxImporter.getPollingFailures().get(1).firstFailure();
            for (int attempt = 1; attempt <= 10; attempt++) {
                var state = faxImporter.getPollingFailures().get(1);
                assertThat(state.attempts()).isEqualTo(attempt);
                assertThat(state.firstFailure()).isEqualTo(firstFailure);
                assertThat(state.nextRetry()).isEqualTo(now.get().plusSeconds(
                        60 * Math.min(60, 1L << Math.min(attempt - 1, 6))));
                now.set(state.nextRetry().minusMillis(1));
                faxImporter.poll();
                verify(faxProviderClient, times(attempt)).listInboundFaxes(failing);
                now.set(state.nextRetry());
                faxImporter.poll();
                verify(faxProviderClient, times(attempt + 1)).listInboundFaxes(failing);
            }
            verify(faxProviderClient, times(21)).listInboundFaxes(healthy);
            assertThat(logs.messages().stream().filter(m -> m.contains("Inbound fax polling failed"))).hasSize(1);
            assertThat(logs.messages().toString()).doesNotContain("PRIVATE_");
            assertThat(logs.events()).allMatch(e -> e.getThrown() == null);

            org.mockito.Mockito.doReturn(List.of()).when(faxProviderClient).listInboundFaxes(failing);
            now.set(faxImporter.getPollingFailures().get(1).nextRetry());
            faxImporter.poll();
            faxImporter.poll();
            assertThat(faxImporter.getPollingFailures()).isEmpty();
            assertThat(logs.messages().stream().filter(m -> m.contains("Inbound fax polling recovered"))).hasSize(1);

            when(faxProviderClient.listInboundFaxes(failing)).thenThrow(new FaxProviderException("unavailable again"));
            faxImporter.poll();
            assertThat(faxImporter.getPollingFailures().get(1).attempts()).isEqualTo(1);
            assertThat(faxImporter.getPollingFailures().get(1).nextRetry()).isEqualTo(now.get().plusSeconds(60));
            assertThat(logs.messages().stream().filter(m -> m.contains("Inbound fax polling failed"))).hasSize(2);
            assertThat(logs.messages()).anyMatch(m -> m.contains("HTTP n/a"));
            assertThat(logs.messages()).noneMatch(m -> m.contains("HTTP 0"));
        }
    }

    @Test
    void shouldDiscardBackoff_whenAccountIsDisabledOrRemoved() throws Exception {
        FaxConfig config = createFaxConfig(1, true, true);
        when(faxConfigDao.findAll(null, null)).thenReturn(List.of(config));
        when(faxProviderClientFactory.getClient(config)).thenReturn(faxProviderClient);
        when(faxProviderClient.listInboundFaxes(config)).thenThrow(new FaxProviderException("unavailable"));
        faxImporter.poll();
        assertThat(faxImporter.getPollingFailures()).containsKey(1);
        config.setDownload(false);
        faxImporter.poll();
        assertThat(faxImporter.getPollingFailures()).isEmpty();
        config.setDownload(true);
        faxImporter.poll();
        assertThat(faxImporter.getPollingFailures()).containsKey(1);
        config.setActive(false);
        faxImporter.poll();
        assertThat(faxImporter.getPollingFailures()).isEmpty();
        config.setActive(true);
        faxImporter.poll();
        when(faxConfigDao.findAll(null, null)).thenReturn(List.of());
        faxImporter.poll();
        assertThat(faxImporter.getPollingFailures()).isEmpty();
    }

    @Test
    void shouldBackOffAndKeepPendingImportsRunning_whenClientCreationFails() throws Exception {
        FaxConfig config = createFaxConfig(1, true, true);
        when(faxConfigDao.findAll(null, null)).thenReturn(List.of(config));
        when(faxProviderClientFactory.getClient(config)).thenThrow(new IllegalStateException("PRIVATE_CREDENTIAL"));
        try (var logs = io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(FaxImporter.class)) {
            faxImporter.poll();
            java.nio.file.Path accountDir = java.nio.file.Files.createDirectories(faxIncomingDir.resolve("1"));
            java.nio.file.Files.writeString(accountDir.resolve("pending.pdf"), "invalid PDF");
            faxImporter.poll();
            verify(faxProviderClientFactory).getClient(config);
            assertThat(logs.messages()).anyMatch(m -> m.contains("Retrying import of pending fax"));
            assertThat(logs.messages().toString()).doesNotContain("PRIVATE_CREDENTIAL");
            assertThat(logs.messages()).anyMatch(m -> m.contains("HTTP n/a"));
            assertThat(logs.messages()).noneMatch(m -> m.contains("HTTP 0"));
        }
    }

    @Test
    void shouldKeepAccountPollingAndReportRecovery_whenOneDocumentHasALocalFailure() throws Exception {
        FaxConfig config = createFaxConfig(1, true, true);
        FaxJob document = new FaxJob();
        document.setJobId(123L);
        when(faxConfigDao.findAll(null, null)).thenReturn(List.of(config));
        when(faxProviderClientFactory.getClient(config)).thenReturn(faxProviderClient);
        when(faxProviderClient.listInboundFaxes(config)).thenThrow(new FaxProviderException("unavailable"));
        faxImporter.poll();
        now.set(faxImporter.getPollingFailures().get(1).nextRetry());
        org.mockito.Mockito.doReturn(List.of(document)).when(faxProviderClient).listInboundFaxes(config);
        when(faxJobDao.findByProviderJobId(123L)).thenThrow(new IllegalStateException("PRIVATE_DATABASE_FAILURE"));
        try (var logs = io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(FaxImporter.class)) {
            faxImporter.poll();
            assertThat(faxImporter.getPollingFailures()).isEmpty();
            faxImporter.poll();
            verify(faxProviderClient, times(3)).listInboundFaxes(config);
            assertThat(logs.messages().stream().filter(m -> m.contains("Inbound fax polling recovered"))).hasSize(1);
            assertThat(logs.messages().toString()).doesNotContain("PRIVATE_DATABASE_FAILURE");
        }
    }

    @Test
    void shouldReportTheInitialOutageAtError_withoutLoggingEveryScheduledPoll() throws Exception {
        FaxConfig config = createFaxConfig(1, true, true);
        when(faxConfigDao.findAll(null, null)).thenReturn(List.of(config));
        when(faxProviderClientFactory.getClient(config)).thenReturn(faxProviderClient);
        when(faxProviderClient.listInboundFaxes(config)).thenThrow(
                new FaxProviderException("PRIVATE_PROVIDER_RESPONSE", new java.io.IOException("PRIVATE_CAUSE"), 503));
        try (var logs = io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(FaxImporter.class)) {
            faxImporter.poll();
            faxImporter.poll();
            verify(faxProviderClient).listInboundFaxes(config);
            assertThat(logs.events().stream().filter(event -> event.getLevel() == org.apache.logging.log4j.Level.ERROR))
                    .singleElement().satisfies(event -> assertThat(event.getMessage().getFormattedMessage())
                            .contains("Inbound fax polling failed", "HTTP 503"));
            assertThat(logs.messages().toString()).doesNotContain("PRIVATE_");
            assertThat(logs.events()).allMatch(event -> event.getThrown() == null);
        }
    }

    @Test
    void shouldReportHourlyOutages_withConsecutiveCountsAndOneInitialError() throws Exception {
        FaxConfig config = createFaxConfig(1, true, true);
        when(faxConfigDao.findAll(null, null)).thenReturn(List.of(config));
        when(faxProviderClientFactory.getClient(config)).thenReturn(faxProviderClient);
        when(faxProviderClient.listInboundFaxes(config)).thenThrow(new FaxProviderException("PRIVATE_PROVIDER_RESPONSE"));
        try (var logs = io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(FaxImporter.class)) {
            for (int attempt = 1; attempt <= 9; attempt++) {
                faxImporter.poll();
                now.set(faxImporter.getPollingFailures().get(1).nextRetry());
            }
            verify(faxProviderClient, times(9)).listInboundFaxes(config);
            assertThat(logs.events().stream().filter(event -> event.getLevel() == org.apache.logging.log4j.Level.ERROR))
                    .hasSize(1);
            var hourly = logs.events().stream().filter(event -> event.getLevel() == org.apache.logging.log4j.Level.WARN)
                    .map(event -> event.getMessage().getFormattedMessage()).toList();
            assertThat(hourly).hasSize(2);
            assertThat(hourly.get(0)).contains("8 consecutive", "one hour");
            assertThat(hourly.get(1)).contains("9 consecutive", "one hour");
            assertThat(logs.messages().toString()).doesNotContain("PRIVATE_");
            assertThat(logs.events()).allMatch(event -> event.getThrown() == null);
        }
    }

    @Test
    void shouldContinueOtherAccounts_whenFailureStateWasDiscardedDuringPoll() throws Exception {
        FaxConfig stale = createFaxConfig(1, true, true);
        FaxConfig healthy = createFaxConfig(2, true, true);
        when(faxConfigDao.findAll(null, null)).thenReturn(List.of(stale, healthy));
        var backoff = mock(FaxPollBackoff.class);
        org.springframework.test.util.ReflectionTestUtils.setField(faxImporter, "pollBackoff", backoff);
        when(backoff.isDue(any(), anyLong())).thenReturn(true);
        when(backoff.isCurrent(any(), anyLong())).thenReturn(true);
        when(backoff.snapshot()).thenReturn(java.util.Map.of());
        when(faxProviderClientFactory.getClient(stale)).thenThrow(new IllegalStateException("PRIVATE_STALE_FAILURE"));
        when(faxProviderClientFactory.getClient(healthy)).thenReturn(faxProviderClient);
        when(faxProviderClient.listInboundFaxes(healthy)).thenReturn(List.of());
        try (var logs = io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(FaxImporter.class)) {
            faxImporter.poll();
            verify(faxProviderClient).listInboundFaxes(healthy);
            assertThat(logs.messages()).noneMatch(message -> message.contains("Inbound fax polling"));
            assertThat(logs.messages().toString()).doesNotContain("PRIVATE_");
        }
    }

    // -- helper methods --

    /**
     * Creates a FaxConfig with the specified active and download flags.
     *
     * @param id config identifier
     * @param active whether the config is active
     * @param download whether download is enabled
     * @return configured FaxConfig instance
     */
    private FaxConfig createFaxConfig(int id, boolean active, boolean download) {
        FaxConfig config = new FaxConfig();
        config.setId(id);
        config.setActive(active);
        config.setDownload(download);
        config.setFaxUser("user-" + id);
        config.setProviderType(FaxConfig.ProviderType.SRFAX);
        config.setQueue(1);
        return config;
    }
    @Test
    void shouldRetryOnlyTheResetAccount_atTheNextPollWithoutWaitingForItsOldDeadline() throws Exception {
        FaxConfig first = createFaxConfig(1, true, true);
        FaxConfig second = createFaxConfig(2, true, true);
        when(faxConfigDao.findAll(null, null)).thenReturn(List.of(first, second));
        when(faxProviderClientFactory.getClient(any())).thenReturn(faxProviderClient);
        when(faxProviderClient.listInboundFaxes(any())).thenThrow(new FaxProviderException("FAKE unavailable"));
        for (int attempt = 0; attempt < 7; attempt++) {
            faxImporter.poll();
            if (attempt < 6) now.set(faxImporter.getPollingFailures().get(1).nextRetry());
        }
        var secondFailure = faxImporter.getPollingFailures().get(2);
        assertThat(secondFailure.nextRetry()).isEqualTo(now.get().plusSeconds(3600));
        faxImporter.resetPollingBackoff(1);
        org.mockito.Mockito.doReturn(List.of()).when(faxProviderClient).listInboundFaxes(first);
        faxImporter.poll();
        verify(faxProviderClient, times(8)).listInboundFaxes(first);
        verify(faxProviderClient, times(7)).listInboundFaxes(second);
        assertThat(faxImporter.getPollingFailures()).containsOnlyKeys(2);
        assertThat(faxImporter.getPollingFailures().get(2)).isEqualTo(secondFailure);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"configurationRead", "clientSetup", "providerRequest"})
    void shouldDiscardTheStalePoll_afterConfigurationReset(String resetDuring) throws Exception {
        FaxConfig config = createFaxConfig(1, true, true);
        FaxConfig other = createFaxConfig(2, true, true);
        FaxJob staleFax = mock(FaxJob.class);
        var firstRead = new AtomicBoolean(true);
        when(faxConfigDao.findAll(null, null)).thenAnswer(call -> {
            if (firstRead.getAndSet(false) && resetDuring.equals("configurationRead")) {
                faxImporter.resetPollingBackoff(1);
            }
            return List.of(config, other);
        });
        when(faxProviderClientFactory.getClient(other)).thenReturn(faxProviderClient);
        when(faxProviderClient.listInboundFaxes(other)).thenReturn(List.of());
        var firstSetup = new AtomicBoolean(true);
        when(faxProviderClientFactory.getClient(config)).thenAnswer(call -> {
            if (firstSetup.getAndSet(false) && resetDuring.equals("clientSetup")) {
                faxImporter.resetPollingBackoff(1);
            }
            return faxProviderClient;
        });
        var firstRequest = new AtomicBoolean(true);
        when(faxProviderClient.listInboundFaxes(config)).thenAnswer(call -> {
            if (firstRequest.getAndSet(false) && resetDuring.equals("providerRequest")) {
                faxImporter.resetPollingBackoff(1);
                return List.of(staleFax);
            }
            return List.of();
        });

        faxImporter.poll();

        verify(faxProviderClientFactory, times(resetDuring.equals("configurationRead") ? 0 : 1)).getClient(config);
        verify(faxProviderClient, times(resetDuring.equals("providerRequest") ? 1 : 0)).listInboundFaxes(config);
        verify(faxProviderClient).listInboundFaxes(other);
        verifyNoInteractions(staleFax);
        assertThat(faxImporter.getPollingFailures()).isEmpty();

        faxImporter.poll();

        verify(faxProviderClientFactory, times(resetDuring.equals("configurationRead") ? 1 : 2)).getClient(config);
        verify(faxProviderClient, times(resetDuring.equals("providerRequest") ? 2 : 1)).listInboundFaxes(config);
        verify(faxProviderClient, times(2)).listInboundFaxes(other);
        assertThat(faxImporter.getPollingFailures()).isEmpty();
    }

    @Test
    void shouldIgnoreAClosedProbe() throws Exception {
        FaxConfig config = createFaxConfig(1, true, true);
        when(faxConfigDao.findAll(null, null)).thenReturn(List.of(config));
        when(faxProviderClientFactory.getClient(config)).thenThrow(new FaxProviderException("FAKE unavailable"));
        var probe = faxImporter.beginPollingBackoffProbe(1);
        probe.close();
        probe.close();
        faxImporter.poll();
        var failure = faxImporter.getPollingFailures().get(1);

        probe.resetIfCurrent();

        assertThat(failure).isNotNull();
        assertThat(faxImporter.getPollingFailures().get(1)).isEqualTo(failure);
    }

    @Test
    void shouldNotWaitForAnInflightRequest_orLetItsLaterFailureRestoreBackoff() throws Exception {
        FaxConfig config = createFaxConfig(1, true, true);
        when(faxConfigDao.findAll(null, null)).thenReturn(List.of(config));
        when(faxProviderClientFactory.getClient(config)).thenReturn(faxProviderClient);
        var entered = new java.util.concurrent.CountDownLatch(1);
        var finish = new java.util.concurrent.CountDownLatch(1);
        when(faxProviderClient.listInboundFaxes(config)).thenAnswer(call -> {
            entered.countDown();
            if (!finish.await(5, java.util.concurrent.TimeUnit.SECONDS)) throw new AssertionError("Old request was not released");
            throw new FaxProviderException("FAKE old request failure");
        });
        var worker = java.util.concurrent.Executors.newSingleThreadExecutor();
        try {
            var oldPoll = worker.submit(faxImporter::poll);
            try {
                assertThat(entered.await(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
                faxImporter.resetPollingBackoff(1);
                assertThat(oldPoll.isDone()).isFalse();
            } finally {
                finish.countDown();
            }
            oldPoll.get(5, java.util.concurrent.TimeUnit.SECONDS);
            assertThat(faxImporter.getPollingFailures()).isEmpty();
            org.mockito.Mockito.doReturn(List.of()).when(faxProviderClient).listInboundFaxes(config);
            faxImporter.poll();
            verify(faxProviderClient, times(2)).listInboundFaxes(config);
        } finally {
            finish.countDown();
            worker.shutdownNow();
            assertThat(worker.awaitTermination(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    void shouldPreserveRetiredInbox_whenAnEligibleAccountIsPolled() throws Exception {
        FaxConfig retired = createFaxConfig(31, true, true);
        retired.setProviderType(null);
        retired.setFaxNumber("4165550100");
        FaxConfig active = createFaxConfig(32, true, true);
        active.setFaxNumber("4165550101");
        List<FaxConfig> accounts = List.of(retired, active);
        when(faxConfigDao.findAll(null, null)).thenReturn(accounts);
        when(faxProviderClientFactory.getClient(active)).thenReturn(faxProviderClient);
        var dir = java.nio.file.Files.createDirectory(faxIncomingDir.resolve("31"));
        var pending = java.nio.file.Files.writeString(dir.resolve("pending.PdF"), "owned test file");
        java.nio.file.Files.writeString(dir.resolve("fax-tmp-incomplete.pdf"), "incomplete");
        Files.writeString(dir.resolve("notes.txt"), "unrelated");

        faxImporter.poll();

        verify(faxProviderClient).listInboundFaxes(active);
        verify(faxProviderClientFactory, never()).getClient(retired);
        org.mockito.Mockito.verifyNoInteractions(faxJobDao, queueDocumentLinkDao);
        assertThat(java.nio.file.Files.readString(pending)).isEqualTo("owned test file");
        var counts = new FaxJobDao.BlockedWork(1, 2, 3, 0);
        when(faxJobDao.countBlockedWork(retired.getFaxNumber())).thenReturn(counts);
        assertThat(faxImporter.blockedAccounts(accounts))
                .containsExactly(new FaxImporter.BlockedAccount(31, counts, 1L));
    }

    @Test
    void shouldDistinguishAnEmptyInboxFromMissingStorage_whenListingPendingImports() throws Exception {
        var retired = new FaxConfig();
        retired.setId(31);
        retired.setFaxNumber("4165550100");
        var uninitialized = new FaxImporter(faxConfigDao, faxJobDao, queueDocumentLinkDao,
                providerLabRoutingDao, faxProviderClientFactory, faxIncomingDir.toString());
        assertThat(uninitialized.listPendingIncomingFaxes().complete()).isFalse();
        assertThat(uninitialized.blockedAccounts(List.of(retired)).getFirst().pendingFiles()).isNull();
        assertThat(faxImporter.listPendingIncomingFaxes()).isEqualTo(new FaxImporter.PendingInbox(List.of(), true));
        assertThat(faxImporter.blockedAccounts(List.of(retired)).getFirst().pendingFiles()).isZero();

        Files.delete(faxIncomingDir);
        assertThat(faxImporter.listPendingIncomingFaxes().complete()).isFalse();
        assertThat(faxImporter.blockedAccounts(List.of(retired)).getFirst().pendingFiles()).isNull();
    }

    @Test
    void shouldReportUnavailableForBothViews_whenAnAccountFolderIsADanglingLink() throws Exception {
        var account = new FaxConfig();
        account.setId(31);
        Files.createSymbolicLink(faxIncomingDir.resolve("31"), faxIncomingDir.resolve("missing"));
        assertThat(faxImporter.blockedAccounts(List.of(account)).getFirst().pendingFiles()).isNull();
        assertThat(faxImporter.listPendingIncomingFaxes().complete()).isFalse();
    }

    @Test
    void shouldKeepRetiredAccountsVisible_whenOnlyTheLegacyEndpointRemains() {
        var retired = new FaxConfig();
        retired.setId(31);
        retired.setFaxNumber(null);
        retired.setUrl("https://retired.invalid");
        assertThat(faxImporter.blockedAccounts(List.of(retired)).getFirst().pendingFiles()).isZero();
    }

    @Test
    void shouldKeepReadableFilesWithoutClaimingAnAccurateTotal_whenAnAccountFolderCannotBeScanned() throws Exception {
        var readable = Files.createDirectory(faxIncomingDir.resolve("31"));
        Files.writeString(readable.resolve("pending.pdf"), "test file");
        Files.writeString(readable.resolve("fax-tmp-incomplete.pdf"), "incomplete");
        Files.createDirectory(faxIncomingDir.resolve("unrelated"));
        assertThat(faxImporter.listPendingIncomingFaxes().complete()).isTrue();

        var unavailable = Files.createDirectory(faxIncomingDir.resolve("32"));
        try (var files = org.mockito.Mockito.mockStatic(Files.class, call -> {
            if ("newDirectoryStream".equals(call.getMethod().getName()) && unavailable.equals(call.getArgument(0))) {
                throw new java.nio.file.AccessDeniedException("test folder");
            }
            return call.callRealMethod();
        })) {
            var inbox = faxImporter.listPendingIncomingFaxes();
            assertThat(inbox.complete()).isFalse();
            assertThat(inbox.files()).singleElement().satisfies(file ->
                    assertThat(file).containsEntry("fileName", "pending.pdf").containsEntry("configId", "31"));
            var retired = new FaxConfig();
            retired.setId(32);
            assertThat(faxImporter.blockedAccounts(List.of(retired)).getFirst().pendingFiles()).isNull();
        }
    }

    @Test
    void shouldReportUnavailableInsteadOfZero_whenTheRetiredInboxCannotBeRead() throws Exception {
        FaxConfig retired = createFaxConfig(11, false, false);
        retired.setProviderType(FaxConfig.ProviderType.MIDDLEWARE);
        java.nio.file.Files.writeString(faxIncomingDir.resolve("11"), "not a directory");
        assertThat(faxImporter.blockedAccounts(List.of(retired)).getFirst().pendingFiles()).isNull();
        assertThat(faxImporter.listPendingIncomingFaxes().complete()).isFalse();
        FaxConfig seed = new FaxConfig();
        seed.setId(1);
        assertThat(faxImporter.blockedAccounts(List.of(seed))).isEmpty();
    }

    @Test
    void shouldKeepReadableFilesAndHideBothCounts_whenAPdfIsNotARegularFile() throws Exception {
        var directory = Files.createDirectory(faxIncomingDir.resolve("12"));
        var readable = Files.writeString(directory.resolve("pending.pdf"), "test document");
        Files.createDirectory(directory.resolve("invalid.pdf"));
        Files.createSymbolicLink(directory.resolve("alias.pdf"), readable);
        var retired = createFaxConfig(12, false, false);
        retired.setProviderType(FaxConfig.ProviderType.MIDDLEWARE);
        assertThat(faxImporter.blockedAccounts(List.of(retired)).getFirst().pendingFiles()).isNull();
        var inbox = faxImporter.listPendingIncomingFaxes();
        assertThat(inbox.complete()).isFalse();
        assertThat(inbox.files()).singleElement().satisfies(entry -> {
            assertThat(entry).containsEntry("configId", "12").containsEntry("fileName", "pending.pdf")
                    .containsEntry("sizeBytes", 13L);
            assertThat((Long) entry.get("lastModifiedMs")).isPositive();
        });
    }

    @Test
    void shouldRetainOtherFilesWithoutATotal_whenPendingMetadataCannotBeRead() throws Exception {
        var directory = Files.createDirectory(faxIncomingDir.resolve("31"));
        Files.writeString(directory.resolve("pending.pdf"), "test document");
        var unavailable = Files.writeString(directory.resolve("unavailable.pdf"), "test document");
        var retired = new FaxConfig();
        retired.setId(31);
        try (var files = org.mockito.Mockito.mockStatic(Files.class, call -> {
            if ("readAttributes".equals(call.getMethod().getName()) && unavailable.equals(call.getArgument(0))) {
                throw new java.nio.file.AccessDeniedException("test document");
            }
            return call.callRealMethod();
        })) {
            var inbox = faxImporter.listPendingIncomingFaxes();
            assertThat(inbox.complete()).isFalse();
            assertThat(inbox.files()).singleElement().satisfies(entry ->
                    assertThat(entry).containsEntry("fileName", "pending.pdf"));
            assertThat(faxImporter.blockedAccounts(List.of(retired)).getFirst().pendingFiles()).isNull();
        }
    }

    @Test
    void shouldReportEveryNonemptyRetiredAccount_evenWithoutAFaxNumber() throws Exception {
        FaxConfig named = new FaxConfig();
        named.setId(13);
        named.setFaxNumber(null);
        named.setFaxUser("retired");
        FaxConfig configured = new FaxConfig();
        configured.setId(14);
        configured.setUrl("https://example.invalid");
        FaxConfig withFile = new FaxConfig();
        withFile.setId(15);
        var directory = java.nio.file.Files.createDirectory(faxIncomingDir.resolve("15"));
        java.nio.file.Files.writeString(directory.resolve("pending.pdf"), "test document");
        var report = faxImporter.blockedAccounts(List.of(named, configured, withFile));
        assertThat(report).extracting(FaxImporter.BlockedAccount::accountId).containsExactly(13, 14, 15);
        assertThat(report).extracting(FaxImporter.BlockedAccount::pendingFiles).containsExactly(0L, 0L, 1L);
    }

    @Test
    void shouldReportTheSharedQueueForBothOwners_whenAnInactiveRetiredLineBlocksAnActiveAccount() {
        FaxConfig retired = createFaxConfig(21, false, false);
        retired.setProviderType(FaxConfig.ProviderType.MIDDLEWARE);
        retired.setFaxNumber("4165550100");
        FaxConfig active = createFaxConfig(22, true, true);
        active.setFaxNumber("4165550100");
        var counts = new FaxJobDao.BlockedWork(2, 1, 0, 0);
        when(faxJobDao.countBlockedWork("4165550100")).thenReturn(counts);

        assertThat(faxImporter.blockedAccounts(List.of(retired, active))).containsExactly(
                new FaxImporter.BlockedAccount(21, counts, 0L),
                new FaxImporter.BlockedAccount(22, counts, 0L));
        verifyNoInteractions(faxProviderClientFactory);
    }
}
