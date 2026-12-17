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
import static org.mockito.Mockito.mock;

import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalService.Current;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalTypes.Bytes;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The receipt check tells CARLOS's own fault apart from a bad receipt. It reads the copy's snapshot (and, for a copy
 * already picked up, the receipt it kept) a second time, after the feed collector's first load passed. A failure of
 * that read is {@link PortalMyCarlosDeliveryOutboxService.LocalCopyUnreadable}, which holds the feed for an operator;
 * a receipt that fails its check stays an {@link IllegalArgumentException} or {@link IllegalStateException}, which
 * marks only that copy "Needs checking". {@code PortalMyCarlosDeliverySyncSkipUnitTest} covers what the collector does
 * with each.
 *
 * <p>The snapshot is the delivery contract fixture, sealed with a real cipher, as in
 * {@code PortalMyCarlosDeliveryStopFenceUnitTest}. FAKE identifiers only.
 *
 * @since 2026-12-16
 */
@Tag("unit")
@Tag("fast")
class PortalMyCarlosDeliveryReceiptCheckUnitTest {
    private static final String BASE = "https://portal.example.test";
    private static final String TARGET = BASE + "/internal/carlos/patients/123/mycarlos/deliveries";
    /** The receipt's id: the verifier requires a UUID. FAKE, fixed. */
    private static final String JTI = "3f2b8c1e-6a4d-4b7e-9c21-5d8e7f6a1b20";

    private final PortalMyCarlosDeliveryCipher cipher = new PortalMyCarlosDeliveryCipher(1, Map.of(1, new byte[32]));
    private String config;
    private PortalMyCarlosDeliverySnapshot snapshot;
    private byte[] exact;
    private byte[] sealed;

    @BeforeEach
    void sealOneCopy() throws Exception {
        var settings = PatientPortalSettings.fromProperties(Map.of(PatientPortalSettings.BASE_URL_KEY, BASE,
                PatientPortalSettings.CLINIC_ID_KEY, "clinic-a", PatientPortalSettings.SERVICE_TOKEN_KEY, "FAKE-service-token-only-00000001",
                PatientPortalSettings.STAFF_ASSERTION_KEY, PortalTestKeys.PRIVATE_KEY, PatientPortalSettings.STAFF_ASSERTION_KEY_ID, "FAKE-staff",
                PatientPortalSettings.CERTIFICATE_PINS_KEY, PortalTestKeys.UNUSED_TLS_PIN));
        Current current = Current.fromValidated(settings, BASE, true, true);
        config = HexFormat.of().formatHex(current.hash().copy());
        var copy = PortalMyCarlosDeliveryProducerUnitTest.compose(PortalMyCarlosDeliveryProducerUnitTest.fixture());
        snapshot = new PortalMyCarlosDeliverySnapshot("clinic-a", 123, copy.recipientId(), BASE, TARGET, config, 1, 0,
                "b".repeat(64), copy.deliveryId(), copy.device(), copy.signerKid(), copy.documentSha256(), copy.ciphertextSha256(),
                copy.createdAt(), copy.expiresAt(), copy.bodySha256(), copy.uploadBody());
        exact = snapshot.encode();
        sealed = cipher.seal(new PortalMyCarlosDeliveryCipher.Context("clinic-a", snapshot.deliveryId(), snapshot.device().kid(),
                "outbox"), exact);
    }

    private PortalMyCarlosDeliveryOutboxDao.Row row(byte[] stored, String hash) {
        return new PortalMyCarlosDeliveryOutboxDao.Row(7, 1, "clinic-a", snapshot.deliveryId(), snapshot.device().kid(), 123, 1, 0,
                config, new Bytes(stored), hash, "waiting", null, null, 0, 0, null, null, null);
    }

    private PortalMyCarlosDeliveryOutboxService sender() {
        // checkReceipt reads only the row and the cipher: nothing else is reached, so the rest are bare mocks.
        return new PortalMyCarlosDeliveryOutboxService(mock(PortalMyCarlosDeviceApprovalTransactions.class),
                mock(PortalMyCarlosPatientBindingDao.class), mock(PortalMyCarlosAcceptedDeviceDao.class),
                mock(PortalMyCarlosDeliveryOutboxDao.class), cipher, () -> null, mock(PatientPortalService.class),
                mock(PortalMyCarlosDeliveryClient.class), mock(SecurityInfoManager.class),
                Clock.fixed(Instant.ofEpochSecond(1792454400L), ZoneOffset.UTC));
    }

    @Test
    void shouldReportCarlosOwnFault_whenItsSealedCopyNoLongerOpens() {
        byte[] damaged = sealed.clone();
        damaged[damaged.length - 1] ^= 1;
        var row = row(damaged, PortalMyCarlosDeviceApprovalCrypto.sha256(exact));
        assertThatThrownBy(() -> sender().checkReceipt(row, "FAKE.receipt.unused"))
                .isInstanceOf(PortalMyCarlosDeliveryOutboxService.LocalCopyUnreadable.class)
                .hasCauseInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldReportCarlosOwnFault_whenItsCopyNoLongerMatchesItsStoredHash() {
        var row = row(sealed, "0".repeat(64));
        assertThatThrownBy(() -> sender().checkReceipt(row, "FAKE.receipt.unused"))
                .isInstanceOf(PortalMyCarlosDeliveryOutboxService.LocalCopyUnreadable.class);
    }

    /** A receipt for this copy, signed with the contract fixture's FAKE device key (as the MariaDB test signs one). */
    private String receipt(String jti) throws Exception {
        byte[] payload = PortalMyCarlosDeliveryCodec.canonical(Map.of("typ", "mycarlos-delivery-receipt", "aud", "carlos-delivery-receipt",
                "delivery_id", snapshot.deliveryId(), "recipient_id", snapshot.recipientId(), "device_key_id", snapshot.device().kid(),
                "ciphertext_sha256", snapshot.ciphertextSha256(), "document_sha256", snapshot.documentSha256(), "picked_up_at", 1792454400L,
                "vault_head_link", "a".repeat(64), "jti", jti));
        byte[] seed = MessageDigest.getInstance("SHA-256").digest("FAKE delivery contract test key: device 1 ed25519".getBytes(StandardCharsets.UTF_8));
        byte[] prefix = HexFormat.of().parseHex("302e020100300506032b657004220420");
        var key = KeyFactory.getInstance("Ed25519").generatePrivate(
                new PKCS8EncodedKeySpec(ByteBuffer.allocate(prefix.length + seed.length).put(prefix).put(seed).array()));
        Signature signer = Signature.getInstance("Ed25519");
        signer.initSign(key);
        signer.update(payload);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(payload) + "."
                + Base64.getUrlEncoder().withoutPadding().encodeToString(signer.sign());
    }

    /** A copy already picked up, holding {@code keptSealed} as its kept receipt for {@code compact}. */
    private PortalMyCarlosDeliveryOutboxDao.Row pickedUp(String compact, String jti, byte[] keptSealed) {
        byte[] exactReceipt = compact.getBytes(StandardCharsets.US_ASCII);
        return new PortalMyCarlosDeliveryOutboxDao.Row(7, 1, "clinic-a", snapshot.deliveryId(), snapshot.device().kid(), 123, 1, 0,
                config, new Bytes(sealed), PortalMyCarlosDeviceApprovalCrypto.sha256(exact), "picked_up", null, null, 0, 0,
                new Bytes(keptSealed), PortalMyCarlosDeviceApprovalCrypto.sha256(exactReceipt), jti);
    }

    private byte[] sealReceipt(String compact) {
        return cipher.seal(new PortalMyCarlosDeliveryCipher.Context("clinic-a", snapshot.deliveryId(), snapshot.device().kid(), "receipt"),
                compact.getBytes(StandardCharsets.US_ASCII));
    }

    @Test
    void shouldReportCarlosOwnFault_whenAPickedUpCopysKeptReceiptNoLongerOpens() throws Exception {
        String compact = receipt(JTI);
        byte[] damaged = sealReceipt(compact);
        damaged[damaged.length - 1] ^= 1;
        // The snapshot opens and the receipt is good for it, so the check reaches the kept receipt; that read fails.
        assertThatThrownBy(() -> sender().checkReceipt(pickedUp(compact, JTI, damaged), compact))
                .isInstanceOf(PortalMyCarlosDeliveryOutboxService.LocalCopyUnreadable.class)
                .hasCauseInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldAcceptTheSameReceipt_whenAPickedUpCopysKeptReceiptOpens() throws Exception {
        // Control for the case above: the same receipt and copy, with the kept receipt intact, is accepted, so the
        // failure above is the kept receipt's read and nothing earlier.
        String compact = receipt(JTI);
        var proof = sender().checkReceipt(pickedUp(compact, JTI, sealReceipt(compact)), compact);
        assertThat(proof.jti()).isEqualTo(JTI);
    }

    @Test
    void shouldReportABadReceipt_whenTheCopyReadsButTheReceiptFailsItsCheck() {
        // Control: the same copy, intact, reads; the receipt is what fails, and that is not CARLOS's own fault.
        var row = row(sealed, PortalMyCarlosDeviceApprovalCrypto.sha256(exact));
        assertThatThrownBy(() -> sender().checkReceipt(row, "FAKE.receipt.unused"))
                .isInstanceOfAny(IllegalArgumentException.class, IllegalStateException.class)
                .isNotInstanceOf(PortalMyCarlosDeliveryOutboxService.LocalCopyUnreadable.class);
    }
}
