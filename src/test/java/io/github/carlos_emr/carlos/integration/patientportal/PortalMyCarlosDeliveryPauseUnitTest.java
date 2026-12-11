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
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalService.Current;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalTypes.Bytes;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The on-switch's rollback promise at the outbox: a paused clinic (a gate off, or a clinic-mode readiness row failing)
 * leaves a queued copy {@code staged}, while a changed configuration fences it for good.
 *
 * <p>The distinction rests on one exception class. When paused, {@code PortalMyCarlosDeliveryApplicationService.current()}
 * throws a plain "unavailable" {@link IllegalStateException}; only the outbox's private {@code Ineligible} fences. A refactor
 * that turned the first into the second would fence every queued copy the moment an operator paused sending, so it is
 * pinned here. The DAOs, transactions and Portal client are mocked; the snapshot is the delivery contract fixture, sealed
 * with a real cipher, so {@code load} runs for real. {@code PortalMyCarlosDeliveryMariaIntegrationTest} covers the real
 * database when its credentials are given. FAKE identifiers only.
 *
 * @since 2026-12-03
 */
@Tag("unit")
@Tag("fast")
class PortalMyCarlosDeliveryPauseUnitTest {
    private static final String BASE = "https://portal.example.test";
    private static final String CONFIG = "a".repeat(64);

    private final PortalMyCarlosDeviceApprovalTransactions transactions = mock(PortalMyCarlosDeviceApprovalTransactions.class);
    private final PortalMyCarlosDeliveryOutboxDao outbox = mock(PortalMyCarlosDeliveryOutboxDao.class);
    private final PortalMyCarlosPatientBindingDao bindings = mock(PortalMyCarlosPatientBindingDao.class);
    private final PortalMyCarlosAcceptedDeviceDao devices = mock(PortalMyCarlosAcceptedDeviceDao.class);
    private final PatientPortalService portal = mock(PatientPortalService.class);
    private final PortalMyCarlosDeliveryClient client = mock(PortalMyCarlosDeliveryClient.class);
    private final PortalMyCarlosDeliveryCipher cipher = new PortalMyCarlosDeliveryCipher(1, Map.of(1, new byte[32]));
    private PatientPortalSettings settings;
    private PortalMyCarlosDeliveryOutboxDao.Row row;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void stageOneCopy() throws Exception {
        settings = PatientPortalSettings.fromProperties(Map.of(PatientPortalSettings.BASE_URL_KEY, BASE,
                PatientPortalSettings.CLINIC_ID_KEY, "clinic-a", PatientPortalSettings.SERVICE_TOKEN_KEY, "FAKE-service-token-only-00000001",
                PatientPortalSettings.STAFF_ASSERTION_KEY, PortalTestKeys.PRIVATE_KEY, PatientPortalSettings.STAFF_ASSERTION_KEY_ID, "FAKE-staff",
                PatientPortalSettings.CERTIFICATE_PINS_KEY, PortalTestKeys.UNUSED_TLS_PIN));
        var copy = PortalMyCarlosDeliveryProducerUnitTest.compose(PortalMyCarlosDeliveryProducerUnitTest.fixture());
        var snapshot = new PortalMyCarlosDeliverySnapshot("clinic-a", 123, copy.recipientId(), BASE,
                BASE + "/internal/carlos/patients/123/mycarlos/deliveries", CONFIG, 1, 0, "b".repeat(64), copy.deliveryId(),
                copy.device(), copy.signerKid(), copy.documentSha256(), copy.ciphertextSha256(), copy.createdAt(), copy.expiresAt(),
                copy.bodySha256(), copy.uploadBody());
        byte[] exact = snapshot.encode();
        var context = new PortalMyCarlosDeliveryCipher.Context("clinic-a", snapshot.deliveryId(), snapshot.device().kid(), "outbox");
        row = new PortalMyCarlosDeliveryOutboxDao.Row(7, 1, "clinic-a", snapshot.deliveryId(), snapshot.device().kid(), 123, 1, 0,
                CONFIG, new Bytes(cipher.seal(context, exact)), PortalMyCarlosDeviceApprovalCrypto.sha256(exact), "staged",
                null, null, 0, 0, null, null, null);
        when(outbox.find(7L)).thenReturn(Optional.of(row));
        when(transactions.withSigningInventory(any())).thenAnswer(call ->
                ((Function<Optional<PortalMyCarlosKeyInventory>, ?>) call.getArgument(0)).apply(Optional.empty()));
        when(transactions.withApprovalState(any())).thenAnswer(call -> ((Supplier<?>) call.getArgument(0)).get());
    }

    private PortalMyCarlosDeliveryOutboxService sender(Supplier<Current> current) {
        return new PortalMyCarlosDeliveryOutboxService(transactions, bindings, devices, outbox, cipher, current, portal, client,
                mock(SecurityInfoManager.class), Clock.fixed(Instant.ofEpochSecond(1792454400L), ZoneOffset.UTC));
    }

    @Test
    void shouldLeaveTheCopyStagedAndSendNothing_whenSendingIsPaused() {
        Supplier<Current> paused = () -> { throw new IllegalStateException("myCarlos delivery is unavailable or changed"); };

        assertThatThrownBy(() -> sender(paused).send(7L)).isInstanceOf(IllegalStateException.class);

        verify(outbox, never()).terminal(any(), anyString());
        verify(outbox, never()).claim(any(), anyString(), anyLong(), anyLong());
        verifyNoInteractions(client);
    }

    @Test
    void shouldFenceTheCopy_whenThePublicBaseChangedWhileItWasQueued() {
        var moved = Current.fromValidated(settings, "https://other.example.test", true, true);

        assertThat(sender(() -> moved).send(7L)).isEqualTo(PortalMyCarlosDeliveryOutboxService.SendResult.NOT_CLAIMED);

        verify(outbox).terminal(row, "fenced");
        verify(outbox, never()).claim(any(), anyString(), anyLong(), anyLong());
        verifyNoInteractions(client);
    }
}
