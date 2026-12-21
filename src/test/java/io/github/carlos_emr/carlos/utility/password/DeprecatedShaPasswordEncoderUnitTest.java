/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.utility.password;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Deprecated SHA password encoder")
@Tag("unit")
@Tag("utility")
class DeprecatedShaPasswordEncoderUnitTest {

    private static final String LEGACY_PASSWORD = "legacy-password";
    private static final String LEGACY_SHA1_HASH =
            "-4331-12498-123-53-58-47-3511810312215-43-120-56-3368-276";

    @Test
    @DisplayName("should verify legacy SHA-1 password when existing hash is provided")
    void shouldVerifyLegacyShaPassword_whenExistingHashProvided() {
        Deprecated_SHA_PasswordEncoder encoder = new Deprecated_SHA_PasswordEncoder();

        assertThat(encoder.matches(LEGACY_PASSWORD, LEGACY_SHA1_HASH)).isTrue();
        assertThat(encoder.matches("synthetic-Côté", "-33666086-10197-2-10-98884142-108079-51-2-123-21-65")).isTrue();
        assertThat(encoder.matches(null, LEGACY_SHA1_HASH)).isFalse();
        assertThat(encoder.matches(LEGACY_PASSWORD, null)).isFalse();
        assertThat(encoder.matches("wrong-password", LEGACY_SHA1_HASH)).isFalse();
    }

    @Test
    @DisplayName("should throw exception when encoding a legacy SHA-1 password")
    void shouldThrowException_whenEncodingLegacyShaPassword() {
        Deprecated_SHA_PasswordEncoder encoder = new Deprecated_SHA_PasswordEncoder();

        assertThatThrownBy(() -> encoder.encode(LEGACY_PASSWORD))
                .isInstanceOf(UnsupportedOperationException.class)
                .hasMessageContaining("verification-only");
    }

    @Test
    @DisplayName("should use BCrypt for new password hashes")
    void shouldUseBcrypt_forNewPasswordHashes() {
        String hash = PasswordHashHelper.encodePassword(LEGACY_PASSWORD);

        assertThat(hash).startsWith("{bcrypt}");
        assertThat(PasswordHashHelper.matches(LEGACY_PASSWORD, hash)).isTrue();
        assertThat(PasswordHashHelper.matches(LEGACY_PASSWORD, LEGACY_SHA1_HASH)).isTrue();
        assertThat(PasswordHashHelper.upgradeEncoding(LEGACY_SHA1_HASH)).isTrue();
    }

    @Test
    void shouldVerifyExistingNonAsciiRows_whenDefaultCharsetIsLegacy() {
        var verifier = new Deprecated_SHA_PasswordEncoder();
        var legacy = java.nio.charset.Charset.forName("windows-1252");
        String existing = "71962350-1040-83-884166-81-109101-77124-39-521332-14";
        assertThat(verifier.validateShaPassword("synthetic-Côté", existing, legacy)).isTrue();
        assertThat(verifier.validateShaPassword("synthetic-Côté", existing, java.nio.charset.StandardCharsets.UTF_8)).isFalse();
    }
}
