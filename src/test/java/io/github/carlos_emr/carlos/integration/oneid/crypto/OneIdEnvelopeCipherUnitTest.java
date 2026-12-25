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
package io.github.carlos_emr.carlos.integration.oneid.crypto;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link OneIdEnvelopeCipher}, {@link OneIdKeyring}, {@link OneIdKeyringLoader},
 * and {@link OneIdCryptoContext}.
 *
 * @since 2026-12-05
 */
@Tag("unit")
class OneIdEnvelopeCipherUnitTest {

    private static final SecureRandom RANDOM = new SecureRandom();

    private static OneIdCryptoContext sampleContext() {
        return new OneIdCryptoContext(
                "clinic-on-1",
                "oneid_auth_attempt",
                "attempt:42",
                "encrypted_pkce_verifier",
                "pkce_verifier");
    }

    @Test
    @DisplayName("should round-trip seal and open with fresh nonces per encryption")
    void shouldRoundTripSealAndOpen_whenContextMatches() {
        OneIdKeyring keyring = OneIdKeyring.generate(1, RANDOM);
        OneIdEnvelopeCipher cipher = new OneIdEnvelopeCipher(keyring);
        OneIdCryptoContext ctx = sampleContext();

        String first = cipher.seal(ctx, "synthetic-pkce-verifier-value");
        String second = cipher.seal(ctx, "synthetic-pkce-verifier-value");

        assertThat(first).startsWith(OneIdEnvelopeCipher.PREFIX);
        assertThat(second).startsWith(OneIdEnvelopeCipher.PREFIX);
        assertThat(first).isNotEqualTo(second);
        assertThat(OneIdEnvelopeCipher.isWellFormedCiphertext(first)).isTrue();
        assertThat(OneIdEnvelopeCipher.readKeyId(first)).isEqualTo(1);
        assertThat(cipher.open(ctx, first)).isEqualTo("synthetic-pkce-verifier-value");
        assertThat(cipher.open(ctx, second)).isEqualTo("synthetic-pkce-verifier-value");
    }

    @Test
    @DisplayName("should fail closed on blank, plaintext, or legacy {ENC} strings")
    void shouldFailClosed_whenValueIsUnmarkedOrLegacyEnc() {
        OneIdEnvelopeCipher cipher = new OneIdEnvelopeCipher(OneIdKeyring.generate(1, RANDOM));
        OneIdCryptoContext ctx = sampleContext();

        assertThatThrownBy(() -> cipher.open(ctx, null))
                .isInstanceOf(OneIdEnvelopeException.class)
                .extracting("reason")
                .isEqualTo(OneIdEnvelopeException.Reason.MALFORMED);
        assertThatThrownBy(() -> cipher.open(ctx, "   "))
                .isInstanceOf(OneIdEnvelopeException.class)
                .extracting("reason")
                .isEqualTo(OneIdEnvelopeException.Reason.MALFORMED);
        assertThatThrownBy(() -> cipher.open(ctx, "plaintext-not-encrypted"))
                .isInstanceOf(OneIdEnvelopeException.class)
                .extracting("reason")
                .isEqualTo(OneIdEnvelopeException.Reason.LEGACY_OR_UNMARKED);
        assertThatThrownBy(() -> cipher.open(ctx, "{ENC}AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=="))
                .isInstanceOf(OneIdEnvelopeException.class)
                .extracting("reason")
                .isEqualTo(OneIdEnvelopeException.Reason.LEGACY_OR_UNMARKED);
    }

    @Test
    @DisplayName("should fail closed when ciphertext is moved to another row, column, table, or deployment")
    void shouldFailAuthentication_whenContextIsSwapped() {
        OneIdEnvelopeCipher cipher = new OneIdEnvelopeCipher(OneIdKeyring.generate(1, RANDOM));
        OneIdCryptoContext original = sampleContext();
        String sealed = cipher.seal(original, "bound-secret-value");

        OneIdCryptoContext wrongRow = new OneIdCryptoContext(
                "clinic-on-1", "oneid_auth_attempt", "attempt:99", "encrypted_pkce_verifier", "pkce_verifier");
        OneIdCryptoContext wrongField = new OneIdCryptoContext(
                "clinic-on-1", "oneid_auth_attempt", "attempt:42", "encrypted_nonce", "pkce_verifier");
        OneIdCryptoContext wrongTable = new OneIdCryptoContext(
                "clinic-on-1", "oneid_browser_grant", "attempt:42", "encrypted_pkce_verifier", "pkce_verifier");
        OneIdCryptoContext wrongDeployment = new OneIdCryptoContext(
                "clinic-on-2", "oneid_auth_attempt", "attempt:42", "encrypted_pkce_verifier", "pkce_verifier");
        OneIdCryptoContext wrongPurpose = new OneIdCryptoContext(
                "clinic-on-1", "oneid_auth_attempt", "attempt:42", "encrypted_pkce_verifier", "nonce");

        for (OneIdCryptoContext swapped : new OneIdCryptoContext[]{
                wrongRow, wrongField, wrongTable, wrongDeployment, wrongPurpose}) {
            assertThatThrownBy(() -> cipher.open(swapped, sealed))
                    .isInstanceOf(OneIdEnvelopeException.class)
                    .extracting("reason")
                    .isEqualTo(OneIdEnvelopeException.Reason.AUTHENTICATION_FAILED);
        }
    }

    @Test
    @DisplayName("should fail closed when ciphertext bytes are tampered")
    void shouldFailAuthentication_whenCiphertextBitIsFlipped() {
        OneIdEnvelopeCipher cipher = new OneIdEnvelopeCipher(OneIdKeyring.generate(1, RANDOM));
        OneIdCryptoContext ctx = sampleContext();
        String sealed = cipher.seal(ctx, "tamper-protected-payload");

        byte[] decoded = Base64.getDecoder().decode(sealed.substring(OneIdEnvelopeCipher.PREFIX.length()));
        decoded[decoded.length - 1] ^= 0x01;
        String tampered = OneIdEnvelopeCipher.PREFIX + Base64.getEncoder().encodeToString(decoded);

        assertThatThrownBy(() -> cipher.open(ctx, tampered))
                .isInstanceOf(OneIdEnvelopeException.class)
                .extracting("reason")
                .isEqualTo(OneIdEnvelopeException.Reason.AUTHENTICATION_FAILED);
    }

    @Test
    @DisplayName("should support keyring rotation while rejecting unknown key ids")
    void shouldDecryptHistoricalKeyAndRejectUnknownKey_whenKeyringRotates() {
        OneIdKeyring ringV1 = OneIdKeyring.generate(1, RANDOM);
        OneIdCryptoContext ctx = sampleContext();
        String sealedWithKey1 = new OneIdEnvelopeCipher(ringV1).seal(ctx, "secret-v1");

        OneIdKeyring ringV2 = ringV1.withRotatedCurrentKey(2, RANDOM);
        OneIdEnvelopeCipher cipherV2 = new OneIdEnvelopeCipher(ringV2);
        String sealedWithKey2 = cipherV2.seal(ctx, "secret-v2");

        assertThat(OneIdEnvelopeCipher.readKeyId(sealedWithKey1)).isEqualTo(1);
        assertThat(OneIdEnvelopeCipher.readKeyId(sealedWithKey2)).isEqualTo(2);
        assertThat(cipherV2.open(ctx, sealedWithKey1)).isEqualTo("secret-v1");
        assertThat(cipherV2.open(ctx, sealedWithKey2)).isEqualTo("secret-v2");

        OneIdEnvelopeCipher onlyKey3 = new OneIdEnvelopeCipher(OneIdKeyring.generate(3, RANDOM));
        assertThatThrownBy(() -> onlyKey3.open(ctx, sealedWithKey2))
                .isInstanceOf(OneIdEnvelopeException.class)
                .extracting("reason")
                .isEqualTo(OneIdEnvelopeException.Reason.KEY_UNAVAILABLE);

        assertThat(ringV2.toString()).contains("currentKeyId=2").contains("[1, 2]");
    }

    @Test
    @DisplayName("should load numbered external keyring file and block path traversal")
    void shouldLoadExternalKeyringAndBlockTraversal_whenConfigured(@TempDir Path tempDir) throws Exception {
        Path allowedDir = tempDir.resolve("keyring");
        Path outsideDir = tempDir.resolve("outside");
        Files.createDirectories(allowedDir);
        Files.createDirectories(outsideDir);

        byte[] key1 = new byte[32];
        byte[] key2 = new byte[32];
        RANDOM.nextBytes(key1);
        RANDOM.nextBytes(key2);
        String propsContent = "currentKeyId=2\n"
                + "key.1=" + Base64.getEncoder().encodeToString(key1) + "\n"
                + "key.2=" + Base64.getEncoder().encodeToString(key2) + "\n";

        Path validFile = allowedDir.resolve("oneid.keyring");
        Files.writeString(validFile, propsContent, StandardCharsets.UTF_8);

        OneIdKeyring loaded = OneIdKeyringLoader.load(validFile.toString(), allowedDir, null);
        assertThat(loaded.currentKeyId()).isEqualTo(2);
        assertThat(loaded.keyIds()).containsExactly(1, 2);

        OneIdKeyring expectedKey1Only = new OneIdKeyring(1, Map.of(1, key1));
        String sealedWith1 = new OneIdEnvelopeCipher(expectedKey1Only).seal(sampleContext(), "restore-test");
        assertThat(new OneIdEnvelopeCipher(loaded).open(sampleContext(), sealedWith1)).isEqualTo("restore-test");

        Path outsideFile = outsideDir.resolve("escape.keyring");
        Files.writeString(outsideFile, propsContent, StandardCharsets.UTF_8);
        assertThatThrownBy(() -> OneIdKeyringLoader.load(outsideFile.toString(), allowedDir, null))
                .isInstanceOf(OneIdEnvelopeException.class)
                .extracting("reason")
                .isEqualTo(OneIdEnvelopeException.Reason.KEY_UNAVAILABLE);
    }

    @Test
    @DisplayName("should derive deterministic key 1 via HKDF-SHA256 when external keyring is omitted")
    void shouldDeriveKey1ViaHkdf_whenNoExternalKeyringConfigured() {
        OneIdKeyring first = OneIdKeyringLoader.load(null, null, "synthetic-master-key-material");
        OneIdKeyring second = OneIdKeyringLoader.load("", null, "synthetic-master-key-material");

        assertThat(first.currentKeyId()).isEqualTo(1);
        String sealed = new OneIdEnvelopeCipher(first).seal(sampleContext(), "hkdf-secret");
        assertThat(new OneIdEnvelopeCipher(second).open(sampleContext(), sealed)).isEqualTo("hkdf-secret");

        assertThatThrownBy(() -> OneIdKeyringLoader.load(null, null, "   "))
                .isInstanceOf(OneIdEnvelopeException.class)
                .extracting("reason")
                .isEqualTo(OneIdEnvelopeException.Reason.KEY_UNAVAILABLE);
    }

    @Test
    @DisplayName("should go on reading what was saved without a key file after a key file is set")
    void shouldReadWhatTheDerivedKeySealed_afterAKeyFileIsSet(@TempDir Path folder) throws Exception {
        String applicationSecret = "synthetic-master-key-material";
        String savedBefore = new OneIdEnvelopeCipher(OneIdKeyringLoader.load(null, null, applicationSecret))
                .seal(sampleContext(), "saved-before");
        Path withoutKey1 = keyFile(folder, "without-1.keyring", 2);
        Path withItsOwnKey1 = keyFile(folder, "own-1.keyring", 1);

        for (Path file : List.of(withoutKey1, withItsOwnKey1)) {
            OneIdKeyring keyring = OneIdKeyringLoader.load(file.toString(), folder, applicationSecret);
            OneIdEnvelopeCipher cipher = new OneIdEnvelopeCipher(keyring);
            assertThat(cipher.open(sampleContext(), savedBefore)).as(file.getFileName().toString())
                    .isEqualTo("saved-before");

            String savedAfter = cipher.seal(sampleContext(), "saved-after");
            assertThat(cipher.open(sampleContext(), savedAfter)).isEqualTo("saved-after");
            OneIdEnvelopeCipher fileOnly = new OneIdEnvelopeCipher(OneIdKeyringLoader.loadFromFile(file, folder));
            assertThat(fileOnly.open(sampleContext(), savedAfter)).as("only the key file seals from now on")
                    .isEqualTo("saved-after");
        }
    }

    @Test
    @DisplayName("should read nothing that a different application secret sealed, with or without a key file")
    void shouldRefuseWhatAnotherSecretSealed_whenAKeyFileIsSet(@TempDir Path folder) throws Exception {
        String savedBefore = new OneIdEnvelopeCipher(OneIdKeyringLoader.load(null, null, "synthetic-earlier-secret"))
                .seal(sampleContext(), "saved-before");
        Path withoutKey1 = keyFile(folder, "without-1.keyring", 2);
        Path withItsOwnKey1 = keyFile(folder, "own-1.keyring", 1);

        for (Path file : List.of(withoutKey1, withItsOwnKey1)) {
            OneIdEnvelopeCipher cipher = new OneIdEnvelopeCipher(
                    OneIdKeyringLoader.load(file.toString(), folder, "synthetic-later-secret"));
            assertThatThrownBy(() -> cipher.open(sampleContext(), savedBefore))
                    .isInstanceOf(OneIdEnvelopeException.class)
                    .extracting("reason")
                    .isEqualTo(OneIdEnvelopeException.Reason.AUTHENTICATION_FAILED);
        }
        OneIdEnvelopeCipher withoutSecret = new OneIdEnvelopeCipher(
                OneIdKeyringLoader.load(withoutKey1.toString(), folder, " "));
        assertThatThrownBy(() -> withoutSecret.open(sampleContext(), savedBefore))
                .extracting("reason")
                .isEqualTo(OneIdEnvelopeException.Reason.KEY_UNAVAILABLE);
    }

    private static Path keyFile(Path folder, String name, int onlyKeyId) throws Exception {
        byte[] key = new byte[32];
        RANDOM.nextBytes(key);
        return Files.writeString(folder.resolve(name), "currentKeyId=" + onlyKeyId + "\nkey." + onlyKeyId + "="
                + Base64.getEncoder().encodeToString(key) + "\n");
    }

    @Test
    @DisplayName("should reject malformed markers in isWellFormedCiphertext")
    void shouldRejectMalformedValues_whenCheckingWellFormedCiphertext() {
        assertThat(OneIdEnvelopeCipher.isWellFormedCiphertext(null)).isFalse();
        assertThat(OneIdEnvelopeCipher.isWellFormedCiphertext("")).isFalse();
        assertThat(OneIdEnvelopeCipher.isWellFormedCiphertext("{ENC}QUJDRA==")).isFalse();
        assertThat(OneIdEnvelopeCipher.isWellFormedCiphertext("{ONEID1}not-valid-base64!")).isFalse();
        assertThat(OneIdEnvelopeCipher.isWellFormedCiphertext("{ONEID1}QUJDRA==")).isFalse();
    }
}
