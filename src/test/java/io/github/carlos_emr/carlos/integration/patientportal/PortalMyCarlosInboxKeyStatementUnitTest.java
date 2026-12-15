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

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.SecureRandom;
import java.security.Signature;
import java.util.List;
import java.util.Map;
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The clinic's inbox keyring file and the signed statements written from it, checked the way the
 * patient's app checks them: signature first, then the app's rules, with what the app remembers of
 * earlier statements. FAKE keys only.
 *
 * @since 2026-12-15
 */
@Tag("unit")
@Tag("patient-portal")
class PortalMyCarlosInboxKeyStatementUnitTest {
    private static final String CLINIC = "clinic-FAKE0001";
    private static final long NOW = 1_792_450_800L;
    private static final KeyPair CLINIC_PAIR = PortalMyCarlosKeyTestFixtures.pair();
    private static final String KEY_A = fakePrivateKey();
    private static final String KEY_B = fakePrivateKey();
    private static final String KEY_C = fakePrivateKey();

    private static String fakePrivateKey() {
        return PortalMyCarlosSendJson.base64Url(new X25519PrivateKeyParameters(new SecureRandom()).getEncoded());
    }

    private static String kidOf(String privateKey) {
        byte[] secret = PortalMyCarlosSendJson.base64UrlDecode(privateKey);
        return PortalMyCarlosSendContract.inboxKeyKid(
                new X25519PrivateKeyParameters(secret, 0).generatePublicKey().getEncoded());
    }

    private static PortalMyCarlosInboxKeyring keyring(String... lines) {
        return PortalMyCarlosInboxKeyring.parse(String.join("\n", lines).getBytes(StandardCharsets.US_ASCII));
    }

    private static PortalMyCarlosSendCompactComposer signer() {
        return new PortalMyCarlosSendCompactComposer(PortalMyCarlosKeyTestFixtures.key(CLINIC_PAIR), (bytes, kid) -> {
            try {
                Signature signature = Signature.getInstance("SHA256withECDSAinP1363Format");
                signature.initSign(CLINIC_PAIR.getPrivate());
                signature.update(bytes);
                return signature.sign();
            } catch (Exception failure) {
                throw new java.io.IOException("FAKE signing failed", failure);
            }
        });
    }

    /** The app's side: the signature over the statement's own domain, then the parsed payload. */
    private static Object verified(String compact) throws Exception {
        String[] halves = compact.split("\\.", -1);
        assertThat(halves).hasSize(2);
        byte[] payload = PortalMyCarlosSendJson.base64UrlDecode(halves[0]);
        Signature check = Signature.getInstance("SHA256withECDSAinP1363Format");
        check.initVerify(CLINIC_PAIR.getPublic());
        check.update(PortalMyCarlosSendContract.SignedObject.INBOX_KEY.signingInput(payload));
        assertThat(check.verify(PortalMyCarlosSendJson.base64UrlDecode(halves[1]))).isTrue();
        // Control: not a signature over the request's domain.
        Signature other = Signature.getInstance("SHA256withECDSAinP1363Format");
        other.initVerify(CLINIC_PAIR.getPublic());
        other.update(PortalMyCarlosSendContract.SignedObject.REQUEST.signingInput(payload));
        assertThat(other.verify(PortalMyCarlosSendJson.base64UrlDecode(halves[1]))).isFalse();
        var parsed = PortalMyCarlosSendJson.parseCanonical(payload);
        assertThat(parsed.refused()).isNull();
        return parsed.value();
    }

    @Test
    @DisplayName("should write an active statement the app accepts and seals to")
    void shouldWriteActiveStatement_theAppAccepts() throws Exception {
        var ring = keyring("format=1", "active=1", "key.1=" + KEY_A, "status.1=active", "serial.1=1");

        List<String> statements = PortalMyCarlosInboxKeyStatementComposer.statements(CLINIC, ring, NOW, signer());

        assertThat(statements).hasSize(1);
        Object statement = verified(statements.get(0));
        assertThat(PortalMyCarlosSendContract.checkInboxKey(statement, NOW, CLINIC, null)).isNull();
        @SuppressWarnings("unchecked")
        Map<String, Object> fields = (Map<String, Object>) statement;
        assertThat(fields).containsEntry("kid", kidOf(KEY_A)).containsEntry("serial", 1L)
                .containsEntry("status", "active").containsEntry("clinic_id", CLINIC)
                .containsEntry("signer_kid", PortalMyCarlosKeyTestFixtures.key(CLINIC_PAIR).kid());
        // Valid from a little before now (a slow app clock) for exactly the 30 days allowed.
        assertThat(fields.get("not_before")).isEqualTo(NOW - 300);
        assertThat(fields.get("not_after")).isEqualTo(NOW - 300 + 30L * 86_400);
        assertThat(PortalMyCarlosSendContract.checkInboxKey(statement, NOW - 300, CLINIC, null)).isNull();
        assertThat(PortalMyCarlosSendContract.checkInboxKey(statement, NOW - 301, CLINIC, null))
                .isEqualTo("not_yet_valid");
        assertThat(PortalMyCarlosSendContract.checkInboxKey(statement, NOW - 300 + 30L * 86_400, CLINIC, null))
                .isEqualTo("expired");
        // The statement names the key the keyring opens with.
        assertThat(ring.holds(kidOf(KEY_A))).isTrue();
        assertThat(PortalMyCarlosSendJson.base64Url(ring.privateKey(kidOf(KEY_A)))).isEqualTo(KEY_A);
        assertThat(ring.privateKey(kidOf(KEY_B))).isNull();
    }

    @Test
    @DisplayName("should rotate and revoke so an app that saw every earlier statement accepts the new one")
    void shouldRotateAndRevoke_forAnAppThatSawEarlierStatements() throws Exception {
        // Key 1 was active at serial 1. It was rotated to key 2 (serial 2), then key 2 was revoked
        // (serial 3) and key 3 became active above the revocation (serial 4). Key 1 is still held.
        var ring = keyring("format=1", "active=3",
                "key.1=" + KEY_A, "status.1=retired",
                "key.2=" + KEY_B, "status.2=revoked", "serial.2=3",
                "key.3=" + KEY_C, "status.3=active", "serial.3=4");

        List<String> statements = PortalMyCarlosInboxKeyStatementComposer.statements(CLINIC, ring, NOW, signer());

        assertThat(statements).hasSize(2);
        Object active = verified(statements.get(0));
        Object revocation = verified(statements.get(1));
        // An app whose high-water mark is key 2 at serial 2:
        var sawKeyTwo = new PortalMyCarlosSendContract.KnownInboxKeys(2, kidOf(KEY_B), List.of());
        assertThat(PortalMyCarlosSendContract.checkInboxKey(revocation, NOW, CLINIC, sawKeyTwo)).isEqualTo("revoked");
        assertThat(PortalMyCarlosSendContract.checkInboxKey(active, NOW, CLINIC, sawKeyTwo)).isNull();
        // ... and one that has since recorded the revocation at serial 3 still accepts key 3.
        var sawRevocation = new PortalMyCarlosSendContract.KnownInboxKeys(3, kidOf(KEY_B), List.of(kidOf(KEY_B)));
        assertThat(PortalMyCarlosSendContract.checkInboxKey(active, NOW, CLINIC, sawRevocation)).isNull();
        @SuppressWarnings("unchecked")
        Map<String, Object> revoked = (Map<String, Object>) revocation;
        assertThat(revoked).containsEntry("kid", kidOf(KEY_B)).containsEntry("status", "revoked")
                .containsEntry("serial", 3L);
        // Every key is still held for opening what was sealed to it, the retired one included.
        assertThat(ring.holds(kidOf(KEY_A))).isTrue();
        assertThat(ring.holds(kidOf(KEY_B))).isTrue();
        assertThat(ring.active().kid()).isEqualTo(kidOf(KEY_C));
        assertThat(ring.revoked()).extracting(PortalMyCarlosInboxKeyring.Entry::kid).containsExactly(kidOf(KEY_B));
    }

    @Test
    @DisplayName("should refuse a keyring file an app would later refuse statements from")
    void shouldRefuseKeyring_whenItsStatementsWouldBeRefused() {
        String[][] bad = {
            // No format line, or another format.
            {"active=1", "key.1=" + KEY_A, "status.1=active", "serial.1=1"},
            {"format=2", "active=1", "key.1=" + KEY_A, "status.1=active", "serial.1=1"},
            // The active key has no serial, or serial zero.
            {"format=1", "active=1", "key.1=" + KEY_A, "status.1=active"},
            {"format=1", "active=1", "key.1=" + KEY_A, "status.1=active", "serial.1=0"},
            // Two active keys; "active" naming a key that is not; no active key.
            {"format=1", "active=1", "key.1=" + KEY_A, "status.1=active", "serial.1=1", "key.2=" + KEY_B,
                "status.2=active", "serial.2=2"},
            {"format=1", "active=2", "key.1=" + KEY_A, "status.1=active", "serial.1=1", "key.2=" + KEY_B,
                "status.2=retired"},
            {"format=1", "active=1", "key.1=" + KEY_A, "status.1=retired"},
            // One serial for two keys (serial_reused in the app).
            {"format=1", "active=2", "key.1=" + KEY_A, "status.1=revoked", "serial.1=2", "key.2=" + KEY_B,
                "status.2=active", "serial.2=2"},
            // ... or for two revoked keys, both below the active one.
            {"format=1", "active=3", "key.1=" + KEY_A, "status.1=revoked", "serial.1=2", "key.2=" + KEY_B,
                "status.2=revoked", "serial.2=2", "key.3=" + KEY_C, "status.3=active", "serial.3=5"},
            // The active key below a revocation (serial_rollback in an app that saw it).
            {"format=1", "active=2", "key.1=" + KEY_A, "status.1=revoked", "serial.1=5", "key.2=" + KEY_B,
                "status.2=active", "serial.2=4"},
            // A revoked key with no serial; a retired key with one.
            {"format=1", "active=2", "key.1=" + KEY_A, "status.1=revoked", "key.2=" + KEY_B, "status.2=active",
                "serial.2=4"},
            {"format=1", "active=2", "key.1=" + KEY_A, "status.1=retired", "serial.1=1", "key.2=" + KEY_B,
                "status.2=active", "serial.2=4"},
            // The same key under two ids; a key with no status; a status or serial with no key.
            {"format=1", "active=2", "key.1=" + KEY_A, "status.1=retired", "key.2=" + KEY_A, "status.2=active",
                "serial.2=4"},
            {"format=1", "active=1", "key.1=" + KEY_A, "status.1=active", "serial.1=1", "key.2=" + KEY_B},
            {"format=1", "active=1", "key.1=" + KEY_A, "status.1=active", "serial.1=1", "status.2=retired"},
            {"format=1", "active=1", "key.1=" + KEY_A, "status.1=active", "serial.1=1", "serial.2=7"},
            // A key that is not 32 bytes, is padded, or is not base64url; an unknown status or line.
            {"format=1", "active=1", "key.1=" + KEY_A.substring(4), "status.1=active", "serial.1=1"},
            {"format=1", "active=1", "key.1=" + KEY_A + "=", "status.1=active", "serial.1=1"},
            {"format=1", "active=1", "key.1=" + KEY_A.replace(KEY_A.charAt(3), '+'), "status.1=active", "serial.1=1"},
            {"format=1", "active=1", "key.1=" + KEY_A, "status.1=current", "serial.1=1"},
            {"format=1", "active=1", "key.1=" + KEY_A, "status.1=active", "serial.1=1", "note=FAKE"},
            // A line given twice.
            {"format=1", "active=1", "key.1=" + KEY_A, "key.1=" + KEY_B, "status.1=active", "serial.1=1"},
        };
        for (int i = 0; i < bad.length; i++) {
            String[] lines = bad[i];
            assertThatThrownBy(() -> keyring(lines))
                    .as("case %d", i)
                    .isInstanceOf(IllegalStateException.class)
                    // One message for every reason, with no key text in it.
                    .hasMessage("myCarlos inbox keyring is missing, invalid, or insecure");
        }
        // Control: the smallest good file, with a comment and a blank line, is read.
        assertThat(keyring("# FAKE keyring", "", "format=1", "active=1", "key.1=" + KEY_A, "status.1=active",
                        "serial.1=1").active().serial())
                .isEqualTo(1);
        assertThatThrownBy(() -> PortalMyCarlosInboxKeyring.parse(new byte[0])).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> PortalMyCarlosInboxKeyring.load(null)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> PortalMyCarlosInboxKeyring.load(" ")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("should not show key material when printed")
    void shouldRedactKeyring_whenPrinted() {
        var ring = keyring("format=1", "active=1", "key.1=" + KEY_A, "status.1=active", "serial.1=1");

        assertThat(ring.toString()).isEqualTo("PortalMyCarlosInboxKeyring[REDACTED]").doesNotContain(KEY_A);
        // A caller's copy of the private key is its own: wiping it leaves the keyring's intact.
        byte[] copy = ring.privateKey(kidOf(KEY_A));
        java.util.Arrays.fill(copy, (byte) 0);
        assertThat(PortalMyCarlosSendJson.base64Url(ring.privateKey(kidOf(KEY_A)))).isEqualTo(KEY_A);
    }
}
