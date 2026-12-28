/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 *
 * Maintained by the CARLOS EMR Project.
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.utility;

import io.github.carlos_emr.carlos.utility.password.PasswordHashHelper;
import org.junit.jupiter.api.*;

import static org.assertj.core.api.Assertions.*;

/**
 * Unit tests for {@link PasswordHashHelper} password hashing security utility.
 *
 * <p>Tests hash creation, verification, and input validation through the Spring
 * Security delegating password encoder used by CARLOS EMR.</p>
 *
 * @since 2026-03-31
 */
@DisplayName("PasswordHashHelper Unit Tests")
@Tag("unit")
@Tag("fast")
@Tag("utility")
@Tag("security")
class PasswordHashUnitTest {

    @Nested
    @DisplayName("encodePassword")
    class EncodePassword {

        @Test
        @DisplayName("should produce non-null bcrypt hash")
        void shouldProduceHash_withBcryptPrefix() {
            String hash = PasswordHashHelper.encodePassword("testPassword");

            assertThat(hash).isNotNull().isNotEmpty().startsWith("{bcrypt}");
        }

        @Test
        @DisplayName("should produce different hashes for same password")
        void shouldProduceDifferentHashes_forSamePassword() {
            String hash1 = PasswordHashHelper.encodePassword("samePassword");
            String hash2 = PasswordHashHelper.encodePassword("samePassword");

            assertThat(hash1).isNotEqualTo(hash2);
        }

        @Test
        @DisplayName("should throw for null password")
        void shouldThrow_forNullPassword() {
            assertThatThrownBy(() -> PasswordHashHelper.encodePassword(null))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Nested
    @DisplayName("matches")
    class Matches {

        @Test
        @DisplayName("should verify correct password")
        void shouldVerifyPassword_whenPasswordMatches() {
            String hash = PasswordHashHelper.encodePassword("correctPassword");

            assertThat(PasswordHashHelper.matches("correctPassword", hash)).isTrue();
        }

        @Test
        @DisplayName("should reject incorrect password")
        void shouldRejectPassword_whenPasswordDoesNotMatch() {
            String hash = PasswordHashHelper.encodePassword("correctPassword");

            assertThat(PasswordHashHelper.matches("wrongPassword", hash)).isFalse();
        }

        @Test
        @DisplayName("should throw for null encoded password")
        void shouldThrow_forNullEncodedPassword() {
            assertThatThrownBy(() -> PasswordHashHelper.matches("password", null))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("should throw for null raw password")
        void shouldThrow_forNullRawPassword() {
            String hash = PasswordHashHelper.encodePassword("password123");

            assertThatThrownBy(() -> PasswordHashHelper.matches(null, hash))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        /**
         * A login whose stored password is blank (the column's default is empty) has no password,
         * and no attempt may match it (#7055). The sign-in bean refuses that case itself before its
         * shorter-than-20-characters plaintext rule. Forced reset, the self-service password change
         * and SOAP sign-in never apply that rule: they check through this encoder. Spring's
         * validating encoder refuses an empty stored value or an empty attempt before any delegate
         * runs, and the legacy SHA-1 verifier, which receives any other unprefixed value such as
         * spaces, compares the attempt's digest with it, never the attempt itself.
         */
        @Test
        @DisplayName("should refuse every password when the stored password is blank")
        void shouldRefuseEveryPassword_whenStoredPasswordIsBlank() {
            for (String stored : new String[] {"", " ", "  "}) {
                for (String attempt : new String[] {"", " ", "  ", "FAKE-password-7055"}) {
                    assertThat(PasswordHashHelper.matches(attempt, stored))
                            .as("attempt [%s] against stored [%s]", attempt, stored)
                            .isFalse();
                }
            }
        }

        @Test
        @DisplayName("should return false without throwing when password exceeds 72 UTF-8 bytes for bcrypt hashes")
        void shouldReturnFalse_whenPasswordExceeds72Utf8BytesForBcrypt() {
            String hash = PasswordHashHelper.encodePassword("validShortPassword");
            String ascii73 = "a".repeat(73);
            // 37 two-byte UTF-8 chars = 74 UTF-8 bytes (< 72 Java chars).
            String multiByte74 = "\u00e9".repeat(37);
            String exact72 = "b".repeat(72);

            assertThat(PasswordHashHelper.matches(ascii73, hash)).isFalse();
            assertThat(PasswordHashHelper.matches(multiByte74, hash)).isFalse();
            assertThat(PasswordHashHelper.matches(exact72, hash)).isFalse();
        }

        @Test
        @DisplayName("should continue verifying legacy SHA-1 hashes longer than 72 bytes")
        void shouldVerifyLegacyShaHash_whenPasswordExceeds72Utf8Bytes() throws Exception {
            String longLegacyPassword = "L".repeat(80);
            java.security.MessageDigest sha1 = java.security.MessageDigest.getInstance("SHA-1");
            byte[] digest = sha1.digest(longLegacyPassword.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder legacyStored = new StringBuilder();
            for (byte b : digest) {
                legacyStored.append(b);
            }

            assertThat(PasswordHashHelper.matches(longLegacyPassword, legacyStored.toString())).isTrue();
            assertThat(PasswordHashHelper.matches("X".repeat(80), legacyStored.toString())).isFalse();
        }
    }

    @Nested
    @DisplayName("upgradeEncoding")
    class UpgradeEncoding {

        @Test
        @DisplayName("should not require upgrade for newly encoded password")
        void shouldNotRequireUpgrade_forNewHash() {
            String hash = PasswordHashHelper.encodePassword("password123");

            assertThat(PasswordHashHelper.upgradeEncoding(hash)).isFalse();
        }

        /**
         * Without the guard Spring's delegating encoder answers {@code true} for a null encoding,
         * so a caller holding no stored hash would be told the password merely needs rehashing
         * rather than that it has nothing to compare against.
         */
        @Test
        @DisplayName("should throw for null encoded password")
        void shouldThrow_forNullEncodedPassword() {
            assertThatThrownBy(() -> PasswordHashHelper.upgradeEncoding(null))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }
}
