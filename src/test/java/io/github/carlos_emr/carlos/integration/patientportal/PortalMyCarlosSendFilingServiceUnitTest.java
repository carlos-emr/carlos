/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosInboundSendDao.Send;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosInboundSendDao.SendFile;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosSendFilingService.Outcome;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.SecureRandom;
import java.security.Signature;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

/**
 * The upload-sync filing step with mocked DAOs, a recording document store, real quarantine and document
 * directories, and a real clinic signature. Outside a Spring transaction the filer's rollback hook does
 * nothing, so a copy whose rows were added stays here; the step's own clean-up is what these tests check.
 */
@Tag("unit")
@Tag("patient-portal")
class PortalMyCarlosSendFilingServiceUnitTest {
    private static final KeyPair CLINIC_PAIR = PortalMyCarlosKeyTestFixtures.pair();
    private static final String CLINIC = "clinic-FAKE0001";
    private static final String RECIPIENT = "rcp-FAKE0001aaaaaaaaaaaa";
    private static final String DEVICE_KID = "FAKEdevicekeyidFAKEdevicekeyidFAKEdevicekey";
    private static final String HEAD = "ab".repeat(32);
    private static final String PROVIDER = "999998";
    private static final long NOW = 1_792_451_000L;
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n', 'F', 'A', 'K', 'E'};

    @TempDir
    Path dir;

    private final String messageId = UUID.randomUUID().toString();
    private final PortalMyCarlosInboundSendDao sends = mock(PortalMyCarlosInboundSendDao.class);
    private final PortalUploadRequestDao requests = mock(PortalUploadRequestDao.class);
    private final List<EDoc> added = new ArrayList<>();
    private final List<String> routedTo = new ArrayList<>();
    private final List<String> audited = new ArrayList<>();
    private final PortalMyCarlosSendFilingService.Audit audit = (demographicNo, documentNos) -> {
        assertThat(this.inside).as("audited after the commit").isFalse();
        audited.add(demographicNo + " " + documentNos);
    };
    private File documents;
    private PortalMyCarlosSendQuarantine quarantine;
    private Send current;
    private List<SendFile> files;
    private Optional<String> recipient;
    private boolean enabled;
    private boolean inside;
    private int failOnDocument;

    private final PortalMyCarlosSendFiler.Documents store = (document, providerNo) -> {
        assertThat(inside).as("documents are added inside the transaction").isTrue();
        if (added.size() + 1 == failOnDocument) {
            throw new IOException("FAKE document store fault");
        }
        added.add(document);
        routedTo.add(providerNo);
        return 4100 + added.size();
    };

    private final PortalMyCarlosSendCollectionService.Transactions transactions =
            new PortalMyCarlosSendCollectionService.Transactions() {
                @Override
                public <T> T inTransaction(Supplier<T> work) {
                    assertThat(inside).isFalse();
                    inside = true;
                    try {
                        return work.get();
                    } finally {
                        inside = false;
                    }
                }
            };

    @BeforeEach
    void setUp() throws Exception {
        documents = Files.createDirectories(dir.resolve("documents")).toFile();
        quarantine = new PortalMyCarlosSendQuarantine(dir.resolve("quarantine").toFile(), documents);
        current = send(19L, 2);
        files = new ArrayList<>(List.of(file(0, "FAKE scan 0.png"), file(1, "FAKE scan 1.png")));
        recipient = Optional.of(RECIPIENT);
        enabled = true;
        when(sends.cleanForFilingForUpdate(CLINIC, PortalMyCarlosSendFilingService.BATCH))
                .thenAnswer(call -> List.of(current));
        when(sends.findForUpdate(CLINIC, DEVICE_KID, messageId, HEAD)).thenAnswer(call -> {
            assertThat(inside).isTrue();
            return Optional.of(current);
        });
        when(sends.filesForUpdate(41)).thenAnswer(call -> {
            assertThat(inside).isTrue();
            return List.copyOf(files);
        });
        request(PortalUploadRequestDao.OPEN, 7);
    }

    private Send send(Long requestId, int fileCount) {
        return new Send(41, CLINIC, DEVICE_KID, messageId, HEAD, requestId, 7, 3, PortalMyCarlosInboundSendDao.CLEAN,
                null, fileCount, 3500, null, null, NOW - 600, NOW + 3600, NOW - 500, null, null, null, 8);
    }

    private SendFile file(int ordinal, String description) throws IOException {
        String token = quarantine.store(new ByteArrayInputStream(PNG), PNG.length);
        return new SendFile(100 + ordinal, 41, ordinal, UUID.randomUUID().toString(), "image/png", description,
                PNG.length, new byte[32], PortalMyCarlosInboundSendDao.CLEAN, "clamd", NOW - 100, token, null);
    }

    private void request(String state, int demographicNo) {
        request(state, demographicNo, PROVIDER);
    }

    private void request(String state, int demographicNo, String providerNo) {
        // doAnswer: re-stubbing through when(...) would call the earlier answer, outside a transaction.
        org.mockito.Mockito.doAnswer(call -> {
            assertThat(inside).isTrue();
            return Optional.of(new PortalUploadRequestDao.Row(19, CLINIC, "FAKErequestrefFAKEref0", demographicNo,
                    RECIPIENT, providerNo, "FAKE need", "FAKE why", 5, 10_000_000, NOW - 3600, NOW + 86_400, "kid-FAKE",
                    "FAKE.signed", new byte[32], state, null, PROVIDER, NOW - 3600, 4));
        }).when(requests).findByIdForUpdate(CLINIC, 19);
    }

    private static PortalMyCarlosSendCompactComposer signer() {
        return new PortalMyCarlosSendCompactComposer(PortalMyCarlosKeyTestFixtures.key(CLINIC_PAIR), (bytes, kid) -> {
            try {
                Signature signature = Signature.getInstance("SHA256withECDSAinP1363Format");
                signature.initSign(CLINIC_PAIR.getPrivate());
                signature.update(bytes);
                return signature.sign();
            } catch (Exception failure) {
                throw new IOException("FAKE signing failed", failure);
            }
        });
    }

    private Map<Outcome, Integer> run() {
        return new PortalMyCarlosSendFilingService(CLINIC, sends, requests, transactions, quarantine, documents, store,
                audit, kid -> {
                    assertThat(kid).isEqualTo(DEVICE_KID);
                    return recipient;
                }, signer(), () -> enabled, () -> NOW, () -> "2026-12-16", new SecureRandom()).runOnce();
    }

    private long count(Path folder) throws IOException {
        try (Stream<Path> listed = Files.list(folder)) {
            return listed.count();
        }
    }

    private List<String> documentFiles() {
        String[] names = documents.list();
        Arrays.sort(names);
        return List.of(names);
    }

    private String copyName(int ordinal) {
        return "mycarlos-" + files.get(ordinal).attachmentId() + ".png";
    }

    private void assertNothingFinished() {
        verify(sends, never()).finish(any(), anyString(), any(), any(), any(), anyLong(), any(), any());
        verify(requests, never()).closeOpen(any(), anyString(), anyLong());
        assertThat(audited).as("nothing filed, nothing audited").isEmpty();
    }

    @Test
    @DisplayName("should file each clean file to the requesting provider and finish the message as filed")
    void shouldFileTheMessage_toTheRequestingProvider() throws Exception {
        assertThat(run()).containsExactly(Map.entry(Outcome.FILED, 1));

        assertThat(added).extracting(EDoc::getDescription).containsExactly("FAKE scan 0.png", "FAKE scan 1.png");
        assertThat(added).extracting(EDoc::getModuleId).containsOnly("7");
        assertThat(added).extracting(EDoc::getObservationDate).containsOnly("2026-12-16");
        assertThat(routedTo).containsExactly(PROVIDER, PROVIDER);
        verify(sends).fileFiled(files.get(0), 4101);
        verify(sends).fileFiled(files.get(1), 4102);

        ArgumentCaptor<byte[]> ack = ArgumentCaptor.forClass(byte[].class);
        ArgumentCaptor<byte[]> sha = ArgumentCaptor.forClass(byte[].class);
        verify(sends).finish(eq(current), eq(PortalMyCarlosInboundSendDao.FILED), eq(null), eq(PROVIDER), eq(null),
                eq(NOW), sha.capture(), ack.capture());
        assertThat(sha.getValue()).isEqualTo(PortalMyCarlosSendChain.sha256(ack.getValue()));
        String compact = new String(ack.getValue(), StandardCharsets.US_ASCII);
        Map<?, ?> claims = (Map<?, ?>) PortalMyCarlosSendJson.parseCompactPayload(compact.split("\\.")[0]).value();
        assertThat(PortalMyCarlosSendAck.check(claims)).isNull();
        assertThat(claims.get("state")).isEqualTo("filed");
        assertThat(claims.get("scan")).isEqualTo("clean");
        assertThat(claims.get("message_id")).isEqualTo(messageId);
        assertThat(claims.get("recipient_id")).isEqualTo(RECIPIENT);
        assertThat(claims.get("chain_head")).isEqualTo(HEAD);
        assertThat(claims.get("at")).isEqualTo(NOW);

        ArgumentCaptor<PortalUploadRequestDao.Row> closed = ArgumentCaptor.forClass(PortalUploadRequestDao.Row.class);
        verify(requests).closeOpen(closed.capture(), eq(PortalUploadRequestDao.ANSWERED), eq(NOW));
        assertThat(closed.getValue().id()).isEqualTo(19);
        assertThat(documentFiles()).containsExactlyInAnyOrder(copyName(0), copyName(1));
        assertThat(count(dir.resolve("quarantine"))).as("the quarantine copies are gone").isZero();
        assertThat(audited).as("one entry for the patient and both documents").containsExactly("7 [4101, 4102]");
    }

    @Test
    @DisplayName("should keep a filing whose audit write fails")
    void shouldKeepTheFiling_whenTheAuditFails() {
        Map<Outcome, Integer> outcome = new PortalMyCarlosSendFilingService(CLINIC, sends, requests, transactions,
                quarantine, documents, store, (demographicNo, documentNos) -> {
                    throw new IllegalStateException("FAKE audit fault");
                }, kid -> recipient, signer(), () -> enabled, () -> NOW, () -> "2026-12-16",
                new SecureRandom()).runOnce();

        assertThat(outcome).containsExactly(Map.entry(Outcome.FILED, 1));
        verify(sends).finish(any(), eq(PortalMyCarlosInboundSendDao.FILED), any(), any(), any(), anyLong(), any(),
                any());
    }

    @Test
    @DisplayName("should still file an answer to a request closed meanwhile, leaving the request as it is")
    void shouldFile_whenTheRequestIsNoLongerOpen() {
        request(PortalUploadRequestDao.WITHDRAWN, 7);

        assertThat(run()).containsExactly(Map.entry(Outcome.FILED, 1));
        verify(requests, never()).closeOpen(any(), anyString(), anyLong());
    }

    @Test
    @DisplayName("should file a file whose name was not kept under the fixed description")
    void shouldFileAnUnnamedFile_underTheFixedDescription() throws Exception {
        files.set(1, file(1, null));

        run();

        assertThat(added).extracting(EDoc::getDescription)
                .containsExactly("FAKE scan 0.png", PortalMyCarlosSendFiler.UNNAMED);
    }

    @Test
    @DisplayName("should leave any-time messages and messages of words alone for the steps not built yet")
    void shouldLeaveTheNamedGaps_unfiled() throws Exception {
        current = send(null, 2);
        assertThat(run()).containsExactly(Map.entry(Outcome.WAITING_FOR_QUEUE, 1));
        current = send(19L, 0);
        assertThat(run()).containsExactly(Map.entry(Outcome.WAITING_FOR_NOTE, 1));

        assertThat(added).isEmpty();
        verify(sends, never()).filesForUpdate(anyLong());
        assertNothingFinished();
        assertThat(count(dir.resolve("quarantine"))).isEqualTo(2);
    }

    @Test
    @DisplayName("should file nothing for another patient's request, a file not clean or a missing file row")
    void shouldFileNothing_whenTheRowsDoNotMatch() throws Exception {
        request(PortalUploadRequestDao.OPEN, 8);
        assertThat(run()).containsExactly(Map.entry(Outcome.SKIPPED, 1));

        request(PortalUploadRequestDao.OPEN, 7);
        SendFile waiting = files.get(1);
        files.set(1, new SendFile(waiting.id(), 41, 1, waiting.attachmentId(), "image/png", "FAKE", PNG.length,
                new byte[32], PortalMyCarlosInboundSendDao.SCANNER_UNAVAILABLE, null, null, waiting.quarantineToken(),
                null));
        assertThat(run()).containsExactly(Map.entry(Outcome.SKIPPED, 1));

        files.remove(1);
        assertThat(run()).as("one file row for two files").containsExactly(Map.entry(Outcome.SKIPPED, 1));

        files.add(file(1, "FAKE"));
        SendFile filedAlready = files.get(0);
        files.set(0, new SendFile(filedAlready.id(), 41, 0, filedAlready.attachmentId(), "image/png", null,
                PNG.length, new byte[32], PortalMyCarlosInboundSendDao.CLEAN, "clamd", NOW, null, 4000));
        assertThat(run()).as("a file already filed").containsExactly(Map.entry(Outcome.SKIPPED, 1));

        assertThat(added).isEmpty();
        assertNothingFinished();
        assertThat(documentFiles()).isEmpty();
    }

    @Test
    @DisplayName("should drop its copies and keep the quarantine when the message changed meanwhile")
    void shouldDropItsCopies_whenTheMessageChangedMeanwhile() throws Exception {
        Send listed = current;
        when(sends.cleanForFilingForUpdate(CLINIC, PortalMyCarlosSendFilingService.BATCH)).thenReturn(List.of(listed));
        current = new Send(41, CLINIC, DEVICE_KID, messageId, HEAD, 19L, 7, 3, PortalMyCarlosInboundSendDao.CLEAN,
                null, 2, 3500, null, null, NOW - 600, NOW + 3600, NOW - 500, null, null, null, 9);

        assertThat(run()).containsExactly(Map.entry(Outcome.SKIPPED, 1));

        assertThat(added).isEmpty();
        assertNothingFinished();
        assertThat(documentFiles()).as("no copy left behind").isEmpty();
        assertThat(count(dir.resolve("quarantine"))).isEqualTo(2);
    }

    @Test
    @DisplayName("should file nothing when the answer cannot be signed, dropping its copies")
    void shouldFileNothing_whenTheDeviceHasNoRecipient() throws Exception {
        recipient = Optional.empty();

        assertThat(run()).as("counted apart, for an operator to see")
                .containsExactly(Map.entry(Outcome.NO_RECIPIENT, 1));

        assertThat(added).isEmpty();
        assertNothingFinished();
        assertThat(documentFiles()).isEmpty();
        assertThat(count(dir.resolve("quarantine"))).isEqualTo(2);
    }

    @Test
    @DisplayName("should file nothing, and copy nothing, when the request names no provider")
    void shouldFileNothing_whenTheRequestNamesNoProvider() throws Exception {
        for (String none : java.util.Arrays.asList(null, "")) {
            request(PortalUploadRequestDao.OPEN, 7, none);

            assertThat(run()).as(String.valueOf(none)).containsExactly(Map.entry(Outcome.NO_PROVIDER, 1));
        }

        assertThat(added).isEmpty();
        assertNothingFinished();
        assertThat(documentFiles()).as("checked before any copy").isEmpty();
        assertThat(count(dir.resolve("quarantine"))).isEqualTo(2);
    }

    @Test
    @DisplayName("should drop the copies it never reached when a document cannot be added")
    void shouldDropTheCopiesNotReached_whenADocumentFails() throws Exception {
        files.add(file(2, "FAKE scan 2.png"));
        current = send(19L, 3);
        failOnDocument = 2;

        assertThat(run()).containsExactly(Map.entry(Outcome.SKIPPED, 1));

        // The first copy's rows were added: in production the rollback hook removes it. The second is removed
        // by the filer as its rows failed, the third by this step, which never reached it.
        assertThat(documentFiles()).containsExactly(copyName(0));
        verify(sends, never()).finish(any(), anyString(), any(), any(), any(), anyLong(), any(), any());
        assertThat(count(dir.resolve("quarantine"))).isEqualTo(3);
    }

    @Test
    @DisplayName("should add no document on a re-run after a rollback removed the copies already added")
    void shouldAddNothing_whenARetriedTransactionFindsItsCopiesGone() throws Exception {
        files.add(file(2, "FAKE scan 2.png"));
        current = send(19L, 3);
        failOnDocument = 2;
        // The owner's retry, as after a deadlock: the first attempt fails at the second document, the rollback
        // hook removes the first copy (its rows were added), then the same work runs again.
        PortalMyCarlosSendCollectionService.Transactions retrying =
                new PortalMyCarlosSendCollectionService.Transactions() {
            private int calls;

            @Override
            public <T> T inTransaction(Supplier<T> work) {
                calls++;
                if (calls != 3) { // the third call is the filing transaction (after the list and the reads)
                    return transactions.inTransaction(work);
                }
                try {
                    return transactions.inTransaction(work);
                } catch (RuntimeException deadlock) {
                    File first = new File(documents, copyName(0));
                    assertThat(first.delete()).as("the rollback hook's work").isTrue();
                    failOnDocument = 0;
                    return transactions.inTransaction(work);
                }
            }
        };

        Map<Outcome, Integer> outcome = new PortalMyCarlosSendFilingService(CLINIC, sends, requests, retrying,
                quarantine, documents, store, audit, kid -> recipient, signer(), () -> enabled, () -> NOW,
                () -> "2026-12-16", new SecureRandom()).runOnce();

        assertThat(outcome).containsExactly(Map.entry(Outcome.SKIPPED, 1));
        assertThat(audited).as("nothing audited for work that rolled back").isEmpty();
        assertThat(added).as("only the first attempt's document, never one for a missing copy").hasSize(1);
        verify(sends, never()).finish(any(), anyString(), any(), any(), any(), anyLong(), any(), any());
        assertThat(documentFiles()).as("every copy gone, for the next run to make again").isEmpty();
        assertThat(count(dir.resolve("quarantine"))).isEqualTo(3);
    }

    @Test
    @DisplayName("should drop the copies already made when one file cannot be copied")
    void shouldDropItsCopies_whenACopyFails() throws Exception {
        quarantine.delete(files.get(1).quarantineToken());

        assertThat(run()).containsExactly(Map.entry(Outcome.SKIPPED, 1));

        assertThat(documentFiles()).isEmpty();
        assertThat(added).isEmpty();
        assertNothingFinished();
    }

    @Test
    @DisplayName("should go on with the other messages when one fails, and do nothing when the feature is off")
    void shouldGoOnWithTheOthers_whenOneMessageFails() throws Exception {
        Send broken = new Send(42, CLINIC, DEVICE_KID, UUID.randomUUID().toString(), HEAD, 19L, 7, 3,
                PortalMyCarlosInboundSendDao.CLEAN, null, 1, 10, null, null, NOW - 600, NOW + 3600, NOW - 500, null,
                null, null, 2);
        when(sends.cleanForFilingForUpdate(CLINIC, PortalMyCarlosSendFilingService.BATCH))
                .thenReturn(List.of(broken, current));
        when(sends.filesForUpdate(42)).thenThrow(new IllegalStateException("FAKE database fault"));

        assertThat(run()).containsOnly(Map.entry(Outcome.SKIPPED, 1), Map.entry(Outcome.FILED, 1));

        enabled = false;
        org.mockito.Mockito.clearInvocations(sends);
        assertThat(run()).isEmpty();
        verify(sends, never()).cleanForFilingForUpdate(anyString(), anyInt());
    }
}
