/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosInboundSendDao.Send;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosInboundSendDao.SendFile;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosSendScanService.Outcome;
import io.github.carlos_emr.carlos.integration.patientportal.scan.VirusScanVerdict;
import io.github.carlos_emr.carlos.integration.patientportal.scan.VirusScanner;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.SecureRandom;
import java.security.Signature;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

/**
 * The upload-sync scan step with mocked DAOs, a fake scanner that answers by each file's FAKE content, a
 * real quarantine directory and a real clinic signature.
 */
@Tag("unit")
@Tag("patient-portal")
class PortalMyCarlosSendScanServiceUnitTest {
    private static final KeyPair CLINIC_PAIR = PortalMyCarlosKeyTestFixtures.pair();
    private static final String CLINIC = "clinic-FAKE0001";
    private static final String RECIPIENT = "rcp-FAKE0001aaaaaaaaaaaa";
    private static final String DEVICE_KID = "FAKEdevicekeyidFAKEdevicekeyidFAKEdevicekey";
    private static final String HEAD = "ab".repeat(32);
    private static final long NOW = 1_792_451_000L;
    private static final String CLEAN = "FAKE clean";
    private static final String FOUND = "FAKE found";
    private static final String NO_ANSWER = "FAKE no answer";

    @TempDir
    Path dir;

    private final String messageId = UUID.randomUUID().toString();
    private final PortalMyCarlosInboundSendDao sends = mock(PortalMyCarlosInboundSendDao.class);
    private final PortalUploadRequestDao requests = mock(PortalUploadRequestDao.class);
    private final List<String> scannedContent = new ArrayList<>();
    private final List<String> outsideTransaction = new ArrayList<>();
    private PortalMyCarlosSendQuarantine quarantine;
    private Send current;
    private List<SendFile> files;
    private Optional<String> recipient;
    private boolean enabled;
    private boolean inside;

    private final VirusScanner scanner = content -> {
        outsideTransaction.add("scan " + !inside);
        String text;
        try {
            text = new String(content.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException failure) {
            throw new AssertionError(failure);
        }
        scannedContent.add(text);
        return switch (text) {
            case CLEAN -> VirusScanVerdict.clean();
            case FOUND -> VirusScanVerdict.found("FAKE.Test.Signature");
            default -> VirusScanVerdict.unavailable(VirusScanVerdict.REASON_TIMED_OUT);
        };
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
        Path documents = Files.createDirectories(dir.resolve("documents"));
        quarantine = new PortalMyCarlosSendQuarantine(dir.resolve("quarantine").toFile(), documents.toFile());
        current = send(PortalMyCarlosInboundSendDao.PENDING_SCAN, NOW + 3600);
        files = new ArrayList<>(List.of(file(0, CLEAN), file(1, CLEAN)));
        recipient = Optional.of(RECIPIENT);
        enabled = true;
        when(sends.waitingForScanForUpdate(CLINIC, PortalMyCarlosSendScanService.BATCH))
                .thenAnswer(call -> List.of(current));
        when(sends.findForUpdate(CLINIC, DEVICE_KID, messageId, HEAD)).thenAnswer(call -> {
            assertThat(inside).isTrue();
            return Optional.of(current);
        });
        when(sends.filesForUpdate(41)).thenAnswer(call -> {
            assertThat(inside).isTrue();
            return List.copyOf(files);
        });
        when(sends.move(any(), anyString())).thenAnswer(call -> {
            assertThat(inside).isTrue();
            Send read = call.getArgument(0);
            assertThat(read.rowVersion()).isEqualTo(current.rowVersion());
            current = read.movedTo(call.getArgument(1));
            return current;
        });
        openRequest(PortalUploadRequestDao.OPEN, 7);
    }

    private Send send(String state, long expiresAt) {
        return new Send(41, CLINIC, DEVICE_KID, messageId, HEAD, 19L, 7, 3, state, null, 2, 3500, null, null,
                NOW - 600, expiresAt, NOW - 500, null, null, null, 6);
    }

    private SendFile file(int ordinal, String content) throws IOException {
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        String token = quarantine.store(new ByteArrayInputStream(bytes), bytes.length);
        return new SendFile(100 + ordinal, 41, ordinal, UUID.randomUUID().toString(), "image/png", "FAKE " + ordinal,
                bytes.length, new byte[32], PortalMyCarlosInboundSendDao.PENDING_SCAN, null, null, token, null);
    }

    private void openRequest(String state, int demographicNo) {
        when(requests.findByIdForUpdate(CLINIC, 19)).thenReturn(Optional.of(new PortalUploadRequestDao.Row(19, CLINIC,
                "FAKErequestrefFAKEref0", demographicNo, RECIPIENT, "999998", "FAKE need", "FAKE why", 5, 10_000_000,
                NOW - 3600, NOW + 86_400, "kid-FAKE", "FAKE.signed", new byte[32], state, null, "999998",
                NOW - 3600, 4)));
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

    private PortalMyCarlosSendScanService service() {
        return new PortalMyCarlosSendScanService(CLINIC, sends, requests, transactions, scanner, "clamd", quarantine,
                kid -> {
                    assertThat(kid).isEqualTo(DEVICE_KID);
                    return recipient;
                }, signer(), () -> enabled, () -> NOW, new SecureRandom());
    }

    /** How many of the message's files still have their quarantine copy (copies of replaced rows not counted). */
    private long quarantined() {
        return files.stream().filter(file -> quarantine.holds(file.quarantineToken())).count();
    }

    /** The stored refusal: its reason, checked as the app would check it. */
    private void assertRefusedWith(String reason) {
        ArgumentCaptor<byte[]> ack = ArgumentCaptor.forClass(byte[].class);
        ArgumentCaptor<byte[]> sha = ArgumentCaptor.forClass(byte[].class);
        verify(sends).finish(any(), eq(PortalMyCarlosInboundSendDao.REFUSED), eq(reason), eq(null), eq(null), eq(NOW),
                sha.capture(), ack.capture());
        assertThat(sha.getValue()).isEqualTo(PortalMyCarlosSendChain.sha256(ack.getValue()));
        String compact = new String(ack.getValue(), StandardCharsets.US_ASCII);
        Map<?, ?> claims = (Map<?, ?>) PortalMyCarlosSendJson.parseCompactPayload(compact.split("\\.")[0]).value();
        assertThat(PortalMyCarlosSendAck.check(claims)).isNull();
        assertThat(claims.get("state")).isEqualTo("refused");
        assertThat(claims.get("reason")).isEqualTo(reason);
        assertThat(claims.get("message_id")).isEqualTo(messageId);
        assertThat(claims.get("recipient_id")).isEqualTo(RECIPIENT);
        assertThat(claims.get("device_key_id")).isEqualTo(DEVICE_KID);
        assertThat(claims.get("chain_head")).isEqualTo(HEAD);
        assertThat(claims.get("clinic_id")).isEqualTo(CLINIC);
    }

    @Test
    @DisplayName("should record each file clean and move the message to clean, keeping its files for filing")
    void shouldMoveTheMessageToClean_whenEveryFileIsClean() throws Exception {
        assertThat(service().runOnce()).containsExactly(Map.entry(Outcome.CLEAN, 1));

        verify(sends).fileScanned(files.get(0), "clean", "clamd", NOW);
        verify(sends).fileScanned(files.get(1), "clean", "clamd", NOW);
        assertThat(current.state()).isEqualTo(PortalMyCarlosInboundSendDao.CLEAN);
        verify(sends, never()).finish(any(), anyString(), any(), any(), any(), anyLong(), any(), any());
        assertThat(quarantined()).isEqualTo(2);
        assertThat(outsideTransaction).as("scans run outside any transaction").containsOnly("scan true");
    }

    @Test
    @DisplayName("should refuse as scan_rejected at the first file the scanner finds something in")
    void shouldRefuseTheMessage_whenTheScannerFindsSomething() throws Exception {
        files.set(0, file(0, FOUND));

        assertThat(service().runOnce()).containsExactly(Map.entry(Outcome.REJECTED, 1));

        assertThat(scannedContent).as("no file after the finding is scanned").containsExactly(FOUND);
        verify(sends).fileScanned(files.get(0), "rejected", "clamd", NOW);
        verify(sends, never()).fileScanned(eq(files.get(1)), anyString(), any(), any());
        ArgumentCaptor<Send> finished = ArgumentCaptor.forClass(Send.class);
        assertRefusedWith("scan_rejected");
        verify(sends).finish(finished.capture(), anyString(), anyString(), any(), any(), anyLong(), any(), any());
        assertThat(finished.getValue().state()).isEqualTo(PortalMyCarlosInboundSendDao.REJECTED);
        verify(sends).fileDiscarded(files.get(0));
        verify(sends).fileDiscarded(files.get(1));
        ArgumentCaptor<PortalUploadRequestDao.Row> closed = ArgumentCaptor.forClass(PortalUploadRequestDao.Row.class);
        verify(requests).closeOpen(closed.capture(), eq(PortalUploadRequestDao.ANSWER_REFUSED), eq(NOW));
        assertThat(closed.getValue().id()).isEqualTo(19);
        assertThat(quarantined()).as("both copies gone").isZero();
    }

    @Test
    @DisplayName("should wait for the scanner when it gives no answer, keeping each file's own result")
    void shouldWaitForTheScanner_whenItGivesNoAnswer() throws Exception {
        files.set(1, file(1, NO_ANSWER));

        assertThat(service().runOnce()).containsExactly(Map.entry(Outcome.UNAVAILABLE, 1));

        verify(sends).fileScanned(files.get(0), "clean", "clamd", NOW);
        verify(sends).fileScanned(files.get(1), "scanner_unavailable", null, null);
        assertThat(current.state()).isEqualTo(PortalMyCarlosInboundSendDao.SCANNER_UNAVAILABLE);
        verify(sends, never()).finish(any(), anyString(), any(), any(), any(), anyLong(), any(), any());
        assertThat(quarantined()).isEqualTo(2);
    }

    @Test
    @DisplayName("should try again after an outage, without rescanning a file already clean")
    void shouldScanAgain_afterTheScannerWasUnavailable() throws Exception {
        current = send(PortalMyCarlosInboundSendDao.SCANNER_UNAVAILABLE, NOW + 3600);
        SendFile cleanBefore = file(0, CLEAN);
        files.set(0, new SendFile(cleanBefore.id(), 41, 0, cleanBefore.attachmentId(), "image/png", "FAKE 0",
                cleanBefore.plainBytes(), new byte[32], PortalMyCarlosInboundSendDao.CLEAN, "clamd", NOW - 100,
                cleanBefore.quarantineToken(), null));

        assertThat(service().runOnce()).containsExactly(Map.entry(Outcome.CLEAN, 1));

        verify(sends).move(any(), eq(PortalMyCarlosInboundSendDao.PENDING_SCAN));
        assertThat(scannedContent).hasSize(1);
        verify(sends, never()).fileScanned(eq(files.get(0)), anyString(), any(), any());
        verify(sends).fileScanned(files.get(1), "clean", "clamd", NOW);
        assertThat(current.state()).isEqualTo(PortalMyCarlosInboundSendDao.CLEAN);
    }

    @Test
    @DisplayName("should refuse as scan_unavailable once the message is past its time, without scanning")
    void shouldRefuseAsScanUnavailable_whenPastItsTime() throws Exception {
        for (String state : List.of(PortalMyCarlosInboundSendDao.PENDING_SCAN,
                PortalMyCarlosInboundSendDao.SCANNER_UNAVAILABLE)) {
            org.mockito.Mockito.clearInvocations(sends, requests);
            current = send(state, NOW);
            files = new ArrayList<>(List.of(file(0, CLEAN), file(1, CLEAN)));

            assertThat(service().runOnce()).as(state).containsExactly(Map.entry(Outcome.EXPIRED, 1));

            assertRefusedWith("scan_unavailable");
            verify(sends, times(2)).fileDiscarded(any());
            verify(sends, never()).move(any(), anyString());
            verify(requests).closeOpen(any(), eq(PortalUploadRequestDao.ANSWER_REFUSED), eq(NOW));
            assertThat(quarantined()).isZero();
        }
        assertThat(scannedContent).isEmpty();
    }

    @Test
    @DisplayName("should leave a message someone else changed meanwhile")
    void shouldSkipTheMessage_whenItChangedMeanwhile() throws Exception {
        Send listed = current;
        when(sends.waitingForScanForUpdate(CLINIC, PortalMyCarlosSendScanService.BATCH)).thenReturn(List.of(listed));
        current = send(PortalMyCarlosInboundSendDao.PENDING_SCAN, NOW + 3600)
                .movedTo(PortalMyCarlosInboundSendDao.PENDING_SCAN);

        assertThat(service().runOnce()).containsExactly(Map.entry(Outcome.SKIPPED, 1));

        verify(sends, never()).fileScanned(any(), anyString(), any(), any());
        verify(sends, never()).move(any(), anyString());

        // The same for one past its time.
        Send expired = send(PortalMyCarlosInboundSendDao.PENDING_SCAN, NOW);
        when(sends.waitingForScanForUpdate(CLINIC, PortalMyCarlosSendScanService.BATCH)).thenReturn(List.of(expired));
        current = expired.movedTo(PortalMyCarlosInboundSendDao.SCANNER_UNAVAILABLE);
        assertThat(service().runOnce()).containsExactly(Map.entry(Outcome.SKIPPED, 1));
        verify(sends, never()).finish(any(), anyString(), any(), any(), any(), anyLong(), any(), any());
        assertThat(quarantined()).isEqualTo(2);
    }

    @Test
    @DisplayName("should leave a refusal it cannot sign for the next run, keeping the files")
    void shouldSkipTheRefusal_whenTheDeviceHasNoRecipient() throws Exception {
        files.set(0, file(0, FOUND));
        recipient = Optional.empty();

        assertThat(service().runOnce()).as("counted apart, for an operator to see")
                .containsExactly(Map.entry(Outcome.NO_RECIPIENT, 1));

        verify(sends, never()).finish(any(), anyString(), any(), any(), any(), anyLong(), any(), any());
        assertThat(quarantined()).isEqualTo(2);

        // The same past its time: it cannot be refused either, and is counted the same way.
        current = send(PortalMyCarlosInboundSendDao.PENDING_SCAN, NOW);
        assertThat(service().runOnce()).containsExactly(Map.entry(Outcome.NO_RECIPIENT, 1));
        verify(sends, never()).finish(any(), anyString(), any(), any(), any(), anyLong(), any(), any());
        assertThat(quarantined()).isEqualTo(2);
    }

    @Test
    @DisplayName("should close only this patient's request, and only while it is open")
    void shouldCloseOnlyThisPatientsOpenRequest_forARefusal() throws Exception {
        files.set(0, file(0, FOUND));
        openRequest(PortalUploadRequestDao.OPEN, 8);
        service().runOnce();
        verify(requests, never()).closeOpen(any(), anyString(), anyLong());

        org.mockito.Mockito.clearInvocations(sends);
        current = send(PortalMyCarlosInboundSendDao.PENDING_SCAN, NOW + 3600);
        files = new ArrayList<>(List.of(file(0, FOUND)));
        openRequest(PortalUploadRequestDao.ANSWERED, 7);
        service().runOnce();
        assertRefusedWith("scan_rejected");
        verify(requests, never()).closeOpen(any(), anyString(), anyLong());

        // An any-time message answered no request: nothing to look up.
        org.mockito.Mockito.clearInvocations(sends, requests);
        Send anyTime = new Send(41, CLINIC, DEVICE_KID, messageId, HEAD, null, 7, 3,
                PortalMyCarlosInboundSendDao.PENDING_SCAN, null, 1, 10, null, null, NOW - 600, NOW + 3600, NOW - 500,
                null, null, null, 6);
        current = anyTime;
        files = new ArrayList<>(List.of(file(0, FOUND)));
        assertThat(service().runOnce()).containsExactly(Map.entry(Outcome.REJECTED, 1));
        verify(requests, never()).findByIdForUpdate(anyString(), anyLong());
    }

    @Test
    @DisplayName("should go on with the other messages when one fails")
    void shouldGoOnWithTheOthers_whenOneMessageFails() throws Exception {
        Send other = new Send(42, CLINIC, DEVICE_KID, UUID.randomUUID().toString(), HEAD, null, 7, 3,
                PortalMyCarlosInboundSendDao.PENDING_SCAN, null, 0, 0, null, null, NOW - 600, NOW + 3600, NOW - 500,
                null, null, null, 2);
        when(sends.waitingForScanForUpdate(CLINIC, PortalMyCarlosSendScanService.BATCH))
                .thenReturn(List.of(other, current));
        when(sends.filesForUpdate(42)).thenThrow(new IllegalStateException("FAKE database fault"));

        assertThat(service().runOnce()).containsOnly(Map.entry(Outcome.SKIPPED, 1), Map.entry(Outcome.CLEAN, 1));
    }

    @Test
    @DisplayName("should do nothing when the feature is off, and refuse a scanner with no name")
    void shouldDoNothing_whenTheFeatureIsOff() {
        enabled = false;
        assertThat(service().runOnce()).isEmpty();
        verify(sends, never()).waitingForScanForUpdate(anyString(), org.mockito.ArgumentMatchers.anyInt());

        assertThatThrownBy(() -> new PortalMyCarlosSendScanService(CLINIC, sends, requests, transactions, scanner, "",
                quarantine, kid -> recipient, signer(), () -> true, () -> NOW, new SecureRandom()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("should treat an unreadable quarantine copy as no answer from the scanner")
    void shouldWaitForTheScanner_whenACopyCannotBeRead() throws Exception {
        quarantine.delete(files.get(1).quarantineToken());

        assertThat(service().runOnce()).containsExactly(Map.entry(Outcome.UNAVAILABLE, 1));
        verify(sends).fileScanned(files.get(1), "scanner_unavailable", null, null);
    }
}
