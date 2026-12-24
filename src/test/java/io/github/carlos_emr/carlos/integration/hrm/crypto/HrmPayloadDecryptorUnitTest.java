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
package io.github.carlos_emr.carlos.integration.hrm.crypto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.carlos.integration.hrm.crypto.HrmDecryptionException.FailureReason;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Unit tests for {@link HrmPayloadDecryptor} verifying OntarioMD AES-128-ECB/PKCS5Padding
 * wire conformance and fail-closed rejection of malformed keys, ciphertexts, and encodings.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@Tag("hrm")
@DisplayName("HRM AES-128-ECB Payload Decryptor")
class HrmPayloadDecryptorUnitTest {

    private static final String FAKE_HEX_KEY = "00112233445566778899aabbccddeeff";
    private static final String FAKE_OTHER_HEX_KEY = "ffeeddccbbaa99887766554433221100";

    private final HrmPayloadDecryptor decryptor = new HrmPayloadDecryptor();

    @Test
    void shouldDecryptValidPayload_whenEncryptedWithOntarioMdAes128EcbHexKey() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><OmdCds>FAKE-REPORT-PAYLOAD</OmdCds>";
        byte[] ciphertext = encryptAesEcb(xml.getBytes(StandardCharsets.UTF_8), FAKE_HEX_KEY);

        byte[] decryptedLower = decryptor.decrypt(ciphertext, FAKE_HEX_KEY);
        byte[] decryptedUpper = decryptor.decrypt(ciphertext, FAKE_HEX_KEY.toUpperCase());

        assertThat(new String(decryptedLower, StandardCharsets.UTF_8)).isEqualTo(xml);
        assertThat(new String(decryptedUpper, StandardCharsets.UTF_8)).isEqualTo(xml);
    }

    @Test
    void shouldRejectInvalidKeys_beforeAttemptingDecryption() throws Exception {
        byte[] validCiphertext = encryptAesEcb("<OmdCds/>".getBytes(StandardCharsets.UTF_8), FAKE_HEX_KEY);

        assertThatThrownBy(() -> decryptor.decrypt(validCiphertext, null))
                .isInstanceOf(HrmDecryptionException.class)
                .extracting("reason").isEqualTo(FailureReason.MISSING_KEY);

        assertThatThrownBy(() -> decryptor.decrypt(validCiphertext, "   "))
                .isInstanceOf(HrmDecryptionException.class)
                .extracting("reason").isEqualTo(FailureReason.MISSING_KEY);

        assertThatThrownBy(() -> decryptor.decrypt(validCiphertext, "00112233445566778899aabbccddeef"))
                .isInstanceOf(HrmDecryptionException.class)
                .extracting("reason").isEqualTo(FailureReason.INVALID_KEY_FORMAT);

        assertThatThrownBy(() -> decryptor.decrypt(validCiphertext, "00112233445566778899aabbccddeeff0"))
                .isInstanceOf(HrmDecryptionException.class)
                .extracting("reason").isEqualTo(FailureReason.INVALID_KEY_FORMAT);

        String nonHex = "zzzz2233445566778899aabbccddeeff";
        assertThatThrownBy(() -> decryptor.decrypt(validCiphertext, nonHex))
                .isInstanceOf(HrmDecryptionException.class)
                .satisfies(ex -> {
                    assertThat(((HrmDecryptionException) ex).getReason()).isEqualTo(FailureReason.INVALID_KEY_FORMAT);
                    assertThat(ex.getMessage()).doesNotContain(nonHex);
                });
    }

    @Test
    void shouldRejectCiphertexts_whenEmptyTruncatedWrongKeyOrOversized() throws Exception {
        byte[] validCiphertext = encryptAesEcb("FAKE-CLINICAL-TEXT".getBytes(StandardCharsets.UTF_8), FAKE_HEX_KEY);

        assertThatThrownBy(() -> decryptor.decrypt(new byte[0], FAKE_HEX_KEY))
                .isInstanceOf(HrmDecryptionException.class)
                .extracting("reason").isEqualTo(FailureReason.EMPTY_CIPHERTEXT);

        byte[] truncated = new byte[15];
        assertThatThrownBy(() -> decryptor.decrypt(truncated, FAKE_HEX_KEY))
                .isInstanceOf(HrmDecryptionException.class)
                .extracting("reason").isEqualTo(FailureReason.INVALID_BLOCK_LENGTH);

        assertThatThrownBy(() -> decryptor.decrypt(validCiphertext, FAKE_OTHER_HEX_KEY))
                .isInstanceOf(HrmDecryptionException.class)
                .satisfies(ex -> {
                    assertThat(((HrmDecryptionException) ex).getReason()).isEqualTo(FailureReason.DECRYPTION_FAILED);
                    assertThat(ex.getMessage()).doesNotContain(FAKE_OTHER_HEX_KEY);
                    assertThat(ex.getMessage()).doesNotContain("FAKE-CLINICAL-TEXT");
                });

        assertThatThrownBy(() -> decryptor.decrypt(validCiphertext, FAKE_HEX_KEY, 16))
                .isInstanceOf(HrmDecryptionException.class)
                .extracting("reason").isEqualTo(FailureReason.PAYLOAD_TOO_LARGE);
    }

    @ParameterizedTest
    @CsvSource({"windows-1252, windows-1252", "ISO-8859-1, windows-1252", "ISO-8859-1, ISO-8859-1"})
    void shouldKeepEveryCharacter_forSingleByteEncodings(String declared, String actual) throws Exception {
        String text = "ISO-8859-1".equals(actual) ? "FAKE été" : "FAKE 5–10 mg, l’été, 100 €";
        String xml = "<?xml version=\"1.0\" encoding=\"%s\"?><OmdCds>" + text + "</OmdCds>";
        byte[] ciphertext = encryptAesEcb(xml.formatted(declared).getBytes(Charset.forName(actual)), FAKE_HEX_KEY);

        assertThat(new String(decryptor.decrypt(ciphertext, FAKE_HEX_KEY), StandardCharsets.UTF_8))
                .isEqualTo(xml.formatted("UTF-8"));
    }

    @Test
    void shouldRejectDecryptedOutput_whenNotValidUtf8() throws Exception {
        byte[] invalidUtf8 = new byte[]{(byte) 0xFF, (byte) 0xFE, (byte) 0xC0, (byte) 0xAF};
        byte[] ciphertext = encryptAesEcb(invalidUtf8, FAKE_HEX_KEY);

        assertThatThrownBy(() -> decryptor.decrypt(ciphertext, FAKE_HEX_KEY))
                .isInstanceOf(HrmDecryptionException.class)
                .extracting("reason").isEqualTo(FailureReason.INVALID_UTF8);
    }

    private static byte[] encryptAesEcb(byte[] plaintext, String hexKey) throws Exception {
        byte[] keyBytes = HexFormat.of().parseHex(hexKey);
        Cipher cipher = Cipher.getInstance("AES/ECB/PKCS5Padding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(keyBytes, "AES"));
        return cipher.doFinal(plaintext);
    }
}
