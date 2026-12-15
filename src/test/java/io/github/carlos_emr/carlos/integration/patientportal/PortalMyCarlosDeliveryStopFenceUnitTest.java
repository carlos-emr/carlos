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
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalService.Current;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalTypes.Bytes;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The outbox's own stop check: once the patient asked the clinic to stop sending to myCarlos, the outbox stages no
 * new copy and fences a queued one at its claim, before it reads the binding or the device, and nothing reaches the
 * portal. {@code PortalMyCarlosDeliveryApplicationService} refuses the staff send first, and the portal refuses an
 * upload (409 {@code sending_stopped}); this check is what holds for a copy that was queued before the stop arrived.
 *
 * <p>The snapshot is the delivery contract fixture, sealed with a real cipher and made for the configuration in force,
 * so every check before the stop passes: each test with no stop shows that by reaching the binding lookup. The DAOs,
 * transactions and portal client are mocked. FAKE identifiers only. The stop's SQL is covered on H2 by
 * {@code PortalMyCarlosStopSendingH2IntegrationTest}.
 *
 * @since 2026-12-15
 */
@Tag("unit")
@Tag("fast")
class PortalMyCarlosDeliveryStopFenceUnitTest {
    private static final String BASE = "https://portal.example.test";
    private static final String TARGET = BASE + "/internal/carlos/patients/123/mycarlos/deliveries";

    private final PortalMyCarlosDeviceApprovalTransactions transactions = mock(PortalMyCarlosDeviceApprovalTransactions.class);
    private final PortalMyCarlosDeliveryOutboxDao outbox = mock(PortalMyCarlosDeliveryOutboxDao.class);
    private final PortalMyCarlosPatientBindingDao bindings = mock(PortalMyCarlosPatientBindingDao.class);
    private final PortalMyCarlosAcceptedDeviceDao devices = mock(PortalMyCarlosAcceptedDeviceDao.class);
    private final PatientPortalService portal = mock(PatientPortalService.class);
    private final PortalMyCarlosDeliveryClient client = mock(PortalMyCarlosDeliveryClient.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final PortalMyCarlosDeliveryCipher cipher = new PortalMyCarlosDeliveryCipher(1, Map.of(1, new byte[32]));
    private Current current;
    private PortalMyCarlosDeliveryComposer.Copy copy;
    private PortalMyCarlosDeliverySnapshot snapshot;
    private PortalMyCarlosDeliveryOutboxDao.Row row;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void queueOneCopy() throws Exception {
        var settings = PatientPortalSettings.fromProperties(Map.of(PatientPortalSettings.BASE_URL_KEY, BASE,
                PatientPortalSettings.CLINIC_ID_KEY, "clinic-a", PatientPortalSettings.SERVICE_TOKEN_KEY, "FAKE-service-token-only-00000001",
                PatientPortalSettings.STAFF_ASSERTION_KEY, PortalTestKeys.PRIVATE_KEY, PatientPortalSettings.STAFF_ASSERTION_KEY_ID, "FAKE-staff",
                PatientPortalSettings.CERTIFICATE_PINS_KEY, PortalTestKeys.UNUSED_TLS_PIN));
        current = Current.fromValidated(settings, BASE, true, true);
        String config = HexFormat.of().formatHex(current.hash().copy());
        copy = PortalMyCarlosDeliveryProducerUnitTest.compose(PortalMyCarlosDeliveryProducerUnitTest.fixture());
        snapshot = new PortalMyCarlosDeliverySnapshot("clinic-a", 123, copy.recipientId(), BASE, TARGET, config, 1, 0,
                "b".repeat(64), copy.deliveryId(), copy.device(), copy.signerKid(), copy.documentSha256(), copy.ciphertextSha256(),
                copy.createdAt(), copy.expiresAt(), copy.bodySha256(), copy.uploadBody());
        byte[] exact = snapshot.encode();
        var context = new PortalMyCarlosDeliveryCipher.Context("clinic-a", snapshot.deliveryId(), snapshot.device().kid(), "outbox");
        row = new PortalMyCarlosDeliveryOutboxDao.Row(7, 1, "clinic-a", snapshot.deliveryId(), snapshot.device().kid(), 123, 1, 0,
                config, new Bytes(cipher.seal(context, exact)), PortalMyCarlosDeviceApprovalCrypto.sha256(exact), "staged",
                null, null, 0, 0, null, null, null);
        when(outbox.find(7L)).thenReturn(Optional.of(row));
        when(portal.myCarlosClinicId()).thenReturn("clinic-a");
        when(portal.myCarlosDeliveryTarget(123)).thenReturn(URI.create(TARGET));
        when(security.hasPrivilege(any(), anyString(), anyString(), anyString())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        when(transactions.withSigningInventory(any())).thenAnswer(call ->
                ((Function<Optional<PortalMyCarlosKeyInventory>, ?>) call.getArgument(0)).apply(Optional.empty()));
        when(transactions.withApprovalState(any())).thenAnswer(call -> ((Supplier<?>) call.getArgument(0)).get());
    }

    private PortalMyCarlosDeliveryOutboxService sender() {
        return new PortalMyCarlosDeliveryOutboxService(transactions, bindings, devices, outbox, cipher, () -> current, portal, client,
                security, Clock.fixed(Instant.ofEpochSecond(1792454400L), ZoneOffset.UTC));
    }

    private void patientStopped(boolean stopped) {
        when(outbox.sendingStopped("clinic-a", copy.recipientId())).thenReturn(stopped);
    }

    private static LoggedInInfo staff() {
        var provider = mock(Provider.class);
        when(provider.getProviderNo()).thenReturn("999998");
        var identity = new Security();
        identity.setSecurityNo(7);
        return new LoggedInInfo(null, null, provider, identity, Locale.ENGLISH);
    }

    @Test
    void shouldFenceAQueuedCopy_whenThePatientStoppedSendingBeforeItsClaim() {
        patientStopped(true);

        assertThat(sender().send(7L)).isEqualTo(PortalMyCarlosDeliveryOutboxService.SendResult.NOT_CLAIMED);

        verify(outbox).terminal(row, "fenced");
        verify(outbox, never()).claim(any(), anyString(), anyLong(), anyLong());
        verify(bindings, never()).findByClinicPatientForUpdate(anyString(), anyInt());
        verifyNoInteractions(client);
    }

    @Test
    void shouldReachTheBindingCheck_whenThePatientHasNotStoppedSending() {
        patientStopped(false);

        // No binding is stubbed, so the claim still fences; what matters is that every check before the stop passed.
        assertThat(sender().send(7L)).isEqualTo(PortalMyCarlosDeliveryOutboxService.SendResult.NOT_CLAIMED);

        verify(outbox).sendingStopped("clinic-a", copy.recipientId());
        verify(bindings).findByClinicPatientForUpdate("clinic-a", 123);
        verifyNoInteractions(client);
    }

    @Test
    void shouldStageNothing_whenThePatientStoppedSending() {
        patientStopped(true);

        assertThatThrownBy(() -> sender().stage(staff(), copy, snapshot)).isInstanceOf(IllegalStateException.class);

        verify(outbox, never()).insertOriginal(anyString(), anyString(), anyString(), any(), anyLong());
        verify(outbox, never()).insert(anyLong(), any(), any(), anyString());
        verify(bindings, never()).findByClinicPatientForUpdate(anyString(), anyInt());
        verifyNoInteractions(client);
    }

    @Test
    void shouldReachTheBindingCheckWhenStaging_whenThePatientHasNotStoppedSending() {
        patientStopped(false);

        assertThatThrownBy(() -> sender().stage(staff(), copy, snapshot)).isInstanceOf(IllegalStateException.class);

        verify(outbox).sendingStopped("clinic-a", copy.recipientId());
        verify(bindings).findByClinicPatientForUpdate("clinic-a", 123);
        verify(outbox, never()).insert(anyLong(), any(), any(), anyString());
    }
}
