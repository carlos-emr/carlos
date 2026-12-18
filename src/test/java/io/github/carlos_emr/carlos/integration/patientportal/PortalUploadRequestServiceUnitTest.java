/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalTypes.Bytes;
import java.io.IOException;
import java.security.KeyPair;
import java.security.SecureRandom;
import java.security.Signature;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters;
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * The rules around one upload request: who it goes to, the clinic's limits, and what the clinic's
 * record says when the portal refuses or does not answer. FAKE patients, keys and words.
 *
 * @since 2026-12-15
 */
@Tag("unit")
@Tag("patient-portal")
class PortalUploadRequestServiceUnitTest {
    private static final String CLINIC = "clinic-FAKE0001";
    private static final String RECIPIENT = "rcp-FAKE0001aaaaaaaaaaaa";
    private static final int PATIENT = 4242;
    private static final long NOW = 1_792_364_400L;
    private static final String REF = "FAKErefFAKErefFAKEref0";
    private static final KeyPair CLINIC_PAIR = PortalMyCarlosKeyTestFixtures.pair();
    private static final PatientPortalStaffContext STAFF = new PatientPortalStaffContext("999001",
            "FAKE Nurse", Set.of(PatientPortalStaffContext.PERMISSION_UPLOAD_REQUEST_MANAGE));

    private PortalMyCarlosDeviceApprovalTransactions transactions;
    private PortalMyCarlosPatientBindingDao bindings;
    private PortalMyCarlosAcceptedDeviceDao devices;
    private PortalUploadRequestDao requests;
    private PatientPortalService portal;
    private boolean enabled;
    private final List<PortalMyCarlosAcceptedDevice> history = new ArrayList<>();
    private final List<PortalUploadRequestDao.Row> open = new ArrayList<>();

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        transactions = mock(PortalMyCarlosDeviceApprovalTransactions.class);
        when(transactions.withApprovalState(any())).thenAnswer(call -> ((Supplier<Object>) call.getArgument(0)).get());
        bindings = mock(PortalMyCarlosPatientBindingDao.class);
        PortalMyCarlosPatientBinding binding = mock(PortalMyCarlosPatientBinding.class);
        when(binding.id()).thenReturn(7L);
        when(binding.recipientId()).thenReturn(RECIPIENT);
        when(bindings.findByClinicPatientForUpdate(CLINIC, PATIENT)).thenReturn(Optional.of(binding));
        devices = mock(PortalMyCarlosAcceptedDeviceDao.class);
        when(devices.historyForUpdate(eq(7L), anyLong(), anyInt())).thenAnswer(call -> {
            long after = call.getArgument(1);
            int limit = call.getArgument(2);
            return history.stream().filter(device -> device.id() > after).limit(limit).toList();
        });
        requests = mock(PortalUploadRequestDao.class);
        when(requests.openForPatientForUpdate(CLINIC, PATIENT, NOW)).thenAnswer(call -> List.copyOf(open));
        when(requests.insert(any())).thenAnswer(call -> ((PortalUploadRequestDao.Row) call.getArgument(0)).withId(31));
        portal = mock(PatientPortalService.class);
        when(portal.createUploadRequest(anyInt(), any(), any())).thenReturn(true);
        enabled = true;
        history.clear();
        open.clear();
    }

    private PortalUploadRequestService service() {
        var signer = new PortalMyCarlosSendCompactComposer(PortalMyCarlosKeyTestFixtures.key(CLINIC_PAIR),
                (bytes, kid) -> {
                    try {
                        Signature signature = Signature.getInstance("SHA256withECDSAinP1363Format");
                        signature.initSign(CLINIC_PAIR.getPrivate());
                        signature.update(bytes);
                        return signature.sign();
                    } catch (Exception failure) {
                        throw new IOException("FAKE signing failed", failure);
                    }
                });
        return new PortalUploadRequestService(transactions, bindings, devices, requests, () -> enabled, () -> CLINIC,
                () -> signer, () -> REF, Clock.fixed(Instant.ofEpochSecond(NOW), ZoneOffset.UTC));
    }

    /** A FAKE device in the patient's history; a removed one has {@code current} false. */
    private PortalMyCarlosAcceptedDevice device(long id, boolean current) {
        SecureRandom random = new SecureRandom();
        byte[] x = new X25519PrivateKeyParameters(random).generatePublicKey().getEncoded();
        byte[] ed = new Ed25519PrivateKeyParameters(random).generatePublicKey().getEncoded();
        PortalMyCarlosAcceptedDevice device = mock(PortalMyCarlosAcceptedDevice.class);
        when(device.id()).thenReturn(id);
        when(device.current()).thenReturn(current);
        when(device.kid()).thenReturn(PortalMyCarlosDeviceApprovalCrypto.deviceKeyId(x, ed));
        when(device.x25519()).thenReturn(new Bytes(x));
        when(device.ed25519()).thenReturn(new Bytes(ed));
        history.add(device);
        return device;
    }

    private static PortalUploadRequestService.Ask ask(String provider) {
        return new PortalUploadRequestService.Ask(PATIENT, provider, "Dr. FAKE Provider", "999001",
                "FAKE: your last blood test result.", "FAKE: to review before your visit.", 3, 7);
    }

    private static PortalUploadRequestDao.Row openRow(String provider) {
        return new PortalUploadRequestDao.Row(1, CLINIC, "FAKEotherFAKEotherFAK0", PATIENT, RECIPIENT, provider,
                "FAKE need", "FAKE why", 3, 1, NOW - 10, NOW + 100, "FAKE-kid", "a.b", new byte[32],
                PortalUploadRequestDao.OPEN, null, "999001", NOW - 10, 0);
    }

    @Test
    @DisplayName("should treat two rows with the same columns as equal, the digest by its bytes")
    void shouldCompareRows_byColumnsAndDigestBytes() {
        var row = openRow("999002");
        byte[] otherDigest = new byte[32];
        otherDigest[0] = 1;
        var changedDigest = new PortalUploadRequestDao.Row(1, CLINIC, "FAKEotherFAKEotherFAK0", PATIENT, RECIPIENT,
                "999002", "FAKE need", "FAKE why", 3, 1, NOW - 10, NOW + 100, "FAKE-kid", "a.b", otherDigest,
                PortalUploadRequestDao.OPEN, null, "999001", NOW - 10, 0);

        // Each openRow has its own array: equal only if the bytes are compared.
        assertThat(row).isEqualTo(openRow("999002")).hasSameHashCodeAs(openRow("999002"));
        assertThat(row).isNotEqualTo(changedDigest);
        assertThat(row).isNotEqualTo(openRow("999003"));
        assertThat(row).isNotEqualTo(row.withId(9));
    }

    private static String reason(Throwable thrown) {
        return ((PortalUploadRequestService.Refusal) thrown).reason();
    }

    @Test
    @DisplayName("should record the request as open and send one copy to each current device")
    void shouldRecordAndSend_toEveryCurrentDevice() {
        var first = device(1, true);
        device(2, false);
        var third = device(3, true);

        var listed = service().ask(ask("999002"), portal, STAFF);

        var sent = ArgumentCaptor.forClass(PortalUploadRequestComposer.Composed.class);
        verify(portal).createUploadRequest(eq(PATIENT), sent.capture(), eq(STAFF));
        assertThat(sent.getValue().copies()).extracting(PortalUploadRequestComposer.Copy::deviceKeyId)
                .containsExactly(first.kid(), third.kid());
        assertThat(sent.getValue().requestRef()).isEqualTo(REF);
        assertThat(sent.getValue().recipientId()).isEqualTo(RECIPIENT);
        assertThat(sent.getValue().expiresAt()).isEqualTo(NOW + 7 * 86_400);
        var stored = ArgumentCaptor.forClass(PortalUploadRequestDao.Row.class);
        verify(requests).insert(stored.capture());
        assertThat(stored.getValue().state()).isEqualTo("open");
        assertThat(stored.getValue().providerNo()).isEqualTo("999002");
        assertThat(stored.getValue().createdByProviderNo()).isEqualTo("999001");
        assertThat(stored.getValue().signedRequest()).isEqualTo(sent.getValue().signed());
        assertThat(stored.getValue().requestSha256()).hasSize(32);
        assertThat(stored.getValue().maxBytes()).isEqualTo(PortalMyCarlosSendContract.PHASE1_MESSAGE_MAX_BYTES);
        assertThat(listed.requestRef()).isEqualTo(REF);
        assertThat(listed.state()).isEqualTo("open");
        verify(requests, never()).closeOpen(any(), any(), anyLong());
    }

    @Test
    @DisplayName("should find a current device behind more than a page of removed ones")
    void shouldFindCurrentDevice_behindAPageOfRemovedOnes() {
        for (int id = 1; id <= 60; id++) {
            device(id, false);
        }
        var current = device(61, true);

        service().ask(ask("999002"), portal, STAFF);

        var sent = ArgumentCaptor.forClass(PortalUploadRequestComposer.Composed.class);
        verify(portal).createUploadRequest(eq(PATIENT), sent.capture(), eq(STAFF));
        assertThat(sent.getValue().copies()).extracting(PortalUploadRequestComposer.Copy::deviceKeyId)
                .containsExactly(current.kid());
    }

    @Test
    @DisplayName("should make nothing when the feature is off, no app is connected or a limit is reached")
    void shouldMakeNothing_whenOffUnconnectedOrOverALimit() {
        // Off.
        enabled = false;
        device(1, true);
        assertThatThrownBy(() -> service().ask(ask("999002"), portal, STAFF))
                .isInstanceOfSatisfying(PortalUploadRequestService.Refusal.class,
                        refusal -> assertThat(reason(refusal)).isEqualTo("disabled"));
        verifyNoInteractions(bindings, requests, portal);
        enabled = true;
        // Only removed devices.
        history.clear();
        device(1, false);
        assertThatThrownBy(() -> service().ask(ask("999002"), portal, STAFF))
                .satisfies(thrown -> assertThat(reason(thrown)).isEqualTo("not_connected"));
        // No binding at all.
        when(bindings.findByClinicPatientForUpdate(CLINIC, PATIENT)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service().ask(ask("999002"), portal, STAFF))
                .satisfies(thrown -> assertThat(reason(thrown)).isEqualTo("not_connected"));
        verify(requests, never()).insert(any());
        verifyNoInteractions(portal);
    }

    @Test
    @DisplayName("should hold one open request per provider and three per patient")
    void shouldHoldTheLimits_perProviderAndPerPatient() {
        device(1, true);
        open.add(openRow("999002"));
        assertThatThrownBy(() -> service().ask(ask("999002"), portal, STAFF))
                .satisfies(thrown -> assertThat(reason(thrown)).isEqualTo("provider_limit"));
        open.add(openRow("999003"));
        open.add(openRow("999004"));
        assertThatThrownBy(() -> service().ask(ask("999005"), portal, STAFF))
                .satisfies(thrown -> assertThat(reason(thrown)).isEqualTo("patient_limit"));
        verify(requests, never()).insert(any());
        verifyNoInteractions(portal);
        // Control: with two open, from other providers, a third provider may ask.
        open.remove(2);
        service().ask(ask("999005"), portal, STAFF);
        verify(requests).insert(any());
    }

    @Test
    @DisplayName("should name the broken rule and store nothing when the words break the contract")
    void shouldNameTheRule_whenTheWordsBreakTheContract() {
        device(1, true);
        var tooLong = new PortalUploadRequestService.Ask(PATIENT, "999002", "Dr. FAKE Provider", "999001",
                "x".repeat(513), "FAKE why", 3, 7);
        var tooManyDays = new PortalUploadRequestService.Ask(PATIENT, "999002", "Dr. FAKE Provider", "999001",
                "FAKE need", "FAKE why", 3, 31);
        var tooManyFiles = new PortalUploadRequestService.Ask(PATIENT, "999002", "Dr. FAKE Provider", "999001",
                "FAKE need", "FAKE why", 11, 7);

        assertThatThrownBy(() -> service().ask(tooLong, portal, STAFF)).satisfies(thrown -> {
            assertThat(reason(thrown)).isEqualTo("need_too_long");
            assertThat(thrown.getMessage()).doesNotContain("xxxx");
        });
        assertThatThrownBy(() -> service().ask(tooManyDays, portal, STAFF))
                .satisfies(thrown -> assertThat(reason(thrown)).isEqualTo("lifetime_too_long"));
        assertThatThrownBy(() -> service().ask(tooManyFiles, portal, STAFF))
                .satisfies(thrown -> assertThat(reason(thrown)).isEqualTo("bad_limit"));
        verify(requests, never()).insert(any());
        verifyNoInteractions(portal);
    }

    @Test
    @DisplayName("should close the record when the portal refuses and keep it open when the answer is lost")
    void shouldCloseOrKeepTheRecord_byWhatThePortalAnswered() {
        device(1, true);
        when(requests.closeOpen(any(), any(), anyLong())).thenReturn(true);
        // The patient's devices changed on the portal side.
        when(portal.createUploadRequest(anyInt(), any(), any()))
                .thenThrow(PatientPortalException.ofStatus(422, "/t", "device_not_accepted"));
        assertThatThrownBy(() -> service().ask(ask("999002"), portal, STAFF))
                .satisfies(thrown -> assertThat(reason(thrown)).isEqualTo("devices_changed"));
        var closed = ArgumentCaptor.forClass(PortalUploadRequestDao.Row.class);
        verify(requests).closeOpen(closed.capture(), eq("withdrawn"), eq(NOW));
        assertThat(closed.getValue().id()).isEqualTo(31);

        // A lost answer: the patient may have it, so the record stays open.
        portal = mock(PatientPortalService.class);
        when(portal.createUploadRequest(anyInt(), any(), any()))
                .thenThrow(PatientPortalException.ofStatus(502, "/t", null));
        requests = mock(PortalUploadRequestDao.class);
        when(requests.openForPatientForUpdate(CLINIC, PATIENT, NOW)).thenReturn(List.of());
        when(requests.insert(any())).thenAnswer(call -> ((PortalUploadRequestDao.Row) call.getArgument(0)).withId(32));
        assertThatThrownBy(() -> service().ask(ask("999002"), portal, STAFF))
                .satisfies(thrown -> assertThat(reason(thrown)).isEqualTo("outcome_unknown"));
        verify(requests).insert(any());
        verify(requests, never()).closeOpen(any(), any(), anyLong());
    }

    @Test
    @DisplayName("should list a past-due open request as expired and nothing when the feature is off")
    void shouldListPastDueAsExpired_whenReadingTheRecord() {
        var pastDue = new PortalUploadRequestDao.Row(2, CLINIC, REF, PATIENT, RECIPIENT, "999002", "FAKE need",
                "FAKE why", 3, 1, NOW - 200, NOW, "FAKE-kid", "a.b", new byte[32], PortalUploadRequestDao.OPEN, null,
                "999001", NOW - 200, 0);
        when(requests.latestForPatient(CLINIC, PATIENT, 20)).thenReturn(List.of(openRow("999003"), pastDue));

        var listed = service().latest(PATIENT, 20);

        assertThat(listed).extracting(PortalUploadRequestService.Listed::state).containsExactly("open", "expired");
        enabled = false;
        assertThat(service().latest(PATIENT, 20)).isEmpty();
    }
}
