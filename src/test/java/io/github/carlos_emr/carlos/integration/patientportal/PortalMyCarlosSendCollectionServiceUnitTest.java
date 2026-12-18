/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosInboundSendDao.Send;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosInboundSendDao.SendFile;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosSendCollectionService.Outcome;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosSendJobClient.Answer;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosSendOpener.Device;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosSendOpener.Result;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosSendOpener.Stage;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosSendOpener.StoredFile;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.SecureRandom;
import java.security.Signature;
import java.util.ArrayList;
import java.util.LinkedHashMap;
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
 * The upload-sync collect step against a fake portal (the pinned route file's answers), mocked DAOs, a
 * real clinic signature and a real quarantine directory. The opener is stubbed: its own test covers how
 * a message opens; here each of its results must get the contract's answer. All data is FAKE.
 */
@Tag("unit")
@Tag("patient-portal")
class PortalMyCarlosSendCollectionServiceUnitTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final KeyPair CLINIC_PAIR = PortalMyCarlosKeyTestFixtures.pair();
    private static final String CLINIC = "clinic-FAKE0001";
    private static final String RECIPIENT = "rcp-FAKE0001aaaaaaaaaaaa";
    private static final String DEVICE_KID = "FAKEdevicekeyidFAKEdevicekeyidFAKEdevicekey";
    private static final String REQUEST_REF = "FAKErequestrefFAKEref0";
    private static final String HEAD = "ab".repeat(32);
    private static final String LEASE = "L".repeat(43);
    private static final long NOW = 1_792_451_000L;
    private static final long SEND_ID = 41;

    @TempDir
    Path dir;

    private final UUID messageId = UUID.randomUUID();
    private final Device device = new Device(3, 7, RECIPIENT, new byte[32]);
    private final PortalMyCarlosInboundSendDao sends = mock(PortalMyCarlosInboundSendDao.class);
    private final PortalUploadRequestDao requests = mock(PortalUploadRequestDao.class);
    private final List<String> posted = new ArrayList<>();
    private final List<String> calls = new ArrayList<>();
    private final List<String> insideTransaction = new ArrayList<>();
    private PortalMyCarlosSendQuarantine quarantine;
    private Map<String, Object> outer;
    private Map<String, Object> envelope;
    private String claimedState;
    private Answer resultAnswer;
    private Answer sealedAnswer;
    private Result opened;
    private boolean enabled;
    private boolean inside;
    private int opens;
    private PortalMyCarlosSendOpener.Gate gateGiven;
    private PortalMyCarlosSendOpener.Parts partsGiven;
    private Boolean anytimeGiven;

    private final PortalMyCarlosSendJobClient.Exchange portal = (method, path, token, body) -> {
        calls.add(method + " " + path);
        if (path.endsWith("/claim")) {
            String sent = PortalMyCarlosSendJson.base64Url(PortalMyCarlosSendJson.canonical(outer));
            return json(200, "{\"sends\":[{\"id\":" + SEND_ID + ",\"state\":\"" + claimedState + "\",\"outer\":\""
                    + sent + "\",\"lease_token\":\"" + LEASE + "\",\"lease_expires_at\":" + (NOW + 900) + "}]}");
        }
        if (path.endsWith("/result")) {
            JsonNode request = JSON.readTree(body);
            assertThat(request.get("lease_token").asText()).isEqualTo(LEASE);
            posted.add(request.get("outcome").asText() + " " + request.get("ack").asText());
            return resultAnswer != null ? resultAnswer
                    : json(200, "{\"state\":\"" + request.get("outcome").asText() + "\",\"recorded\":true}");
        }
        assertThat(token).isEqualTo(LEASE);
        return sealedAnswer;
    };

    private final PortalMyCarlosSendCollectionService.Transactions transactions =
            new PortalMyCarlosSendCollectionService.Transactions() {
                @Override
                public <T> T inTransaction(Supplier<T> work) {
                    assertThat(inside).as("transactions do not nest").isFalse();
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
        outer = new LinkedHashMap<>();
        outer.put("message_id", messageId.toString());
        outer.put("clinic_id", CLINIC);
        outer.put("recipient_id", RECIPIENT);
        outer.put("device_key_id", DEVICE_KID);
        outer.put("chain_head", HEAD);
        outer.put("created_at", NOW - 60);
        outer.put("expires_at", NOW + 86_400);
        envelope = new LinkedHashMap<>();
        envelope.put("message_id", messageId.toString());
        envelope.put("device_key_id", DEVICE_KID);
        envelope.put("request_ref", REQUEST_REF);
        envelope.put("attachments", List.of(Map.of("size", 1000L, "name", "FAKE scan one.png"),
                Map.of("size", 2500L, "name", "x".repeat(300) + ".png")));
        claimedState = "received";
        enabled = true;
        sealedAnswer = json(404, "{\"detail\":\"not_found\"}");
        when(sends.findForUpdate(CLINIC, DEVICE_KID, messageId.toString(), HEAD)).thenAnswer(inTransaction(Optional.empty()));
        when(sends.findMessageForUpdate(CLINIC, DEVICE_KID, messageId.toString())).thenAnswer(inTransaction(List.of()));
        when(sends.clinicSwitches(CLINIC)).thenAnswer(inTransaction(PortalMyCarlosInboundSendDao.ClinicSwitches.DEFAULTS));
        when(sends.insertClaimed(any())).thenAnswer(call -> {
            insideTransaction.add("insertClaimed " + inside);
            return ((Send) call.getArgument(0)).withId(SEND_ID);
        });
        when(sends.move(any(), anyString())).thenAnswer(call -> {
            Send read = call.getArgument(0);
            String to = call.getArgument(1);
            assertThat(PortalMyCarlosInboundSendDao.allowedMove(read.state(), to)).as(read.state() + " to " + to).isTrue();
            return read.movedTo(to);
        });
        when(sends.collected(any(), anyLong(), any(), any())).thenAnswer(call -> call.getArgument(0));
        openRequest(PortalUploadRequestDao.OPEN);
    }

    private <T> org.mockito.stubbing.Answer<T> inTransaction(T value) {
        return call -> {
            insideTransaction.add(call.getMethod().getName() + " " + inside);
            return value;
        };
    }

    private PortalUploadRequestDao.Row row(String state) {
        return new PortalUploadRequestDao.Row(19, CLINIC, REQUEST_REF, 7, RECIPIENT, "999998", "FAKE need",
                "FAKE why", 5, 10_000_000, NOW - 3600, NOW + 86_400, "kid-FAKE", "FAKE.signed", new byte[32], state,
                null, "999998", NOW - 3600, 4);
    }

    private void openRequest(String state) {
        when(requests.findByRefForUpdate(CLINIC, REQUEST_REF)).thenAnswer(inTransaction(Optional.of(row(state))));
    }

    private static Answer json(int status, String body) {
        return new Answer(status, "application/json", body.getBytes(StandardCharsets.UTF_8));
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

    private PortalMyCarlosSendCollectionService service() {
        return new PortalMyCarlosSendCollectionService(CLINIC, new PortalMyCarlosSendJobClient(portal), sends,
                requests, transactions, (outerGiven, anytime, now, parts, gate) -> {
                    opens++;
                    assertThat(outerGiven).isEqualTo(outer);
                    assertThat(now).isEqualTo(NOW);
                    gateGiven = gate;
                    partsGiven = parts;
                    anytimeGiven = anytime;
                    return opened;
                }, quarantine, signer(), () -> enabled, () -> NOW, new SecureRandom());
    }

    private Map<Outcome, Integer> run() throws IOException {
        return service().runOnce();
    }

    private StoredFile stored(String text) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        String token = quarantine.store(new ByteArrayInputStream(bytes), bytes.length);
        return new StoredFile(UUID.randomUUID(), "image/png", bytes.length, PortalMyCarlosSendChain.sha256(bytes),
                token);
    }

    private long quarantined() throws IOException {
        try (Stream<Path> files = Files.list(dir.resolve("quarantine"))) {
            return files.count();
        }
    }

    /** The claims of the one posted acknowledgement, checked to be for this message. */
    private Map<?, ?> postedAck(String outcome) {
        assertThat(posted).hasSize(1);
        String[] line = posted.get(0).split(" ");
        assertThat(line[0]).isEqualTo(outcome);
        Map<?, ?> claims = (Map<?, ?>) PortalMyCarlosSendJson.parseCompactPayload(line[1].split("\\.")[0]).value();
        assertThat(PortalMyCarlosSendAck.check(claims)).isNull();
        assertThat(claims.get("message_id")).isEqualTo(messageId.toString());
        assertThat(claims.get("chain_head")).isEqualTo(HEAD);
        assertThat(claims.get("device_key_id")).isEqualTo(DEVICE_KID);
        assertThat(claims.get("recipient_id")).isEqualTo(RECIPIENT);
        assertThat(claims.get("clinic_id")).isEqualTo(CLINIC);
        assertThat(claims.get("state")).isEqualTo(outcome);
        assertThat(claims.get("at")).isEqualTo(NOW);
        return claims;
    }

    private String postedBytes() {
        return posted.get(0).split(" ")[1];
    }

    private Send seenAs(String state, byte[] signedAck) {
        return new Send(SEND_ID, CLINIC, DEVICE_KID, messageId.toString(), HEAD, 19L, 7, 3, state, null, 2, 3500,
                null, null, NOW - 60, NOW + 86_400, NOW - 600, null, null, signedAck, 5);
    }

    private String signed(String state, String reason) {
        return PortalMyCarlosSendAck.compose(signer(), new PortalMyCarlosSendAck.Facts(messageId, CLINIC, RECIPIENT,
                DEVICE_KID, HEAD, state, reason, PortalMyCarlosSendAck.newRef(new SecureRandom()), NOW - 500));
    }

    @Test
    @DisplayName("should record, quarantine and sign collected in one transaction, then post those bytes")
    void shouldCollectAMessage_whenItOpens() throws Exception {
        opened = new Result(Stage.OPENED, null, outer, envelope, device, List.of(stored("FAKE one"), stored("FAKE two")));

        assertThat(run()).containsExactly(Map.entry(Outcome.COLLECTED, 1));

        ArgumentCaptor<Send> added = ArgumentCaptor.forClass(Send.class);
        verify(sends).insertClaimed(added.capture());
        Send send = added.getValue();
        assertThat(send.state()).isEqualTo(PortalMyCarlosInboundSendDao.CLAIMED);
        assertThat(send.messageId()).isEqualTo(messageId.toString());
        assertThat(send.chainHead()).isEqualTo(HEAD);
        assertThat(send.deviceKeyId()).isEqualTo(DEVICE_KID);
        assertThat(send.demographicNo()).isEqualTo(7);
        assertThat(send.acceptedDeviceId()).isEqualTo(3);
        assertThat(send.requestId()).as("the request it answers").isEqualTo(19L);
        assertThat(send.fileCount()).isEqualTo(2);
        assertThat(send.totalBytes()).as("the signed sizes").isEqualTo(3500);
        assertThat(send.deviceCreatedAt()).isEqualTo(NOW - 60);
        assertThat(send.deviceExpiresAt()).isEqualTo(NOW + 86_400);
        assertThat(send.claimedAt()).isEqualTo(NOW);

        ArgumentCaptor<SendFile> files = ArgumentCaptor.forClass(SendFile.class);
        verify(sends, org.mockito.Mockito.times(2)).insertFile(files.capture());
        for (int i = 0; i < 2; i++) {
            SendFile file = files.getAllValues().get(i);
            StoredFile expected = opened.files().get(i);
            assertThat(file.sendId()).isEqualTo(SEND_ID);
            assertThat(file.ordinal()).isEqualTo(i);
            assertThat(file.attachmentId()).isEqualTo(expected.attachmentId().toString());
            assertThat(file.quarantineToken()).isEqualTo(expected.token());
            assertThat(file.plainSha256()).isEqualTo(expected.sha256());
            assertThat(file.scanState()).isEqualTo(PortalMyCarlosInboundSendDao.PENDING_SCAN);
        }
        // Each file keeps its signed name, fitted to the document column with its extension, until filing.
        assertThat(files.getAllValues().get(0).description()).isEqualTo("FAKE scan one.png");
        String fitted = files.getAllValues().get(1).description();
        assertThat(fitted).endsWith(".png").hasSizeLessThanOrEqualTo(255)
                .isEqualTo(io.github.carlos_emr.carlos.documentManager.DocumentDescription.fitFileName(
                        "x".repeat(300) + ".png"));
        verify(sends).move(any(), eq(PortalMyCarlosInboundSendDao.QUARANTINED));
        verify(sends).move(any(), eq(PortalMyCarlosInboundSendDao.PENDING_SCAN));
        postedAck("collected");
        byte[] bytes = postedBytes().getBytes(StandardCharsets.US_ASCII);
        ArgumentCaptor<Send> collectedFrom = ArgumentCaptor.forClass(Send.class);
        verify(sends).collected(collectedFrom.capture(), eq(NOW), eq(PortalMyCarlosSendChain.sha256(bytes)), eq(bytes));
        // Stored with the message already in the scanner's queue, which is where the scan step looks.
        assertThat(collectedFrom.getValue().state()).isEqualTo(PortalMyCarlosInboundSendDao.PENDING_SCAN);
        assertThat(quarantined()).as("the files stay for the scanner").isEqualTo(2);
        assertThat(insideTransaction).as("every lookup and write ran in a transaction").allMatch(s -> s.endsWith("true"));
        // The locked re-check and the request id read the same row in the one transaction.
        verify(requests, org.mockito.Mockito.atLeastOnce()).findByRefForUpdate(CLINIC, REQUEST_REF);
    }

    @Test
    @DisplayName("should run the opener's request lookups each in a transaction while the chunks download")
    void shouldRunTheGatesLookups_inTheirOwnTransactions() throws Exception {
        opened = Result.refused(Stage.OPENING, "not_opened");
        run();

        insideTransaction.clear();
        assertThat(gateGiven.check(envelope, device)).isNull();
        assertThat(insideTransaction).isNotEmpty().allMatch(s -> s.endsWith("true"));
        openRequest(PortalUploadRequestDao.ANSWERED);
        assertThat(gateGiven.check(envelope, device)).isEqualTo("request_closed");

        // An any-time message counts the patient's last day, leaving out nothing yet recorded.
        envelope.put("request_ref", null);
        when(sends.anyTime(CLINIC, 7, NOW - PortalMyCarlosSendCollectionService.ANY_TIME_WINDOW_SECONDS, 0))
                .thenAnswer(inTransaction(new PortalMyCarlosSendRequestRule.AnyTime(true, true, 4, 5)));
        assertThat(gateGiven.check(envelope, device)).isNull();
        verify(sends).anyTime(CLINIC, 7, NOW - 86_400, 0);

        // The same message id with another chain head is a duplicate; the same head is not.
        Send other = new Send(SEND_ID, CLINIC, DEVICE_KID, messageId.toString(), "cd".repeat(32), null, 7, 3,
                PortalMyCarlosInboundSendDao.REFUSED, "too_large", 0, 0, null, null, NOW, NOW, NOW, NOW, null, null, 1);
        when(sends.findMessageForUpdate(CLINIC, DEVICE_KID, messageId.toString())).thenReturn(List.of(other));
        assertThat(gateGiven.check(envelope, device)).isEqualTo("duplicate_message");
        when(sends.findMessageForUpdate(CLINIC, DEVICE_KID, messageId.toString()))
                .thenReturn(List.of(seenAs(PortalMyCarlosInboundSendDao.QUARANTINED, null)));
        assertThat(gateGiven.check(envelope, device)).isNull();
    }

    @Test
    @DisplayName("should tell the opener whether the clinic takes any-time messages")
    void shouldPassTheClinicsAnyTimeSwitch_toTheOpener() throws Exception {
        opened = Result.refused(Stage.OPENING, "not_opened");
        run();
        assertThat(anytimeGiven).isFalse();

        when(sends.clinicSwitches(CLINIC)).thenReturn(new PortalMyCarlosInboundSendDao.ClinicSwitches(false, true, 5));
        run();
        assertThat(anytimeGiven).isTrue();
    }

    @Test
    @DisplayName("should refuse at the request when the locked re-check disagrees, and drop the files")
    void shouldRefuseAtTheRequest_whenTheLockedRecheckDisagrees() throws Exception {
        opened = new Result(Stage.OPENED, null, outer, envelope, device, List.of(stored("FAKE one")));
        openRequest(PortalUploadRequestDao.WITHDRAWN);

        assertThat(run()).containsExactly(Map.entry(Outcome.REFUSED, 1));

        assertThat(postedAck("refused").get("reason")).isEqualTo("request_closed");
        verify(sends, never()).insertFile(any());
        verify(sends, never()).collected(any(), anyLong(), any(), any());
        byte[] bytes = postedBytes().getBytes(StandardCharsets.US_ASCII);
        verify(sends).finish(any(), eq(PortalMyCarlosInboundSendDao.REFUSED), eq("request_closed"), eq(null), eq(null),
                eq(NOW), eq(PortalMyCarlosSendChain.sha256(bytes)), eq(bytes));
        verify(requests, never()).closeOpen(any(), anyString(), anyLong());
        assertThat(quarantined()).isZero();
    }

    @Test
    @DisplayName("should record an authenticated refusal and close the request when the reason is on the list")
    void shouldRecordTheRefusalAndCloseTheRequest_whenAuthenticatedContentFails() throws Exception {
        opened = Result.refusedAuthenticated(Stage.CONTENT, "hash_mismatch", outer, envelope, device);

        assertThat(run()).containsExactly(Map.entry(Outcome.REFUSED, 1));

        assertThat(postedAck("refused").get("reason")).isEqualTo("hash_mismatch");
        ArgumentCaptor<Send> added = ArgumentCaptor.forClass(Send.class);
        verify(sends).insertClaimed(added.capture());
        assertThat(added.getValue().requestId()).isEqualTo(19L);
        byte[] bytes = postedBytes().getBytes(StandardCharsets.US_ASCII);
        verify(sends).finish(any(), eq(PortalMyCarlosInboundSendDao.REFUSED), eq("hash_mismatch"), eq(null), eq(null),
                eq(NOW), eq(PortalMyCarlosSendChain.sha256(bytes)), eq(bytes));
        ArgumentCaptor<PortalUploadRequestDao.Row> closed = ArgumentCaptor.forClass(PortalUploadRequestDao.Row.class);
        verify(requests).closeOpen(closed.capture(), eq(PortalUploadRequestDao.ANSWER_REFUSED), eq(NOW));
        assertThat(closed.getValue().id()).isEqualTo(19);
        assertThat(insideTransaction).allMatch(s -> s.endsWith("true"));
    }

    @Test
    @DisplayName("should sign a pairing fault as chain_mismatch and close the request")
    void shouldSignAPairingFault_asChainMismatch() throws Exception {
        opened = Result.refusedAuthenticated(Stage.PAIR, "pair_request_ref", outer, envelope, device);

        run();

        assertThat(postedAck("refused").get("reason")).isEqualTo("chain_mismatch");
        verify(requests).closeOpen(any(), eq(PortalUploadRequestDao.ANSWER_REFUSED), eq(NOW));
    }

    @Test
    @DisplayName("should leave the request open for a refusal off the list, and another patient's request alone")
    void shouldLeaveTheRequest_whenTheRuleDoesNotCloseIt() throws Exception {
        opened = Result.refusedAuthenticated(Stage.REQUEST, "request_limit_exceeded", outer, envelope,
                new Device(3, 8, "rcp-FAKE0002bbbbbbbbbbbb", new byte[32]));
        run();
        assertThat(postedAck("refused").get("reason")).isEqualTo("request_limit_exceeded");
        ArgumentCaptor<Send> added = ArgumentCaptor.forClass(Send.class);
        verify(sends).insertClaimed(added.capture());
        assertThat(added.getValue().requestId()).as("another patient's request is not linked").isNull();
        verify(requests, never()).closeOpen(any(), anyString(), anyLong());

        posted.clear();
        opened = Result.refusedAuthenticated(Stage.REQUEST, "duplicate_message", outer, envelope, device);
        run();
        assertThat(postedAck("refused").get("reason")).isEqualTo("duplicate_message");
        verify(requests, never()).closeOpen(any(), anyString(), anyLong());

        // A reason on the list, but the patient's request is no longer open: nothing to close.
        posted.clear();
        openRequest(PortalUploadRequestDao.ANSWERED);
        opened = Result.refusedAuthenticated(Stage.CONTENT, "hash_mismatch", outer, envelope, device);
        run();
        assertThat(postedAck("refused").get("reason")).isEqualTo("hash_mismatch");
        verify(requests, never()).closeOpen(any(), anyString(), anyLong());
    }

    @Test
    @DisplayName("should record an envelope refusal with no request and no sizes")
    void shouldRecordAnEnvelopeRefusal_withNoRequest() throws Exception {
        opened = Result.refusedAuthenticated(Stage.ENVELOPE, "bad_conversation", outer, null, device);

        run();

        assertThat(postedAck("refused").get("reason")).isEqualTo("unsupported_version");
        ArgumentCaptor<Send> added = ArgumentCaptor.forClass(Send.class);
        verify(sends).insertClaimed(added.capture());
        assertThat(added.getValue().requestId()).isNull();
        assertThat(added.getValue().fileCount()).isZero();
        assertThat(added.getValue().totalBytes()).isZero();
        verify(requests, never()).findByRefForUpdate(anyString(), anyString());
    }

    @Test
    @DisplayName("should sign but not store a refusal made before the signature verified")
    void shouldSignButNotStore_anUnauthenticatedRefusal() throws Exception {
        opened = Result.refused(Stage.OPENING, "not_opened");

        assertThat(run()).containsExactly(Map.entry(Outcome.REFUSED, 1));

        assertThat(postedAck("refused").get("reason")).isEqualTo("hash_mismatch");
        verify(sends, never()).insertClaimed(any());
        verify(sends, never()).finish(any(), anyString(), anyString(), any(), any(), anyLong(), any(), any());
        verify(requests, never()).closeOpen(any(), anyString(), anyLong());
    }

    @Test
    @DisplayName("should post a finished message's stored answer byte for byte, without opening it")
    void shouldReplayTheStoredAnswer_whenTheMessageWasFinished() throws Exception {
        for (String state : List.of(PortalMyCarlosInboundSendDao.REFUSED, PortalMyCarlosInboundSendDao.FILED)) {
            posted.clear();
            String stored = signed(state, PortalMyCarlosInboundSendDao.REFUSED.equals(state) ? "too_large" : null);
            when(sends.findForUpdate(CLINIC, DEVICE_KID, messageId.toString(), HEAD))
                    .thenReturn(Optional.of(seenAs(state, stored.getBytes(StandardCharsets.US_ASCII))));
            for (String portalState : List.of("received", "collected")) {
                posted.clear();
                claimedState = portalState;
                assertThat(run()).containsExactly(Map.entry(Outcome.REPLAYED, 1));
                assertThat(posted).containsExactly(state + " " + stored);
            }
        }
        assertThat(opens).isZero();
        verify(sends, never()).insertClaimed(any());
    }

    @Test
    @DisplayName("should post a stored collected only while the portal still holds the message as received")
    void shouldRepostCollected_onlyWhileThePortalHoldsItAsReceived() throws Exception {
        String stored = signed("collected", null);
        when(sends.findForUpdate(CLINIC, DEVICE_KID, messageId.toString(), HEAD))
                .thenReturn(Optional.of(seenAs(PortalMyCarlosInboundSendDao.PENDING_SCAN, null)));
        when(sends.collectedAck(SEND_ID)).thenReturn(Optional.of(stored.getBytes(StandardCharsets.US_ASCII)));

        assertThat(run()).containsExactly(Map.entry(Outcome.REPLAYED, 1));
        assertThat(posted).containsExactly("collected " + stored);

        posted.clear();
        claimedState = "collected";
        assertThat(run()).containsExactly(Map.entry(Outcome.WAITING, 1));
        assertThat(posted).isEmpty();

        claimedState = "received";
        when(sends.collectedAck(SEND_ID)).thenReturn(Optional.empty());
        assertThat(run()).containsExactly(Map.entry(Outcome.WAITING, 1));
        assertThat(posted).isEmpty();
        assertThat(opens).isZero();
    }

    @Test
    @DisplayName("should store collected but not post it when the portal already holds the message as collected")
    void shouldStoreButNotPost_whenThePortalAlreadyHoldsItAsCollected() throws Exception {
        claimedState = "collected";
        opened = new Result(Stage.OPENED, null, outer, envelope, device, List.of(stored("FAKE one")));

        assertThat(run()).containsExactly(Map.entry(Outcome.WAITING, 1));

        verify(sends).collected(any(), eq(NOW), any(), any());
        assertThat(posted).isEmpty();
        assertThat(quarantined()).isEqualTo(1);
    }

    @Test
    @DisplayName("should give no answer when the outer record does not name the ids exactly")
    void shouldGiveNoAnswer_whenTheOuterRecordNamesNoIds() throws Exception {
        outer.remove("chain_head");
        assertThat(run()).containsExactly(Map.entry(Outcome.UNANSWERABLE, 1));

        outer.put("chain_head", HEAD);
        outer.put("message_id", "1-1-1-1-1");
        assertThat(run()).containsExactly(Map.entry(Outcome.UNANSWERABLE, 1));

        outer.put("message_id", messageId.toString());
        outer.put("recipient_id", 42L);
        assertThat(run()).containsExactly(Map.entry(Outcome.UNANSWERABLE, 1));

        assertThat(posted).isEmpty();
        assertThat(opens).isZero();
    }

    @Test
    @DisplayName("should give no answer when an unauthenticated refusal cannot be signed for its ids")
    void shouldGiveNoAnswer_whenTheRefusalCannotBeSigned() throws Exception {
        outer.put("recipient_id", "not an id!");
        opened = Result.refused(Stage.OUTER, "bad_id");

        assertThat(run()).containsExactly(Map.entry(Outcome.UNANSWERABLE, 1));
        assertThat(posted).isEmpty();
    }

    @Test
    @DisplayName("should drop the quarantined files and post nothing when recording fails")
    void shouldDiscardTheFiles_whenRecordingFails() throws Exception {
        opened = new Result(Stage.OPENED, null, outer, envelope, device, List.of(stored("FAKE one"), stored("FAKE two")));
        when(sends.insertFile(any())).thenThrow(new IllegalStateException("FAKE conflict"));

        assertThat(run()).containsExactly(Map.entry(Outcome.NOT_DELIVERED, 1));

        assertThat(posted).isEmpty();
        assertThat(quarantined()).isZero();
    }

    @Test
    @DisplayName("should drop the files when another run recorded the message first")
    void shouldDiscardTheFiles_whenAnotherRunRecordedItFirst() throws Exception {
        opened = new Result(Stage.OPENED, null, outer, envelope, device, List.of(stored("FAKE one")));
        when(sends.findForUpdate(CLINIC, DEVICE_KID, messageId.toString(), HEAD))
                .thenReturn(Optional.empty(), Optional.of(seenAs(PortalMyCarlosInboundSendDao.QUARANTINED, null)));

        assertThat(run()).containsExactly(Map.entry(Outcome.WAITING, 1));

        verify(sends, never()).insertClaimed(any());
        assertThat(posted).isEmpty();
        assertThat(quarantined()).isZero();

        // The same race for an authenticated refusal: the other run's answer stands.
        when(sends.findForUpdate(CLINIC, DEVICE_KID, messageId.toString(), HEAD))
                .thenReturn(Optional.empty(), Optional.of(seenAs(PortalMyCarlosInboundSendDao.REFUSED, null)));
        opened = Result.refusedAuthenticated(Stage.CONTENT, "hash_mismatch", outer, envelope, device);
        assertThat(run()).containsExactly(Map.entry(Outcome.WAITING, 1));
        verify(sends, never()).insertClaimed(any());
        verify(sends, never()).finish(any(), anyString(), anyString(), any(), any(), anyLong(), any(), any());
        assertThat(posted).isEmpty();
    }

    @Test
    @DisplayName("should keep the stored answer when the portal does not take it")
    void shouldReportNotDelivered_whenThePortalDoesNotStoreTheAnswer() throws Exception {
        opened = new Result(Stage.OPENED, null, outer, envelope, device, List.of(stored("FAKE one")));
        resultAnswer = json(409, "{\"detail\":\"lease_expired\"}");

        assertThat(run()).containsExactly(Map.entry(Outcome.NOT_DELIVERED, 1));

        verify(sends).collected(any(), eq(NOW), any(), any());
        assertThat(quarantined()).as("recorded: the files stay").isEqualTo(1);

        for (String answer : List.of("{\"detail\":\"conflict\"}", "{\"detail\":\"not_found\"}", "{\"detail\":\"bad_ack\"}")) {
            posted.clear();
            resultAnswer = json(answer.contains("not_found") ? 404 : answer.contains("bad_ack") ? 422 : 409, answer);
            opened = Result.refused(Stage.OPENING, "not_opened");
            assertThat(run()).as(answer).containsExactly(Map.entry(Outcome.NOT_DELIVERED, 1));
        }
        posted.clear();
        resultAnswer = json(200, "{\"state\":\"refused\",\"recorded\":false}");
        assertThat(run()).as("already recorded").containsExactly(Map.entry(Outcome.REFUSED, 1));
    }

    @Test
    @DisplayName("should treat a lease lost while reading as not delivered")
    void shouldTreatALostLease_asNotDelivered() throws Exception {
        opened = null;
        PortalMyCarlosSendCollectionService service = new PortalMyCarlosSendCollectionService(CLINIC,
                new PortalMyCarlosSendJobClient(portal), sends, requests, transactions,
                (outerGiven, anytime, now, parts, gate) -> {
                    parts.envelope();
                    throw new AssertionError("the envelope came back");
                }, quarantine, signer(), () -> true, () -> NOW, new SecureRandom());

        assertThat(service.runOnce()).containsExactly(Map.entry(Outcome.NOT_DELIVERED, 1));
        assertThat(calls).contains("GET /internal/carlos/mycarlos/sends/" + SEND_ID + "/envelope");
        assertThat(posted).isEmpty();
    }

    @Test
    @DisplayName("should hand the opener the portal's envelope and chunks under the lease")
    void shouldReadThePartsUnderTheLease_forTheOpener() throws Exception {
        opened = Result.refused(Stage.OPENING, "not_opened");
        run();
        sealedAnswer = new Answer(200, "application/octet-stream", new byte[] {1, 2, 3});

        assertThat(partsGiven.envelope()).containsExactly(1, 2, 3);
        assertThat(partsGiven.chunk(1, 2)).containsExactly(1, 2, 3);
        assertThat(calls).contains("GET /internal/carlos/mycarlos/sends/" + SEND_ID + "/attachments/1/chunks/2");
    }

    @Test
    @DisplayName("should stop the run when the portal refuses the job itself")
    void shouldStopTheRun_whenThePortalRefusesTheJob() {
        opened = Result.refused(Stage.OPENING, "not_opened");
        resultAnswer = json(403, "{\"detail\":\"permission denied\"}");

        assertThatThrownBy(this::run).isInstanceOf(PortalMyCarlosSendJobClient.JobRefused.class);
    }

    @Test
    @DisplayName("should claim nothing when the feature is off")
    void shouldClaimNothing_whenTheFeatureIsOff() throws Exception {
        enabled = false;

        assertThat(run()).isEmpty();
        assertThat(calls).isEmpty();
    }

    @Test
    @DisplayName("should claim within the route file's limits")
    void shouldClaimWithinTheRouteLimits_forEveryRun() throws Exception {
        assertThat(PortalMyCarlosSendCollectionService.CLAIM_LIMIT)
                .isBetween(1, PortalMyCarlosSendJobClient.CLAIM_LIMIT_MAX);
        assertThat(PortalMyCarlosSendCollectionService.LEASE_SECONDS).isBetween(
                PortalMyCarlosSendJobClient.LEASE_SECONDS_MIN, PortalMyCarlosSendJobClient.LEASE_SECONDS_MAX);
        verify(sends, never()).anyTime(anyString(), anyInt(), anyLong(), anyLong());
    }
}
